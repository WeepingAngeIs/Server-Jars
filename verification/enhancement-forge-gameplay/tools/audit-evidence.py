"""Consolidate the new gap checks without rerunning or relabeling prior green evidence."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import struct

assert os.environ.get('GITHUB_ACTIONS') == 'true' and os.environ.get('RUNNER_ENVIRONMENT') == 'github-hosted'
root = Path('build/evidence')
out = Path('build/delivery'); out.mkdir(parents=True,exist_ok=True)
jar = Path('candidate/Enhancement-Forge-1.21.1-0.1.0-nf21.1.249.jar')
sha = hashlib.sha256(jar.read_bytes()).hexdigest()
assert sha == '819c37b8b863f9b7120bad04fb0916de801a6a8c1a73bcab546aec5aad75c9ed' and jar.stat().st_size == 80655
reports, images = {}, []
for phase in ('initial','restart'):
    reports[phase] = {}
    for role in ('server','client'):
        report = json.loads((root/phase/f'{role}-result.json').read_text())
        assert report['status'] == 'PASS'
        runtime = report['runtimeIdentity']
        assert runtime['status'] == 'PASS' and runtime['minecraftVersion'] == '1.21.1' and runtime['neoForgeVersion'] == '21.1.249'
        assert runtime['javaRuntimeVersion'] == '21.0.13.1+2-LTS' and runtime['apotheosisVersion'] == '8.9.0'
        assert runtime['productionJar']['sha256'] == sha and runtime['productionJar']['bytes'] == 80655
        assert runtime['productionJar']['regularJar'] and runtime['productionJar']['pathMatchesExpected']
        assert runtime['githubCommit'] == os.environ['GITHUB_SHA'] and runtime['githubRunId'] == os.environ['GITHUB_RUN_ID']
        reports[phase][role] = report
        if role == 'client':
            for shot in report['screenshots']:
                name = shot['file']
                assert Path(name).name == name
                path = root/phase/'screenshots'/name
                data = path.read_bytes()
                assert data[:8] == b'\x89PNG\r\n\x1a\n'
                width,height = struct.unpack('>II',data[16:24]); assert (width,height) == (1280,800)
                images.append(dict(shot, bytes=len(data),sha256=hashlib.sha256(data).hexdigest(),width=width,height=height,
                                   artifact_path=f'evidence/{phase}/screenshots/{name}'))
initial, restart = reports['initial']['server'], reports['restart']['server']
assert initial['shotCount'] == 10 and restart['shotCount'] == 1
assert all(x['status'] == 'PASS' for r in (initial,restart) for x in r['shots'])
assert initial['actualApotheosisForgeReroll']['status'] == 'PASS' and restart['restartPersistence']['status'] == 'PASS'
assert 'clientEffectsPreferenceRestart' in reports['restart']['client']
required = {x['scenario']+'-hit.png' for r in (initial,restart) for x in r['shots']}
required.update({'apotheosis-forge-before-reroll.png','apotheosis-forge-after-reroll.png','before-restart-inventory.png','restart-restored-inventory.png'})
assert required.issubset({x['file'] for x in images}), 'An important original scenario capture is missing'
shutil.copy2(jar,out/jar.name)
shutil.copytree(root,out/'evidence',dirs_exist_ok=True)
shutil.copy2('README.md',out/'README.md')
shutil.copy2('dependency-lock.json',out/'dependency-lock.json')
shutil.copy2('prior-evidence/delivery/artifact-audit.json',out/'prior-green-artifact-audit.json')
record = {'candidate':{'file':jar.name,'bytes':jar.stat().st_size,'sha256':sha,'sourceCommit':'61bc53697fb25a9907040115037981438b69522f','sourceRunId':'46534826416'},
          'harnessCommit':os.environ['GITHUB_SHA'],'runId':os.environ['GITHUB_RUN_ID'],'runAttempt':os.environ['GITHUB_RUN_ATTEMPT'],
          'runUrl':f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}",
          'artifact':'Enhancement-Forge-249-gameplay-evidence','status':'PASS','initialShots':10,'postRestartShots':1,'screenshots':images,
          'reusedGreenRun':'https://github.com/WeepingAngeIs/Server-Jars/actions/runs/46534826416',
          'headlessScope':'The dedicated-server process has logs and reports, no framebuffer. Images are from its real connected graphical client in the same scenario.',
          'limits':['Controlled vanilla target arena and programmatic aiming; not human aiming or network latency testing',
                    'Exact Apotheosis 8.9.0 plus the previous verified dependency fixture; not the full Unyielding pack',
                    'No exhaustive custom projectile, shader or third-party weapon renderer coverage; no trident pickup/loyalty test'],
          'exclusions':'No player saves, world files, credentials, private pack assets, recordings, or dependency JARs in this artifact'}
(out/'gameplay-evidence.json').write_text(json.dumps(record,indent=2)+'\n')
(out/'SHA256SUMS.txt').write_text(sha+'  '+jar.name+'\n')
print(json.dumps(record,indent=2))
