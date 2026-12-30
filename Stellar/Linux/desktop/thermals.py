"""Read exported hardware channels only, on request. No fan or power controls."""
from pathlib import Path
import re


def text(path):
    try:
        return path.read_text(encoding="ascii").strip()[:60]
    except (OSError, UnicodeError):
        return ""


def number(path, lo, hi):
    try:
        value = int(text(path))
        return value if lo <= value <= hi else None
    except ValueError:
        return None


def temperature(path):
    return number(path, 1000, 150000)


def scan(root=Path("/sys/class")):
    """Return (stable key, name, value, unit). Never infer CPU from ACPI zones."""
    rows = []
    counts = {}
    def add(key, name, value, unit="°C"):
        counts[name] = counts.get(name, 0) + 1
        n = counts[name]
        rows.append((str(key), name if n == 1 else f"{name} {n}", value, unit))

    for d in sorted((root/"hwmon").glob("hwmon*")):
        driver = text(d/"name")
        if not driver:
            continue
        prefix = str(d.resolve()) + ":" + driver
        cores = []
        cpu = []
        for p in sorted(d.glob("temp[0-9]*_input")):
            stem = p.name[:-6]
            if (text(d/(stem+"_fault")) == "1" or text(d/(stem+"_enable")) == "0"):
                continue
            val = temperature(p)
            if val is None:
                continue
            label = text(d/(stem+"_label"))
            key = prefix + stem
            degrees = val / 1000
            if driver == "coretemp":
                if label.startswith("Package id "):
                    cpu.append((key, "CPU package", degrees))
                elif re.fullmatch(r"Core \d+", label):
                    cores.append(degrees)
            elif driver in ("k10temp", "zenpower"):
                if label in ("Tdie", "Tctl"):
                    cpu.append((key, "CPU "+label, degrees))
                elif label.startswith("Tccd"):
                    cores.append(degrees)
            elif driver in ("amdgpu", "radeon", "nouveau", "nvidia", "i915", "xe"):
                add(key, "GPU "+(label or driver), degrees)
            elif driver == "nvme":
                if label in ("Composite", ""):
                    add(key, "SSD · NVMe", degrees)
            elif driver.startswith(("dell", "alienware")) and label.lower() in ("cpu","gpu"):
                add(key, label.upper()+" · firmware", degrees)
            elif driver in ("acpitz", "pch_cannonlake", "pch_tigerlake", "pch_skylake", "iwlwifi_1"):
                add(key, "ACPI zone" if driver == "acpitz" else driver.split("_")[0].upper(), degrees)
        for entry in cpu:
            add(*entry)
        if cores:
            add(prefix+":hottest", "CPU hottest core" if driver=="coretemp" else "CPU hottest CCD", max(cores))
        for p in sorted(d.glob("fan[0-9]*_input")):
            stem = p.name[:-6]
            rpm = number(p, 0, 50000)
            if rpm is not None and text(d/(stem+"_fault")) != "1":
                label = text(d/(stem+"_label")) or driver
                add(prefix+stem, "Fan · "+label, rpm, "RPM")
        if driver == "amdgpu":
            busy = number(d/"device"/"gpu_busy_percent", 0, 100)
            if busy is not None:
                add(prefix+":busy", "GPU load", busy, "%")
            vram = number(d/"device"/"mem_info_vram_used", 0, 2**44)
            if vram is not None:
                add(prefix+":used", "VRAM used", vram/2**30, "GiB")
    if not any(n.startswith("CPU") for _, n, *_ in rows):
        for zone in sorted((root/"thermal").glob("thermal_zone*")):
            if text(zone/"type") in ("x86_pkg_temp","cpu-thermal","cpu_thermal"):
                t = temperature(zone/"temp")
                if t is not None:
                    add(zone, "CPU · thermal zone", t/1000)
    for path in sorted((root/"power_supply").glob("*")):
        if text(path/"type") == "Battery":
            val = number(path/"temp", 1, 1000)
            if val is not None:
                add(path, "Battery", val/10)
    return sorted(rows,key=lambda row: next((i for i,k in enumerate(("CPU","GPU","VRAM","SSD","Fan"))
                                               if row[1].startswith(k)),5))


def fmt(value,unit,imperial):
    if unit == "°C" and imperial:
        value,unit = value*1.8+32,"°F"
    return (f"{value:.1f}" if unit in ("°F","°C","GiB") else f"{value:.0f}")+" "+unit


def delta(value,baseline,unit,imperial):
    """Temperature differences have a scale factor but no Fahrenheit offset."""
    if baseline is None:
        return "—"
    diff=value-baseline
    if unit=="°C" and imperial:
        diff,unit=diff*1.8,"°F"
    if unit=="%":
        unit="pp"
    precision=1 if unit in ("°F","°C","GiB") else 0
    shown=round(diff,precision)
    sign="+" if shown>0 else ""
    return f"{sign}{shown or 0:.{precision}f} {unit}"


def update(rows,peaks):
    # A disappeared sensor must not leave an old value on the screen.
    return {key:max(v,peaks.get(key,v)) for key,_,v,_ in rows}
