"""Add form-specific Cobblemon mounts to the verified title-screen repair."""
import copy
import hashlib
import json
import math
import sys
import zipfile
from pathlib import Path

BASE = "600ce9aced25c685a6b5a9a3cb04452f16919b4e3e39946782413b7dd48d87d7"
COBBLEMON = "89306baca7b4332fc4dcc448507b45ca0133254c70f77990a63c500ed9a7b863"


def sway(track, axis, amplitude, lag=0):
    for time, frame in track.items():
        offset = amplitude * math.sin(2 * math.pi * (float(time) - lag))
        for key in ("pre", "post"):
            if key in frame:
                frame[key][axis] = round(frame[key][axis] + offset, 8)


def build(source, cobblemon, output):
    for path, expected in ((source, BASE), (cobblemon, COBBLEMON)):
        with path.open("rb") as stream:
            if hashlib.file_digest(stream, "sha256").hexdigest() != expected:
                raise ValueError(f"Unexpected base file: {path}")
    changes = {}
    with zipfile.ZipFile(cobblemon) as runtime, zipfile.ZipFile(source) as old:
        mount = json.loads(runtime.read("data/cobblemon/species/generation8/corviknight.json"))["riding"]
        for number, species in (("0896", "glastrier"), ("0897", "spectrier")):
            variant = species + "_winged"
            addition = f"data/unyielding/species_additions/{variant}.json"
            form = json.loads(old.read(addition))
            assert form["forms"][0]["aspects"] == ["winged"]
            form["forms"][0]["riding"] = {"seats": [{"locator": "seat_1"}], "behaviours": mount["behaviours"]}
            changes[addition] = form
            stem = f"{number}_{species}/{variant}"
            assets = "assets/cobblemon/bedrock/pokemon/"
            geometry = assets + "models/" + stem + ".geo.json"
            model = json.loads(old.read(geometry))
            seat, = [b for b in model["minecraft:geometry"][0]["bones"] if b["name"] == "locator_seat_1"]
            seat["pivot"] = seat["locators"]["seat_1"].copy()
            changes[geometry] = model
            animation = assets + "animations/" + stem + ".animation.json"
            clips = json.loads(old.read(animation))
            walk = clips["animations"][f"animation.{variant}.ground_walk"]
            assert walk["loop"] and walk["animation_length"] == 2
            wings = walk["bones"]
            sway(wings["wings"]["position"], 1, .30)
            for side, sign in (("left", -1), ("right", 1)):
                sway(wings[f"wing_{side}_base"]["rotation"], 2, sign*2.4)
                sway(wings[f"wing_{side}_bend"]["rotation"], 1, sign*1.4, .10)
            changes[animation] = clips
        output.parent.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(output, "x") as out:
            for entry in old.infolist():
                data = old.read(entry) if entry.filename not in changes else json.dumps(
                    changes[entry.filename], separators=(",", ":"), ensure_ascii=False).encode()
                out.writestr(copy.copy(entry), data)
        with zipfile.ZipFile(output) as check:
            assert check.testzip() is None and old.namelist() == check.namelist()
            assert {n for n in check.namelist() if check.read(n) != old.read(n)} == changes.keys()


if __name__ == "__main__":
    build(*(Path(arg) for arg in sys.argv[1:]))
