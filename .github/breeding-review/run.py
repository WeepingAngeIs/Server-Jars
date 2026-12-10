"""Run two bounded dedicated-server/native-client sessions in one disposable world."""
from __future__ import annotations

import json
import os
import signal
import subprocess
import time
from pathlib import Path

from diagnostics import control_state, summarize
from prepare import DIST, EVIDENCE, HARNESS, hosted


def status(path: Path):
    return json.loads(path.read_text()) if path.is_file() else None


def wait_exit(process: subprocess.Popen, seconds: int, name: str) -> None:
    try:
        code = process.wait(timeout=seconds)
    except subprocess.TimeoutExpired:
        raise RuntimeError(name + " did not finish graceful shutdown")
    if code:
        raise RuntimeError(name + " exited with status " + str(code))


def owned_cleanup(process: subprocess.Popen | None) -> None:
    if process is None or process.poll() is not None:
        return
    os.killpg(process.pid, signal.SIGTERM)
    try:
        process.wait(timeout=15)
    except subprocess.TimeoutExpired:
        os.killpg(process.pid, signal.SIGKILL)
        process.wait(timeout=10)


def session(phase: str, server_script: Path, client_script: Path) -> None:
    began_at = time.time()
    out = EVIDENCE / phase
    out.mkdir()
    server = client = None
    logs = [DIST / f"{phase}-server.log", DIST / f"{phase}-client.log"]
    env = dict(os.environ, BREEDING_PHASE=phase, LIBGL_ALWAYS_SOFTWARE="true", ALSOFT_DRIVERS="null")
    try:
        with logs[0].open("w") as server_log, logs[1].open("w") as client_log:
            server = subprocess.Popen(["bash", str(server_script)], cwd=HARNESS, env=env,
                                      stdin=subprocess.PIPE, stdout=server_log, stderr=subprocess.STDOUT,
                                      text=True, start_new_session=True)
            until = time.monotonic() + 240
            while not (out / "server-ready.json").is_file():
                if server.poll() is not None or time.monotonic() > until:
                    raise RuntimeError("Dedicated server startup did not complete")
                result = status(out / "server.json")
                if result and result.get("status") == "FAIL":
                    raise RuntimeError("Dedicated server fixture failed during initialization")
                time.sleep(2)
            print(f"{phase}: native dedicated server ready; connecting real client", flush=True)
            client = subprocess.Popen(["xvfb-run", "-a", "-s", "-screen 0 1280x720x24", "bash", str(client_script)],
                                      cwd=HARNESS, env=env, stdout=client_log, stderr=subprocess.STDOUT,
                                      start_new_session=True)
            until = time.monotonic() + 780
            while True:
                reports = [status(out / f"{side}.json") for side in ("server", "client")]
                if any(report and report.get("status") == "FAIL" for report in reports):
                    raise RuntimeError("Native gameplay fixture reported a failure")
                if all(report and report.get("status") == "PASS" for report in reports):
                    break
                if server.poll() is not None or (client.poll() is not None and not reports[1]):
                    raise RuntimeError("Native process exited before gameplay completion")
                if time.monotonic() > until:
                    raise RuntimeError("Native gameplay deadline exceeded")
                time.sleep(2)
            wait_exit(client, 45, "Native client")
            print(f"{phase}: gameplay complete; saving and stopping owned dedicated server", flush=True)
            server.stdin.write("save-all flush\nstop\n")
            server.stdin.flush()
            wait_exit(server, 60, "Dedicated server")
            # A normal process exit must release the native world lock before restart.
            import fcntl
            lock = HARNESS / "game-server/breeding-review/session.lock"
            with lock.open("r+b") as stream:
                fcntl.lockf(stream, fcntl.LOCK_EX | fcntl.LOCK_NB)
                fcntl.lockf(stream, fcntl.LOCK_UN)
            lifecycle = {"phase": phase, "client_exit": client.returncode, "server_exit": server.returncode,
                         "dedicated_server": True, "loopback_only": True,
                         "native_world_save": True, "world_lock_released": True}
            (out / "lifecycle.json").write_text(json.dumps(lifecycle, indent=2) + "\n")
    except Exception:
        print(json.dumps({"phase": phase,
                          "server_exit_code": server.poll() if server is not None else None,
                          "client_exit_code": client.poll() if client is not None else None,
                          **control_state(out / "control")}, indent=2), flush=True)
        for side, log in zip(("server", "client"), logs):
            if log.exists():
                print(json.dumps({"source": "native_" + side + "_log", **summarize(log.read_text(errors="replace"))}, indent=2), flush=True)
            # Minecraft may put the fatal cause only in its native crash report. Read it locally,
            # apply the same identifier-only sanitizer, and never upload the raw file or its path.
            reports = [path for path in (HARNESS / ("game-" + side) / "crash-reports").glob("*.txt")
                       if path.is_file() and path.stat().st_mtime >= began_at]
            if reports:
                latest = max(reports, key=lambda path: path.stat().st_mtime)
                print(json.dumps({"source": "native_" + side + "_crash_report", **summarize(latest.read_text(errors="replace"))}, indent=2), flush=True)
        raise
    finally:
        owned_cleanup(client)
        if server is not None and server.poll() is None:
            try:
                server.stdin.write("stop\n")
                server.stdin.flush()
                server.wait(timeout=45)
            except (OSError, subprocess.TimeoutExpired):
                owned_cleanup(server)


def main() -> None:
    hosted()
    scripts = {}
    for kind in ("Server", "Client"):
        found = list((HARNESS / "build").rglob("run" + kind + ".sh"))
        assert len(found) == 1, "Expected one generated native launch script"
        scripts[kind] = found[0].resolve()
    for phase in ("first", "restart"):
        session(phase, scripts["Server"], scripts["Client"])


if __name__ == "__main__":
    main()
