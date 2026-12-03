"""Package only the activated affixed melee comparison; retain passing original evidence unchanged."""
import hashlib
import json
import math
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
    report = json.loads((root / 'affixed-combat' / f'{role}-result.json').read_text())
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
active_tier = {'tier': 'HAVEN', 'tutorialActive': False, 'unlocked': True}
assert server['activation']['serverState'] == active_tier
assert server['caseCount'] == 1 and server['caseName'] == 'activated_apotheosis_affix_normal_melee_before_after_native_safe_upgrade'
assert server['ordinaryPlayer']['operator'] is False and server['ordinaryPlayer']['gameMode'] == 'survival'
assert server['gracefulPlayerDisconnectAndSave'] is True
before, after = server['hits']
assert before['targetBaseline'] == after['targetBaseline']
assert before['targetBaseline']['health'] == 1000 and before['targetBaseline']['armor'] == 0
assert before['targetBaseline']['toughness'] == before['targetBaseline']['effects'] == 0
assert before['apotheosisComponentsSha256'] == after['apotheosisComponentsSha256']
for hit, phase, tier, damage in ((before, 'before', 0, 10), (after, 'after', 1, 10.1)):
    assert hit['status'] == 'PASS' and hit['phase'] == phase and hit['tier'] == tier
    assert hit['activeWorldTier'] == active_tier and hit['fullyCharged'] and hit['onGround'] and not hit['sprinting']
    assert math.isclose(hit['equippedAttackDamage'], damage, abs_tol=1e-6)
    assert math.isclose(hit['incomingBeforeApothicCrit'], hit['expectedVanillaDamageWithEnchantments'], abs_tol=.001)
    assert math.isclose(hit['healthBefore'] - hit['healthAfter'], hit['finalDamage'], abs_tol=.001)
    assert math.isclose(hit['incomingAfterApothicCrit'], hit['finalDamage'], abs_tol=.001)
    assert hit['finalDamage'] > 0 and hit['enchantments'].get('minecraft:unbreaking', 0) >= 2
    state = client[phase + 'HitClientState']
    assert state['activeWorldTier'] == active_tier and state['tier'] == tier
    assert math.isclose(state['equippedAttackDamage'], damage, abs_tol=1e-6)
    assert state['targetHealth'] < 1000 and state['nativeTargetName'].startswith(f'{phase} +{tier} | ')
comparison = server['comparison']
assert comparison['status'] == 'PASS' and comparison['sameTargetConditions']
assert math.isclose(comparison['equippedAttributeIncrease'], .1, abs_tol=1e-6)
assert math.isclose(comparison['enhancementDamageIncreaseAfterAccountingForEnchantments'], .1, abs_tol=.001)
upgrade = server['nativeUpgrade']
assert upgrade['status'] == 'PASS' and upgrade['oldTier'] == 0 and upgrade['newTier'] == 1
assert upgrade['existingAffixAndModifiersRetained'] and upgrade['allUnrelatedComponentsRetained']
assert upgrade['charged'] == {'iron': 1, 'lapis': 1, 'quartz': 1, 'xpPoints': 1, 'netherStars': 0}
assert len([a for a in client['nativeActions'] if a['action'] == 'Enhance']) == 1
attacks = [a for a in client['nativeActions'] if a['action'] == 'native-attack-key']
assert len(attacks) == 2 and [a['phase'] for a in attacks] == ['before', 'after']
assert all(a['activeWorldTier'] == active_tier and a['fullyCharged'] and a['targetHealthBefore'] == 1000 for a in attacks)
assert len([a for a in client['nativeActions'] if a['action'].startswith(('pick-inventory-slot-', 'place-forge-input-'))]) == 10
assert len([a for a in client['nativeActions'] if a['action'] == 'retrieve-upgraded-weapon']) == 1
assert len([a for a in client['nativeActions'] if a['action'] == 'equip-upgraded-weapon']) == 1
assert len([a for a in client['nativeActions'] if a['action'] == 'native-Escape']) == 1

prior = Path('prior-combined')
previous = json.loads((prior / 'safe-tier-guard-evidence.json').read_text())
assert previous['status'] == 'PASS_NATIVE_SAFE_TIER_INSUFFICIENT_XP_NO_CHARGE'
assert previous['runId'] == '47031421915' and previous['harnessCommit'] == '650c05dbf23667a285d2e0ce7ce3686dd0d934f6'
assert previous['candidate']['sha256'] == sha
assert json.loads((prior / 'dependency-lock.json').read_text()) == json.loads(Path('dependency-lock.json').read_text())
retained = []
for line in (prior / 'SHA256SUMS.txt').read_text().splitlines():
    digest, name = line.split('  ', 1)
    path = Path(name)
    assert not path.is_absolute() and '..' not in path.parts
    assert hashlib.sha256((prior / path).read_bytes()).hexdigest() == digest
    retained.append(name)
