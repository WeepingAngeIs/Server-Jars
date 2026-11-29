"""Build a disposable two-player test profile from verified public mod files."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import sys
from zipfile import ZipFile

root = Path(__file__).resolve().parents[2]
assert os.environ.get("RUNNER_ENVIRONMENT") == "github-hosted"
sys.path.insert(0, str(root / "combined-unyielding"))
from prepare_smoke import DEPENDENCIES, download

mode = sys.argv[1]
assert mode in ("with", "without")
harness = root / "dist/packaged-harness"
dist = root / "dist/team-claims"
probe = Path(__file__).parent
libs = harness / "libs"
libs.mkdir(parents=True)
candidate = dist / "Unyielding-1.2.3.jar"
assert hashlib.sha256(candidate.read_bytes()).hexdigest() == json.loads((dist / "package.json").read_text())["sha256"]
shutil.copy2(candidate, libs / candidate.name)

for version in [*DEPENDENCIES.values(), "Iqiqjfsi", "n2ynBeOK", "yWmXD7GW"]:
    meta = json.loads(download("https://api.modrinth.com/v2/version/" + version, dist / "version.json"))
    assert meta["id"] == version
    file = next((f for f in meta["files"] if f["primary"]), meta["files"][0])
    # The test's OPAC-specific assertions compile in both jobs. Its JAR stays off
    # the game classpath in the absent-mod job.
    directory = harness if mode == "without" and version == "yWmXD7GW" else libs
    data = download(file["url"], directory / file["filename"])
    assert hashlib.sha512(data).hexdigest() == file["hashes"]["sha512"]
    if version == "yWmXD7GW":
        assert file["hashes"]["sha512"] == "646fd9796ef2dfd1132e22aacf1a417639233d90fb7eb862a718badfed955d54714c88327b7ddc651f98cd5b7d2a80e8c91233d2232680d4998fdd10ef392ffb"

template = root / "combined-unyielding/smoke-harness"
shutil.copy2(template / "settings.gradle", harness)
build = (template / "build.gradle").read_text().replace("21.1.255", "21.1.249")
build = "\n".join(line for line in build.splitlines() if "--quickPlayMultiplayer" not in line)
(harness / "build.gradle").write_text(build + "\ndependencies { compileOnly fileTree(dir: '.', include: ['open-parties-*.jar', 'kotlin-stdlib.jar']) }\n")
with ZipFile(next(libs.glob("kotlinforforge-*-all.jar"))) as kotlin:
    (harness / "kotlin-stdlib.jar").write_bytes(kotlin.read("META-INF/jarjar/kotlin-stdlib-2.4.0.jar"))
src = harness / "src/main"
shutil.copytree(template / "src/main/resources", src / "resources")
java = src / "java"
java.mkdir()
for file in probe.glob("*.java"):
    shutil.copy2(file, java / file.name)
shutdown = (root / "unyielding-quests/src/main/java/dev/unyielding/quests/devtest/ShutdownSmoke.java").read_text()
(java / "ShutdownSmoke.java").write_text(shutdown.replace("modid=UnyieldingQuests.MODID", 'modid="uq_bundle_smoke"'))
config = harness / "run-server/config"
(config / "unyieldingquests").mkdir(parents=True)
shutil.copy2(dist / "old-guide.json", config / "unyieldingquests/tutorial.json")
quest_dir = config / "unyieldingquests/quests"
with ZipFile(candidate) as archive:
    for name in archive.namelist():
        if name.startswith("defaultquests/") and not name.endswith("/"):
            path = quest_dir / name.removeprefix("defaultquests/")
            assert path.resolve().is_relative_to(quest_dir.resolve())
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(archive.read(name))
lang = quest_dir / "lang/en_us.snbt"
lines = lang.read_bytes().splitlines()
index, = [i for i, line in enumerate(lines) if b"your claim's party settings apply" in line]
lines[index:index + 1] = [(dist / "old-claim-tip.txt").read_bytes(), b'\t\t"Custom server quest note."']
lang.write_bytes(b"\n".join(lines) + b"\n")
source = "config_folder" if mode == "with" else "builtin"
(config / "unyieldingquests-common.toml").write_text(
    f'[quests]\nquest_book_source="{source}"\n[tutorial]\nshow_on_join=false\n')
