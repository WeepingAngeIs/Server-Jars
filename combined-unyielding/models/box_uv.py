"""Convert scaled Blockbench box nets to Cobblemon's integer box UV format."""
from math import isclose


def read_box_net(cube):
    """Only accept a six-face layout proven to have the original box's texels."""
    faces = {}
    for side, entry in cube["uv"].items():
        if entry.get("uv_rotation", 0) % 360:
            raise ValueError(f"Rotated UV on {side}")
        u, v = entry["uv"]
        width, height = entry["uv_size"]
        end = (u + width, v + height)
        faces[side] = (*end, u, v) if side in ("up", "down") else (u, v, *end)
    u = min(value for rect in faces.values() for value in rect[::2])
    v = min(value for rect in faces.values() for value in rect[1::2])
    north, east = faces["north"], faces["east"]
    w, h, d = abs(north[2] - north[0]), abs(north[3] - north[1]), abs(east[2] - east[0])
    if any(int(value) != value for value in (u, v, w, h, d)):
        raise ValueError("Cobblemon needs a box net with integer texture coordinates")
    expected = {
        "east": (u, v+d, u+d, v+d+h),
        "north": (u+d, v+d, u+d+w, v+d+h),
        "west": (u+d+w, v+d, u+2*d+w, v+d+h),
        "south": (u+2*d+w, v+d, u+2*d+2*w, v+d+h),
        "up": (u+d+w, v+d, u+d, v),
        "down": (u+d+2*w, v, u+d+w, v+d),
    }
    if cube.get("mirror"):
        expected["east"], expected["west"] = expected["west"], expected["east"]
        expected = {side: (x2, y, x, y2) for side, (x, y, x2, y2) in expected.items()}
    if faces != expected:
        raise ValueError("These six faces do not use one box net; rebake the texture")
    return [int(u), int(v)], [int(w), int(h), int(d)]


def make_box_parts(bones, poser):
    """Keep animated parent bones intact. Scale only the individual textured mesh."""
    additions = []
    scales = []
    names = {bone["name"] for bone in bones}
    for bone in bones:
        kept = []
        for index, cube in enumerate(bone.get("cubes", [])):
            if isinstance(cube["uv"], list):
                kept.append(cube)
                continue
            uv, pixels = read_box_net(cube)
            origin, size = cube["origin"], cube["size"]
            pivot = cube.get("pivot", [o + length / 2 for o, length in zip(origin, size)])
            grow = cube.get("inflate", 0)
            axis = next(i for i, span in enumerate(pixels) if span)
            ratio = size[axis] / pixels[axis]
            box_grow = grow / ratio
            scale = [(length + 2*grow) / (span + 2*box_grow) if span + 2*box_grow else ratio
                     for span, length in zip(pixels, size)]
            box_origin = [p + (o - grow - p) / factor + box_grow
                          for p, o, factor in zip(pivot, origin, scale)]
            # Compare both outer edges including inflation and flat feather faces.
            for i, factor in enumerate(scale):
                for norm, raw in ((box_origin[i]-box_grow, origin[i]-grow),
                                  (box_origin[i]+pixels[i]+box_grow, origin[i]+size[i]+grow)):
                    if not isclose(pivot[i] + (norm-pivot[i])*factor, raw, abs_tol=1e-7):
                        raise ValueError(f"Physical bounds changed on {bone['name']}")
            name = f"{bone['name']}_mesh_{index+1}"
            if name in names:
                raise ValueError(f"Duplicate bone {name}")
            names.add(name)
            mesh = dict(uv=uv, origin=[round(value, 10) for value in box_origin], size=pixels)
            if grow:
                mesh["inflate"] = round(box_grow, 10)
            if cube.get("mirror"):
                mesh["mirror"] = True
            part = dict(name=name, parent=bone["name"], pivot=pivot, cubes=[mesh])
            if "rotation" in cube:
                part["rotation"] = cube["rotation"]
            additions.append(part)
            scales.append(dict(part=name, scale=[round(value, 10) for value in scale]))
        if "cubes" in bone:
            if kept:
                bone["cubes"] = kept
            else:
                del bone["cubes"]
    if additions:
        bones.extend(additions)
        for pose in poser["poses"].values():
            pose.setdefault("transformedParts", []).extend(scales)
    return len(additions)
