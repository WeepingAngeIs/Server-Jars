"""Hosted software-rendered client smoke run, with evidence gates."""
import json
from pathlib import Path
import shutil
import subprocess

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
with (output/'client.log').open('w') as stream:
    result = subprocess.run(['xvfb-run','-a','-s','-screen 0 1280x800x24','gradle','--no-daemon','--console=plain','runVisualClient'],
                            stdout=stream, stderr=subprocess.STDOUT, timeout=660)
print((output/'client.log').read_text()[-24000:])
report = output/'visual-verification.json'
if result.returncode or not report.exists():
    raise SystemExit(f'Graphical verification failed: exit={result.returncode}, report={report.exists()}')
payload = json.loads(report.read_text())
if payload.get('status') != 'PASS':
    raise SystemExit('Graphical verification did not pass')
print('ENHANCEMENT_FORGE_HOSTED_VISUAL_PASS')
