"""Prepare only public, previously verified inputs inside a disposable hosted job."""
import hashlib
import json
import os
from pathlib import Path
import shutil
from urllib.parse import urlparse
from urllib.request import Request, urlopen

assert os.environ.get('GITHUB_ACTIONS') == 'true' and os.environ.get('RUNNER_ENVIRONMENT') == 'github-hosted'
prior = Path('prior-evidence')
audit = json.loads((prior/'delivery/artifact-audit.json').read_text())
expected = '819c37b8b863f9b7120bad04fb0916de801a6a8c1a73bcab546aec5aad75c9ed'
assert audit['commit'] == '61bc53697fb25a9907040115037981438b69522f' and audit['run_id'] == '46534826416'
assert audit['file'] == 'Enhancement-Forge-1.21.1-0.1.0-nf21.1.249.jar' and audit['sha256'] == expected and audit['bytes'] == 80655
jar = prior/'libs'/audit['file']
assert hashlib.sha256(jar.read_bytes()).hexdigest() == expected and jar.stat().st_size == 80655
Path('candidate').mkdir(exist_ok=True)
shutil.copy2(jar, Path('candidate')/jar.name)
lock = json.loads(Path('dependency-lock.json').read_text())
assert lock == json.loads((prior/'evidence/apotheosis-dependencies.json').read_text())
assert lock['status'] == 'AVAILABLE' and lock['root_version_id'] == 'veL1ccTb' and len(lock['files']) == 6
libs = Path('fixture-libs'); libs.mkdir(exist_ok=True)
for entry in lock['files']:
    assert Path(entry['filename']).name == entry['filename'] and entry['filename'].endswith('.jar')
    parsed = urlparse(entry['url'])
    assert parsed.scheme == 'https' and parsed.hostname == 'cdn.modrinth.com'
    with urlopen(Request(entry['url'], headers={'User-Agent':'EnhancementForge-disposable-hosted-recovery-check'}), timeout=120) as response:
        data = response.read()
    assert hashlib.sha256(data).hexdigest() == entry['sha256'], entry['filename']
    (libs/entry['filename']).write_bytes(data)

server = Path('run-server'); server.mkdir(exist_ok=True)
(server/'eula.txt').write_text('eula=true\n')
(server/'ops.json').write_text('[]\n')
(server/'server.properties').write_text('''online-mode=false
enforce-secure-profile=false
server-ip=127.0.0.1
server-port=25574
gamemode=survival
force-gamemode=true
difficulty=normal
level-name=world
level-type=minecraft:flat
level-seed=0
generate-structures=false
spawn-protection=0
spawn-animals=true
spawn-monsters=false
spawn-npcs=false
view-distance=3
simulation-distance=3
max-players=1
enable-command-block=false
enable-rcon=false
enable-query=false
motd=Disposable Enhancement Forge trident recovery fixture
''')
client = Path('run-client'); client.mkdir(exist_ok=True)
(client/'options.txt').write_text('guiScale:2\nrenderDistance:4\nsimulationDistance:3\nmaxFps:60\nv-sync:false\nparticles:0\nclouds:false\nmusic:0.0\ntutorialStep:none\n')
out = Path('build/evidence'); out.mkdir(parents=True, exist_ok=True)
(out/'input-provenance.json').write_text(json.dumps({'candidate':audit, 'dependencies':lock,
    'source':'Existing successful public-repository artifact; public author-published dependency JARs pinned by SHA-256',
    'fixture':'New disposable world; no real player saves, private pack assets or recordings',
    'reused_green_run':'https://github.com/WeepingAngeIs/Server-Jars/actions/runs/46534826416'},indent=2)+'\n')
print('EXACT_CANDIDATE_AND_SIX_PINNED_DEPENDENCIES_READY')
