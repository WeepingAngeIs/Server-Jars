"""Validate native captures and provenance, then create indexes for visual review."""
from __future__ import annotations

import argparse
import hashlib
import json
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
SPECIES = ("ponyta", "rapidash")
PRIMARY_VIEWS = ("front", "oblique", "left", "right")
EXTRA_VIEWS = ("top", "rear-left-oblique", "rear-right-oblique")
APPEARANCES = ("normal", "shiny")
CONTROLS = ("camera_x", "camera_y", "camera_z", "camera_yaw", "camera_pitch", "fov",
            "effective_scale", "form_base_scale", "native_pose")


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def filenames(views: tuple[str, ...]) -> set[str]:
    return {f"{species}-{appearance}-{view}-{reload}.png" for species in SPECIES
            for appearance in APPEARANCES for view in views for reload in ("initial", "reloaded")}


def read_receipt(folder: Path, complete: bool, inputs: dict) -> tuple[dict, dict | None]:
    receipt = json.loads((folder / "captured.json").read_text())
    supplementary = None
    if folder.name == "baseline" and complete and receipt["capture_count"] == 24:
        original = json.loads((folder / "prior-captured.json").read_text())
        assert original["phase"] == "baseline" and original["capture_count"] == 32
        assert {entry["file"] for entry in original["captures"]} == filenames(PRIMARY_VIEWS)
        assert {entry["file"] for entry in receipt["captures"]} == filenames(EXTRA_VIEWS)
        provenance = original["reused_from"]
        assert provenance == inputs["reused_baseline"]
        assert provenance["run_id"] == 48472515410 and provenance["baseline_sha256"] == inputs["baseline_sha256"]
        for name, digest in provenance["image_sha256"].items():
            assert sha256(folder / name) == digest, name
        for key in ("phase", "minecraft", "neoforge", "cobblemon", "java_major", "resource_reload_completed"):
            assert receipt[key] == original[key], key
        supplementary = receipt
        receipt = {**receipt, "capture_count": 56, "reused_capture_count": 32, "new_capture_count": 24,
                   "capture_set": "all_seven_baseline_views_with_prior_run_provenance", "reused_from": provenance,
                   "captures": original["captures"] + receipt["captures"]}
    elif folder.name == "baseline" and complete and receipt.get("reused_capture_count") == 32:
        assert receipt["reused_from"] == inputs["reused_baseline"]
        for name, digest in receipt["reused_from"]["image_sha256"].items():
            assert sha256(folder / name) == digest
    return receipt, supplementary


