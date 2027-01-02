"""One file with NASA's lights at night, for the iPhone's Sky view.

    python3 tools/sky/night_lights.py

Puts the web app's 512 pictures (web/basemap/satellite/lamps/x-y.webp, made by tools/basemap/satellite.py), unchanged,
one after the other into Keepsky/Resources/night-lights.pack: "KSNL0001", then 512 pairs of offset and length (32-bit,
little-endian, row by row from the north-west corner, length 0 where there is no picture), then the pictures. Read by
Keepsky/Services/SkyTownLights.swift. Sources and credits: docs/DATA-SOURCES.md."""
import os, struct

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")
LAMPS = os.path.join(ROOT, "web", "basemap", "satellite", "lamps")
OUT = os.path.join(ROOT, "Keepsky", "Resources", "night-lights.pack")
ACROSS, DOWN = 32, 16

table, body, at = b"", b"", 8 + ACROSS * DOWN * 8
for y in range(DOWN):
    for x in range(ACROSS):
        path = os.path.join(LAMPS, f"{x}-{y}.webp")
        data = open(path, "rb").read() if os.path.exists(path) else b""
        table += struct.pack("<II", at + len(body) if data else 0, len(data))
        body += data
with open(OUT, "wb") as f:
    f.write(b"KSNL0001" + table + body)
print(f"{OUT}: {os.path.getsize(OUT):,} bytes")
