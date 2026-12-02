"""Consolidate the new enchanted-weapon cosmetic observation with unchanged earlier evidence."""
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
    report = json.loads((root / 'cosmetic-modes' / f'{role}-result.json').read_text())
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
assert server['caseCount'] == 1 and server['enhancementAttempts'] == 0
assert server['caseName'] == 'enchanted_weapon_native_reduced_off_cosmetics_preserve_combat_data'
assert set(server['observations']) == {'before', 'full', 'reduced', 'off'}
before = server['observations']['before']
assert all(value == before for value in server['observations'].values())
assert server['unchangedServerTicks'] >= 600 and len(set(server['nativeStationMenuIds'])) == 2
assert client['before']['itemSha256'] == before['itemSha256']
for key in ('tier', 'style', 'attributeModifiers', 'equippedAttackDamage', 'equippedAttackSpeed'):
    assert client['before'][key] == before[key], key
modes = client['modes']
assert set(modes) == {'full', 'reduced', 'off'}
assert all(value['status'] == 'PASS' and value['completeWeaponAndAttackAttributesUnchanged'] for value in modes.values())
assert all(value['weapon'] == client['before'] for value in modes.values())
assert modes['full']['observedTicks'] == modes['reduced']['observedTicks'] == 240
assert 0 < modes['reduced']['emittedParticles'] < modes['full']['emittedParticles'] / 2
assert modes['full']['renderedArcSegments'] > 0 and modes['reduced']['renderedArcSegments'] > 0
assert modes['full']['maximumEmittedInTick'] <= 24 and modes['reduced']['maximumEmittedInTick'] <= 12
assert modes['off']['observedTicks'] == 120
assert modes['off']['emittedParticles'] == modes['off']['arcParticles'] == modes['off']['auraParticles'] == modes['off']['renderedArcSegments'] == 0
actions = [entry['action'] for entry in client['nativeActions']]
assert actions.count('Effects: Full -> REDUCED') == actions.count('Effects: Reduced -> OFF') == 1
assert actions.count('escape-after-REDUCED') == actions.count('escape-after-OFF') == 1

prior = Path('prior-combined')
affixed = json.loads((prior / 'affixed-upgrade-evidence.json').read_text())
assert affixed['status'] == 'PASS_ALREADY_AFFIXED_NATIVE_UPGRADE_AND_EXACTLY_ONCE_CHARGE'
assert affixed['runId'] == '46959916602' and affixed['harnessCommit'] == '86fe9511dc03dc6e5dcd169e2ac4fd20f6702aeb'
assert affixed['candidate']['sha256'] == sha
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
    data = (root / 'cosmetic-modes' / 'screenshots' / name).read_bytes()
    assert data[:8] == b'\x89PNG\r\n\x1a\n'
    width, height = struct.unpack('>II', data[16:24])
    assert (width, height) == (1280, 800)
    images.append(dict(shot, bytes=len(data), sha256=hashlib.sha256(data).hexdigest(), width=width, height=height,
                       runId=os.environ['GITHUB_RUN_ID'], harnessCommit=os.environ['GITHUB_SHA'],
                       candidateSha256=sha, artifact_path=f'evidence/cosmetic-modes/screenshots/{name}'))
assert {image['file'] for image in images} == {'enchanted-plus13-full.png', 'enchanted-plus13-reduced.png',
    'enchanted-plus13-off.png', 'forge-effects-reduced.png', 'forge-effects-off.png'}
