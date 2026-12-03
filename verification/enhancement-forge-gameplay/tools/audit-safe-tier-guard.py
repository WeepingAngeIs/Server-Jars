"""Package one native insufficient-XP case and retain the original sufficient/refusal evidence."""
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
    report = json.loads((root / 'safe-tier-guard' / f'{role}-result.json').read_text())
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
assert server['caseCount'] == 1 and server['caseName'] == 'native_safe_plus1_insufficient_xp_does_not_charge_or_change_items'
assert server['rejectionReason'] == 'Not enough XP points.'
assert server['before'] == server['after'] and client['before'] == client['after']
assert all(server['before'][key] == value for key, value in client['before'].items())
assert server['before']['inputCounts'] == [1, 64, 64, 4, 2]
assert server['before']['xpPoints'] == server['before']['tier'] == server['before']['canEnhance'] == server['before']['resultCode'] == 0
assert server['observationTicksAfterNativeClick'] == 80
assert server['unchangedServerTicks'] >= 80 and client['unchangedClientTicks'] > 0
assert server['nativeDisabledEnhanceClickCount'] == client['nativeDisabledEnhanceClickCount'] == 1
assert server['submittedEnhancementActions'] == client['submittedEnhancementActions'] == 0
assert server['paidControlRerun'] is False
attempts = [entry for entry in client['nativeActions'] if entry['action'] == 'native-click-disabled-Enhance']
assert len(attempts) == 1
assert attempts[0]['buttonActiveBefore'] is False and attempts[0]['buttonActiveAfter'] is False
assert attempts[0]['submittedQuoteBefore'] == attempts[0]['submittedQuoteAfter'] == -1
assert len([entry for entry in client['nativeActions'] if entry['action'].startswith(('pick-inventory-slot-', 'place-forge-input-'))]) == 10

prior = Path('prior-combined')
previous = json.loads((prior / 'cosmetic-modes-evidence.json').read_text())
assert previous['status'] == 'PASS_ENCHANTED_WEAPON_NATIVE_FULL_REDUCED_OFF'
assert previous['runId'] == '46991430395' and previous['harnessCommit'] == '2e79106a24bf5886737ade83135a7ff7f08c2cb3'
assert previous['candidate']['sha256'] == sha
assert json.loads((prior / 'dependency-lock.json').read_text()) == json.loads(Path('dependency-lock.json').read_text())
for line in (prior / 'SHA256SUMS.txt').read_text().splitlines():
    digest, name = line.split('  ', 1)
    path = Path(name)
    assert not path.is_absolute() and '..' not in path.parts
    assert hashlib.sha256((prior / path).read_bytes()).hexdigest() == digest
control_root = prior / 'reused/46959916602'
control_manifest = json.loads((control_root / 'affixed-upgrade-evidence.json').read_text())
assert control_manifest['runId'] == '46959916602' and control_manifest['candidate']['sha256'] == sha
control = json.loads((control_root / 'evidence/affixed-upgrade/server-result.json').read_text())
assert control['status'] == 'PASS'
assert {k: v for k, v in server['displayedQuote'].items() if k != 'revision'} == {k: v for k, v in control['displayedQuote'].items() if k != 'revision'}
assert server['before']['apotheosisComponentsSha256'] == control['preservation']['apotheosisComponentsSha256Before']
assert server['before']['attributeModifiers'] == control['preservation']['foreignAttributeModifiersBefore']
assert control['charging']['before'] == {'iron': 64, 'lapis': 64, 'quartz': 4, 'netherStars': 2, 'xpPoints': 1000}
assert control['charging']['charged'] == {'iron': 1, 'lapis': 1, 'quartz': 1, 'netherStars': 0, 'xpPoints': 1}
original = Path('prior-evidence')
headless = json.loads((original / 'evidence/apotheosis.json').read_text())
assert headless['status'] == 'PASS' and headless['runtimeIdentity']['githubRunId'] == '46534826416'
assert headless['runtimeIdentity']['productionJar']['sha256'] == sha
assert headless['runtimeIdentity']['apotheosisVersion'] == '8.9.0'
assert any(case['name'] == 'invalid_and_unfunded_requests_do_not_charge' and case['status'] == 'PASS' for case in headless['cases'])

