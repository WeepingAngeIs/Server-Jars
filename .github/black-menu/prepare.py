"""Prepare a disposable client from the published mod and public runtime files."""
import hashlib
import json
import os
import shutil
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DIST = ROOT / "dist/black-menu"
HARNESS = DIST / "harness"
sys.path.insert(0, str(ROOT / "combined-unyielding"))
sys.path.insert(0, str(ROOT / "combined-unyielding/models"))
import prepare_smoke
import repair_122
import winged_riding
import pack_menu


def main():
    if os.environ.get("RUNNER_ENVIRONMENT") != "github-hosted":
        raise SystemExit("The disposable client runs on a hosted runner.")
    libs = HARNESS / "libs"
    game = HARNESS / "game"
    receipts = DIST / "receipts"
    (game / "config").mkdir(parents=True)
    receipts.mkdir()
    libs.mkdir()
    old = DIST / "Unyielding-1.2.2.jar"
    prepare_smoke.download("https://mediafilez.forgecdn.net/files/9878/365/Unyielding-1.2.2.jar", old)
    candidate = libs / "Unyielding-1.2.3.jar"
    broken = DIST / "original-models"
    broken.mkdir()
    with zipfile.ZipFile(old) as original:
        for name in ["0077_ponyta/ponyta_emo", *repair_122.MODELS]:
            (broken / (name.split("/")[1] + ".json")).write_bytes(
                original.read(repair_122.PREFIX + "models/" + name + ".geo.json"))
    versions = {**prepare_smoke.DEPENDENCIES, "CobbleDollars": "Iqiqjfsi", "Lightman's Currency": "n2ynBeOK"}
    for version in versions.values():
        meta = json.loads(prepare_smoke.download("https://api.modrinth.com/v2/version/" + version, DIST / "version.json"))
        assert meta["id"] == version
        file = next((f for f in meta["files"] if f["primary"]), meta["files"][0])
        data = prepare_smoke.download(file["url"], libs / Path(file["filename"]).name)
        assert hashlib.sha512(data).hexdigest() == file["hashes"]["sha512"]
    pack_menu.prepare(prepare_smoke.download, DIST, game, libs, receipts)
    winged_riding.build(ROOT / "dist/old-winged/Unyielding-1.2.3.jar",
                        next(libs.glob("Cobblemon-neoforge-*.jar")), candidate)
    template = ROOT / "combined-unyielding/smoke-harness"
    shutil.copy2(template / "settings.gradle", HARNESS / "settings.gradle")
    build = (template / "build.gradle").read_text().replace("21.1.255", "21.1.249").replace("file('run')", "file('game')")
    begin = build.index("            programArguments.addAll('--quickPlayMultiplayer'")
    end = build.index("\n        }", begin)
    build = build[:begin] + """            programArguments.addAll('--username', 'MenuCheck', '--width', '1280', '--height', '720')
            systemProperty 'menu.receipts', file('../receipts').absolutePath
            systemProperty 'menu.original', file('../original-models').absolutePath""" + build[end:]
    with zipfile.ZipFile(next(libs.glob("kotlinforforge-*-all.jar"))) as kotlin:
        (HARNESS / "kotlin-stdlib.jar").write_bytes(kotlin.read("META-INF/jarjar/kotlin-stdlib-2.4.0.jar"))
    (HARNESS / "build.gradle").write_text(build + "\ndependencies { compileOnly files('kotlin-stdlib.jar') }\n")
    (game / "options.txt").write_text("version:3955\nonboardAccessibility:false\ntutorialStep:none\n"
                                     "renderDistance:3\nsimulationDistance:5\nmaxFps:45\n"
                                     "enableVsync:false\npauseOnLostFocus:false\nguiScale:2\n")
    (game / "config/fml.toml").write_text("earlyWindowControl = false\n")
    (game / "config/unyieldingquests-common.toml").write_text('[tutorial]\nshow_on_join=false\n')
    src = HARNESS / "src/main"
    shutil.copytree(template / "src/main/resources", src / "resources")
    (src / "java").mkdir()
    shutil.copy2(Path(__file__).with_name("MenuCheck.java"), src / "java")
    hashes = {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(libs.glob("*.jar"))}
    (receipts / "inputs.json").write_text(json.dumps(hashes, indent=2))


if __name__ == "__main__":
    main()