assert set(retained) == {p.relative_to(prior).as_posix() for p in prior.rglob('*') if p.is_file() and p != prior / 'SHA256SUMS.txt'}
images = []
for shot in client['screenshots']:
    name = shot['file']; assert Path(name).name == name
    data = (root / 'affixed-combat' / 'screenshots' / name).read_bytes()
    assert data[:8] == b'\x89PNG\r\n\x1a\n'
    width, height = struct.unpack('>II', data[16:24]); assert (width, height) == (1280, 800)
    images.append(dict(shot, bytes=len(data), sha256=hashlib.sha256(data).hexdigest(), width=width, height=height,
                       runId=os.environ['GITHUB_RUN_ID'], harnessCommit=os.environ['GITHUB_SHA'],
                       candidateSha256=sha, artifact_path=f'evidence/affixed-combat/screenshots/{name}'))
assert {i['file'] for i in images} == {'affixed-combat-before-hit.png', 'affixed-combat-after-hit.png',
                                    'affixed-combat-forge-before.png', 'affixed-combat-forge-after.png'}
shutil.copy2(jar, out / jar.name)
shutil.copytree(root, out / 'evidence', dirs_exist_ok=True)
shutil.copytree(prior, out / 'reused/47031421915', dirs_exist_ok=True)
shutil.copy2('affixed-combat.md', out / 'README.md')
shutil.copy2('dependency-lock.json', out / 'dependency-lock.json')
record = {
    'status': 'PASS_ACTIVATED_AFFIXED_WEAPON_NATIVE_MELEE_BEFORE_AFTER_SAFE_UPGRADE',
    'candidate': previous['candidate'], 'productionChanges': 'None; original exact production package, odds, costs, enchantment pool and cosmetic behavior unchanged',
    'runId': os.environ['GITHUB_RUN_ID'], 'runAttempt': os.environ['GITHUB_RUN_ATTEMPT'],
    'harnessCommit': os.environ['GITHUB_SHA'],
    'runUrl': f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}",
    'artifact': 'Enhancement-Forge-249-affixed-combat-evidence', 'caseCount': 1,
    'fixtureSetup': server['fixtureSetup'], 'scope': server['scope'], 'activation': server['activation'],
    'displayedQuote': server['displayedQuote'], 'nativeUpgrade': upgrade,
    'hits': server['hits'], 'comparison': comparison, 'nativeActions': client['nativeActions'],
    'newScreenshots': images, 'capturePreparation': client['capturePreparation'],
    'retainedPreviousArtifact': {'runId': '47031421915', 'artifactId': 15683473204,
        'artifactZipSha256': 'c58b7022e993c4ca412b62a60eb88a3a1b40c79d6cfac904f8794b0b036f0e75',
        'originalManifest': 'reused/47031421915/safe-tier-guard-evidence.json', 'rerun': False},
    'limits': ['One original common Violent Unbreaking II diamond sword and two fresh matched unarmored vanilla cows; no claim about all affixes or targets',
        'Official dependency commands create the approved synthetic item and activate Haven during setup; both attacks and the upgrade use native Survival input',
        'Natural enchantment rolls and critical strikes are recorded without RNG/config/stat overrides; comparison accounts for any enchantment contribution',
        'Health text is the original in-world target entity name, set to the server-observed immediate physical-hit health; screenshots are unchanged native frames',
        'Prior passing cases are retained, not replayed; no non-vanilla projectile substitution'],
    'exclusions': 'No world/player saves, secrets, private assets, third-party JARs or edited/generated screenshots'
}
(out / 'affixed-combat-evidence.json').write_text(json.dumps(record, indent=2) + '\n')
(out / 'SHA256SUMS.txt').write_text(''.join(
    f'{hashlib.sha256(path.read_bytes()).hexdigest()}  {path.relative_to(out).as_posix()}\n'
    for path in sorted(out.rglob('*')) if path.is_file() and path != out / 'SHA256SUMS.txt'))
print(json.dumps({'status': record['status'], 'candidate': record['candidate'], 'runId': record['runId'],
                  'comparison': comparison, 'nativeUpgrade': upgrade, 'newScreenshots': images}, indent=2))
