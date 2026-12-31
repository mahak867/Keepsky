"""The 3D planes for the Android app, made from the web app's copies: python3 tools/planes/android.py

One file per type in android/core/src/main/resources/planes: points, triangles, materials and paint in the plain layout
that core/plane/PlaneShape.kt reads. All numbers are big-endian, as Java reads them.
"""
import json
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "android/core/src/main/resources/planes"
# Airliners only: the types a ticket can name.
TYPES = "A20N A21N A319 A320 A321 A359 A35K AT76 B38M B738 B739 B77L B77W B788 B789 B78X E75L".split()
KIND = {5120: "b", 5121: "B", 5122: "h", 5123: "H", 5125: "I", 5126: "f"}
WIDE = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}


def read(path):
    raw = path.read_bytes()
    n = struct.unpack("<I", raw[12:16])[0]
    doc, blob = json.loads(raw[20:20 + n]), raw[28 + n:]

    def view(i):
        v = doc["bufferViews"][i]
        at = v.get("byteOffset", 0)
        return blob[at:at + v["byteLength"]]

    def column(i):
        a = doc["accessors"][i]
        wide, kind = WIDE[a["type"]], KIND[a["componentType"]]
        assert "byteStride" not in doc["bufferViews"][a["bufferView"]] and not a.get("normalized")
        flat = struct.unpack_from(f"<{a['count'] * wide}{kind}", view(a["bufferView"]), a.get("byteOffset", 0))
        return [flat[k:k + wide] for k in range(0, len(flat), wide)] if wide > 1 else list(flat)

    return doc, view, column


def pack(code):
    doc, view, column = read(ROOT / f"web/public/planes/{code}.glb")
    points, normals, uvs, corners, stuff = [], [], [], [], []
    assert len(doc["meshes"]) == 1
    for part in doc["meshes"][0]["primitives"]:
        first = len(points)
        points += column(part["attributes"]["POSITION"])
        normals += column(part["attributes"]["NORMAL"])
        uvs += column(part["attributes"]["TEXCOORD_0"])
        own = column(part["indices"])
        corners += [first + c for c in own]
        m = doc["materials"][part["material"]]
        p = m["pbrMetallicRoughness"]
        coat = m.get("extensions", {}).get("KHR_materials_clearcoat", {}).get("clearcoatFactor", 0)
        paint = doc["textures"][p["baseColorTexture"]["index"]]["extensions"]["EXT_texture_webp"]["source"] if "baseColorTexture" in p else -1
        stuff.append((len(own) // 3, paint, m["name"] == "livery", *p.get("baseColorFactor", [1, 1, 1, 1])[:3], p.get("metallicFactor", 1), p.get("roughnessFactor", 1), coat))
    assert len(points) < 65536
    lo = min(p[0] for p in points)
    hi = max(p[0] for p in points)
    middle = (lo + hi) / 2
    out = [b"KPL1", struct.pack(">HIH", len(points), len(corners) // 3, len(stuff))]
    out += [struct.pack(">Ibb6f", *s) for s in stuff]
    # A 400th of a metre to a step, which reaches 82 m from the middle.
    out += [struct.pack(">3h", round((x - middle) * 400), round(y * 400), round(z * 400)) for x, y, z in points]
    out += [struct.pack(">3b", *(round(max(-1, min(1, v)) * 127) for v in n)) for n in normals]
    out += [struct.pack(">2H", *(round(max(0, min(1, v)) * 65535) for v in uv)) for uv in uvs]
    out += [struct.pack(f">{len(corners)}H", *corners)]
    pictures = [view(i["bufferView"]) for i in doc.get("images", [])]
    out += [struct.pack(">B", len(pictures))] + [struct.pack(">I", len(i)) + i for i in pictures]
    stray = sum(1 for uv in uvs for v in uv if v < -0.001 or v > 1.001)
    (OUT / f"{code}.plane").write_bytes(b"".join(out))
    print(code, len(points), "points", len(corners) // 3, "triangles", sum(map(len, out)), "bytes", stray, "stray")


OUT.mkdir(parents=True, exist_ok=True)
for t in TYPES:
    pack(t)
