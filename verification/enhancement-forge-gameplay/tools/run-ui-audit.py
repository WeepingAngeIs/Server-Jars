"""Run only the missing compact native-input case in the approved hosted fixture."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import time

assert os.environ.get('GITHUB_ACTIONS') == 'true' and os.environ.get('RUNNER_ENVIRONMENT') == 'github-hosted'
jar = Path('candidate/Enhancement-Forge-1.21.1-0.1.0-nf21.1.249.jar')
expected = '819c37b8b863f9b7120bad04fb0916de801a6a8c1a73bcab546aec5aad75c9ed'
assert jar.stat().st_size == 80655 and hashlib.sha256(jar.read_bytes()).hexdigest() == expected
assert sys.argv[1:] in ([], ['--visual-only'])
phase = 'ui-visual' if sys.argv[1:] else 'ui-compact'
out = Path('build/evidence')/phase
out.mkdir(parents=True, exist_ok=True)
assert not (out/'SERVER_READY.json').exists(), 'Do not reuse stale process evidence'
args = ['gradle', '--no-daemon', '--console=plain', f'-PgameplayPhase={phase}']
with (out/'server.log').open('w') as server_log, (out/'client.log').open('w') as client_log:
    server = subprocess.Popen([*args, 'runGameplayServer'], stdout=server_log, stderr=subprocess.STDOUT)
    client = None
    started = time.time()
    try:
        deadline = started + 240
        while not (out/'SERVER_READY.json').exists():
            if server.poll() is not None or time.time() > deadline:
                raise RuntimeError('Compact UI dedicated server did not become ready')
            time.sleep(1)
        client = subprocess.Popen(['xvfb-run', '-a', '-s', '-screen 0 1280x800x24', *args, 'runGameplayClient'],
                                  stdout=client_log, stderr=subprocess.STDOUT)
        client_code = client.wait(timeout=480)
        server_code = server.wait(timeout=90)
        for role in ('server', 'client'):
            result = json.loads((out/f'{role}-result.json').read_text())
            assert result['status'] == 'PASS', result.get('failure', result)
            assert result['runtimeIdentity']['productionJar']['sha256'] == expected
        assert client_code == server_code == 0, (client_code, server_code)
        assert json.loads((out/'server-result.json').read_text())['gracefulPlayerDisconnectAndSave'] is True
        process = {'phase': phase, 'serverPid': server.pid, 'clientLauncherPid': client.pid,
                   'clientExit': client_code, 'serverExit': server_code, 'fullyStopped': True,
                   'elapsedSeconds': round(time.time() - started, 2)}
    finally:
        for active in (client, server):
            if active is not None and active.poll() is None:
                active.terminate()
                try:
                    active.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    active.kill()
                    active.wait(timeout=15)
assert hashlib.sha256(jar.read_bytes()).hexdigest() == expected
(Path('build/evidence')/'process-provenance.json').write_text(json.dumps({
    'process': process, 'candidateSha256': expected,
    'scope': ('Separate clean rendered visibility follow-up; prior compact native input and all gameplay cases reused'
              if phase == 'ui-visual' else 'One new compact native-input case; normal-size UI and prior gameplay cases reused'),
    'retainedSuccessfulRuns': ['46534826416', '46833746711', '46848313466', '46933515037', '46940855523']
}, indent=2) + '\n')
print(('CLEAN_RENDERED_UI_FOLLOWUP_PASS' if phase == 'ui-visual' else 'COMPACT_NATIVE_UI_CLIENT_SERVER_PASS'), flush=True)
