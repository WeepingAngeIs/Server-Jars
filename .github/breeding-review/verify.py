"""Validate the exact native gameplay receipts; screenshots still require visual review."""
from __future__ import annotations

import hashlib
import json
from pathlib import Path

from PIL import Image, ImageDraw, ImageStat
from prepare import BASE_SHA, DIST, EVIDENCE, digest


def read(path: Path):
    return json.loads(path.read_text())


def stable(summary):
    return {key: value for key, value in summary.items() if key not in ("remainingTicks", "state")}


def matched_hatch(selected, actual):
    assert actual["uuid"] == selected["pokemonId"]
    for key in ("species", "form", "nature", "gender", "ability", "shiny", "level"):
        assert actual[key] == selected[key], key
    assert actual["ivs"] == [selected[key] for key in ("hp", "attack", "defence", "specialAttack", "specialDefence", "speed")]
    assert actual["moves"], "Native hatch must preserve its actual saved moves"


def contact_sheet(name, cells):
    width, height = 640, 360
    header = 28
    columns = 2
    rows = (len(cells) + columns - 1) // columns
    sheet = Image.new("RGB", (columns * width, rows * (height + header)), "#182028")
    draw = ImageDraw.Draw(sheet)
    for index, (label, path) in enumerate(cells):
        x = index % columns * width
        y = index // columns * (height + header)
        draw.text((x + 10, y + 8), label, fill="white")
        with Image.open(path) as image:
            sheet.paste(image.convert("RGB").resize((width, height)), (x, y + header))
    sheet.save(EVIDENCE / name)


