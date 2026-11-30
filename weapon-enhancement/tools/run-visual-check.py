"""Hosted software-rendered client smoke run, with evidence gates."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess

if os.environ.get('GITHUB_ACTIONS') != 'true' or os.environ.get('RUNNER_ENVIRONMENT') != 'github-hosted':
    raise SystemExit('This verification launcher requires the standard GitHub-hosted workflow')
packaged = json.loads(Path('build/packaged-runtime.json').read_text())
jar = Path(packaged['path']).resolve(strict=True)
if jar.parent != Path('build/libs').resolve() or jar.name != packaged['file'] or jar.suffix != '.jar':
    raise SystemExit('Gradle packaged runtime descriptor does not identify a build/libs JAR')
raw = jar.read_bytes()
jar_sha256 = hashlib.sha256(raw).hexdigest()
if jar_sha256 != packaged['sha256'] or len(raw) != packaged['bytes']:
    raise SystemExit('Packaged JAR differs from the artifact assembled by the hosted build')
gradle_jar_arguments = [f'-PenhancementforgeExpectedJarPath={jar}',
                        f'-PenhancementforgeExpectedJarSha256={jar_sha256}']
run = Path('run-visual')
run.mkdir(exist_ok=True)
world = run / 'saves/ForgeVisual'
shutil.rmtree(world, ignore_errors=True)
shutil.copytree('build/visual-seed', world)
# A world copied from a stopped disposable server is used only inside this job.
(run/'options.txt').write_text('guiScale:2\nrenderDistance:4\nsimulationDistance:3\nmaxFps:60\nv-sync:false\nparticles:0\nclouds:false\nmusic:0.0\ntutorialStep:none\n')
output = Path('build/visual')
shutil.rmtree(output, ignore_errors=True)
output.mkdir(parents=True)
launch = dict(packaged, scenario='visual-client', commit=os.environ['GITHUB_SHA'],
              run_id=os.environ['GITHUB_RUN_ID'], run_attempt=os.environ['GITHUB_RUN_ATTEMPT'],
              repository=os.environ['GITHUB_REPOSITORY'],
              scope='Actual software-rendered Minecraft client loading the production JAR; original PNG captures')
(output / 'visual-launch.json').write_text(json.dumps(launch, indent=2) + '\n')
with (output/'client.log').open('w') as stream:
    result = subprocess.run(['xvfb-run','-a','-s','-screen 0 1280x800x24','gradle','--no-daemon','--console=plain',
                             *gradle_jar_arguments, 'runVisualClient'],
                            stdout=stream, stderr=subprocess.STDOUT, timeout=660)
print((output/'client.log').read_text()[-24000:])
if hashlib.sha256(jar.read_bytes()).hexdigest() != jar_sha256:
    raise SystemExit('Packaged JAR changed during graphical verification')
report = output/'visual-verification.json'
if result.returncode or not report.exists():
    raise SystemExit(f'Graphical verification failed: exit={result.returncode}, report={report.exists()}')
payload = json.loads(report.read_text())
if payload.get('status') != 'PASS':
    raise SystemExit('Graphical verification did not pass')
print('ENHANCEMENT_FORGE_HOSTED_VISUAL_PASS')
