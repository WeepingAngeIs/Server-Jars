"""One named evidence artifact; older captures keep their original run, commit and scope."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import struct
import zipfile

assert os.environ.get('GITHUB_ACTIONS') == 'true' and os.environ.get('RUNNER_ENVIRONMENT') == 'github-hosted'
root = Path('build/evidence')
out = Path('build/delivery')
out.mkdir(parents=True, exist_ok=True)
jar = Path('candidate/Enhancement-Forge-1.21.1-0.1.0-nf21.1.249.jar')
sha = hashlib.sha256(jar.read_bytes()).hexdigest()
assert sha == '819c37b8b863f9b7120bad04fb0916de801a6a8c1a73bcab546aec5aad75c9ed' and jar.stat().st_size == 80655
with zipfile.ZipFile(jar) as archive:
    owned_screens = [name for name in archive.namelist()
                     if name.startswith('dev/anya/enhancement/') and name.endswith('Screen.class')]
    assert owned_screens == ['dev/anya/enhancement/client/ForgeScreen.class'], owned_screens
reports = {}
for role in ('server', 'client'):
    report = json.loads((root/'ui-compact'/f'{role}-result.json').read_text())
    assert report['status'] == 'PASS'
    runtime = report['runtimeIdentity']
    assert runtime['status'] == 'PASS'
    assert runtime['minecraftVersion'] == '1.21.1' and runtime['neoForgeVersion'] == '21.1.249'
    assert runtime['javaRuntimeVersion'] == '21.0.13.1+2-LTS' and runtime['apotheosisVersion'] == '8.9.0'
    assert runtime['productionJar']['sha256'] == sha and runtime['productionJar']['bytes'] == 80655
    assert runtime['productionJar']['regularJar'] and runtime['productionJar']['pathMatchesExpected']
    assert runtime['productionJar']['classResourceMatchesJar'] and runtime['productionJar']['languageResourceMatchesJar']
    assert runtime['githubCommit'] == os.environ['GITHUB_SHA'] and runtime['githubRunId'] == os.environ['GITHUB_RUN_ID']
    reports[role] = report
server, client = reports['server'], reports['client']
assert server['caseCount'] == 1
assert server['effectsCycleGameplayIsolation']['status'] == 'PASS' and server['escapeClose']['status'] == 'PASS'
assert client['compactLayout']['status'] == 'PASS' and client['compactLayout']['guiScale'] == 3
assert client['nativeEffectsCycle'].startswith('PASS') and client['nativeCloseAndReopen'].startswith('PASS')
actions = [entry['action'] for entry in client['nativeActions']]
assert len([a for a in actions if a.startswith('pick-inventory-slot-')]) == 4
assert len([a for a in actions if a.startswith('place-forge-input-')]) == 4
assert all(a in actions for a in ['Effects: Full', 'Effects: Reduced', 'Effects: Off',
                                'escape-close-station', 'use-key-open-station', 'use-key-reopen-station'])

def image_info(path):
    data = path.read_bytes()
    assert data[:8] == b'\x89PNG\r\n\x1a\n'
    width, height = struct.unpack('>II', data[16:24])
    assert (width, height) == (1280, 800)
    return {'bytes': len(data), 'sha256': hashlib.sha256(data).hexdigest(), 'width': width, 'height': height}

new_images = []
for image in client['screenshots']:
    name = image['file']
    assert Path(name).name == name
    new_images.append(dict(image, **image_info(root/'ui-compact'/'screenshots'/name),
                           runId=os.environ['GITHUB_RUN_ID'], harnessCommit=os.environ['GITHUB_SHA'],
                           artifact_path=f'evidence/ui-compact/screenshots/{name}'))
assert {i['file'] for i in new_images} == {
    'compact-world-before-open.png', 'compact-forge-ready.png',
    'compact-effects-reduced.png', 'compact-forge-reopened.png'}

normal = Path('prior-normal')
normal_manifest = json.loads((normal/'gameplay-evidence.json').read_text())
assert normal_manifest['status'] == 'PASS' and normal_manifest['runId'] == '46833746711'
assert normal_manifest['harnessCommit'] == '57bd32276e3024926ee8703f0e4f26575fc36fb5'
assert normal_manifest['candidate']['sha256'] == sha
normal_client = json.loads((normal/'evidence/initial/client-result.json').read_text())
assert normal_client['status'] == 'PASS' and normal_client['apotheosisForgeEntry'].startswith('PASS:')
assert normal_client['runtimeIdentity']['productionJar']['sha256'] == sha
old_visual = json.loads(Path('prior-evidence/delivery/screenshot-provenance.json').read_text())
assert old_visual['run_id'] == '46534826416' and old_visual['commit'] == '61bc53697fb25a9907040115037981438b69522f'
assert old_visual['jar']['sha256'] == sha
reused_images = []
for manifest, run_id, commit, selected, scale in [
    (normal_manifest, '46833746711', normal_manifest['harnessCommit'],
     ['apotheosis-forge-before-reroll.png', 'apotheosis-forge-after-reroll.png'], 2),
    (old_visual, '46534826416', old_visual['commit'], ['forge-plus12-locked.png'], 3)]:
    dest = out/'reused'/run_id
    dest.mkdir(parents=True, exist_ok=True)
    for name in selected:
        original = next(image for image in manifest['screenshots'] if image['file'] == name)
        source = normal/original['artifact_path'] if run_id == '46833746711' else Path('prior-evidence/visual')/name
        info = image_info(source)
        assert info['sha256'] == original['sha256'] and info['bytes'] == original['bytes']
        shutil.copy2(source, dest/name)
        reused_images.append(dict(original, **{'runId': run_id, 'harnessCommit': commit,
            'guiScale': scale, 'reusedWithoutRerun': True, 'artifact_path': f'reused/{run_id}/{name}',
            'inputScope': 'Native station use and screen mouse Reroll click' if scale == 2 else 'Visible button callbacks; new run adds native compact mouse/key coverage'}))
(out/'reused/46833746711/original-gameplay-evidence.json').write_text(json.dumps(normal_manifest, indent=2) + '\n')
shutil.copy2(normal/'evidence/initial/client-result.json', out/'reused/46833746711/original-client-result.json')
shutil.copy2('prior-evidence/delivery/screenshot-provenance.json', out/'reused/46534826416/original-screenshot-provenance.json')
shutil.copy2(jar, out/jar.name)
shutil.copytree(root, out/'evidence', dirs_exist_ok=True)
shutil.copy2('ui-audit.md', out/'README.md')
shutil.copy2('dependency-lock.json', out/'dependency-lock.json')
record = {
    'status': 'PASS_FOR_COMPACT_NATIVE_INPUT_WITH_REUSED_NORMAL_UI_EVIDENCE',
    'candidate': {'file': jar.name, 'bytes': jar.stat().st_size, 'sha256': sha,
                  'sourceCommit': '61bc53697fb25a9907040115037981438b69522f', 'sourceRunId': '46534826416'},
    'harnessCommit': os.environ['GITHUB_SHA'], 'runId': os.environ['GITHUB_RUN_ID'],
    'runAttempt': os.environ['GITHUB_RUN_ATTEMPT'],
    'runUrl': f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}",
    'artifact': 'Enhancement-Forge-249-ui-audit-evidence',
    'productionChanges': 'None; existing compact station retained; no new settings screen',
    'ownedScreenClasses': owned_screens,
    'compactLayout': client['compactLayout'], 'serverQuote': server['displayedQuote'],
    'nativeEffectsCycle': client['nativeEffectsCycle'], 'nativeCloseAndReopen': client['nativeCloseAndReopen'],
    'effectsGameplayIsolation': server['effectsCycleGameplayIsolation'], 'escapeClose': server['escapeClose'],
    'newScreenshots': new_images, 'reusedScreenshots': reused_images,
    'renderedReview': 'Original captures support visual inspection; geometry checks alone do not certify pixel readability.',
    'headlessScope': 'Dedicated server: logs and reports, no screenshot. New images are from its actual connected rendered client. Reused captures retain their original runs.',
    'retainedSuccessfulRuns': ['46534826416', '46833746711', '46848313466', '46933515037'],
    'limits': ['One new compact input case at 1280x800 GUI scale 3; GUI scale 2 evidence reused from run 46833746711',
               'Controlled fixture aiming and setup; no new enhancement attempt or cosmetic reroll',
               'Exact approved six-dependency fixture; not the full Unyielding pack or a shader/third-party UI test',
               'Non-vanilla projectile parity still needs an exact separately approved artifact'],
    'exclusions': 'No world/player saves, secrets, private assets, dependency JARs or modified/generated screenshots'
}
(out/'ui-audit-evidence.json').write_text(json.dumps(record, indent=2) + '\n')
(out/'SHA256SUMS.txt').write_text(''.join(
    f'{hashlib.sha256(path.read_bytes()).hexdigest()}  {path.relative_to(out).as_posix()}\n'
    for path in sorted(out.rglob('*')) if path.is_file() and path.name != 'SHA256SUMS.txt'))
print(json.dumps(record, indent=2))
