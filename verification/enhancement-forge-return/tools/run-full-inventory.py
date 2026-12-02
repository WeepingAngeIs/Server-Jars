"""Run only the new full-inventory recovery case in one disposable real server/client pair."""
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
out = Path('build/evidence/full-inventory')
out.mkdir(parents=True, exist_ok=True)
assert not (out/'SERVER_READY.json').exists(), 'Do not reuse stale process evidence'
args = ['gradle', '--no-daemon', '--console=plain', '-PgameplayPhase=full-inventory']
with (out/'server.log').open('w') as server_log, (out/'client.log').open('w') as client_log:
    server = subprocess.Popen([*args, 'runRecoveryServer'], stdout=server_log, stderr=subprocess.STDOUT)
    client = None
    started = time.time()
    try:
        deadline = started + 240
        while not (out/'SERVER_READY.json').exists():
            if server.poll() is not None or time.time() > deadline:
                raise RuntimeError('Recovery dedicated server did not become ready')
            time.sleep(1)
        client = subprocess.Popen(['xvfb-run', '-a', '-s', '-screen 0 1280x800x24', *args, 'runRecoveryClient'],
                                  stdout=client_log, stderr=subprocess.STDOUT)
        client_code = client.wait(timeout=720)
        server_code = server.wait(timeout=90)
        for role in ('server', 'client'):
            result_path = out/f'{role}-result.json'
            assert result_path.is_file(), f'Missing recovery {role} report'
            result = json.loads(result_path.read_text())
            assert result['status'] == 'PASS', result.get('failure', result)
            assert result['runtimeIdentity']['productionJar']['sha256'] == expected
        assert client_code == server_code == 0, (client_code, server_code)
        assert json.loads((out/'server-result.json').read_text())['gracefulPlayerDisconnectAndSave'] is True
        process = {'phase': 'full-inventory', 'serverPid': server.pid, 'clientLauncherPid': client.pid,
                   'clientExit': client_code, 'serverExit': server_code, 'fullyStopped': True,
                   'elapsedSeconds': round(time.time() - started, 2)}
    finally:
        for process_handle in (client, server):
            if process_handle is not None and process_handle.poll() is None:
                process_handle.terminate()
                try:
                    process_handle.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    process_handle.kill()
                    process_handle.wait(timeout=15)
assert hashlib.sha256(jar.read_bytes()).hexdigest() == expected
(Path('build/evidence')/'process-provenance.json').write_text(json.dumps({
    'process': process, 'candidateSha256': expected,
    'scope': 'One real server/client pair; one new full-inventory trident recovery case; no prior-suite rerun',
    'retainedSuccessfulRuns': ['46534826416', '46833746711', '46848313466']}, indent=2) + '\n')
print('FULL_INVENTORY_TRIDENT_REAL_CLIENT_SERVER_PASS', flush=True)
