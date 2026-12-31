"""Cuts NASA's Blue Marble, and its Black Marble of the lights at night, into the pictures behind the web app's satellite view.

    python3 -m pip install basemap-data==2.0.0 pillow numpy
    npm pack @freetiler/nasa-bluemarble@1.0.17 && mkdir day && tar xzf freetiler-nasa-bluemarble-1.0.17.tgz -C day
    npm pack @freetiler/nasa-blackmarble@1.0.14 && mkdir night && tar xzf freetiler-nasa-blackmarble-1.0.14.tgz -C night
    python3 satellite.py day/package/tiles night/package/tiles

Both packages hold tiles of NASA's own map service (GIBS), 32768 x 32768 in Web Mercator: BlueMarble_ShadedRelief_Bathymetry
and the Black Marble of 2016. That projection stops at 85 degrees, so the poles come from the Blue Marble in basemap-data.
NASA's pictures aren't under copyright in the United States; it asks to be named as the source and not to be shown as
endorsing anything (https://www.nasa.gov/nasa-brand-center/images-and-media/). Its logo isn't used.

Writes web/basemap/satellite, all as plain latitude and longitude:
  base.webp            the whole Earth, 2048 x 1024       lights.webp  its lights, 4096 x 2048
  0-0.webp to 3-1.webp the Earth at 5400 x 2700, in eight pieces
  close/, lamps/       the Earth and its lights at 21600 x 10800, in 32 x 16 pieces of 675, named column-row.webp. Each
                       has two more points on every side, so that it joins the next one without a line.
"""
import shutil
import sys
from importlib.util import find_spec
from pathlib import Path

import numpy as np
from PIL import Image

Image.MAX_IMAGE_PIXELS = None
W, H, SIDE, EDGE, ROUND = 21600, 10800, 675, 2, 128 * 256


def flat(tiles: Path) -> np.ndarray:
    """The tiles as one picture by latitude and longitude. Every point is the mean of all it covers."""
    lat = np.radians(np.clip(90 - np.arange(H + 1) * 180 / H, -85.0511, 85.0511))
    y = np.clip((1 - np.log(np.tan(np.pi / 4 + lat / 2)) / np.pi) / 2 * ROUND, 0, ROUND)
    out, kept = np.zeros((H, W, 3), np.uint8), {}

    def row(i: int) -> np.ndarray:
        r = i // 256
        if r not in kept:
            strip = Image.new("RGB", (ROUND, 256))
            for x in range(128):
                strip.paste(Image.open(tiles / "7" / str(x) / f"{r}.jpeg"), (x * 256, 0))
            kept[r] = np.asarray(strip.resize((W, 256), Image.LANCZOS), np.float32)
            for k in [k for k in kept if k < r - 3]:
                del kept[k]
        return kept[r][i % 256]

    for j in range(H):
        a, b = y[j], y[j + 1]
        if b - a > 1e-6:
            total = sum(row(i) * (min(b, i + 1) - max(a, i)) for i in range(int(a), int(np.ceil(b))))
            out[j] = np.clip(total / (b - a) + 0.5, 0, 255)
    return out


def smaller(a: np.ndarray, w: int, h: int) -> Image.Image:
    return Image.fromarray(a).resize((w, h), Image.BOX if W % w == 0 else Image.LANCZOS)


def pieces(a: np.ndarray, to: Path, quality: int) -> None:
    shutil.rmtree(to, ignore_errors=True)
    to.mkdir(parents=True)
    rows = np.clip(np.arange(-EDGE, H + EDGE), 0, H - 1)
    cols = np.arange(-EDGE, W + EDGE) % W
    for y in range(H // SIDE):
        band = a[rows[y * SIDE:(y + 1) * SIDE + 2 * EDGE]]
        for x in range(W // SIDE):
            Image.fromarray(band[:, cols[x * SIDE:(x + 1) * SIDE + 2 * EDGE]]).save(to / f"{x}-{y}.webp", quality=quality, method=6)


out = Path(__file__).resolve().parents[2] / "web" / "basemap" / "satellite"
day = flat(Path(sys.argv[1]))
poles = Image.open(Path(find_spec("mpl_toolkits.basemap_data").submodule_search_locations[0]) / "bmng.jpg").convert("RGB")
# From 83.5 to 84.5 degrees one picture turns into the other.
for top in (True, False):
    n = 400
    part = poles.crop((0, 0, 5400, n // 4 + 2) if top else (0, 2700 - n // 4 - 2, 5400, 2700)).resize((W, n + 8), Image.LANCZOS)
    old = np.asarray(part, np.float32)[:n] if top else np.asarray(part, np.float32)[-n:]
    at = np.arange(n) if top else np.arange(n)[::-1]
    share = np.clip((390 - at) / 60, 0, 1)[:, None, None]
    where = slice(0, n) if top else slice(H - n, H)
    day[where] = np.clip(old * share + day[where] * (1 - share) + 0.5, 0, 255)

night = flat(Path(sys.argv[2])).astype(np.float32)
# Lamps are warm; the land, the ice and the sea under them are faint and blue. Only the lamps are kept.
lamps = np.zeros((H, W), np.uint8)
for j in range(0, H, 600):
    r, b = night[j:j + 600, :, 0], night[j:j + 600, :, 2]
    lamps[j:j + 600] = np.clip((r - 1.1 * np.maximum(b - r, 0) - 42) / (255 - 42), 0, 1) ** 0.85 * 255 + 0.5
del night

smaller(day, 2048, 1024).save(out / "base.webp", quality=82, method=6)
middle = smaller(day, 5400, 2700)
for y in range(2):
    for x in range(4):
        middle.crop((x * 1350, y * 1350, (x + 1) * 1350, (y + 1) * 1350)).save(out / f"{x}-{y}.webp", quality=86, method=6)
# Small towns average away to nothing in the smaller picture, so there the faint end is lifted.
far = np.asarray(smaller(lamps, 4096, 2048), np.float32) / 255
Image.fromarray((far ** 0.68 * 255 + 0.5).astype(np.uint8)).save(out / "lights.webp", quality=80, method=6)
pieces(day, out / "close", 80)
pieces(lamps, out / "lamps", 76)
for d in (out, out / "close", out / "lamps"):
    files = [f.stat().st_size for f in d.glob("*.webp")]
    print(d.name, len(files), "files", sum(files) // 1000, "KB, largest", max(files) // 1000, "KB")
