"""Boot the finished optical image in an offline VM without any fixed disk."""
import base64
import io
import json
import os
from pathlib import Path
import socket
import subprocess
import sys
import tempfile
import time
from PIL import Image, ImageChops

iso = Path("out/Stellar.iso").resolve(strict=True)
guest = Path("out").resolve()
accelerated = os.access("/dev/kvm", os.R_OK | os.W_OK)
wait = 195 if accelerated else 435

def evidence(label, image):
    image.save(guest / (label+".png"))
    # Small contact proof from the synthetic guest only. No host screenshots.
    buf=io.BytesIO()
    image.thumbnail((1280,900))
    image.save(buf,"JPEG",quality=83)
    data=base64.b64encode(buf.getvalue()).decode("ascii")
    for n in range(0,len(data),3200):
        print("STELLAR_FRAME",label,n,data[n:n+3200],flush=True)

def pixels(im,target):
    return sum(v for v,c in im.getcolors(im.width*im.height)
               if all(abs(a-b)<5 for a,b in zip(c,target)))

def visible(im):
    return pixels(im,(36,26,52))>23000 and pixels(im,(255,172,211))>4500

def sample():
    call("screendump",{"filename":str(tmp/"guest.ppm")})
    with Image.open(tmp/"guest.ppm") as source:
        return source.convert("RGB")

def call(cmd,params=None):
    msg={"execute":cmd,"arguments":params or {}}
    con.write(json.dumps(msg).encode()+b"\n")
    while True:
        reply=json.loads(con.readline())
        if "error" in reply:
            raise RuntimeError(reply["error"])
        if "return" in reply:return reply["return"]

def key(name):
    call("human-monitor-command",{"command-line":"sendkey "+name})

def change(before,after):
    a=before.resize((240,150))
    b=after.resize((240,150))
    return sum(max(c)>34 for c in ImageChops.difference(a,b).getdata())/(240*150)

def wait_for(test,seconds,reason):
    end=time.monotonic()+seconds
    while time.monotonic()<end:
        time.sleep(1.5)
        frame=sample()
        if test(frame):return frame
    raise RuntimeError(reason)

with tempfile.TemporaryDirectory() as folder:
    tmp=Path(folder)
    args=["qemu-system-x86_64","-machine","q35","-accel","kvm" if accelerated else "tcg",
          "-cpu","host" if accelerated else "max","-smp","2","-m","4096",
          "-vga","virtio","-cdrom",str(iso),"-boot","order=d","-display","none",
          "-nic","none","-no-reboot","-serial","file:"+str(tmp/"serial"),
          "-qmp","unix:"+str(tmp/"ctl")+",server=on,wait=off"]
    if "--uefi" in sys.argv:
        # Read-only combined firmware with fresh guest variables, never host NVRAM.
        firmware=tmp/"ovmf.fd"
        firmware.write_bytes(Path("/usr/share/OVMF/OVMF_VARS_4M.fd").read_bytes()
                             +Path("/usr/share/OVMF/OVMF_CODE_4M.fd").read_bytes())
        assert firmware.stat().st_size==4*1024*1024
        args.extend(["-bios",str(firmware)])
    print("Testing",iso.name, "UEFI" if "--uefi" in sys.argv else "BIOS",
          "KVM" if accelerated else "TCG",flush=True)
    t=time.monotonic()
    vm=subprocess.Popen(args,cwd=tmp)
    try:
        with socket.socket(socket.AF_UNIX,socket.SOCK_STREAM) as channel:
            channel.settimeout(20)
            for _ in range(100):
                if vm.poll() is not None:raise RuntimeError("QEMU exited before boot")
                if (tmp/"ctl").exists():break
                time.sleep(.1)
            channel.connect(str(tmp/"ctl"))
            con=channel.makefile("rwb",buffering=0)
            json.loads(con.readline())
            call("qmp_capabilities")
            blocks=call("query-block")
            assert [b["inserted"]["file"] for b in blocks if "inserted" in b]==[str(iso)]
            assert all(b["inserted"]["ro"] for b in blocks if "inserted" in b)
            print("PASS only read-only live optical media attached",flush=True)
            try:
                wait_for(visible,wait,"Desktop did not reach Stellar")
                print("PASS reached Stellar in %.1f s"%(time.monotonic()-t),flush=True)
                time.sleep(9 if accelerated else 27)
                night=sample()
                print("Screen",night.size,flush=True)
                evidence("UEFI" if "--uefi" in sys.argv else "Stellar",night.copy())
                if "--uefi" in sys.argv:
                    print("PASS UEFI live session",flush=True)
                    sys.exit(0)
                key("alt-b")
                day=wait_for(lambda im:visible(im) and change(night,im)>.23,42,"Wallpaper did not change")
                print("PASS switched to Blossom from keyboard",flush=True)
                time.sleep(2)
                key("alt-n")
                wait_for(lambda im:visible(im) and change(night,im)<.06,42,"Moonlight did not return")
                print("PASS restored Moonlight",flush=True)
                key("alt-f")
                files=wait_for(lambda im:change(night,im)>.12 and not visible(im),55,"Files did not open")
                time.sleep(3)
                evidence("Files",sample())
                print("PASS Files action changed the active window",flush=True)
                key("alt-f4")
                wait_for(visible,30,"Did not return from Files")
                key("esc")
                wait_for(lambda im:not visible(im),20,"Welcome could not close")
                time.sleep(1)
                evidence("Desktop",sample())
                print("PASS dismissed welcome and returned to desktop",flush=True)
            except Exception:
                print((tmp/"serial").read_text(errors="replace")[-1900:])
                evidence("Failure",sample())
                raise
    finally:
        vm.terminate()
        try:vm.wait(timeout=10)
        except subprocess.TimeoutExpired:
            vm.kill()
            vm.wait()
