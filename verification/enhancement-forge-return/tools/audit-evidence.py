"""Bind the new native captures and recovery reports to the exact unchanged candidate."""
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
    report = json.loads((root/'recovery'/f'{role}-result.json').read_text())
    assert report['status'] == 'PASS'
    runtime = report['runtimeIdentity']
    assert runtime['status'] == 'PASS' and runtime['minecraftVersion'] == '1.21.1' and runtime['neoForgeVersion'] == '21.1.249'
    assert runtime['javaRuntimeVersion'] == '21.0.13.1+2-LTS' and runtime['apotheosisVersion'] == '8.9.0'
    assert runtime['productionJar']['sha256'] == sha and runtime['productionJar']['bytes'] == 80655
    assert runtime['productionJar']['regularJar'] and runtime['productionJar']['pathMatchesExpected']
    assert runtime['githubCommit'] == os.environ['GITHUB_SHA'] and runtime['githubRunId'] == os.environ['GITHUB_RUN_ID']
    reports[role] = report
server, client = reports['server'], reports['client']
cases = server['cases']
assert server['caseCount'] == 4 and len(cases) == 4
expected_cases = {'loyalty3-plus0', 'loyalty3-plus13', 'ground-pickup-plus0', 'ground-pickup-plus13'}
assert {x['scenario'] for x in cases} == expected_cases
for case in cases:
    assert case['status'] == 'PASS' and case['realProjectileCount'] == 1
    assert case['finalInventoryCount'] == 1 and case['finalProjectileCount'] == case['finalDroppedTridentCount'] == 0
    assert case['duplicateObservationTicks'] >= 80 and case['normalDurabilityConsumed'] == 1
    assert case['durabilityBefore'] == 7 and case['durabilityAfter'] == 8
    assert case['launchedWeaponSha256'] == case['recoveredWeaponSha256']
    assert case['allRecoveredComponentsEqualToLaunchedItem'] and case['tierUnlockStyleSeedEnchantmentsNameForeignDataPreserved']
    if case['loyaltyLevel']:
        assert case['returnFlightObserved'] and case['prerequisiteActualHits'] == 1 and case['maximumOwnerDisplacement'] < 0.1
    else:
        assert case['groundedObserved'] and case['playerWalkedBlocks'] > 4 and not case['returnFlightObserved']
assert client['normalForwardKeyTicks'] > 0
assert server['nonVanillaProjectileParity']['status'] == 'BLOCKED'
images = []
for shot in client['screenshots']:
    name = shot['file']
    assert Path(name).name == name
    data = (root/'recovery/screenshots'/name).read_bytes()
    assert data[:8] == b'\x89PNG\r\n\x1a\n'
    width, height = struct.unpack('>II', data[16:24])
    assert (width, height) == (1280, 800)
    images.append(dict(shot, bytes=len(data), sha256=hashlib.sha256(data).hexdigest(), width=width, height=height,
                       artifact_path=f'evidence/recovery/screenshots/{name}'))
required = set()
for case in cases:
    suffixes = ['before', 'normal-use', 'recovered', 'returning' if case['loyaltyLevel'] else 'grounded']
    required.update(case['scenario'] + '-' + suffix + '.png' for suffix in suffixes)
assert required.issubset({x['file'] for x in images}), 'A required original recovery capture is missing'
shutil.copy2(jar, out/jar.name)
shutil.copytree(root, out/'evidence', dirs_exist_ok=True)
shutil.copy2('README.md', out/'README.md')
shutil.copy2('dependency-lock.json', out/'dependency-lock.json')
shutil.copy2('prior-evidence/delivery/artifact-audit.json', out/'prior-green-artifact-audit.json')
record = {
    'candidate': {'file': jar.name, 'bytes': jar.stat().st_size, 'sha256': sha,
                  'sourceCommit': '61bc53697fb25a9907040115037981438b69522f', 'sourceRunId': '46534826416'},
    'harnessCommit': os.environ['GITHUB_SHA'], 'runId': os.environ['GITHUB_RUN_ID'], 'runAttempt': os.environ['GITHUB_RUN_ATTEMPT'],
    'runUrl': f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}",
    'artifact': 'Enhancement-Forge-249-trident-evidence', 'status': 'PASS_FOR_FOUR_TRIDENT_RECOVERY_CASES',
    'caseCount': len(cases), 'cases': cases, 'screenshots': images,
    'nonVanillaProjectileParity': server['nonVanillaProjectileParity'],
    'reusedGreenRuns': ['46534826416', '46833746711'],
    'headlessScope': 'The dedicated server has reports and logs, no screenshot. All images are from its actual connected rendered client in the same run.',
    'limits': ['Controlled vanilla arena and programmatic aiming; not human play, latency or full Unyielding parity',
               'Normal Loyalty III and ground pickup only; full inventory, death, cross-dimension and disconnect recovery are outside scope',
               'No approved separate non-vanilla projectile-weapon artifact/version/hash; existing Apotheosis checks retain their original run'],
    'exclusions': 'No player saves, world files, secrets, private pack assets, dependency JARs or generated/composited images'
}
(out/'trident-evidence.json').write_text(json.dumps(record, indent=2) + '\n')
(out/'SHA256SUMS.txt').write_text(''.join(hashlib.sha256(path.read_bytes()).hexdigest() + '  ' + str(path.relative_to(out)) + '\n'
                                       for path in sorted(out.rglob('*')) if path.is_file() and path.name != 'SHA256SUMS.txt'))
print(json.dumps(record, indent=2))
