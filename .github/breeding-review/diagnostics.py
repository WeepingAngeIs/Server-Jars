"""Emit bounded public-safe failure identifiers, never raw runtime logs/configuration."""
import json
import re
import sys
from pathlib import Path


def summarize(text: str) -> dict:
    errors = []
    pattern = r"([A-Za-z_$][\w$]*\.java):(\d+): error: ([^\r\n]{1,160})"
    for match in re.finditer(pattern, text):
        following = text[match.end():match.end() + 600]
        category = next((item for item in ("cannot find symbol", "incompatible types", "no suitable method found",
                                           "does not override", "cannot be applied", "has private access",
                                           "package", "is not abstract", "unreported exception")
                         if item in match[3]), "compile_error")
        entry = {"file": match[1], "line": int(match[2]), "category": category}
        symbol = re.search(r"symbol:\s+(class|variable|method)\s+([A-Za-z_$][\w$]*)", following)
        if symbol:
            entry.update({"symbol_kind": symbol[1], "symbol": symbol[2]})
        errors.append(entry)
    failures = []
    for line in text.splitlines():
        if "BREEDING_REVIEW_FAILURE " not in line:
            continue
        try:
            entry = json.loads(line.split("BREEDING_REVIEW_FAILURE ", 1)[1])
        except json.JSONDecodeError:
            continue
        if (entry.get("phase") in ("first", "restart") and entry.get("side") in ("server", "client")
                and re.fullmatch(r"[A-Za-z0-9_-]{1,100}", entry.get("stage", ""))):
            failures.append({key: entry[key] for key in ("status", "phase", "side", "stage", "check", "exception")})
    types = sorted(set(re.findall(r"\b((?:java|javax|net\.minecraft|net\.neoforged|com\.cobblemon|org\.gradle)(?:\.[A-Za-z_$][\w$]*)*(?:Exception|Error))\b", text)))[:12]
    return {"compile_errors": errors[:20], "fixture_failures": failures[:4], "exception_types": types,
            "note": "No raw log lines, exception messages, paths, configuration or player data included."}


if __name__ == "__main__":
    print(json.dumps(summarize(Path(sys.argv[1]).read_text(errors="replace")), indent=2))
