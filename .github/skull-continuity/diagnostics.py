"""Print bounded type/identifier diagnostics, never raw runtime logs or messages."""
import json
import re
import sys
from pathlib import Path


def summarize(text: str) -> dict:
    errors = []
    for match in re.finditer(r"SkullCheck\.java:(\d+): error: (cannot find symbol|incompatible types|no suitable method found|method [A-Za-z_$][\w$]* cannot be applied)", text):
        entry = {"file": "SkullCheck.java", "line": int(match[1]), "category": match[2].split(":")[0]}
        following = text[match.end():match.end() + 500]
        symbol = re.search(r"symbol:\s+(class|variable|method)\s+([A-Za-z_$][\w$]*)", following)
        if symbol:
            entry.update({"symbol_kind": symbol[1], "symbol": symbol[2]})
        errors.append(entry)
    types = sorted(set(re.findall(r"\b((?:java|javax|net\.minecraft|net\.neoforged|com\.cobblemon|org\.gradle)(?:\.[A-Za-z_$][\w$]*)*(?:Exception|Error))\b", text)))[:12]
    fixture = []
    for line in text.splitlines():
        if "SKULL_CAPTURE_FAILURE " not in line:
            continue
        try:
            candidate = json.loads(line.split("SKULL_CAPTURE_FAILURE ", 1)[1])
        except json.JSONDecodeError:
            continue
        if (candidate.get("phase") in ("baseline", "candidate")
                and re.fullmatch(r"[A-Z_]{1,80}", candidate.get("stage", ""))):
            fixture.append({key: candidate[key] for key in ("phase", "stage", "captured_frames", "check") if key in candidate})
    return {"compile_errors": errors[:12], "exception_types": types, "fixture_checks": fixture[:2],
            "note": "No raw log lines, exception messages, paths, configuration, or player data are included."}


if __name__ == "__main__":
    print(json.dumps(summarize(Path(sys.argv[1]).read_text(errors="replace")), indent=2))
