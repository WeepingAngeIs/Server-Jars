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
CANDIDATE_SHA = "104dc67004a1d528b36a4a8e6b943e81e3c2929706ae6ff46a495fff8a27045a"
sys.path.insert(0, str(ROOT / "combined-unyielding"))
sys.path.insert(0, str(ROOT / ".github/black-menu"))
import prepare_smoke
import pack_menu


def digest(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def reuse_baseline(baseline: Path, receipts: Path) -> dict:
    """Reuse only the exact original baseline's four existing camera views."""
    prior = DIST / "prior-evidence"
    inputs = json.loads((prior / "inputs.json").read_text())
    assert inputs["baseline_sha256"] == BASE_SHA
    original = json.loads((prior / "baseline/captured.json").read_text())
    assert original["phase"] == "baseline" and original["capture_count"] == 32
    assert original["resource_reload_completed"] and original["minecraft"] == "1.21.1"
    assert original["neoforge"] == "21.1.249" and original["cobblemon"].startswith("1.8.4")
    expected = {f"{species}-{appearance}-{view}-{reload}.png"
                for species in ("ponyta", "rapidash") for appearance in ("normal", "shiny")
                for view in ("front", "oblique", "left", "right") for reload in ("initial", "reloaded")}
    assert {entry["file"] for entry in original["captures"]} == expected
    frame_hashes = {}
    with zipfile.ZipFile(baseline) as archive:
        for entry in original["captures"]:
            for resource in entry["selected_resources"]:
                namespace, path = resource["resource"].split(":", 1)
                assert namespace == "cobblemon" and ".." not in Path(path).parts
                assert hashlib.sha256(archive.read("assets/cobblemon/" + path)).hexdigest() == resource["sha256"]
            name = entry["file"]
            source = prior / "baseline" / name
            data = source.read_bytes()
            assert data[:8] == b"\x89PNG\r\n\x1a\n" and data[12:16] == b"IHDR"
            assert int.from_bytes(data[16:20], "big") == 1280 and int.from_bytes(data[20:24], "big") == 720
            frame_hashes[name] = hashlib.sha256(data).hexdigest()
            shutil.copy2(source, receipts / "baseline" / name)
    provenance = {"run_id": 48472515410, "artifact": "emo-skull-native-evidence",
                  "baseline_sha256": BASE_SHA, "capture_count": 32, "image_sha256": frame_hashes}
    original["reused_from"] = provenance
    (receipts / "baseline/prior-captured.json").write_text(json.dumps(original, indent=2) + "\n")
    return provenance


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
    reused = reuse_baseline(baseline, receipts)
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
        "reused_baseline": reused,
        "new_baseline_views": ["top", "rear-left-oblique", "rear-right-oblique"],
        "candidate_views": ["front", "oblique", "left", "right", "top", "rear-left-oblique", "rear-right-oblique"],
        "capture_scope": "Actual world entity renderer; command-spawned synthetic Pokemon; fixed camera and age for matched frames",
        "acceptance": "Captures require visual skull-coverage review. Startup and nonblank pixels alone are not repair proof.",
    }, indent=2) + "\n")


if __name__ == "__main__":
    main()
