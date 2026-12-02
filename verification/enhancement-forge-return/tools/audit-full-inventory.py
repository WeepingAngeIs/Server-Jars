"""Consolidate only the new full-inventory case and its original in-game captures."""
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
    report = json.loads((root/'full-inventory'/f'{role}-result.json').read_text())
    assert report['status'] == 'PASS'
    runtime = report['runtimeIdentity']
    assert runtime['status'] == 'PASS' and runtime['minecraftVersion'] == '1.21.1' and runtime['neoForgeVersion'] == '21.1.249'
    assert runtime['javaRuntimeVersion'] == '21.0.13.1+2-LTS' and runtime['apotheosisVersion'] == '8.9.0'
    assert runtime['productionJar']['sha256'] == sha and runtime['productionJar']['bytes'] == 80655
    assert runtime['productionJar']['regularJar'] and runtime['productionJar']['pathMatchesExpected']
    assert runtime['githubCommit'] == os.environ['GITHUB_SHA'] and runtime['githubRunId'] == os.environ['GITHUB_RUN_ID']
    reports[role] = report
server, client = reports['server'], reports['client']
case = server['result']
assert server['caseCount'] == 1 and case['status'] == 'PASS'
assert case['scenario'] == 'full-inventory-loyalty3-plus13' and case['tier'] == 13 and case['loyaltyLevel'] == 3
assert case['normalMainHandThrow'] and case['normalRefillPickup'] and case['realProjectileCount'] == 1
assert case['blockedTicks'] >= 120 and case['occupiedRegularSlotsWhileBlocked'] == 36 and case['offhandRemainedOccupied']
assert server['fullInventoryWait']['status'] == 'PASS' and server['duplicateObservationTicks'] >= 80
assert case['finalInventoryTridents'] == 1 and case['finalProjectileCount'] == case['finalDroppedTridents'] == 0
assert case['launchedWeaponSha256'] == case['recoveredWeaponSha256']
assert case['normalDurabilityConsumed'] == 1 and case['durabilityBefore'] == 7 and case['durabilityAfter'] == 8
assert case['cobblestoneInventoryUnitsIncludingOffhand'] == 2240 and case['cobblestoneWorldUnits'] == 64 and case['cobblestoneTotalUnits'] == 2304
assert case['dirtInventoryUnits'] == 64 and case['cursorEmpty'] and case['allOtherSlotsAndOffhandUnchanged']
assert case['tierUnlockStyleSeedLoyaltyNameForeignDataPreserved'] and case['closeReopenCountsPreserved']
assert client['nativeInventoryMousePath'].startswith('PASS') and client['closeAndReopen'].startswith('PASS')
assert [x['action'] for x in client['mouseActions']] == ['pick-full-stack-from-slot-1', 'drop-carried-stack-outside-inventory']
assert server['nonVanillaProjectileParity']['status'] == 'BLOCKED'
images = []
for shot in client['screenshots']:
    name = shot['file']
    assert Path(name).name == name
    data = (root/'full-inventory/screenshots'/name).read_bytes()
    assert data[:8] == b'\x89PNG\r\n\x1a\n'
    width, height = struct.unpack('>II', data[16:24])
    assert (width, height) == (1280, 800)
    images.append(dict(shot, bytes=len(data), sha256=hashlib.sha256(data).hexdigest(), width=width, height=height,
                       artifact_path=f'evidence/full-inventory/screenshots/{name}'))
required = {'before-throw-full-inventory.png', 'normal-mainhand-throw.png', 'loyalty-returning-to-full-inventory.png',
            'full-inventory-waiting.png', 'recovered-after-freeing-slot.png', 'inventory-reopened.png'}
assert required.issubset({x['file'] for x in images}), 'Missing important original full-inventory capture'
shutil.copy2(jar, out/jar.name)
shutil.copytree(root, out/'evidence', dirs_exist_ok=True)
shutil.copy2('full-inventory.md', out/'README.md')
shutil.copy2('dependency-lock.json', out/'dependency-lock.json')
shutil.copy2('prior-evidence/delivery/artifact-audit.json', out/'prior-green-artifact-audit.json')
record = {
    'candidate': {'file': jar.name, 'bytes': jar.stat().st_size, 'sha256': sha,
                  'sourceCommit': '61bc53697fb25a9907040115037981438b69522f', 'sourceRunId': '46534826416'},
    'harnessCommit': os.environ['GITHUB_SHA'], 'runId': os.environ['GITHUB_RUN_ID'], 'runAttempt': os.environ['GITHUB_RUN_ATTEMPT'],
    'runUrl': f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}",
    'artifact': 'Enhancement-Forge-249-full-inventory-evidence', 'status': 'PASS_FOR_ONE_FULL_INVENTORY_CASE',
    'caseCount': 1, 'result': case, 'fullInventoryWait': server['fullInventoryWait'],
    'duplicateObservationTicks': server['duplicateObservationTicks'], 'screenshots': images,
    'nonVanillaProjectileParity': server['nonVanillaProjectileParity'],
    'retainedGreenRuns': ['46534826416', '46833746711', '46848313466'],
    'headlessScope': 'The dedicated server has reports and logs, no screenshot. Images belong to the actual connected rendered client in this run, not a separate demonstration.',
    'limits': ['Controlled vanilla arena and programmatic aiming; normal client use key and native inventory mouse clicks',
               'One +13 Loyalty III full-inventory case with a stationary, connected, living owner in the same dimension',
               'No approved exact non-vanilla projectile-weapon artifact; no full-pack, death, disconnect, cross-dimension or indefinite-wait claim'],
    'exclusions': 'No player saves, world files, secrets, private pack assets, dependency JARs or edited/generated screenshots'
}
(out/'full-inventory-evidence.json').write_text(json.dumps(record, indent=2) + '\n')
(out/'SHA256SUMS.txt').write_text(''.join(hashlib.sha256(path.read_bytes()).hexdigest() + '  ' + str(path.relative_to(out)) + '\n'
                                       for path in sorted(out.rglob('*')) if path.is_file() and path.name != 'SHA256SUMS.txt'))
print(json.dumps(record, indent=2))
