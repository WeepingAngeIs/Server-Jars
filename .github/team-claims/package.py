"""Add the claim provider and revised guide to the verified cumulative JAR."""
from copy import copy
import hashlib
import json
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

root = Path(__file__).resolve().parents[2]
dist = root / "dist/team-claims"
name = "Unyielding-1.2.3.jar"
base = dist / "base" / name
assert hashlib.sha256(base.read_bytes()).hexdigest() == "56429f69f7e4ebe9260a5e2624786d63796de5d71c5b9c52c4a53b0e677a2005"
module, = (root / "unyielding-quests/build/libs").glob("*.jar")
result = dist / name
prefix = "dev/unyielding/quests/"
added = {prefix + "team/" + cls + ".class" for cls in ("ClaimPartyIntegration", "OpenPacTeams")}
changed = {prefix + "tutorial/" + cls + ".class" for cls in ("TutorialContent", "TutorialManager")}
changed.add(prefix + "quest/QuestFile.class")
changed.update(("data/unyieldingquests/tutorial.json", "defaultquests/lang/en_us.snbt"))
with ZipFile(base) as old, ZipFile(module) as build, ZipFile(result, "w") as out:
    assert not added.intersection(old.namelist())
    for info in old.infolist():
        data = build.read(info.filename) if info.filename in changed else old.read(info)
        out.writestr(copy(info), data)
    for path in sorted(added):
        info = ZipInfo(path, (2020, 1, 1, 0, 0, 0))
        info.compress_type = ZIP_DEFLATED
        out.writestr(info, build.read(path))
with ZipFile(base) as old, ZipFile(result) as new:
    assert new.testzip() is None
    assert len(new.namelist()) == len(set(new.namelist()))
    assert set(new.namelist()) == set(old.namelist()) | added
    assert {p for p in old.namelist() if old.read(p) != new.read(p)} == changed
    # The default quest language has a long release history. Change only its claim tip.
    lang = "defaultquests/lang/en_us.snbt"
    a, b = old.read(lang).splitlines(), new.read(lang).splitlines()
    differences = [(x, y) for x, y in zip(a, b) if x != y]
    assert len(a) == len(b) and len(differences) == 1
    assert b"/oparties" in differences[0][0] and b"Teams" in differences[0][1]
    (dist / "old-guide.json").write_bytes(old.read("data/unyieldingquests/tutorial.json"))
    (dist / "old-claim-tip.txt").write_bytes(differences[0][0])
(dist / "package.json").write_text(json.dumps({
    "jar": name, "sha256": hashlib.sha256(result.read_bytes()).hexdigest(), "size": result.stat().st_size,
    "added": sorted(added), "changed": sorted(changed)
}, indent=2))