def main():
    inputs = read(EVIDENCE / "inputs.json")
    assembly = read(EVIDENCE / "assembly.json")
    candidate = DIST / "candidate/Unyielding-1.2.3.jar"
    assert inputs["base_sha256"] == assembly["baseline_sha256"] == BASE_SHA
    assert inputs["candidate_sha256"] == assembly["candidate_sha256"] == digest(candidate)
    assert assembly["existing_java_classes_unchanged"] and assembly["existing_cobblemon_assets_unchanged"]
    assert assembly["raid_classes_and_rules_unchanged"] and not assembly["cobbreeding_dependency_or_copied_assets"]
    assert assembly["changed_existing_entries"] == ["META-INF/neoforge.mods.toml"]
    assert inputs["fixture_timing"]["pair_ticks"] == 200 and inputs["fixture_timing"]["hatch_cycle_ticks"] == 40
    assert any(item["version_id"] == "yWmXD7GW" for item in inputs["dependencies"])
    phases = {}
    images = {}
    for phase in ("first", "restart"):
        root = EVIDENCE / phase
        server = read(root / "server.json")
        client = read(root / "client.json")
        lifecycle = read(root / "lifecycle.json")
        assert server["status"] == client["status"] == "PASS"
        assert server["phase"] == client["phase"] == lifecycle["phase"] == phase
        assert server["checks"] and all(check["status"] == "PASS" for check in server["checks"])
        assert client["native_dedicated_client"] and all(action["status"] == "PASS" for action in client["actions"])
        assert server["details"]["dedicated_server"] and server["details"]["actual_randomize_egg_ivs"]
        assert not server["details"]["breeding_addon"]
        for store in ("party", "pc"):
            backend = server["details"]["native_storage"][store]
            assert backend["matching_factories"] == 1
            assert backend["factory"] == "FileBackedPokemonStoreFactory" and backend["adapter"] == "NBTStoreAdapter"
        assert server["details"]["candidate_sha256"] == inputs["candidate_sha256"]
        assert lifecycle["client_exit"] == lifecycle["server_exit"] == 0
        assert lifecycle["native_world_save"] and lifecycle["world_lock_released"] and lifecycle["loopback_only"]
        listed = {entry["file"] for entry in client["captures"]}
        assert len(listed) == len(client["captures"])
        assert listed == {path.name for path in root.glob("*.png")}
        for entry in client["captures"]:
            path = root / entry["file"]
            assert path.name == entry["file"] and path.suffix == ".png"
            assert entry["toasts_cleared"]
            if entry["action"] in ("inventory", "hover_egg"):
                hover = entry["hover"]
                assert hover["hovered_slot_verified"] and hover["native_tooltip_rendered_this_frame"]
                assert hover["tooltip_components"] >= 6
                assert abs(hover["gui_x"] - hover["native_mouse_gui_x"]) < .01
                assert abs(hover["gui_y"] - hover["native_mouse_gui_y"]) < .01
            with Image.open(path) as image:
                image.load()
                assert image.format == "PNG" and image.size == (1280, 720)
                rgb = image.convert("RGB")
                assert any(high - low >= 16 for low, high in rgb.getextrema()), "Flat screenshot"
                assert max(ImageStat.Stat(rgb).stddev) > 2, "Noninformative screenshot"
            images[phase + "/" + path.name] = hashlib.sha256(path.read_bytes()).hexdigest()
        phases[phase] = {"server": server, "client": client}
    first_checks = {case["case"] for case in phases["first"]["server"]["checks"]}
    restart_checks = {case["case"] for case in phases["restart"]["server"]["checks"]}
    required_first = {
        "native_nbt_receipt_preflight",
        "legacy_uwu_generic_hatch_contract", "nonoperator_command_denied", "native_pasture_block_right_click",
        "invalid_zero_parent_rejected", "invalid_one_parent_rejected", "native_first_pc_parent_selection",
        "native_second_pc_parent_selection", "native_breed_button", "native_pause_button", "native_resume_button",
        "full_inventory_collect_refused", "isolated_ledger_progress_replay", "foreign_claim_pending_collect_denied", "restore_claim_access_control",
        "native_collect_real_inventory_egg", "pasture_native_inventory_tooltip", "egg_incubation_pauses_in_chest",
        "pasture_resource_reload", "pasture_tooltip_after_reload", "pasture_egg_natural_hatch",
        "pasture_hatched_payload_matches_tooltip", "operator_alias_normal_default_egg", "command_normal_native_tooltip",
        "native_child_saved_before_receipt_gap", "receipt_gap_journal_still_hatching", "operator_shiny_explicit_payload",
        "command_shiny_native_tooltip", "command_shiny_resource_reload", "persist_unhatched_and_interrupted_state",
    }
    required_restart = {
        "restarted_same_native_world", "interrupted_hatch_reconciles_once", "interrupted_child_identity_and_token_retired",
        "shiny_native_tooltip_after_restart", "duplicate_token_and_full_party_setup", "shiny_duplicate_tokens_hatch_once",
        "shiny_full_party_native_pc_delivery", "native_pc_shiny_hatch_preview", "native_pasture_reopens_after_restart",
    }
    assert required_first <= first_checks and required_restart <= restart_checks
    assert len([name for name in first_checks if name.startswith("command_rejects_")]) == 9
    assert len([name for name in first_checks if "completion" in name]) == 8
    first = phases["first"]["server"]["details"]
    restart = phases["restart"]["server"]["details"]
    assert first["pasture_to_hatch_and_preview_nonoperator"] is True
    assert first["synthetic_pasture_dry_placement"] is True
    nbt_probe = first["native_nbt_probe"]
    for key in ("native_writer_round_trip", "modified_utf_round_trip", "nested_duplicate_rejected",
                "truncated_compressed_rejected", "trailing_raw_rejected", "input_arrays_unchanged"):
        assert nbt_probe[key] is True, key
    assert nbt_probe["native_tag_types"] == 12 and nbt_probe["negative_cases"] == 3
    probe = first["ledger_progress_probe"]
    for key in ("authentic_ready_record_copied_read_only", "legacy_full_frames_replayed", "legacy_and_progress_replay_exact",
                "immutable_record_preserved", "identical_ready_issued_replayed_put_no_growth",
                "ready_predecessor_rejected_without_rewrite", "wrong_prior_rejected_without_rewrite", "live_record_unchanged"):
        assert probe[key] is True, key
    assert 0 < probe["new_progress_frame_bytes"] < probe["full_progress_frame_bytes"]
    assert probe["legacy_prefix_bytes"] + probe["new_progress_frame_bytes"] == probe["replayed_journal_bytes"]
    selected = first["saved_egg_payloads"]
    assert first["native_save_completed_before_hold"] and restart["receipt_gap_restart_reconciled"]
    assert [p["held_item"] for p in first["all_31_parents_with_native_held_items"]] == ["cobblemon:destiny_knot", "cobblemon:power_bracer"]
    assert all(p["ivs"] == [31] * 6 for p in first["all_31_parents_with_native_held_items"])
    assert all(0 <= value <= 31 for value in first["pasture_final_six_ivs"])
    for name in ("pasture", "normal"):
        matched_hatch(selected[name], first[name + "_hatched"])
        matched_hatch(selected[name], restart[name + "_hatched"])
    matched_hatch(selected["shiny"], restart["shiny_hatched"])
    assert selected["shiny"]["shiny"] is True and selected["normal"]["shiny"] is False
    assert [selected["shiny"][key] for key in ("hp", "attack", "defence", "specialAttack", "specialDefence", "speed")] == [0, 1, 7, 15, 23, 31]
    for phase in phases.values():
        for action in phase["client"]["actions"]:
            if action["action"] == "chat":
                assert action["chat_baseline_cleared"] is True
                assert action["native_enter_accepted"] and action["native_chat_closed_after_enter"]
                typed = action["native_command_input"]
                assert typed["matches_expected"] and not typed["actual_text_redacted"]
                assert typed["actual_text"] == typed["expected_synthetic_text"]
                assert typed["actual_length"] == typed["expected_length"] <= typed["native_max_length"]
            if action["action"] == "open_block":
                assert action["native_right_click"] and action["native_ray_target_confirmed"]
                assert 1 <= len(action["native_ray_observations"]) <= 12
                assert action["native_ray_observations"][-1]["requested_block_confirmed"]
            if "display" not in action:
                continue
            known = next(value for value in selected.values() if value["eggId"] == action["display"]["eggId"])
            assert stable(action["display"]) == known
            assert action["native_glint"] == known["shiny"]
            assert len(action["tooltip"]) >= 6
            assert action["hover"]["hovered_slot_verified"] and action["hover"]["native_tooltip_rendered_this_frame"]
    contact_sheet("native-pasture-flow.png", [
        ("Native pasture: empty PC selection", EVIDENCE / "first/pasture-empty.png"),
        ("Native pasture: two parents selected", EVIDENCE / "first/pasture-pair-selected.png"),
        ("Breed pair: production button", EVIDENCE / "first/pasture-breeding.png"),
        ("Foreign claim: production request refused", EVIDENCE / "first/pasture-claim-denied.png"),
        ("Real inventory egg and native tooltip", EVIDENCE / "first/pasture-egg-tooltip.png"),
        ("Same saved offspring in native PC UI", EVIDENCE / "first/pasture-egg-hatched.png"),
    ])
    contact_sheet("native-command-eggs.png", [
        ("Normal inventory egg: no shiny glint", EVIDENCE / "first/command-normal-egg-tooltip.png"),
        ("Normal saved child after restart reconciliation", EVIDENCE / "restart/command-normal-egg-hatched.png"),
        ("Shiny Alolan Vulpix: exact requested IVs", EVIDENCE / "first/command-shiny-egg-tooltip.png"),
        ("Same shiny egg after resource reload", EVIDENCE / "first/command-shiny-before-restart.png"),
        ("Same saved shiny egg after process restart", EVIDENCE / "restart/command-shiny-after-restart.png"),
        ("One shiny child in native PC after hatch", EVIDENCE / "restart/command-shiny-egg-hatched.png"),
    ])
    result = {
        "status": "PASS", "candidate_sha256": inputs["candidate_sha256"],
        "first_checks": len(first_checks), "restart_checks": len(restart_checks),
        "native_images": len(images), "image_sha256": images,
        "native_gameplay_structural_gate": True, "visual_review_required": True,
        "native_storage_format": "nbt", "isolated_journal_progress_gate": True,
        "native_nbt_structure_gate": True,
        "interruption_tested": "Successful native child save/readback held before journal acknowledgement, followed by normal owned process stop and restart",
        "power_loss_tested": False, "live_installation_tested": False,
        "scope": "Native dedicated/client pasture UI, inventory eggs, command input/completions, payload identity, OPAC refusal, resource reload and two restart boundaries",
    }
    (EVIDENCE / "validation.json").write_text(json.dumps(result, indent=2) + "\n")
    print(f"Validated {len(images)} actual client captures, native gameplay receipts, exact payloads and scoped restart recovery. Visual review remains required.")


if __name__ == "__main__":
    main()
