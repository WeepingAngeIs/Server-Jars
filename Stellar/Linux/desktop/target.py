#!/usr/bin/python3 -I
"""Optional Intel TCC control. No automatic writes, model guesses or raw registers."""
from pathlib import Path
from typing import NamedTuple
import os
import re
import sys

STATE = Path("/run/stellar-thermal-original")
ROOT = Path("/sys/class")

class Target(NamedTuple):
    path: Path
    tj: int
    offset: int
    ceiling: int

    @property
    def current(self):
        return self.tj - self.offset


def probe(root=ROOT):
    candidates = []
    for d in (root/"thermal").glob("cooling_device*"):
        try:
            if (d/"type").read_text().strip() == "TCC Offset":
                candidates.append(d)
        except OSError:
            continue
    if len(candidates)>1:
        return None
    try:
        if candidates:
            dev=candidates[0]
            control=dev/"cur_state"
            limit=int((dev/"max_state").read_text())
        else:
            # Some distributions provide the processor thermal PCI interface
            # instead. Only use devices bound to Intel's driver. The kernel
            # enforces the hardware range and checks the firmware lock on write.
            driver=root.parent/"bus"/"pci"/"drivers"/"proc_thermal_pci"
            paths=[d/"tcc_offset_degree_celsius" for d in driver.glob("*")
                   if re.fullmatch(r"[0-9a-f]{4}:[0-9a-f]{2}:[0-9a-f]{2}\.[0-7]",d.name)
                   and (d/"vendor").read_text().strip()=="0x8086"
                   and (d/"tcc_offset_degree_celsius").is_file()]
            if len(paths)!=1:
                return None
            control=paths[0]
            limit=25
        packages=[]
        for d in (root/"hwmon").glob("hwmon*"):
            if (d/"name").read_text().strip() != "coretemp":
                continue
            for label in d.glob("temp*_label"):
                if label.read_text().strip().startswith("Package id "):
                    packages.append(label)
        if len(packages)!=1:
            return None
        prefix=str(packages[0])[:-5]
        fault=Path(prefix+"fault")
        if fault.exists() and fault.read_text().strip()!="0":
            return None
        tj=int(Path(prefix+"crit").read_text())
        measured=int(Path(prefix+"input").read_text())
        if tj%1000 or not 85000<=tj<=110000 or not 1000<=measured<=150000:
            return None
        tj//=1000
        offset=int(control.read_text())
        if not 0<=offset<=limit<=127:
            return None
        return Target(control, tj, offset, min(limit,25,tj-70))
    except (OSError,ValueError):
        return None


def previous(device,state=STATE):
    try:
        name,tj,offset,active=state.read_text().split()
        if name==device.path.parent.name and int(tj)==device.tj and int(active)==device.offset:
            if 0<=int(offset)<device.offset<=device.ceiling:
                return int(offset)
    except (OSError,ValueError):
        pass
    return None


def change(op,seen,target,root=ROOT,state=STATE):
    # Re-discover the fixed kernel interface here. Never accept a path from the UI.
    device=probe(root)
    if not device or device.current!=seen:
        raise ValueError("Thermal target changed or unavailable")
    old=previous(device,state)
    if op=="restore":
        if old is None or target!=device.tj-old:
            raise ValueError("No matching original setting")
        wanted=old
    elif op=="apply":
        wanted=device.tj-target
        if not device.offset<wanted<=device.ceiling:
            raise ValueError("Only a lower supported activation temperature is allowed")
    else:
        raise ValueError("Unknown action")
    # Keep the original until restoration. Never overwrite a competing change.
    tmp=state.with_suffix(".pending")
    handle=tmp.open("x")
    try:
        with handle:
            original=device.offset if old is None else old
            handle.write(f"{device.path.parent.name} {device.tj} {original} {wanted}\n")
        tmp.chmod(0o644)
        if probe(root)!=device:
            raise ValueError("Setting changed")
        with device.path.open("w") as handle:
            handle.write(f"{wanted}\n")
        # Keep undo data even if the sensor becomes unreadable after a write.
        if op=="apply":
            tmp.replace(state)
        check=probe(root)
        if not check or check.offset!=wanted or check.tj!=device.tj or check.path!=device.path:
            raise ValueError("Read-back failed")
        if op=="restore":
            state.unlink()
    finally:
        tmp.unlink(missing_ok=True)


if __name__=="__main__":
    if len(sys.argv)!=4 or os.geteuid()!=0:
        sys.exit(2)
    try:
        change(sys.argv[1],int(sys.argv[2]),int(sys.argv[3]))
    except (ValueError,OSError):
        sys.exit(3)
