"""Add only the independent breeding module to the frozen exact Teams skull repair."""
from __future__ import annotations

import argparse
import copy
import hashlib
import json
import zipfile
from pathlib import Path

BASE_SHA256 = "104dc67004a1d528b36a4a8e6b943e81e3c2929706ae6ff46a495fff8a27045a"
METADATA = "META-INF/neoforge.mods.toml"
ALLOWED_NEW_PREFIXES = ("dev/unyielding/breeding/", "assets/unyieldingbreeding/")
ALLOWED_NEW_FILES = {"unyielding-breeding.mixins.json"}


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("baseline", type=Path)
    parser.add_argument("module", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--receipt", type=Path, required=True)
    args = parser.parse_args()
    assert not args.output.exists(), "Refuse to overwrite an existing candidate"
    assert not args.receipt.exists(), "Refuse to overwrite an existing receipt"
    assert sha256(args.baseline.read_bytes()) == BASE_SHA256, "Frozen skull baseline mismatch"
    assert args.baseline.resolve() != args.output.resolve() != args.module.resolve()
    with zipfile.ZipFile(args.baseline) as base, zipfile.ZipFile(args.module) as module:
        assert len(base.namelist()) == len(set(base.namelist())), "Duplicate baseline entries"
        assert len(module.namelist()) == len(set(module.namelist())), "Duplicate module entries"
        additions = {}
        for name in module.namelist():
            if name.endswith("/") or name in {"META-INF/MANIFEST.MF", METADATA}:
                continue
            assert not name.startswith("/") and ".." not in Path(name).parts, name
            assert name.startswith(ALLOWED_NEW_PREFIXES) or name in ALLOWED_NEW_FILES, name
            assert name not in base.namelist(), "Module attempted to replace an existing entry: " + name
            assert "devtest" not in name.lower() and "fixture" not in name.lower(), name
            additions[name] = module.read(name)
        assert "dev/unyielding/breeding/BreedingMod.class" in additions
        assert "dev/unyielding/breeding/item/PokemonEggItem.class" in additions
        assert "unyielding-breeding.mixins.json" in additions
        fragment = module.read(METADATA)
        assert b'modId="unyieldingbreeding"' in fragment and b'version="1.2.3"' in fragment
        assert b"modLoader=" not in fragment, "Expected additive module metadata fragment"
        metadata = base.read(METADATA).rstrip() + b"\n\n" + fragment
        args.output.parent.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(args.output, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as out:
            for info in base.infolist():
                # writestr mutates ZipInfo offsets/CRC/size. Preserve the input
                # archive's index for the subsequent byte-for-byte comparison.
                out.writestr(copy.copy(info), metadata if info.filename == METADATA else base.read(info.filename))
            for name, data in sorted(additions.items()):
                info = zipfile.ZipInfo(name, (2026, 12, 10, 0, 0, 0))
                info.compress_type = zipfile.ZIP_DEFLATED
                info.external_attr = 0o100644 << 16
                out.writestr(info, data)
        with zipfile.ZipFile(args.output) as candidate:
            assert candidate.testzip() is None
            changed = [name for name in base.namelist() if base.read(name) != candidate.read(name)]
            assert changed == [METADATA], changed
            assert set(candidate.namelist()) - set(base.namelist()) == set(additions)
            unchanged = len(base.namelist()) - 1
    receipt = {
        "scope": "Separate independent native pasture breeding review module; frozen skull repair retained",
        "baseline_sha256": BASE_SHA256,
        "module_sha256": sha256(args.module.read_bytes()),
        "candidate_sha256": sha256(args.output.read_bytes()),
        "candidate_bytes": args.output.stat().st_size,
        "changed_existing_entries": changed,
        "unchanged_existing_entries": unchanged,
        "new_entries": {name: sha256(data) for name, data in sorted(additions.items())},
        "existing_java_classes_unchanged": True,
        "existing_cobblemon_assets_unchanged": True,
        "raid_classes_and_rules_unchanged": True,
        "cobbreeding_dependency_or_copied_assets": False,
    }
    args.receipt.parent.mkdir(parents=True, exist_ok=True)
    args.receipt.write_text(json.dumps(receipt, indent=2) + "\n")
    print(json.dumps({k: receipt[k] for k in ("candidate_sha256", "candidate_bytes", "unchanged_existing_entries")}))


if __name__ == "__main__":
    main()
