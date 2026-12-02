"""Package one new native affixed upgrade case together with unchanged original UI evidence."""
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
    report = json.loads((root / 'affixed-upgrade' / f'{role}-result.json').read_text())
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
assert server['caseCount'] == 1 and server['caseName'] == 'already_affixed_native_upgrade_preserves_attributes_and_charges_once'
for name in ('preservation', 'charging', 'consumedQuoteReplay'):
    assert server[name]['status'] == 'PASS'
assert server['charging']['charged'] == {'iron': 1, 'lapis': 1, 'quartz': 1, 'netherStars': 0, 'xpPoints': 1}
assert server['consumedQuoteReplay']['observationTicks'] >= 80 and server['consumedQuoteReplay']['rejectionReplyObservedByClient']
assert server['consumedQuoteReplay']['nextUpgradeOtherwiseAffordable']
assert client['nativeUpgradeEntry'].startswith('PASS') and client['consumedQuoteReplay'].startswith('PASS')
actions = client['nativeActions']
assert len([a for a in actions if a['action'] == 'Enhance']) == 1
assert len([a for a in actions if a['action'] == 'replay-consumed-quote-through-real-network']) == 1
assert len([a for a in actions if a['action'].startswith(('pick-inventory-slot-', 'place-forge-input-'))]) == 10
assert client['duplicateRejectionReply'] == 'Forge contents or settings changed. Review the refreshed odds and costs before rolling.'

prior = Path('prior-ui')
ui = json.loads((prior / 'ui-visibility-evidence.json').read_text())
assert ui['status'] == 'PASS_RENDERED_VISIBILITY_FOLLOWUP_WITH_REUSED_NATIVE_INPUT'
assert ui['runId'] == '46946150503' and ui['harnessCommit'] == 'f91e36a1ed17d7f9bace5783ccd3c1f0602920b1'
assert ui['candidate']['sha256'] == sha
assert json.loads((prior / 'dependency-lock.json').read_text()) == json.loads(Path('dependency-lock.json').read_text())
for line in (prior / 'SHA256SUMS.txt').read_text().splitlines():
    digest, name = line.split('  ', 1)
    path = Path(name)
    assert not path.is_absolute() and '..' not in path.parts
    assert hashlib.sha256((prior / path).read_bytes()).hexdigest() == digest

images = []
for shot in client['screenshots']:
    name = shot['file']
    assert Path(name).name == name
    data = (root / 'affixed-upgrade' / 'screenshots' / name).read_bytes()
    assert data[:8] == b'\x89PNG\r\n\x1a\n'
    width, height = struct.unpack('>II', data[16:24])
    assert (width, height) == (1280, 800)
    images.append(dict(shot, bytes=len(data), sha256=hashlib.sha256(data).hexdigest(), width=width, height=height,
                       runId=os.environ['GITHUB_RUN_ID'], harnessCommit=os.environ['GITHUB_SHA'],
                       candidateSha256=sha, artifact_path=f'evidence/affixed-upgrade/screenshots/{name}'))
assert {image['file'] for image in images} == {
    'affixed-forge-before-upgrade.png', 'affixed-forge-after-upgrade.png', 'affixed-weapon-after-replay.png'}
shutil.copy2(jar, out / jar.name)
shutil.copytree(root, out / 'evidence', dirs_exist_ok=True)
shutil.copytree(prior, out / 'reused/46946150503', dirs_exist_ok=True)
original = Path('prior-evidence')
headless = json.loads((original / 'evidence/apotheosis.json').read_text())
assert headless['status'] == 'PASS' and headless['caseCount'] == 15 and headless['failureCount'] == 0
assert headless['runtimeIdentity']['productionJar']['sha256'] == sha and headless['runtimeIdentity']['apotheosisVersion'] == '8.9.0'
for name in ('evidence/apotheosis.json', 'evidence/apotheosis-server.log', 'delivery/artifact-audit.json'):
    destination = out / 'reused/46534826416' / name
    destination.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(original / name, destination)
shutil.copy2('affixed-upgrade.md', out / 'README.md')
shutil.copy2('dependency-lock.json', out / 'dependency-lock.json')
reused = []
for original_shot in ui['newScreenshots'] + ui['reusedScreenshots']:
    entry = dict(original_shot)
    entry['artifact_path'] = 'reused/46946150503/' + original_shot['artifact_path']
    entry['reusedWithoutRerun'] = True
    reused.append(entry)
record = {
    'status': 'PASS_ALREADY_AFFIXED_NATIVE_UPGRADE_AND_EXACTLY_ONCE_CHARGE',
    'candidate': ui['candidate'], 'productionChanges': 'None; exact candidate, enhancement defaults and cosmetics unchanged',
    'runId': os.environ['GITHUB_RUN_ID'], 'runAttempt': os.environ['GITHUB_RUN_ATTEMPT'],
    'harnessCommit': os.environ['GITHUB_SHA'],
    'runUrl': f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}",
    'artifact': 'Enhancement-Forge-249-affixed-upgrade-evidence', 'caseCount': 1,
    'scope': client['scope'], 'fixtureSetup': server['fixtureSetup'],
    'displayedQuote': server['displayedQuote'], 'preservation': server['preservation'],
    'charging': server['charging'], 'consumedQuoteReplay': server['consumedQuoteReplay'],
    'newScreenshots': images, 'reusedScreenshots': reused, 'capturePreparation': client['capturePreparation'],
    'reusedCleanCompactRun': {'runId': '46946150503', 'harnessCommit': ui['harnessCommit'],
                             'artifactId': 15642236378, 'artifactZipSha256': 'f028f3fc4e9a1b85fd23b7a37d559366556d466bb15636870b82103efc044330'},
    'retainedSuccessfulRuns': ['46534826416', '46833746711', '46848313466', '46933515037', '46940855523', '46946150503'],
    'headlessScope': 'Reused 46534826416 dedicated-server cases have original reports/logs and no screenshot. New images document this rendered boundary only.',
    'limits': ['One approved common Violent affix on a diamond sword; not every Apotheosis item or affix combination',
               'The native attempt is safe +0 to +1 with existing defaults; higher-tier affix behavior retains the prior headless evidence',
               'Controlled fixture setup and aiming; consumed-quote duplicate is deliberately sent through the real network',
               'Clean UI captures and all prior passing gameplay are reused without running them again',
               'Non-vanilla projectile parity remains blocked on an exact separately approved artifact'],
    'exclusions': 'No world/player saves, secrets, private assets, third-party JARs or edited/generated screenshots'
}
(out / 'affixed-upgrade-evidence.json').write_text(json.dumps(record, indent=2) + '\n')
(out / 'SHA256SUMS.txt').write_text(''.join(
    f'{hashlib.sha256(path.read_bytes()).hexdigest()}  {path.relative_to(out).as_posix()}\n'
    for path in sorted(out.rglob('*')) if path.is_file() and path != out / 'SHA256SUMS.txt'))
print(json.dumps({'status': record['status'], 'caseCount': 1, 'candidate': record['candidate'],
                  'runId': record['runId'], 'newScreenshots': images, 'reusedScreenshotCount': len(reused)}, indent=2))
