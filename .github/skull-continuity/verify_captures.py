"""Validate the capture matrix and assemble labelled comparisons; no visual repair pass is inferred."""
from __future__ import annotations

import hashlib
import json
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "dist/skull-continuity/receipts"
SPECIES = ("ponyta", "rapidash")
VIEWS = ("front", "oblique", "left", "right")
APPEARANCES = ("normal", "shiny")


def main() -> None:
    manifest = {"status": "capture_matrix_validated_visual_review_required", "visual_coverage_pass": False,
                "meaning": "All images exist, decode, and have native resolver receipts. Skull continuity must be inspected in the direct captures.",
                "phases": {}}
    by_phase = {}
    for phase in ("baseline", "candidate"):
        folder = OUT / phase
        receipt = json.loads((folder / "captured.json").read_text())
        assert receipt["phase"] == phase
        assert receipt["minecraft"] == "1.21.1" and receipt["neoforge"] == "21.1.249"
        assert receipt["cobblemon"].startswith("1.8.4") and receipt["java_major"] == 21
        assert receipt["resource_reload_completed"] and receipt["capture_count"] == 32
        expected = {f"{s}-{a}-{v}-{r}.png" for s in SPECIES for a in APPEARANCES for v in VIEWS for r in ("initial", "reloaded")}
        entries = {entry["file"]: entry for entry in receipt["captures"]}
        assert len(entries) == len(receipt["captures"]) == 32 and set(entries) == expected
        hashes = {}
        jar = ROOT / "dist/skull-continuity" / ("base" if phase == "baseline" else "candidate") / "Unyielding-1.2.3.jar"
        with zipfile.ZipFile(jar) as archive:
            jar_hashes = {name: hashlib.sha256(archive.read(name)).hexdigest() for name in archive.namelist() if name.startswith("assets/cobblemon/")}
        for name, entry in entries.items():
            path = folder / name
            with Image.open(path) as image:
                image.load()
                assert image.size == (1280, 720), (name, image.size)
                colors = image.convert("RGB").getcolors(image.width * image.height)
                assert colors is not None and len(colors) > 100, name
            assert entry["resolved_model"] == f"cobblemon:{entry['species']}_emo.geo"
            assert entry["resolved_poser"] == f"cobblemon:{entry['species']}_emo"
            assert "emo" in entry["native_aspects"]
            assert ("shiny" in entry["native_aspects"]) == entry["shiny"]
            assert entry["renderer"] == "com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer"
            assert entry["native_pose"] == "standing", (name, entry["native_pose"])
            for resource in entry["selected_resources"]:
                namespace, resource_path = resource["resource"].split(":", 1)
                assert namespace == "cobblemon" and ".." not in Path(resource_path).parts
                assert resource["sha256"] == jar_hashes["assets/cobblemon/" + resource_path], (name, resource["resource"])
            hashes[name] = hashlib.sha256(path.read_bytes()).hexdigest()
        by_phase[phase] = entries
        manifest["phases"][phase] = {"images": len(entries), "image_sha256": hashes}
    controls = ("camera_x", "camera_y", "camera_z", "camera_yaw", "camera_pitch", "fov", "effective_scale", "form_base_scale", "native_pose")
    for name, baseline in by_phase["baseline"].items():
        candidate = by_phase["candidate"][name]
        for key in controls:
            assert baseline[key] == candidate[key], (name, key, baseline[key], candidate[key])
    for phase, entries in by_phase.items():
        for name, initial in entries.items():
            if not name.endswith("-initial.png"):
                continue
            reloaded = entries[name.replace("-initial.png", "-reloaded.png")]
            for key in (*controls, "resolved_model", "resolved_poser", "resolved_texture", "native_layers", "selected_resources"):
                assert initial[key] == reloaded[key], (phase, name, key)
    for species in SPECIES:
        for appearance in APPEARANCES:
            # A contact sheet is an index. Original full-resolution screenshots remain beside it.
            sheet = Image.new("RGB", (2560, 1164), (22, 25, 34))
            draw = ImageDraw.Draw(sheet)
            for row, (phase, reload, label) in enumerate((
                ("baseline", "initial", "Exact Teams baseline"),
                ("candidate", "initial", "Skull repair candidate"),
                ("candidate", "reloaded", "Candidate after resource reload"))):
                for col, view in enumerate(VIEWS):
                    x, y = col * 640, row * 388
                    draw.text((x + 12, y + 8), f"{species} {appearance} | {label} | {view}", fill=(240, 240, 245))
                    with Image.open(OUT / phase / f"{species}-{appearance}-{view}-{reload}.png") as image:
                        sheet.paste(image.convert("RGB").resize((640, 360), Image.Resampling.LANCZOS), (x, y + 28))
            sheet.save(OUT / f"comparison-{species}-{appearance}.png")
    (OUT / "capture-validation.json").write_text(json.dumps(manifest, indent=2) + "\n")
    print("Validated 64 native world captures and exact matched camera settings. Visual repair review remains required.")


if __name__ == "__main__":
    main()
