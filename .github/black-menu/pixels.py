"""Check the captured framebuffers in addition to the client's buttons and models."""
import sys
from collections import Counter
from pathlib import Path

from PIL import Image

folder = Path(sys.argv[1])
lines = []
for name in ("title-startup", "options", "title-reloaded", "variants"):
    with Image.open(folder / (name + ".png")) as image:
        rgb = image.convert("RGB")
        w, h = rgb.size
        assert w >= 800 and h >= 450
        if name == "variants":
            for i in range(8):
                col, row = i % 4, i // 4
                cell = rgb.crop((col*w//4+8, row*h//2+6, (col+1)*w//4-8, (row+1)*h//2-6))
                colors = Counter(cell.getdata())
                background = colors.most_common(1)[0][1]
                count = cell.width*cell.height-background
                assert count > 200 and len(colors) > 10, (i, count, len(colors))
                lines.append(f"Model {i+1}: {count} non-background pixels")
        else:
            central = rgb.crop((w//4, h//5, 3*w//4, 4*h//5))
            pixels = list(central.getdata())
            bright = sum(max(color) > 55 for color in pixels)
            assert bright > len(pixels)*.05 and len(set(pixels)) > 80, name
            lines.append(f"{name}: {bright} visible pixels in central menu area")
(folder / "pixel-checks.txt").write_text("\n".join(lines) + "\n")
print("\n".join(lines))
