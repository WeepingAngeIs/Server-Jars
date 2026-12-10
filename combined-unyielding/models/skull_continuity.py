"""Repair only the two Emo skull UV nets in the exact cumulative Teams JAR.

Cobblemon 1.8.4 derives box UV face extents from cube size.  These four
fractional skull cubes were painted on integer box nets.  Two Ponyta horn
segments also need their uniformly white authored UVs retained. Give each
mesh its authored integer texel dimensions and retain its exact inflated
physical bounds through a child-part scale, using the existing proven
box_uv conversion.  The original textures and all intentional alpha holes
are retained byte for byte.
"""
from __future__ import annotations

import argparse
import copy
import hashlib
import json
import math
from pathlib import Path
import zipfile

from box_uv import make_box_parts


BASE_SHA256 = "e4009dc1fbdc049980a3f37a529cf6f274650fae3fa8b78db6b364b564db3559"
PREFIX = "assets/cobblemon/bedrock/pokemon/"
# Match the archived production geometry, never an arbitrary similarly named cube.
SKULLS = {
    "0077_ponyta/ponyta_emo": {
        ("head_angle", 1): ([43, 37], [6, 6.5, 6.5]),
        ("snout", 1): ([30, 37], [3.75, 2.5, 4.5]),
    },
    "0078_rapidash/rapidash_emo": {
        ("head_angle", 1): ([170, 40], [9.6, 10.4, 9.75]),
        ("snout", 3): ([210, 40], [6.25, 5, 5.625]),
    },
}
# Both authored horn segments sample uniform opaque white. Their zero-width
# source UV strips cannot be represented with ordinary positive box dimensions.
# This existing solid-white atlas net is color-equivalent on every face for
# normal, shiny, emissive and alpha textures; physical geometry stays unchanged.
HORNS = {
    "0077_ponyta/ponyta_emo": {
        ("head_angle", 3): ([51, 42], [0.75, 2.75, 0.75]),
        ("head_angle", 4): ([53, 43], [0.5, 2.5, 0.5]),
    },
}


def integer_box_net(uv, size):
    """Return the authored box net without rounding the physical mesh itself."""
    u, v = uv
    w, h, d = [math.floor(value) for value in size]
    if min(w, h, d) <= 0:
        raise ValueError("The selected skull must have three positive texel spans")
    # Bedrock's two cap faces reverse both UV endpoints; box_uv.read_box_net
    # verifies all six faces before accepting this as an integer box net.
    return {
        "east": {"uv": [u, v + d], "uv_size": [d, h]},
        "north": {"uv": [u + d, v + d], "uv_size": [w, h]},
        "west": {"uv": [u + d + w, v + d], "uv_size": [d, h]},
        "south": {"uv": [u + 2 * d + w, v + d], "uv_size": [w, h]},
        "up": {"uv": [u + d, v], "uv_size": [w, d]},
        "down": {"uv": [u + d + w, v + d], "uv_size": [w, -d]},
    }