def contact_sheet(out: Path, species: str, appearance: str, views: tuple[str, ...], suffix: str) -> None:
    sheet = Image.new("RGB", (640 * len(views), 1164), (22, 25, 34))
    draw = ImageDraw.Draw(sheet)
    for row, (phase, reload, label) in enumerate((
        ("baseline", "initial", "Exact Teams baseline"),
        ("candidate", "initial", "Repair candidate"),
        ("candidate", "reloaded", "Candidate after resource reload"))):
        for col, view in enumerate(views):
            x, y = col * 640, row * 388
            draw.text((x + 12, y + 8), f"{species} {appearance} | {label} | {view}", fill=(240, 240, 245))
            with Image.open(out / phase / f"{species}-{appearance}-{view}-{reload}.png") as image:
                sheet.paste(image.convert("RGB").resize((640, 360), Image.Resampling.LANCZOS), (x, y + 28))
    sheet.save(out / f"comparison-{suffix}{species}-{appearance}.png")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--evidence-root", type=Path, default=ROOT / "dist/skull-continuity/receipts")
    parser.add_argument("--baseline-jar", type=Path, default=ROOT / "dist/skull-continuity/base/Unyielding-1.2.3.jar")
    parser.add_argument("--candidate-jar", type=Path, default=ROOT / "dist/skull-continuity/candidate/Unyielding-1.2.3.jar")
    parser.add_argument("--view-set", choices=("primary", "complete"), default="complete")
    args = parser.parse_args()
    out = args.evidence_root
    complete = args.view_set == "complete"
    views = PRIMARY_VIEWS + EXTRA_VIEWS if complete else PRIMARY_VIEWS
    inputs = json.loads((out / "inputs.json").read_text())
    assert sha256(args.baseline_jar) == inputs["baseline_sha256"]
    assert sha256(args.candidate_jar) == inputs["candidate_sha256"]
    expected = filenames(views)
    manifest = {"status": "capture_matrix_validated_visual_review_required", "visual_coverage_pass": False,
                "meaning": "Images decode and are nonflat, camera controls match, and live selected resource hashes match the exact JARs. Skull and horn continuity require visual inspection.",
                "baseline_sha256": inputs["baseline_sha256"], "candidate_sha256": inputs["candidate_sha256"],
                "views": views, "phases": {}}
    by_phase = {}
    merged_receipt = None
    supplementary_receipt = None
    for phase, jar in (("baseline", args.baseline_jar), ("candidate", args.candidate_jar)):
        folder = out / phase
        receipt, supplementary = read_receipt(folder, complete, inputs)
        if supplementary is not None:
            merged_receipt, supplementary_receipt = receipt, supplementary
        assert receipt["phase"] == phase
        assert receipt["minecraft"] == "1.21.1" and receipt["neoforge"] == "21.1.249"
        assert receipt["cobblemon"].startswith("1.8.4") and receipt["java_major"] == 21
        assert receipt["resource_reload_completed"] and receipt["capture_count"] == len(expected)
        entries = {entry["file"]: entry for entry in receipt["captures"]}
        assert len(entries) == len(receipt["captures"]) == len(expected) and set(entries) == expected
        hashes = {}
        color_counts = {}
        with zipfile.ZipFile(jar) as archive:
            jar_hashes = {name: hashlib.sha256(archive.read(name)).hexdigest() for name in archive.namelist() if name.startswith("assets/cobblemon/")}
        for name, entry in entries.items():
            path = folder / name
            with Image.open(path) as image:
                image.load()
                assert image.size == (1280, 720), (name, image.size)
                rgb = image.convert("RGB")
                assert any(low < high for low, high in rgb.getextrema()), (name, "flat frame")
                color_counts[name] = len(rgb.getcolors(rgb.width * rgb.height))
            assert entry["resolved_model"] == f"cobblemon:{entry['species']}_emo.geo"
            assert entry["resolved_poser"] == f"cobblemon:{entry['species']}_emo"
            assert "emo" in entry["native_aspects"]
            assert ("shiny" in entry["native_aspects"]) == entry["shiny"]
            assert entry["renderer"] == "com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer"
            assert entry["native_pose"] == "standing", (name, entry["native_pose"])
            assert len(entry["selected_resources"]) == 5
            for resource in entry["selected_resources"]:
                namespace, resource_path = resource["resource"].split(":", 1)
                assert namespace == "cobblemon" and ".." not in Path(resource_path).parts
                assert resource["sha256"] == jar_hashes["assets/cobblemon/" + resource_path], (name, resource["resource"])
            hashes[name] = sha256(path)
        by_phase[phase] = entries
        manifest["phases"][phase] = {"images": len(entries), "reused_images": receipt.get("reused_capture_count", 0),
                                      "image_sha256": hashes, "unique_rgb_colors": color_counts}
    for name, baseline in by_phase["baseline"].items():
        candidate = by_phase["candidate"][name]
        for key in CONTROLS:
            assert baseline[key] == candidate[key], (name, key, baseline[key], candidate[key])
    for phase, entries in by_phase.items():
        for name, initial in entries.items():
            if not name.endswith("-initial.png"):
                continue
            reloaded = entries[name.replace("-initial.png", "-reloaded.png")]
            for key in (*CONTROLS, "resolved_model", "resolved_poser", "resolved_texture", "native_layers", "selected_resources"):
                assert initial[key] == reloaded[key], (phase, name, key)
    for species in SPECIES:
        for appearance in APPEARANCES:
            contact_sheet(out, species, appearance, PRIMARY_VIEWS, "")
            if complete:
                contact_sheet(out, species, appearance, EXTRA_VIEWS, "extra-")
    if merged_receipt is not None:
        (out / "baseline/supplemental-captured.json").write_text(json.dumps(supplementary_receipt, indent=2) + "\n")
        (out / "baseline/captured.json").write_text(json.dumps(merged_receipt, indent=2) + "\n")
    manifest["total_images"] = len(expected) * 2
    manifest["reused_baseline_images"] = 32 if complete else 0
    manifest["new_images_in_run"] = len(expected) * 2 - (32 if complete else 0)
    (out / "capture-validation.json").write_text(json.dumps(manifest, indent=2) + "\n")
    print(f"Validated {len(expected) * 2} native world captures and exact matched controls; visual repair review remains required.")


if __name__ == "__main__":
    main()
