"""Emit bounded public-safe causal identifiers, never messages, paths or raw logs."""
import json
import re
import sys
from pathlib import Path

CLIENT_ACTIONS = frozenset({"CONNECT", "open_block", "select_pc", "button", "pasture_request", "preview_pokemon",
                            "inventory", "hover_egg", "move_egg", "resource_reload", "chat", "complete", "close", "world", "finish"})
PREFIXES = ("java.", "javax.", "dev.unyielding.", "com.cobblemon.", "net.minecraft.",
            "net.neoforged.", "org.spongepowered.", "org.gradle.")
PRODUCTION_PREFIXES = ("dev.unyielding.breeding.command.", "dev.unyielding.breeding.egg.")
IDENTIFIER = r"[A-Za-z_$][A-Za-z0-9_$]*"
QUALIFIED = rf"{IDENTIFIER}(?:\.{IDENTIFIER})+"
HEADER = re.compile(rf'^(?:(Caused by|Suppressed):\s*)?(?:Exception in thread\s+"[^"\r\n]*"\s+)?({QUALIFIED})(?=:|\s*$)')
ANSI = re.compile(r"\x1b\[[0-9;]*[A-Za-z]")


def known_stages():
    """Only stage literals compiled into this public fixture may leave the runner."""
    try:
        source = Path(__file__).with_name("ServerChecks.java").read_text()
    except OSError:
        return frozenset({"STARTUP"})
    stages = set(re.findall(r'(?:instant|ui|await)\("([a-z][a-z0-9_]{1,100})"', source))
    stages.update("command_rejects_" + name for name in re.findall(r'invalid\.put\("([a-z][a-z0-9_]{1,80})"', source))
    return frozenset(stages | {"STARTUP"})


SERVER_STAGES = known_stages()


def allowed_type(name):
    return (len(name) <= 240 and name.startswith(PREFIXES) and bool(re.fullmatch(QUALIFIED, name))
            and (name.endswith(("Exception", "Error")) or name.rsplit(".", 1)[-1] == "Throwable"))


def without_log_prefix(line):
    line = ANSI.sub("", line).lstrip()
    while line.startswith("[") and "]" in line[:500]:
        line = line[line.index("]") + 1:].lstrip()
    return line.removeprefix(":").lstrip()


def frame_identifier(line):
    line = without_log_prefix(line)
    if not line.startswith("at ") or "(" not in line:
        return None
    # ModLauncher prefixes are metadata; only the final qualified Java symbol is kept.
    symbol = line[3:line.index("(")].strip().split("/")[-1]
    if "." not in symbol:
        return None
    owner, method = symbol.rsplit(".", 1)
    if (len(owner) <= 220 and owner.startswith(PREFIXES) and re.fullmatch(QUALIFIED, owner)
            and re.fullmatch(rf"(?:{IDENTIFIER}|<init>|<clinit>)", method)):
        return {"class": owner, "method": method}
    return None


