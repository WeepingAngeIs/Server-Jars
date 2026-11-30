"""Hosted-only real dedicated-server verification. Never used for a live profile."""
import json
from pathlib import Path
import shutil
import subprocess
import sys

variant = sys.argv[1]
run = Path('run-verification')
run.mkdir(exist_ok=True)
(run / 'eula.txt').write_text('eula=true\n')
(run / 'server.properties').write_text('''online-mode=false
level-name=world
level-type=minecraft:flat
generate-structures=false
spawn-protection=0
spawn-animals=false
spawn-monsters=false
spawn-npcs=false
view-distance=3
simulation-distance=3
max-players=4
enable-command-block=false
server-port=25573
motd=Disposable Enhancement Forge verification
''')
output = Path('build/verification')
shutil.rmtree(output, ignore_errors=True)
output.mkdir(parents=True)
evidence = Path('build/evidence')
evidence.mkdir(parents=True, exist_ok=True)
log = evidence / f'{variant}-server.log'
with log.open('w') as stream:
    result = subprocess.run(['gradle', '--no-daemon', '--console=plain', 'runVerificationServer'], stdout=stream,
                            stderr=subprocess.STDOUT, timeout=600)
print(log.read_text()[-22000:])
report = output / 'enhancementforge-verification.json'
if result.returncode or not report.exists():
    raise SystemExit(f'{variant} server failed: exit={result.returncode}, report={report.exists()}')
payload = json.loads(report.read_text())
shutil.copy2(report, evidence / f'{variant}.json')
if payload.get('status') != 'PASS' or not (output / 'PASS').exists():
    raise SystemExit(f'{variant} verification failed; inspect {report}')
if variant == 'baseline':
    shutil.copytree(run / 'world', Path('build/visual-seed'), dirs_exist_ok=True)
print(f'{variant.upper()}_FORGE_VERIFICATION_PASS')
