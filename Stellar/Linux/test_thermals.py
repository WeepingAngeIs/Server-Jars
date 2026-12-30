"""Synthetic class devices. Never use a host sensor or admin permission."""
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0,str(Path(__file__).parent/"desktop"))
import target
import thermals


class Fixture(unittest.TestCase):
    def test_display_changes(self):
        self.assertEqual(thermals.delta(60,70,"°C",True),"-18.0 °F")
        self.assertEqual(thermals.delta(64,60,"°C",False),"+4.0 °C")
        self.assertEqual(thermals.delta(10,90,"%",False),"-80 pp")
        self.assertEqual(thermals.delta(3100,3000,"RPM",True),"+100 RPM")
        self.assertEqual(thermals.delta(1.21,1.22,"GiB",True),"0.0 GiB")
        self.assertEqual(thermals.delta(81,None,"°C",False),"—")

    def setUp(self):
        folder=tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root=Path(folder.name)/"class"
        self.root.mkdir()
        self.state=self.root/"original"

    def put(self,sub,**entries):
        d=self.root/sub
        d.mkdir(parents=True,exist_ok=True)
        for name,val in entries.items():
            (d/name).write_text(str(val))
        return d

    def setup_cpu(self):
        self.put("hwmon/hwmon1",name="coretemp",temp1_label="Package id 0",
                 temp1_input=81400,temp1_crit=105000,temp2_label="Core 0",temp2_input=74300)
        self.node=self.put("thermal/cooling_device4",type="TCC Offset",max_state=63,cur_state=5)/"cur_state"

    def change(self,*args):
        target.change(*args,root=self.root,state=self.state)

    def test_no_guess(self):
        self.put("hwmon/hwmon2",name="acpitz",temp1_input=33200)
        self.assertFalse(any(n.startswith("CPU") for _,n,*_ in thermals.scan(self.root)))
        self.assertIsNone(target.probe(self.root))
        with self.assertRaises(ValueError):
            self.change("apply",100,80)

    def test_channels(self):
        self.setup_cpu()
        self.put("hwmon/hwmon0",name="amdgpu",temp1_input=70000,temp1_label="edge",
                 fan1_input=3250,temp2_input=87000,temp2_fault=1)
        self.put("hwmon/hwmon0/device",gpu_busy_percent=85,mem_info_vram_used=2**31)
        self.put("hwmon/hwmon3",name="nvme",temp1_input=44000,temp1_label="Composite")
        self.put("power_supply/test",type="Battery",temp=303)
        self.assertEqual({n:v for _,n,v,u in thermals.scan(self.root)},{
            "CPU package":81.4,"CPU hottest core":74.3,"GPU edge":70,"GPU load":85,
            "VRAM used":2,"Fan · amdgpu":3250,"SSD · NVMe":44,"Battery":30.3})
        self.assertEqual(thermals.fmt(80,"°C",True),"176.0 °F")
        self.assertEqual(thermals.fmt(4000,"RPM",True),"4000 RPM")

    def test_peak_and_removal(self):
        self.setup_cpu()
        rows=thermals.scan(self.root)
        peaks=thermals.update(rows,{})
        self.put("hwmon/hwmon1",temp1_input=40000,temp2_input=999999)
        rows=thermals.scan(self.root)
        self.assertEqual(list(thermals.update(rows,peaks).values()),[81.4])
        self.assertEqual(list(thermals.update(rows,{}).values()),[40])

    def test_lower_then_restore(self):
        self.setup_cpu()
        self.change("apply",100,90)
        self.assertEqual(target.probe(self.root).current,90)
        self.change("apply",90,80)
        self.assertEqual(self.node.read_text().strip(),"25")
        self.assertEqual(target.previous(target.probe(self.root),self.state),5)
        self.change("restore",80,100)
        self.assertEqual(self.node.read_text().strip(),"5")
        self.assertFalse(self.state.exists())

    def test_reject_stale_or_out_of_range(self):
        self.setup_cpu()
        for args in [("apply",99,90),("apply",100,79),("apply",100,101),("apply",100,100),
                     ("restore",100,105),("other",100,85)]:
            with self.assertRaises(ValueError):
                self.change(*args)
        self.assertEqual(self.node.read_text(),"5")
        self.change("apply",100,86)
        self.node.write_text("21")
        with self.assertRaises(ValueError):
            self.change("restore",84,100)
        self.assertEqual(self.node.read_text(),"21")

    def test_readback_failure_preserves_undo(self):
        self.setup_cpu()
        d=target.probe(self.root)
        with patch.object(target,"probe",side_effect=[d,d,None]):
            with self.assertRaisesRegex(ValueError,"Read-back"):
                self.change("apply",100,85)
        self.change("restore",85,100)
        self.assertEqual(target.probe(self.root).current,100)

    @unittest.skipIf(sys.platform=="win32","PCI slot names require colons on disk")
    def test_pci_interface_and_ambiguity(self):
        self.put("hwmon/hwmon1",name="coretemp",temp1_label="Package id 0",
                 temp1_input=58000,temp1_crit=100000)
        slot="../bus/pci/drivers/proc_thermal_pci/0000:00:00.1"
        node=self.put(slot,vendor="0xffff",tcc_offset_degree_celsius=10)/"tcc_offset_degree_celsius"
        self.assertIsNone(target.probe(self.root))
        self.put(slot,vendor="0x8086")
        self.change("apply",90,80)
        self.assertEqual(node.read_text().strip(),"20")
        self.change("restore",80,90)
        self.assertEqual(node.read_text().strip(),"10")
        self.put(slot[:-1]+"2",vendor="0x8086",tcc_offset_degree_celsius=10)
        self.assertIsNone(target.probe(self.root))

    def test_locked_interface(self):
        self.setup_cpu()
        with patch.object(Path,"open",autospec=True,side_effect=PermissionError("locked")):
            self.assertIsNone(target.probe(self.root))
        normal=Path.open
        def guarded(path,*args,**kwargs):
            if path==self.node and args and args[0]=="w":
                raise PermissionError("locked")
            return normal(path,*args,**kwargs)
        with patch.object(Path,"open",guarded):
            with self.assertRaises(PermissionError):
                self.change("apply",100,80)
        self.assertFalse(self.state.exists())
        self.assertFalse(self.state.with_suffix(".pending").exists())
        self.assertEqual(target.probe(self.root).current,100)

    def test_kernel_limits_and_ambiguity(self):
        self.setup_cpu()
        self.put("thermal/cooling_device4",max_state=15)
        with self.assertRaises(ValueError):
            self.change("apply",100,80)
        self.put("hwmon/hwmon1",temp1_fault=1)
        self.assertIsNone(target.probe(self.root))
        self.put("hwmon/hwmon1",temp1_fault=0,temp3_label="Package id 1")
        self.assertIsNone(target.probe(self.root))


if __name__=="__main__":
    unittest.main()
