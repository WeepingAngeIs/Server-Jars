"""Hosted-only real dedicated-server verification. Never used for a live profile."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys

if os.environ.get('GITHUB_ACTIONS') != 'true' or os.environ.get('RUNNER_ENVIRONMENT') != 'github-hosted':
    raise SystemExit('This verification launcher requires the standard GitHub-hosted workflow')
if len(sys.argv) != 2 or sys.argv[1] not in ('baseline', 'apotheosis'):
    raise SystemExit('Usage: run-server-check.py baseline|apotheosis')
variant = sys.argv[1]
packaged = json.loads(Path('build/packaged-runtime.json').read_text())
jar = Path(packaged['path']).resolve(strict=True)
if jar.parent != Path('build/libs').resolve() or jar.name != packaged['file'] or jar.suffix != '.jar':
    raise SystemExit('Gradle packaged runtime descriptor does not identify a build/libs JAR')
raw = jar.read_bytes()
jar_sha256 = hashlib.sha256(raw).hexdigest()
if jar_sha256 != packaged['sha256'] or len(raw) != packaged['bytes']:
    raise SystemExit('Packaged JAR differs from the artifact assembled by the hosted build')
gradle_jar_arguments = [f'-PenhancementforgeExpectedJarPath={jar}',
                        f'-PenhancementforgeExpectedJarSha256={jar_sha256}',
                        f'-PenhancementforgeRuntimeVariant={variant}']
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
launch = dict(packaged, scenario=variant, commit=os.environ['GITHUB_SHA'],
              run_id=os.environ['GITHUB_RUN_ID'], run_attempt=os.environ['GITHUB_RUN_ATTEMPT'],
              repository=os.environ['GITHUB_REPOSITORY'], screenshot=None,
              scope='Headless dedicated server loading the production JAR; no screenshot')
(evidence / f'{variant}-launch.json').write_text(json.dumps(launch, indent=2) + '\n')
log = evidence / f'{variant}-server.log'
with log.open('w') as stream:
    result = subprocess.run(['gradle', '--no-daemon', '--console=plain', *gradle_jar_arguments,
                             'runVerificationServer'], stdout=stream,
                            stderr=subprocess.STDOUT, timeout=600)
print(log.read_text()[-22000:])
if hashlib.sha256(jar.read_bytes()).hexdigest() != jar_sha256:
    raise SystemExit('Packaged JAR changed during dedicated-server verification')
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