def repair(source: Path, target: Path) -> dict:
    if source.resolve() == target.resolve() or target.exists():
        raise ValueError("Keep the baseline and any existing output untouched")
    if hashlib.sha256(source.read_bytes()).hexdigest() != BASE_SHA256:
        raise ValueError("Expected the exact cumulative Teams Unyielding 1.2.3 JAR")

    changes = {}
    mesh_receipts = []
    with zipfile.ZipFile(source) as old:
        if old.testzip() is not None or len(old.namelist()) != len(set(old.namelist())):
            raise ValueError("The input archive must be valid with unique entries")
        for model, targets in SKULLS.items():
            horn_targets = HORNS.get(model, {})
            all_targets = {**targets, **horn_targets}
            part_count = len(all_targets)
            geometry_path = PREFIX + "models/" + model + ".geo.json"
            poser_path = PREFIX + "posers/" + model.split("/")[1] + ".json"
            geometry = json.loads(old.read(geometry_path))
            poser = json.loads(old.read(poser_path))
            original_geometry = copy.deepcopy(geometry)
            original_poser = copy.deepcopy(poser)
            bones = geometry["minecraft:geometry"][0]["bones"]
            by_name = {bone["name"]: bone for bone in bones}
            for (bone_name, index), (uv, size) in targets.items():
                cube = by_name[bone_name]["cubes"][index]
                if cube["uv"] != uv or cube["size"] != size or cube.get("mirror", False):
                    raise ValueError(f"Unexpected archived skull cube in {model}")
                cube["uv"] = integer_box_net(uv, size)
            for (bone_name, index), (uv, size) in horn_targets.items():
                cube = by_name[bone_name]["cubes"][index]
                if cube["uv"] != uv or cube["size"] != size or cube.get("mirror", False):
                    raise ValueError("Unexpected archived white horn continuation")
                cube["uv"] = integer_box_net([50, 41], [1, 2, 1])
            if make_box_parts(bones, poser) != part_count:
                raise ValueError(f"Unexpected number of white bone surface parts in {model}")

            # Prove non-skull bones, all original pose behavior, and original
            # geometry metadata are untouched, including existing horn meshes.
            original_bones = original_geometry["minecraft:geometry"][0]["bones"]
            expected_bones = copy.deepcopy(original_bones)
            for bone in expected_bones:
                bone["cubes"] = [cube for index, cube in enumerate(bone.get("cubes", []))
                                 if (bone["name"], index) not in all_targets]
                if not bone["cubes"]:
                    bone.pop("cubes")
            if bones[:-part_count] != expected_bones:
                raise ValueError("An unrelated bone changed")
            restored_geometry = copy.deepcopy(geometry)
            restored_geometry["minecraft:geometry"][0]["bones"] = original_bones
            if restored_geometry != original_geometry:
                raise ValueError("Non-bone geometry metadata changed")

            additions = bones[-part_count:]
            expected_names = {f"{name}_mesh_{index + 1}" for name, index in all_targets}
            if {part["name"] for part in additions} != expected_names:
                raise ValueError("Unexpected new part names")
            for pose_name, pose in poser["poses"].items():
                previous = original_poser["poses"][pose_name]
                restored = copy.deepcopy(pose)
                scales = restored.pop("transformedParts")
                prior_scales = previous.get("transformedParts", [])
                if scales[:-part_count] != prior_scales:
                    raise ValueError("An existing posed part changed")
                if "transformedParts" in previous:
                    restored["transformedParts"] = scales[:-part_count]
                if restored != previous or {item["part"] for item in scales[-part_count:]} != expected_names:
                    raise ValueError("Original pose behavior changed")
            if {k: v for k, v in poser.items() if k != "poses"} != {
                    k: v for k, v in original_poser.items() if k != "poses"}:
                raise ValueError("Poser metadata changed")

            mesh_receipts.append({"model": model, "parts": sorted(expected_names),
                                  "poses": list(poser["poses"])})
            for path, value in ((geometry_path, geometry), (poser_path, poser)):
                changes[path] = json.dumps(value, ensure_ascii=False, separators=(",", ":")).encode()

        target.parent.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(target, "x") as new:
            new.comment = old.comment
            for entry in old.infolist():
                new.writestr(copy.copy(entry), changes.get(entry.filename, old.read(entry)))
        with zipfile.ZipFile(target) as new:
            if old.namelist() != new.namelist() or new.testzip() is not None:
                raise ValueError("Archive entry order or integrity changed")
            changed = {name for name in old.namelist() if old.read(name) != new.read(name)}
            if changed != set(changes) or len(changed) != 4:
                raise ValueError("Expected only two geometry files and their two posers to change")
            unchanged = len(old.namelist()) - len(changed)

    return {
        "baseline_sha256": BASE_SHA256,
        "candidate_sha256": hashlib.sha256(target.read_bytes()).hexdigest(),
        "candidate_bytes": target.stat().st_size,
        "changed_entries": sorted(changes),
        "unchanged_entries": unchanged,
        "skull_meshes": mesh_receipts,
        "runtime": {"minecraft": "1.21.1", "neoforge": "21.1.249",
                    "java": 21, "cobblemon": "1.8.4"},
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("target", type=Path)
    parser.add_argument("--receipt", type=Path)
    args = parser.parse_args()
    result = repair(args.source, args.target)
    if args.receipt:
        args.receipt.parent.mkdir(parents=True, exist_ok=True)
        args.receipt.write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps(result, indent=2))
