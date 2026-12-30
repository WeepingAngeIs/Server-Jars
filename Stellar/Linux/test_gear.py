"""Local fixtures only. Do not query the developer's audio server."""
from pathlib import Path
import subprocess
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0,str(Path(__file__).parent/"desktop"))
import gear

class Gear(unittest.TestCase):
    def test_mute_and_levels(self):
        for raw,expected in (("Volume: 0.80 [MUTED]","Muted · 80%"),("Volume: 0.0","0%"),
                             ("Volume: 0.001","<1%"),("Volume: 1.15","115%")):
            self.assertEqual(gear.volume(raw),expected)
        for bad in ("","Volume: nan","Volume: -1","Volume: 1.0\nVolume: 0.5","no default"):
            self.assertEqual(gear.volume(bad),gear.UNKNOWN)

    def test_names_only_on_request(self):
        with patch.object(gear,"wpctl",side_effect=["Volume: 0.6","Volume: 0.70",
                 'node.description = "Demo <headset>"\n node.serial = "other"']) as op:
            self.assertEqual(gear.audio("@DEFAULT_AUDIO_SINK@",False),("60%",""))
            self.assertEqual(op.call_count,1)
            self.assertEqual(gear.audio("@DEFAULT_AUDIO_SOURCE@",True),("70%","Demo <headset>"))
            self.assertEqual(op.call_count,3)

    def test_errors_and_read_only_commands(self):
        with patch.object(subprocess,"run",side_effect=subprocess.TimeoutExpired("wpctl",1)) as run:
            self.assertEqual(gear.audio("@DEFAULT_AUDIO_SINK@",True),(gear.UNKNOWN,""))
            self.assertEqual(run.call_count,1)
            self.assertEqual(run.call_args.args[0],["/usr/bin/wpctl","get-volume","@DEFAULT_AUDIO_SINK@"])
            self.assertLessEqual(run.call_args.kwargs["timeout"],2)
            with self.assertRaises(ValueError):
                gear.wpctl("set-volume","@DEFAULT_AUDIO_SOURCE@")
            with self.assertRaises(ValueError):
                gear.wpctl("inspect","unlisted")
            self.assertEqual(run.call_count,1)

    def test_memory(self):
        self.assertEqual(gear.available("MemTotal: 2097152 kB\nMemAvailable: 1048576 kB\n"),"1.0 of 2.0 GiB")
        for bad in ("","MemTotal: 2 kB\nMemFree: 1 kB","MemTotal: 0 kB\nMemAvailable: 3 kB"):
            self.assertEqual(gear.available(bad),gear.UNKNOWN)
        self.assertEqual(gear.capacity(-1,1000),gear.UNKNOWN)

    def test_display(self):
        self.assertEqual(gear.display(1920,1080,59.94),"1920 × 1080   ·   59.94 Hz")
        self.assertIn("unknown",gear.display(2560,1440,0))
        self.assertEqual(gear.display(0,900,60),gear.UNKNOWN)

if __name__=="__main__":
    unittest.main()