images = []
for shot in client['screenshots']:
    name = shot['file']; assert Path(name).name == name
    data = (root / 'safe-tier-guard' / 'screenshots' / name).read_bytes()
    assert data[:8] == b'\x89PNG\r\n\x1a\n'
    width, height = struct.unpack('>II', data[16:24]); assert (width, height) == (1280, 800)
    images.append(dict(shot, bytes=len(data), sha256=hashlib.sha256(data).hexdigest(), width=width, height=height,
                       runId=os.environ['GITHUB_RUN_ID'], harnessCommit=os.environ['GITHUB_SHA'],
                       candidateSha256=sha, artifact_path=f'evidence/safe-tier-guard/screenshots/{name}'))
assert {image['file'] for image in images} == {'safe-tier-insufficient-xp-before.png', 'safe-tier-insufficient-xp-after.png'}
shutil.copy2(jar, out / jar.name)
shutil.copytree(root, out / 'evidence', dirs_exist_ok=True)
shutil.copytree(prior, out / 'reused/46991430395', dirs_exist_ok=True)
shutil.copy2('safe-tier-guard.md', out / 'README.md')
shutil.copy2('dependency-lock.json', out / 'dependency-lock.json')
for name in ('apotheosis.json', 'apotheosis-server.log'):
    destination = out / 'reused/46534826416' / name
    destination.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(original / 'evidence' / name, destination)
record = {
    'status': 'PASS_NATIVE_SAFE_TIER_INSUFFICIENT_XP_NO_CHARGE',
    'candidate': previous['candidate'], 'productionChanges': 'None; exact production package and all defaults unchanged',
    'runId': os.environ['GITHUB_RUN_ID'], 'runAttempt': os.environ['GITHUB_RUN_ATTEMPT'],
    'harnessCommit': os.environ['GITHUB_SHA'],
    'runUrl': f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}",
    'artifact': 'Enhancement-Forge-249-safe-tier-guard-evidence', 'caseCount': 1,
    'fixtureSetup': server['fixtureSetup'], 'scope': server['scope'],
    'displayedQuote': server['displayedQuote'], 'blockingReason': server['rejectionReason'],
    'before': server['before'], 'after': server['after'],
    'observationTicksAfterNativeClick': server['observationTicksAfterNativeClick'],
    'unchangedServerTicks': server['unchangedServerTicks'], 'unchangedClientTicks': client['unchangedClientTicks'],
    'submittedEnhancementActions': 0, 'nativeActions': client['nativeActions'],
    'newScreenshots': images, 'capturePreparation': client['capturePreparation'],
    'sufficientControlReused': {'runId': '46959916602', 'harnessCommit': '86fe9511dc03dc6e5dcd169e2ac4fd20f6702aeb',
        'originalManifest': 'reused/46991430395/reused/46959916602/affixed-upgrade-evidence.json',
        'matched': 'Same candidate, runtime, synthetic item template, existing affix data/modifiers, item counts and +1 quote; only XP affordability differs',
        'charging': control['charging'], 'rerun': False},
    'headlessRefusalReused': {'runId': '46534826416', 'sourceCommit': '61bc53697fb25a9907040115037981438b69522f',
        'report': 'reused/46534826416/apotheosis.json', 'case': 'invalid_and_unfunded_requests_do_not_charge',
        'scope': headless['scope'], 'screenshot': None, 'rerun': False},
    'retainedPreviousArtifact': {'runId': '46991430395', 'artifactId': 15666065158,
        'artifactZipSha256': '86d0acb73e7ba1bbf98503681fa79f1dd4fceaf9ce39610bce10ec05340b382f',
        'originalManifest': 'reused/46991430395/cosmetic-modes-evidence.json'},
    'limits': ['One ordinary native insufficient-XP affordability gate; no button bypass or injected upgrade packet',
        'Paid upgrade and headless server rejection results are reused with their original scope and runs',
        'No affix upgrade, replay, cosmetic, ranged, restart, trident or UI matrix rerun',
        'Non-vanilla projectile parity still requires an exact already-approved artifact'],
    'exclusions': 'No world/player saves, secrets, private assets, third-party JARs or edited/generated screenshots'
}
(out / 'safe-tier-guard-evidence.json').write_text(json.dumps(record, indent=2) + '\n')
(out / 'SHA256SUMS.txt').write_text(''.join(
    f'{hashlib.sha256(path.read_bytes()).hexdigest()}  {path.relative_to(out).as_posix()}\n'
    for path in sorted(out.rglob('*')) if path.is_file() and path != out / 'SHA256SUMS.txt'))
print(json.dumps({'status': record['status'], 'candidate': record['candidate'], 'runId': record['runId'],
                  'before': record['before'], 'after': record['after'], 'observationTicksAfterNativeClick': 80,
                  'sufficientControlReused': record['sufficientControlReused'], 'newScreenshots': images}, indent=2))
