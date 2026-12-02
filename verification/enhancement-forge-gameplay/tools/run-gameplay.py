"""Two real dedicated-server/client process pairs; no local launch and no world reconstruction on restart."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import time

assert os.environ.get('GITHUB_ACTIONS') == 'true' and os.environ.get('RUNNER_ENVIRONMENT') == 'github-hosted'
jar = Path('candidate/Enhancement-Forge-1.21.1-0.1.0-nf21.1.249.jar')
expected = '819c37b8b863f9b7120bad04fb0916de801a6a8c1a73bcab546aec5aad75c9ed'
assert hashlib.sha256(jar.read_bytes()).hexdigest() == expected
processes = []
for phase in ('initial', 'restart'):
    out = Path('build/evidence')/phase
    out.mkdir(parents=True, exist_ok=True)
    assert not (out/'SERVER_READY.json').exists(), 'Do not reuse stale process evidence'
    args = ['gradle','--no-daemon','--console=plain',f'-PgameplayPhase={phase}']
    with (out/'server.log').open('w') as server_log, (out/'client.log').open('w') as client_log:
        server = subprocess.Popen([*args,'runGameplayServer'],stdout=server_log,stderr=subprocess.STDOUT)
        client = None
        started = time.time()
        try:
            deadline = started + 240
            while not (out/'SERVER_READY.json').exists():
                if server.poll() is not None or time.time() > deadline:
                    raise RuntimeError(f'{phase} dedicated server did not become ready')
                time.sleep(1)
            client = subprocess.Popen(['xvfb-run','-a','-s','-screen 0 1280x800x24',*args,'runGameplayClient'],
                                      stdout=client_log,stderr=subprocess.STDOUT)
            client_code = client.wait(timeout=720)
            server_code = server.wait(timeout=90)
            for role in ('server','client'):
                result_path = out/f'{role}-result.json'
                assert result_path.is_file(), f'Missing {phase} {role} report'
                result = json.loads(result_path.read_text())
                assert result['status'] == 'PASS', result.get('failure', result)
                assert result['runtimeIdentity']['productionJar']['sha256'] == expected
            assert client_code == server_code == 0, (client_code,server_code)
            assert json.loads((out/'server-result.json').read_text())['gracefulPlayerDisconnectAndSave'] is True
            processes.append({'phase':phase,'serverPid':server.pid,'clientLauncherPid':client.pid,
                              'clientExit':client_code,'serverExit':server_code,'fullyStoppedBeforeNextPhase':True,
                              'elapsedSeconds':round(time.time()-started,2)})
        finally:
            for process in (client,server):
                if process is not None and process.poll() is None:
                    process.terminate()
                    try: process.wait(timeout=15)
                    except subprocess.TimeoutExpired: process.kill(); process.wait(timeout=15)
    assert hashlib.sha256(jar.read_bytes()).hexdigest() == expected
    print(f'{phase.upper()}_REAL_CLIENT_SERVER_PASS', flush=True)
(Path('build/evidence')/'process-provenance.json').write_text(json.dumps({'processes':processes,
    'sameServerWorld':'run-server/world','sameClientConfig':'run-client/config',
    'coldRestart':'Both game processes and their Gradle invocations exited before the restart pair was launched',
    'candidateSha256':expected},indent=2)+'\n')
