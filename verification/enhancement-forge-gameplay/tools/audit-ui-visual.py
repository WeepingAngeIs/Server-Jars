"""Consolidate clean rendered views with the unchanged, already-green native input evidence."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import struct

assert os.environ.get('GITHUB_ACTIONS') == 'true' and os.environ.get('RUNNER_ENVIRONMENT') == 'github-hosted'
root = Path('build/evidence')
out = Path('build/delivery')
out.mkdir(parents=True, exist_ok=True)
jar = Path('candidate/Enhancement-Forge-1.21.1-0.1.0-nf21.1.249.jar')
sha = hashlib.sha256(jar.read_bytes()).hexdigest()
assert sha == '819c37b8b863f9b7120bad04fb0916de801a6a8c1a73bcab546aec5aad75c9ed' and jar.stat().st_size == 80655
reports = {}
for role in ('server', 'client'):
    report = json.loads((root/'ui-visual'/f'{role}-result.json').read_text())
    assert report['status'] == 'PASS'
    runtime = report['runtimeIdentity']
    assert runtime['status'] == 'PASS' and runtime['minecraftVersion'] == '1.21.1'
    assert runtime['neoForgeVersion'] == '21.1.249' and runtime['javaRuntimeVersion'] == '21.0.13.1+2-LTS'
    assert runtime['apotheosisVersion'] == '8.9.0'
    assert runtime['productionJar']['regularJar'] and runtime['productionJar']['pathMatchesExpected']
    assert runtime['productionJar']['sha256'] == sha and runtime['productionJar']['bytes'] == 80655
    assert runtime['productionJar']['classResourceMatchesJar'] and runtime['productionJar']['languageResourceMatchesJar']
    assert runtime['githubCommit'] == os.environ['GITHUB_SHA'] and runtime['githubRunId'] == os.environ['GITHUB_RUN_ID']
    reports[role] = report
server, client = reports['server'], reports['client']
assert server['caseCount'] == 0 and server['visualCaseCount'] == 1 and server['serverQuoteAndItemsUnchanged']
assert client['visualFollowup'].startswith('PASS') and client['compactLayout']['status'] == 'PASS'
assert 'nativeEffectsCycle' not in client and 'nativeCloseAndReopen' not in client
assert client['capturePreparation'].startswith('Disposable vanilla toast queue cleared')

prior = Path('prior-compact')
native = json.loads((prior/'ui-audit-evidence.json').read_text())
assert native['status'] == 'PASS_FOR_COMPACT_NATIVE_INPUT_WITH_REUSED_NORMAL_UI_EVIDENCE'
assert native['runId'] == '46940855523' and native['harnessCommit'] == 'a1b386ccde3e6863e89e5e2cb32a6c6a2030032e'
assert native['candidate']['sha256'] == sha
assert native['effectsGameplayIsolation']['status'] == 'PASS' and native['escapeClose']['status'] == 'PASS'
assert native['nativeEffectsCycle'].startswith('PASS') and native['nativeCloseAndReopen'].startswith('PASS')
assert json.loads((prior/'dependency-lock.json').read_text()) == json.loads(Path('dependency-lock.json').read_text())
for line in (prior/'SHA256SUMS.txt').read_text().splitlines():
    digest, name = line.split('  ', 1)
    path = Path(name)
    assert not path.is_absolute() and '..' not in path.parts
    assert hashlib.sha256((prior/path).read_bytes()).hexdigest() == digest

images = []
for shot in client['screenshots']:
    name = shot['file']
    assert Path(name).name == name
    data = (root/'ui-visual'/'screenshots'/name).read_bytes()
    assert data[:8] == b'\x89PNG\r\n\x1a\n'
    width, height = struct.unpack('>II', data[16:24])
    assert (width, height) == (1280, 800)
    images.append(dict(shot, bytes=len(data), sha256=hashlib.sha256(data).hexdigest(), width=width, height=height,
                       runId=os.environ['GITHUB_RUN_ID'], harnessCommit=os.environ['GITHUB_SHA'],
                       artifact_path=f'evidence/ui-visual/screenshots/{name}',
                       scope='Separate original rendered visibility follow-up; native cycle/close/reopen evidence belongs to run 46940855523'))
assert {image['file'] for image in images} == {
    'compact-world-before-open.png', 'compact-forge-ready.png', 'compact-effects-reduced.png'}
shutil.copy2(jar, out/jar.name)
shutil.copytree(root, out/'evidence', dirs_exist_ok=True)
shutil.copytree(prior, out/'reused/46940855523', dirs_exist_ok=True)
shutil.copy2('ui-audit.md', out/'README.md')
shutil.copy2('dependency-lock.json', out/'dependency-lock.json')
reused = []
for original in native['newScreenshots'] + native['reusedScreenshots']:
    entry = dict(original)
    entry['artifact_path'] = 'reused/46940855523/' + original['artifact_path']
    entry['reusedWithoutRerun'] = True
    reused.append(entry)
record = {
    'status': 'PASS_RENDERED_VISIBILITY_FOLLOWUP_WITH_REUSED_NATIVE_INPUT',
    'candidate': native['candidate'], 'productionChanges': 'None; existing compact station and all gameplay retained',
    'runId': os.environ['GITHUB_RUN_ID'], 'runAttempt': os.environ['GITHUB_RUN_ATTEMPT'],
    'harnessCommit': os.environ['GITHUB_SHA'],
    'runUrl': f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}",
    'artifact': 'Enhancement-Forge-249-ui-visibility-evidence',
    'visualScope': 'Separate rendered visibility capture, not a rerun of the successful compact cycle and Escape/reopen case',
    'capturePreparation': client['capturePreparation'],
    'compactLayout': client['compactLayout'], 'displayedQuote': server['displayedQuote'],
    'nativeInputEvidence': {'runId': native['runId'], 'harnessCommit': native['harnessCommit'],
                            'runUrl': native['runUrl'], 'artifactId': 15638306788,
                            'artifactZipSha256': '006902dadeb09f9c7a4d46ad114e9bcf76263d1e6c426b6f702a578d6f2a9ad5',
                            'effectsCycle': native['nativeEffectsCycle'], 'closeAndReopen': native['nativeCloseAndReopen'],
                            'gameplayIsolation': native['effectsGameplayIsolation'], 'itemReturn': native['escapeClose']},
    'newScreenshots': images, 'reusedScreenshots': reused,
    'headlessScope': 'Dedicated servers have reports/logs and no screenshot. Each image retains the run and rendered-client scope that actually produced it.',
    'retainedSuccessfulRuns': ['46534826416', '46833746711', '46848313466', '46933515037', '46940855523'],
    'limits': ['Normal GUI scale 2 evidence reused from run 46833746711; compact native input reused from run 46940855523',
               'Visual follow-up dismisses fixture join/recipe toasts; it does not certify unrelated toast or third-party overlay coexistence',
               'Controlled setup and aiming, exact approved six-dependency fixture, no new upgrade roll',
               'Non-vanilla projectile parity remains blocked on an exact separately approved artifact'],
    'exclusions': 'No world/player saves, secrets, private assets, third-party JARs or edited/generated screenshots'
}
(out/'ui-visibility-evidence.json').write_text(json.dumps(record, indent=2) + '\n')
(out/'SHA256SUMS.txt').write_text(''.join(
    f'{hashlib.sha256(path.read_bytes()).hexdigest()}  {path.relative_to(out).as_posix()}\n'
    for path in sorted(out.rglob('*')) if path.is_file() and path != out/'SHA256SUMS.txt'))
print(json.dumps(record, indent=2))
