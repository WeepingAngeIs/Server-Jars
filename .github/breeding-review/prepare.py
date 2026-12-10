"""Prepare an isolated native breeding review from the frozen skull candidate."""
from __future__ import annotations

import hashlib
import json
import os
import re
import shutil
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DIST = ROOT / "dist/breeding-review"
HARNESS = DIST / "harness"
EVIDENCE = DIST / "evidence"
BASE_SHA = "104dc67004a1d528b36a4a8e6b943e81e3c2929706ae6ff46a495fff8a27045a"
sys.path.insert(0, str(ROOT / "combined-unyielding"))
sys.path.insert(0, str(ROOT / ".github/black-menu"))
import prepare_smoke
import pack_menu


def digest(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def hosted() -> None:
    if os.environ.get("GITHUB_ACTIONS") != "true" or os.environ.get("RUNNER_ENVIRONMENT") != "github-hosted":
        raise SystemExit("This fixture runs only on a disposable standard GitHub-hosted runner.")


def bootstrap() -> None:
    hosted()
    base = DIST / "base/Unyielding-1.2.3.jar"
    assert digest(base) == BASE_SHA, "Frozen skull candidate checksum mismatch"
    assert not HARNESS.exists(), "Use a fresh disposable harness"
    EVIDENCE.mkdir(parents=True)
    libs = HARNESS / "libs"
    libs.mkdir(parents=True)
    versions = {**prepare_smoke.DEPENDENCIES, "CobbleDollars": "Iqiqjfsi", "Lightman's Currency": "n2ynBeOK",
                "Open Parties and Claims 0.33.0": "yWmXD7GW"}
    inputs = []
    cobblemon = None
    for label, version in versions.items():
        meta = json.loads(prepare_smoke.download("https://api.modrinth.com/v2/version/" + version, DIST / "version.json"))
        assert meta["id"] == version
        entry = next((item for item in meta["files"] if item["primary"]), meta["files"][0])
        name = entry["filename"]
        assert Path(name).name == name and name.endswith(".jar")
        data = prepare_smoke.download(entry["url"], libs / name)
        assert hashlib.sha512(data).hexdigest() == entry["hashes"]["sha512"]
        if version == "yWmXD7GW":
            assert hashlib.sha512(data).hexdigest() == "646fd9796ef2dfd1132e22aacf1a417639233d90fb7eb862a718badfed955d54714c88327b7ddc651f98cd5b7d2a80e8c91233d2232680d4998fdd10ef392ffb"
        inputs.append({"label": label, "version_id": version, "file": name,
                       "sha256": hashlib.sha256(data).hexdigest()})
        if label.startswith("Cobblemon "):
            cobblemon = libs / name
    assert cobblemon and digest(cobblemon) == "89306baca7b4332fc4dcc448507b45ca0133254c70f77990a63c500ed9a7b863"
    client = HARNESS / "game-client"
    server = HARNESS / "game-server"
    for game in (client, server):
        (game / "config").mkdir(parents=True)
        (game / "config/fml.toml").write_text("earlyWindowControl = false\n")
        (game / "config/unyieldingquests-common.toml").write_text("[tutorial]\nshow_on_join=false\n")
        # Only timing is accelerated. The existing uniform 0..31 IV policy is unchanged.
        (game / "config/unyielding-breeding-common.toml").write_text("[breeding]\npairTicks=200\nhatchCycleTicks=40\n")
    pack_menu.prepare(prepare_smoke.download, DIST, client, libs, EVIDENCE)
    (client / "options.txt").write_text(
        "version:3955\nonboardAccessibility:false\ntutorialStep:none\nrenderDistance:3\n"
        "simulationDistance:3\nmaxFps:45\nenableVsync:false\npauseOnLostFocus:false\n"
        "guiScale:2\nfov:0.0\nbobView:false\ngamma:1.0\nsoundCategory_master:0.0\n")
    accepted = prepare_smoke.download(prepare_smoke.PACK_BASE + "/source/runtime/eula.txt", server / "eula.txt")
    assert re.search(r"^\s*eula\s*=\s*true\s*$", accepted.decode("utf-8-sig"), re.I | re.M)
    (server / "server.properties").write_text(
        "online-mode=false\nserver-ip=127.0.0.1\nserver-port=25565\nspawn-protection=0\n"
        "level-name=breeding-review\nlevel-seed=182443\nlevel-type=minecraft:flat\n"
        'generator-settings={"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains"}\n'
        "generate-structures=false\ndifficulty=peaceful\nspawn-monsters=false\n"
        "view-distance=2\nsimulation-distance=2\nmax-players=2\nallow-flight=true\n")
    template = ROOT / "combined-unyielding/smoke-harness"
    shutil.copy2(template / "settings.gradle", HARNESS / "settings.gradle")
    shutil.copy2(Path(__file__).with_name("build.gradle"), HARNESS / "build.gradle")
    (HARNESS / "gradle.properties").write_text("org.gradle.jvmargs=-Xmx1024m\norg.gradle.daemon=false\norg.gradle.workers.max=2\n")
    resources = HARNESS / "src/main/resources/META-INF"
    resources.mkdir(parents=True)
    shutil.copy2(Path(__file__).with_name("neoforge.mods.toml"), resources / "neoforge.mods.toml")
    shutil.copy2(Path(__file__).with_name("breeding-review.mixins.json"), resources.parent / "breeding-review.mixins.json")
    source = HARNESS / "src/main/java/dev/unyielding/breedingreview"
    source.mkdir(parents=True)
    for path in Path(__file__).parent.glob("*.java"):
        target = source / "mixin" / path.name if path.name == "ReceiptGap.java" else source / path.name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(path, target)
    with zipfile.ZipFile(next(libs.glob("kotlinforforge-*-all.jar"))) as kotlin:
        stdlib = kotlin.read("META-INF/jarjar/kotlin-stdlib-2.4.0.jar")
        (HARNESS / "kotlin-stdlib.jar").write_bytes(stdlib)
    build_libs = ROOT / "breeding-update/libs"
    build_libs.mkdir(parents=True, exist_ok=True)
    shutil.copy2(base, build_libs / "unyielding-base.jar")
    shutil.copy2(cobblemon, build_libs / "cobblemon.jar")
    (build_libs / "kotlin-stdlib.jar").write_bytes(stdlib)
    inputs = {
        "base_sha256": BASE_SHA, "base_run": 48474678939,
        "base_artifact": "Unyielding-1.2.3-skull-review",
        "minecraft": "1.21.1", "neoforge": "21.1.249", "java_major": 21,
        "dependencies": inputs, "runtime_jars": {p.name: digest(p) for p in sorted(libs.glob("*.jar"))},
        "fixture_timing": {"pair_ticks": 200, "hatch_cycle_ticks": 40,
                           "purpose": "Bounded gameplay proof; default production IV generation unchanged"},
        "transport": "Separate dedicated server and actual native client on synthetic loopback world",
        "private_inputs": False, "breeding_addon": False,
    }
    (EVIDENCE / "inputs.json").write_text(json.dumps(inputs, indent=2) + "\n")


def runtime(candidate: Path) -> None:
    hosted()
    assert candidate.is_file()
    base = DIST / "base/Unyielding-1.2.3.jar"
    assert digest(base) == BASE_SHA
    with zipfile.ZipFile(base) as old, zipfile.ZipFile(candidate) as new:
        # The frozen model repair and every other pre-existing asset/class remain byte exact.
        changed = [name for name in old.namelist() if name not in new.namelist() or old.read(name) != new.read(name)]
        assert set(changed) <= {"META-INF/neoforge.mods.toml"}, "Overlay changed pre-existing assets or implementation"
        assert all(new.read(name) == old.read(name) for name in old.namelist()
                   if name.startswith("assets/cobblemon/"))
        assert "dev/unyielding/breeding/BreedingMod.class" in new.namelist()
    shutil.copy2(candidate, HARNESS / "libs/Unyielding-1.2.3.jar")
    inputs = json.loads((EVIDENCE / "inputs.json").read_text())
    inputs["candidate_sha256"] = digest(candidate)
    inputs["candidate_bytes"] = candidate.stat().st_size
    inputs["preexisting_changed_entries"] = changed
    inputs["runtime_jars"]["Unyielding-1.2.3.jar"] = digest(candidate)
    (EVIDENCE / "inputs.json").write_text(json.dumps(inputs, indent=2) + "\n")


if __name__ == "__main__":
    if len(sys.argv) == 2 and sys.argv[1] == "bootstrap":
        bootstrap()
    elif len(sys.argv) == 3 and sys.argv[1] == "runtime":
        runtime(Path(sys.argv[2]).resolve())
    else:
        raise SystemExit("Use bootstrap or runtime CANDIDATE_JAR")