def exception_chains(text):
    """Keep bounded fatal/terminal chains plus the first actual breeding command/egg stack."""
    lines = text.splitlines()
    groups = []
    group = None
    node = None
    for index, raw in enumerate(lines):
        line = without_log_prefix(raw)
        header = HEADER.match(line)
        if header and allowed_type(header[2]):
            relation = header[1]
            if group is None or relation is None:
                if group is not None:
                    groups.append(group)
                context = "\n".join(lines[max(0, index - 6):index + 1])
                fatal = any(marker in context for marker in ("/FATAL", " FATAL ", "Exception in thread",
                            "Reported exception thrown", "Encountered an unexpected exception", "Unreported exception thrown",
                            "---- Minecraft Crash Report ----", "Description: "))
                group = {"nodes": [], "index": index, "fatal": fatal, "production": False}
            node = {"relation": "caused_by" if relation == "Caused by" else "suppressed" if relation == "Suppressed" else "exception",
                    "type": header[2], "frames": []}
            group["nodes"].append(node)
            continue
        if line.startswith("at ") and "(" in line:
            frame = frame_identifier(line)
            if frame and node is not None:
                production = frame["class"].startswith(PRODUCTION_PREFIXES)
                group["production"] |= production
                if frame not in node["frames"]:
                    if len(node["frames"]) < 6:
                        node["frames"].append(frame)
                    elif production and not any(item["class"].startswith(PRODUCTION_PREFIXES) for item in node["frames"]):
                        node["frames"][-1] = frame
            continue
        if line.startswith("...") or not line:
            continue
        if group is not None:
            groups.append(group)
            group = node = None
    if group is not None:
        groups.append(group)
    ranked = []
    for group in groups:
        nodes = group["nodes"]
        if not any(node["frames"] for node in nodes):
            continue
        signal = group["fatal"] or any(node["type"].endswith(("ReportedException", "MixinTransformerError", "MixinApplyError")) for node in nodes)
        score = int(signal) * 100 + min(len(nodes), 8) * 5 + sum(bool(n["frames"]) for n in nodes)
        ranked.append((score, group["index"], signal, nodes, group["production"]))
    ranked.sort(key=lambda item: (item[0], item[1]), reverse=True)
    selected = []
    selected_indices = set()
    seen = set()
    def bounded(fatal, nodes, production):
        kept = nodes if len(nodes) <= 6 else nodes[:2] + nodes[-4:]
        relevant = next((node for node in nodes if any(frame["class"].startswith(PRODUCTION_PREFIXES)
                                                      for frame in node["frames"])), None)
        if relevant is not None and relevant not in kept:
            kept[1] = relevant
        return {"fatal_context": bool(fatal), "production_context": production,
                "chain": kept, "chain_truncated": len(nodes) > 6}

    for score, index, fatal, nodes, production in ranked:
        signature = tuple(node["type"] for node in nodes)
        if signature in seen or (selected and not fatal):
            continue
        seen.add(signature)
        selected_indices.add(index)
        selected.append(bounded(fatal, nodes, production))
        if len(selected) == 2:
            break
    # A caught production failure can precede a later fixture assertion with the same
    # exception type. Preserve its first actual command/egg stack independently of rank.
    first_production = next((item for item in sorted(ranked, key=lambda item: item[1]) if item[4]), None)
    if first_production is not None and first_production[1] not in selected_indices:
        _, _, fatal, nodes, production = first_production
        selected.append(bounded(fatal, nodes, production))
    return selected


def last_case(text):
    matches = re.finditer(r"\bBREEDING_CASE (first|restart) ([a-z][a-z0-9_]{1,100})\s*$", text, re.M)
    result = None
    for match in matches:
        if match[2] in SERVER_STAGES:
            result = {"phase": match[1], "stage": match[2]}
    return result


def control_state(control):
    result = {}
    for filename, label in (("request.json", "requested_client_action"), ("ack.json", "last_completed_client_action")):
        try:
            value = json.loads((Path(control) / filename).read_text())
            if isinstance(value, dict) and value.get("action") in CLIENT_ACTIONS:
                result[label] = value["action"]
        except (OSError, ValueError, TypeError):
            pass
    return result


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
        if not isinstance(entry, dict):
            continue
        allowed_stages = SERVER_STAGES if entry.get("side") == "server" else CLIENT_ACTIONS
        if (entry.get("phase") in ("first", "restart") and entry.get("side") in ("server", "client")
                and entry.get("stage") in allowed_stages and entry.get("status") == "FAIL"):
            clean = {key: entry[key] for key in ("status", "phase", "side", "stage")}
            if re.fullmatch(r"[A-Z][A-Z0-9_]{0,100}", str(entry.get("check", ""))):
                clean["check"] = entry["check"]
            if allowed_type(str(entry.get("exception", ""))):
                clean["exception"] = entry["exception"]
            failures.append(clean)
    chains = exception_chains(text)
    types = list(dict.fromkeys(node["type"] for group in chains for node in group["chain"]))
    return {"compile_errors": errors[:20], "fixture_failures": failures[-4:], "exception_types": types,
            "exception_chains": chains, "last_breeding_case": last_case(text),
            "note": "Only bounded allowlisted Java type/method identifiers and fixture stage/action names; no messages, paths, configuration or player data."}


if __name__ == "__main__":
    print(json.dumps(summarize(Path(sys.argv[1]).read_text(errors="replace")), indent=2))
