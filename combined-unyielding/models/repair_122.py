"""Build the black-menu repair from the exact public Unyielding 1.2.2 JAR."""
import argparse
import copy
import hashlib
import json
import zipfile
from pathlib import Path

from box_uv import make_box_parts

BASE_SHA = "bd22325dea12bd7e2f30fae769737972c1e3103a96434050bceaf9c42a77586b"
MODELS = {"0078_rapidash/rapidash_emo": 3, "0896_glastrier/glastrier_winged": 36,
          "0897_spectrier/spectrier_winged": 36}
PREFIX = "assets/cobblemon/bedrock/pokemon/"


def repair(source, target):
    with source.open("rb") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != BASE_SHA:
            raise ValueError("Expected the published 1.2.2 file")
    if source.resolve() == target.resolve():
        raise ValueError("Keep the published input separate")
    with zipfile.ZipFile(source) as old:
        changes = {}
        for model, count in MODELS.items():
            geo_path = PREFIX + "models/" + model + ".geo.json"
            poser_path = PREFIX + "posers/" + model.split("/")[1] + ".json"
            geo = json.loads(old.read(geo_path))
            poser = json.loads(old.read(poser_path))
            if make_box_parts(geo["minecraft:geometry"][0]["bones"], poser) != count:
                raise ValueError(f"Unexpected number of repaired cubes in {model}")
            for key, value in ((geo_path, geo), (poser_path, poser)):
                changes[key] = json.dumps(value, ensure_ascii=False, separators=(",", ":")).encode()
        manifest = "META-INF/MANIFEST.MF"
        previous = old.read(manifest)
        if previous.count(b"Implementation-Version: 1.2.2\r") != 1:
            raise ValueError("Unexpected bundle version")
        changes[manifest] = previous.replace(b"Implementation-Version: 1.2.2\r",
                                              b"Implementation-Version: 1.2.3\r")
        target.parent.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(target, "w") as out:
            for entry in old.infolist():
                data = changes[entry.filename] if entry.filename in changes else old.read(entry)
                out.writestr(copy.copy(entry), data)
        with zipfile.ZipFile(target) as new:
            if old.namelist() != new.namelist() or new.testzip() is not None:
                raise ValueError("Archive integrity check failed")
            diff = {n for n in new.namelist() if old.read(n) != new.read(n)}
            if diff != changes.keys():
                raise ValueError(f"Unexpected changed entries {diff ^ changes.keys()}")
    with target.open("rb") as stream:
        print(hashlib.file_digest(stream, "sha256").hexdigest(), target)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("target", type=Path)
    args = parser.parse_args()
    repair(args.source, args.target)
