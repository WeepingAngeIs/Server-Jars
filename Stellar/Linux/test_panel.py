"""Run via stdin as an unprivileged user with an ephemeral /tmp, never in the ISO."""
import base64
from pathlib import Path
from threading import Event
import tempfile
import time
from unittest.mock import patch
from PyQt6.QtCore import QProcess, QTimer
from PyQt6.QtWidgets import QApplication, QWidget, QMessageBox
import heat
import target
import thermals
from welcome import style

app=QApplication([])
parent=QWidget()
parent.setStyleSheet(style)
requests=[]

def wait():
    until=time.monotonic()+5
    while time.monotonic()<until:
        app.processEvents()
        if not panel.reading and not panel.writing:
            app.processEvents()
            return
        time.sleep(.01)
    raise AssertionError("Panel never settled")

class FakeProcess(QProcess):
    def start(self,program,args):
        assert program=="/usr/bin/pkexec"
        assert len(args)==4 and args[0]=="/usr/share/stellar/target.py"
        requests.append(args[1:])
        target.change(args[1],int(args[2]),int(args[3]),root,state)
        QTimer.singleShot(0,lambda:panel.finished_write(0))

with tempfile.TemporaryDirectory() as tmp:
    root=Path(tmp)/"class"
    state=root/"state"

    def put(folder,**entries):
        d=root/folder
        d.mkdir(parents=True,exist_ok=True)
        for key,value in entries.items():
            (d/key).write_text(str(value))

    put("hwmon/hwmon0",name="coretemp",temp1_label="Package id 0",temp1_input=67000,
        temp1_crit=105000,temp2_label="Core 2",temp2_input=65000)
    put("hwmon/hwmon1",name="amdgpu",temp1_label="edge",temp1_input=63000,fan1_input=2300)
    put("hwmon/hwmon2",name="nvme",temp1_label="Composite",temp1_input=44000)
    put("../bus/pci/drivers/proc_thermal_pci/0000:00:00.1",vendor="0x8086",tcc_offset_degree_celsius=5)
    original_scan=thermals.scan
    original_probe=target.probe
    original_previous=target.previous
    # Redirect even the worker thread and verification reads to this fixture.
    with (patch.object(heat,"QProcess",FakeProcess),
          patch.object(thermals,"scan",lambda:original_scan(root)),
          patch.object(target,"probe",lambda r=root:original_probe(r)),
          patch.object(target,"previous",lambda d,s=state:original_previous(d,s))):
        panel=heat.Temperatures(parent)
        panel.show()
        wait()
        assert panel.pick.minimum()==80 and panel.pick.maximum()==99
        assert panel.apply.isEnabled() and not panel.undo.isEnabled()
        panel.pick.setValue(80)
        assert "176.0" in panel.fahrenheit.text()
        panel.units.click()
        assert panel.table.item(0,1).text()=="152.6 °F"
        panel.pin.click()
        assert not panel.table.isColumnHidden(3)
        put("hwmon/hwmon0",temp1_input=62000,temp2_input=61000)
        put("hwmon/hwmon1",temp1_input=67000,fan1_input=2500)
        panel.refresh.click()
        wait()
        assert panel.table.item(0,3).text()=="-9.0 °F"
        assert "Peak at " in panel.table.item(0,2).toolTip()
        panel.units.click()
        assert panel.table.item(0,3).text()=="-5.0 °C"
        panel.status.setText("SIMULATED HARDWARE   ·   Changes since pinned sample")
        app.processEvents()
        path=root/"panel.jpg"
        assert panel.grab().save(str(path),"JPEG",91)
        data=base64.b64encode(path.read_bytes()).decode("ascii")
        for i in range(0,len(data),3200):
            print("STELLAR_FRAME Simulated",i,data[i:i+3200],flush=True)
        panel.reset()
        assert panel.table.item(0,2).text()=="62.0 °C" and panel.table.item(0,3).text()=="-5.0 °C"
        put("hwmon/hwmon0",temp1_fault=1)
        panel.refresh.click()
        wait()
        put("hwmon/hwmon0",temp1_fault=0)
        panel.refresh.click()
        wait()
        assert panel.table.item(0,3).text()=="—"
        assert panel.table.item(0,2).text()=="62.0 °C"
        panel.pin.click()
        assert not panel.baseline and panel.table.isColumnHidden(3)
        print("PASS Qt pinned sample, true Fahrenheit change, reset, lost sensor and unpin")
        panel.pick.setValue(80)
        with patch.object(QMessageBox,"question",return_value=QMessageBox.StandardButton.No):
            panel.apply.click()
        assert not requests and target.probe().current==100
        with patch.object(QMessageBox,"question",return_value=QMessageBox.StandardButton.Yes):
            panel.apply.click()
            wait()
            assert requests==[["apply","100","80"]]
            assert panel.undo.isEnabled() and not panel.apply.isEnabled()
            assert target.probe().current==80
            panel.undo.click()
            wait()
            assert requests[-1]==["restore","80","100"]
            assert target.probe().current==100 and not panel.undo.isEnabled()
        # Delay a response until the panel has closed and reopened. Only the
        # follow-up scan may populate the new panel, including its peaks.
        gate=Event()
        calls=[]
        def delayed_scan():
            calls.append(1)
            if len(calls)==1:
                gate.wait(2)
                return [("stale","CPU package",99,"°C")]
            return original_scan(root)
        panel.pin.click()
        with patch.object(thermals,"scan",delayed_scan):
            panel.refresh.click()
            panel.close()
            panel.show()
            gate.set()
            wait()
        assert len(calls)==2 and not panel.baseline and "stale" not in panel.peaks
        assert panel.table.item(0,1).text()=="62.0 °C"
        print("PASS delayed sample discarded on close and immediate reopen")
        panel.live.click()
        panel.close()
        assert not panel.timer.isActive() and not panel.peaks
        print("PASS simulated Qt target range, conversion, cancel, apply, read-back, restore and close")

import gear
from gear_dialog import GearCheck

def wait_gear():
    until=time.monotonic()+5
    while time.monotonic()<until:
        app.processEvents()
        if not check.busy:
            return
        time.sleep(.01)
    raise AssertionError("Gear check timed out")

def example(reveal):
    return (("70%","Test <headphones>" if reveal else ""),("Muted · 45%",""),
            ("6 of 8 GiB",""),("1 of 2 GiB",""))

with patch.object(gear,"snapshot",side_effect=example) as read:
    check=GearCheck(parent)
    assert read.call_count==0
    check.show()
    wait_gear()
    assert read.call_count==1 and check.cards[1][0].objectName()=="muted"
    assert check.cards[0][1].isHidden()
    check.names.click()
    wait_gear()
    assert check.cards[0][1].text()=="Test <headphones>"
    check.names.click()
    assert not check.cards[0][1].text() and read.call_count==2
    check.refresh.click()
    wait_gear()
    check.close()
    assert read.call_count==3 and not check.reveal and not check.stamp.text()
    print("PASS Gear check on demand, mute, name privacy, manual refresh and close")
