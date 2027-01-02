"""Makes the Android app's Earth out of the web app's: the same NASA pictures, small enough to ship inside the app.

    python3 -m pip install pillow numpy
    python3 tools/basemap/android.py

Reads web/basemap/satellite (made by satellite.py, which says where NASA's pictures come from and on what terms) and
writes android/app/src/main/res/drawable-nodpi, both as plain latitude and longitude:
  earth_day.webp     the Earth, 4096 x 2048
  earth_lamps.webp   its lights at night, 2048 x 1024, grey
"""
from pathlib import Path

import numpy as np
from PIL import Image

root = Path(__file__).resolve().parents[2]
web, out = root / "web/basemap/satellite", root / "android/app/src/main/res/drawable-nodpi"
SIDE, EDGE, SMALL = 675, 2, 256

# 675 points become 256 exactly. A margin of one whole square, taken from the other side of the date line, keeps the edges true.
big = Image.new("RGB", (34 * SIDE, 16 * SIDE))
for y in range(16):
    for x in range(34):
        part = Image.open(web / "close" / f"{(x - 1) % 32}-{y}.webp").convert("RGB")
        big.paste(part.crop((EDGE, EDGE, EDGE + SIDE, EDGE + SIDE)), (x * SIDE, y * SIDE))
earth = np.asarray(big.resize((34 * SMALL, 16 * SMALL), Image.LANCZOS))[:, SMALL:-SMALL].astype(np.float32)
del big

# NASA's picture doesn't quite meet itself at the date line. The difference is shared out over a few degrees on both sides.
wide = 160
left, right = earth[:, 6:18].mean(1), earth[:, -18:-6].mean(1)
gap = right - left
gap = np.stack([np.convolve(np.pad(gap[:, c], 12, "edge"), np.ones(25) / 25, "valid") for c in range(3)], 1)[:, None, :]
earth[:, :6], earth[:, -6:] = earth[:, 6:12][:, ::-1], earth[:, -12:-6][:, ::-1]
ease = (0.5 + 0.5 * np.cos(np.pi * np.arange(wide) / wide))[None, :, None]
earth[:, :wide] += gap / 2 * ease
earth[:, -wide:] -= gap / 2 * ease[:, ::-1]
earth = np.clip(earth + 0.5, 0, 255).astype(np.uint8)

total = 0
Image.fromarray(earth).resize((4096, 2048), Image.BOX).save(out / "earth_day.webp", quality=74, method=6)
Image.open(web / "lights.webp").convert("L").resize((2048, 1024), Image.BOX).save(out / "earth_lamps.webp", quality=66, method=6)
for f in sorted(out.glob("earth_*.webp")):
    total += f.stat().st_size
    print(f.name, Image.open(f).size, f.stat().st_size // 1000, "KB")
print("together", total // 1000, "KB")