shutil.copy2(jar, out / jar.name)
shutil.copytree(root, out / 'evidence', dirs_exist_ok=True)
shutil.copytree(prior, out / 'reused/46959916602', dirs_exist_ok=True)
shutil.copy2('cosmetic-modes.md', out / 'README.md')
shutil.copy2('dependency-lock.json', out / 'dependency-lock.json')
original = Path('prior-evidence')
standalone = json.loads((original / 'delivery/screenshot-provenance.json').read_text())
assert standalone['jar']['sha256'] == sha and standalone['run_id'] == '46534826416'
assert standalone['runtime']['apotheosisLoaded'] is False
reused_images = []
for shot in standalone['screenshots']:
    if shot['file'] not in ('weapon-plus13-arcs-aura.png', 'weapon-plus13-effects-reduced.png', 'weapon-plus13-effects-off.png'):
        continue
    data = (original / 'visual' / shot['file']).read_bytes()
    assert hashlib.sha256(data).hexdigest() == shot['sha256']
    destination = out / 'reused/46534826416' / shot['file']
    destination.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(original / 'visual' / shot['file'], destination)
    reused_images.append(dict(shot, runId='46534826416', harnessCommit=standalone['commit'],
                             artifact_path=f"reused/46534826416/{shot['file']}", reusedWithoutRerun=True,
                             scope='Original standalone unenchanted visual fixture without Apotheosis; not proof of the new enchanted exact-dependency case'))
for path in ('visual/visual-verification.json', 'delivery/screenshot-provenance.json'):
    destination = out / 'reused/46534826416' / Path(path).name
    shutil.copy2(original / path, destination)
record = {
    'status': 'PASS_ENCHANTED_WEAPON_NATIVE_FULL_REDUCED_OFF',
    'candidate': affixed['candidate'], 'productionChanges': 'None; exact production package and all odds/costs/cosmetic behavior unchanged',
    'runId': os.environ['GITHUB_RUN_ID'], 'runAttempt': os.environ['GITHUB_RUN_ATTEMPT'],
    'harnessCommit': os.environ['GITHUB_SHA'],
    'runUrl': f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}",
    'artifact': 'Enhancement-Forge-249-cosmetic-modes-evidence', 'caseCount': 1,
    'fixtureSetup': server['fixtureSetup'], 'scope': client['scope'], 'modes': modes,
    'serverObservations': server['observations'], 'unchangedServerTicks': server['unchangedServerTicks'],
    'newScreenshots': images, 'reusedStandaloneScreenshots': reused_images,
    'capturePreparation': client['capturePreparation'],
    'reusedAffixedAndUiEvidence': {'runId': '46959916602', 'harnessCommit': '86fe9511dc03dc6e5dcd169e2ac4fd20f6702aeb',
                                  'artifactId': 15647143417, 'artifactZipSha256': 'b98fa9bf18385bfea907b2083f24e8f5c4b72fd3fadf74a100846789c7e1adb7',
                                  'originalManifest': 'reused/46959916602/affixed-upgrade-evidence.json'},
    'retainedSuccessfulRuns': ['46534826416', '46833746711', '46848313466', '46933515037', '46940855523', '46946150503', '46959916602'],
    'headlessScope': 'Dedicated-server data/attribute observations have logs and results, no screenshot. Images document the actual rendered client and retain their originating run.',
    'limits': ['One supported enchanted diamond sword with synthetic +13 Aurora data; not a new upgrade roll or every modded weapon model',
               'Exact approved Apotheosis 8.9.0 and its existing six pinned dependency artifacts; no additional fixture inputs',
               'No affix preservation, combat, restart, trident or UI layout matrix rerun',
               'Non-vanilla projectile parity still requires an exact already-approved artifact'],
    'exclusions': 'No world/player saves, secrets, private assets, third-party JARs or edited/generated screenshots'
}
(out / 'cosmetic-modes-evidence.json').write_text(json.dumps(record, indent=2) + '\n')
(out / 'SHA256SUMS.txt').write_text(''.join(
    f'{hashlib.sha256(path.read_bytes()).hexdigest()}  {path.relative_to(out).as_posix()}\n'
    for path in sorted(out.rglob('*')) if path.is_file() and path != out / 'SHA256SUMS.txt'))
print(json.dumps({'status': record['status'], 'caseCount': 1, 'candidate': record['candidate'], 'runId': record['runId'],
                  'modes': {key: {k: v for k, v in value.items() if k != 'weapon'} for key, value in modes.items()},
                  'newScreenshots': images}, indent=2))
