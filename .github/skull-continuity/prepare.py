"""Prepare the existing public native-client fixture for the isolated skull review."""
from __future__ import annotations

import hashlib
import json
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DIST = ROOT / "dist/skull-continuity"
HARNESS = DIST / "harness"
BASE_SHA = "e4009dc1fbdc049980a3f37a529cf6f274650fae3fa8b78db6b364b564db3559"
CANDIDATE_SHA = "0aedbca403f27b2f52a21001222a0410ed325a9010cdeac2d6ab040f5435dfa0"
sys.path.insert(0, str(ROOT / "combined-unyielding"))
sys.path.insert(0, str(ROOT / ".github/black-menu"))
import prepare_smoke
import pack_menu


def digest(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main() -> None:
    if os.environ.get("GITHUB_ACTIONS") != "true" or os.environ.get("RUNNER_ENVIRONMENT") != "github-hosted":
        raise SystemExit("This fixture runs only in a disposable standard GitHub-hosted job.")
    baseline = DIST / "base/Unyielding-1.2.3.jar"
    if digest(baseline) != BASE_SHA:
        raise SystemExit("Exact Teams baseline checksum mismatch.")
    receipts = DIST / "receipts"
    receipts.mkdir()
    candidate = DIST / "candidate/Unyielding-1.2.3.jar"
    candidate.parent.mkdir()
    subprocess.run([sys.executable, str(ROOT / "combined-unyielding/models/skull_continuity.py"),
                    str(baseline), str(candidate), "--receipt", str(receipts / "repair.json")], check=True)
    if digest(candidate) != CANDIDATE_SHA:
        raise SystemExit("Reviewed candidate checksum mismatch.")
    allowed = {
        "assets/cobblemon/bedrock/pokemon/models/0077_ponyta/ponyta_emo.geo.json",
        "assets/cobblemon/bedrock/pokemon/models/0078_rapidash/rapidash_emo.geo.json",
        "assets/cobblemon/bedrock/pokemon/posers/ponyta_emo.json",
        "assets/cobblemon/bedrock/pokemon/posers/rapidash_emo.json",
    }
    with zipfile.ZipFile(baseline) as old, zipfile.ZipFile(candidate) as new:
        assert old.namelist() == new.namelist(), "Archive entries or ordering changed"
        changed = {name for name in old.namelist() if old.read(name) != new.read(name)}
        assert changed == allowed, "Changes escaped the four reviewed model/poser entries"
    libs = HARNESS / "libs"
    libs.mkdir(parents=True)
    common_game = DIST / "public-game"
    (common_game / "config").mkdir(parents=True)
    versions = {**prepare_smoke.DEPENDENCIES, "CobbleDollars": "Iqiqjfsi", "Lightman's Currency": "n2ynBeOK"}
    inputs = []
    for label, version in versions.items():
        meta = json.loads(prepare_smoke.download("https://api.modrinth.com/v2/version/" + version, DIST / "version.json"))
        assert meta["id"] == version
        file = next((item for item in meta["files"] if item["primary"]), meta["files"][0])
        name = file["filename"]
        assert Path(name).name == name and name.endswith(".jar")
        data = prepare_smoke.download(file["url"], libs / name)
        assert hashlib.sha512(data).hexdigest() == file["hashes"]["sha512"]
        inputs.append({"label": label, "version_id": version, "file": name, "sha256": hashlib.sha256(data).hexdigest()})
    # Reuse only the already-public, hash-checked title layout and its public dependencies.
    pack_menu.prepare(prepare_smoke.download, DIST, common_game, libs, receipts)
    (common_game / "options.txt").write_text(
        "version:3955\nonboardAccessibility:false\ntutorialStep:none\nrenderDistance:3\n"
        "simulationDistance:5\nmaxFps:45\nenableVsync:false\npauseOnLostFocus:false\n"
        "guiScale:2\nfov:-0.5\nbobView:false\ngamma:1.0\n")
    (common_game / "config/fml.toml").write_text("earlyWindowControl = false\n")
    (common_game / "config/unyieldingquests-common.toml").write_text("[tutorial]\nshow_on_join=false\n")
    for phase in ("baseline", "candidate"):
        shutil.copytree(common_game, HARNESS / ("game-" + phase))
        (receipts / phase).mkdir()
    template = ROOT / "combined-unyielding/smoke-harness"
    shutil.copy2(template / "settings.gradle", HARNESS / "settings.gradle")
    shutil.copy2(Path(__file__).with_name("build.gradle"), HARNESS / "build.gradle")
    src = HARNESS / "src/main"
    shutil.copytree(template / "src/main/resources", src / "resources")
    (src / "java").mkdir()
    shutil.copy2(Path(__file__).with_name("SkullCheck.java"), src / "java/SkullCheck.java")
    with zipfile.ZipFile(next(libs.glob("kotlinforforge-*-all.jar"))) as kotlin:
        (HARNESS / "kotlin-stdlib.jar").write_bytes(kotlin.read("META-INF/jarjar/kotlin-stdlib-2.4.0.jar"))
    hashes = {path.name: digest(path) for path in sorted(libs.glob("*.jar"))}
    (receipts / "inputs.json").write_text(json.dumps({
        "baseline_sha256": BASE_SHA, "candidate_sha256": CANDIDATE_SHA,
        "baseline_run": 46296357715, "baseline_artifact": "team-claims-build",
        "minecraft": "1.21.1", "neoforge": "21.1.249", "java_major": 21,
        "dependencies": inputs, "runtime_jars": hashes,
        "changed_entries": sorted(changed),
        "capture_scope": "Actual world entity renderer; command-spawned synthetic Pokemon; fixed camera and age for matched frames",
        "acceptance": "Captures require visual skull-coverage review. Startup and nonblank pixels alone are not repair proof.",
    }, indent=2) + "\n")


if __name__ == "__main__":
    main()
