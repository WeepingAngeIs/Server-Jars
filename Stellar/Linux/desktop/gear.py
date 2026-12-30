"""Point-in-time desktop settings. No capture stream, state changes or device scan."""
import math
import os
from pathlib import Path
import re
import shutil
import subprocess

UNKNOWN="Unavailable"

def volume(output):
    match=re.fullmatch(r"Volume:\s*(\d{1,3}(?:\.\d{1,6})?)(?:\s+(\[MUTED\]))?",output.strip())
    if not match:
        return UNKNOWN
    ratio=float(match[1])
    percent=round(ratio*100)
    if match[2]:
        return f"Muted · {percent}%"
    return "<1%" if ratio and not percent else f"{percent}%"

def wpctl(op,endpoint):
    if endpoint not in ("@DEFAULT_AUDIO_SINK@","@DEFAULT_AUDIO_SOURCE@") or op not in ("get-volume","inspect"):
        raise ValueError("Unsupported audio request")
    try:
        result=subprocess.run(["/usr/bin/wpctl",op,endpoint],timeout=1.5,check=True,
                              env={**os.environ,"LC_ALL":"C"},stdin=subprocess.DEVNULL,
                              stdout=subprocess.PIPE,stderr=subprocess.DEVNULL)
        return result.stdout.decode("utf-8","replace")
    except (OSError,subprocess.SubprocessError):
        return ""

def audio(endpoint,names):
    value=volume(wpctl("get-volume",endpoint))
    if not names or value==UNKNOWN:
        return value,""
    info=wpctl("inspect",endpoint)
    description=re.search(r'^\s*\*?\s*node\.description\s*=\s*"([^"\r\n]+)"',info,re.M)
    name=" ".join(description[1].split())[:96] if description else "Name unavailable"
    return value,name

def capacity(free,total):
    if not 0<=free<=total or total<=0:
        return UNKNOWN
    return f"{free/2**30:.1f} of {total/2**30:.1f} GiB"

def available(info):
    data=dict(re.findall(r"^(MemTotal|MemAvailable):\s+(\d+)\s+kB$",info,re.M))
    if len(data)!=2:
        return UNKNOWN
    return capacity(int(data["MemAvailable"])*1024,int(data["MemTotal"])*1024)

def display(width,height,rate):
    if min(width,height)<=0:
        return UNKNOWN
    hz=f"{rate:.2f}".rstrip("0").rstrip(".")+" Hz" if math.isfinite(rate) and rate>1 else "Rate unknown"
    return f"{width} × {height}   ·   {hz}"

def snapshot(names):
    output=audio("@DEFAULT_AUDIO_SINK@",names)
    mic=audio("@DEFAULT_AUDIO_SOURCE@",names)
    try:
        memory=available(Path("/proc/meminfo").read_text(encoding="ascii"))
    except (OSError,ValueError):
        memory=UNKNOWN
    try:
        usage=shutil.disk_usage(Path.home())
        space=capacity(usage.free,usage.total)
    except (OSError,RuntimeError):
        space=UNKNOWN
    return output,mic,(memory,""),(space,"")
