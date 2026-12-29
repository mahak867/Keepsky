"""Builds the small 3D planes: `python3 tools/planes/build.py B789 out/` (needs `pip install bpy pillow`).

Every shape is drawn here from the maker's published measurements (airport planning documents). Nothing is copied from
another model, and there are no airline names or logos: the tail and engine colour ("livery") is set by the app.
Metres. x runs from the nose to the tail, y to the right wing, z up from the middle of the fuselage.
"""
import math, os, sys
import bpy
from PIL import Image, ImageDraw, ImageFilter

# Wing and tail stations: (distance out, leading edge x, chord, height, thickness as a share of the chord).
SPECS = {
    "B789": dict(
        length=62.81, half_w=2.885, half_h=2.97, nose_len=8.6, nose_z=-0.95, tail_from=42.5, tail_top=2.05, tail_low=1.45,
        wing=[(0, 19.6, 13.6, -1.75, .135), (2.9, 21.4, 11.6, -1.6, .13), (9.8, 26.1, 7.9, -.62, .108), (18, 31.8, 5.1, .75, .1), (26.6, 37.9, 2.5, 2.75, .095), (28.6, 39.9, 1.75, 3.3, .09), (29.7, 41.6, .95, 3.62, .09), (30.06, 42.5, .35, 3.74, .09)],
        stab=[(0, 52.4, 6.9, 1.25, .1), (1.2, 53.2, 6.2, 1.3, .1), (9.2, 59.3, 2.15, 2.0, .09), (9.9, 60.3, 1.1, 2.06, .09)],
        fin=[(2.0, 49.0, 11.2, .1), (3.1, 50.9, 9.0, .1), (11.4, 58.3, 3.25, .09), (12.3, 59.5, 2.1, .08)],
        engine=dict(y=9.85, x=21.5, z=-2.35, r=1.86, length=5.5, core=2.9, chevrons=20),
        doors=[7.2, 18.3, 38.4, 50.0], windows=(9.2, 49.0, .62), window=(.28, .47)),
    "A21N": dict(
        length=44.51, half_w=1.975, half_h=2.07, nose_len=6.0, nose_z=-.62, tail_from=30.6, tail_top=1.5, tail_low=1.0,
        wing=[(0, 15.0, 8.6, -1.35, .15), (1.98, 16.2, 7.1, -1.25, .145), (6.4, 18.75, 4.7, -.78, .12), (16.2, 23.9, 1.95, .35, .11), (16.9, 24.3, 1.75, .55, .1), (17.35, 24.75, 1.5, 1.0, .09), (17.7, 25.5, 1.05, 2.0, .09), (17.9, 26.2, .55, 2.85, .09)],
        stab=[(0, 36.6, 4.5, .75, .1), (.8, 37.0, 4.1, .8, .1), (5.9, 40.2, 1.6, 1.32, .09), (6.22, 40.7, 1.1, 1.36, .09)],
        fin=[(1.5, 33.9, 7.0, .11), (2.2, 34.9, 6.0, .11), (7.6, 39.1, 2.15, .1), (8.0, 39.6, 1.6, .09)],
        engine=dict(y=5.75, x=14.6, z=-2.0, r=1.24, length=3.5, core=1.6, chevrons=0), doors=[5.0, 15.9, 29.0, 34.6], windows=(6.4, 33.6, .48), window=(.23, .33)),
    "B38M": dict(
        length=39.52, half_w=1.88, half_h=2.0, nose_len=5.6, nose_z=-.72, tail_from=26.4, tail_top=1.45, tail_low=.95,
        wing=[(0, 13.0, 8.9, -1.35, .15), (1.9, 14.3, 7.4, -1.25, .145), (5.9, 16.75, 4.6, -.75, .12), (16.0, 21.9, 1.85, .45, .11), (16.7, 22.3, 1.65, .62, .1), (17.2, 22.75, 1.35, 1.05, .09), (17.65, 23.6, .85, 2.1, .09), (17.95, 24.3, .4, 2.95, .09)],
        stab=[(0, 32.0, 4.6, .85, .1), (.8, 32.5, 4.2, .9, .1), (6.8, 36.6, 1.55, 1.62, .09), (7.17, 37.0, 1.1, 1.66, .09)],
        fin=[(1.6, 27.2, 9.4, .06), (2.3, 30.6, 6.2, .1), (8.2, 35.2, 2.3, .1), (8.6, 35.7, 1.7, .09)],
        engine=dict(y=4.85, x=12.2, z=-1.72, r=1.09, length=3.5, core=1.5, chevrons=18), doors=[4.4, 31.2], windows=(5.8, 30.2, .45), window=(.25, .35)),
    "A359": dict(
        length=66.8, half_w=2.98, half_h=3.045, nose_len=8.2, nose_z=-.85, tail_from=44.6, tail_top=2.15, tail_low=1.5,
        wing=[(0, 20.2, 15.0, -1.8, .135), (3.0, 22.4, 12.6, -1.65, .13), (10.5, 27.5, 8.2, -.7, .108), (20, 34.0, 4.9, .8, .1), (28.6, 40.0, 2.5, 2.3, .095), (30.4, 41.6, 1.9, 2.9, .09), (31.6, 43.2, 1.35, 3.8, .09), (32.37, 44.9, .6, 5.1, .09)],
        stab=[(0, 55.4, 7.4, 1.3, .1), (1.2, 56.2, 6.7, 1.35, .1), (8.9, 61.5, 2.5, 2.0, .09), (9.4, 62.2, 1.7, 2.05, .09)],
        fin=[(2.0, 52.4, 10.8, .1), (3.1, 54.0, 9.2, .1), (11.6, 61.0, 3.4, .09), (12.2, 61.8, 2.6, .08)],
        engine=dict(y=10.5, x=22.6, z=-2.55, r=1.95, length=5.6, core=3.0, chevrons=0), doors=[7.4, 19.4, 40.4, 52.6], windows=(9.6, 51.6, .62), window=(.25, .37)),
    "B77W": dict(
        length=73.86, half_w=3.1, half_h=3.1, nose_len=8.8, nose_z=-1.0, tail_from=51.0, tail_top=2.3, tail_low=1.6,
        wing=[(0, 24.6, 16.0, -1.9, .135), (3.1, 26.8, 13.6, -1.75, .13), (10.0, 31.4, 8.8, -.95, .108), (20, 38.0, 5.2, .35, .1), (29.4, 44.3, 2.4, 1.75, .095), (31.4, 46.5, 1.3, 2.1, .09), (32.4, 48.6, .4, 2.3, .09)],
        stab=[(0, 61.2, 8.2, 1.2, .1), (1.3, 62.0, 7.4, 1.25, .1), (10.2, 68.2, 2.6, 2.2, .09), (10.77, 68.9, 1.9, 2.25, .09)],
        fin=[(2.2, 59.0, 11.2, .1), (3.1, 60.6, 9.8, .1), (12.4, 68.4, 3.5, .09), (13.0, 69.0, 2.9, .08)],
        engine=dict(y=9.85, x=26.0, z=-2.75, r=1.98, length=5.5, core=2.8, chevrons=0), doors=[7.2, 18.6, 30.6, 46.6, 59.2], windows=(9.4, 58.4, .55), window=(.26, .39)),
    "E75L": dict(
        length=31.68, half_w=1.505, half_h=1.675, nose_len=5.0, nose_z=-.5, tail_from=21.0, tail_top=1.2, tail_low=.85,
        wing=[(0, 11.2, 6.2, -1.1, .14), (1.5, 12.0, 5.2, -1.05, .135), (4.7, 13.9, 3.4, -.75, .12), (12.6, 18.4, 1.45, .1, .11), (13.2, 18.8, 1.3, .22, .1), (13.8, 19.4, 1.0, .75, .09), (14.33, 20.3, .5, 1.75, .09)],
        stab=[(0, 26.0, 3.5, .7, .1), (.6, 26.3, 3.2, .74, .1), (4.7, 28.9, 1.3, 1.12, .09), (5.0, 29.3, .9, 1.15, .09)],
        fin=[(1.3, 23.6, 6.2, .1), (1.9, 24.7, 5.1, .1), (6.0, 28.2, 2.1, .1), (6.4, 28.7, 1.6, .09)],
        engine=dict(y=4.1, x=10.6, z=-1.5, r=.79, length=2.6, core=1.2, chevrons=0), doors=[4.4, 23.4], windows=(5.6, 22.6, .4), window=(.25, .38)),
}

# High wings and propellers. "body" gives the fuselage as (x, top, bottom, half width) where a tube with two ends won't do.
SPECS["AT76"] = dict(
    length=27.17, half_w=1.4325, half_h=1.38, nose_len=4.3, nose_z=-.42, tail_from=17.6, tail_top=1.15, tail_low=.75, high=True,
    wing=[(0, 11.35, 2.75, 1.42, .17), (4.9, 11.35, 2.75, 1.44, .17), (12.9, 11.95, 1.6, 1.72, .13), (13.4, 12.1, 1.35, 1.74, .11), (13.53, 12.35, .8, 1.74, .1)],
    stab=[(0, 24.6, 1.95, 5.32, .11), (3.3, 25.1, 1.2, 5.36, .11), (3.65, 25.3, .8, 5.37, .1)],
    fin=[(1.0, 18.9, 6.2, .04), (1.7, 20.9, 4.6, .11), (5.2, 24.2, 2.35, .11), (5.5, 24.35, 2.1, .08)],
    prop=dict(y=4.05, x=9.0, z=1.02, r=1.965, blades=6, cowl=[(.0, .30, .30), (.5, .42, .52), (1.6, .5, .66), (3.4, .5, .66), (5.4, .36, .42), (6.6, .06, .06)]),
    doors=[4.6, 19.0], windows=(5.8, 18.2, .4), window=(.27, .38), pods=dict(x0=10.4, x1=16.6, y=1.35, z=-1.02, r=.62))
SPECS["C172"] = dict(
    length=8.28, half_w=.54, half_h=.63, nose_len=1.5, nose_z=-.1, tail_from=4.2, tail_top=.14, tail_low=.0, high=True, boxy=.72,
    body=[(.24, .1, -.34, .28), (.34, .16, -.42, .37), (.8, .24, -.5, .45), (1.55, .3, -.55, .53), (1.75, .36, -.56, .54), (2.35, .7, -.56, .55), (2.7, .74, -.56, .55), (3.6, .7, -.54, .52), (4.5, .4, -.42, .41), (6.0, .26, -.18, .23), (7.5, .18, .0, .1), (8.05, .15, .06, .05)],
    wing=[(0, 2.1, 1.63, .72, .13), (2.7, 2.1, 1.63, .78, .13), (5.25, 2.3, 1.16, .84, .11), (5.5, 2.45, .8, .85, .09)],
    stab=[(0, 6.75, 1.35, .1, .09), (1.55, 7.05, .88, .1, .09), (1.7, 7.2, .6, .1, .08)],
    fin=[(.1, 5.7, 2.1, .04), (.4, 6.55, 1.4, .09), (1.6, 7.4, .82, .09), (1.72, 7.5, .68, .08)],
    prop=dict(y=0, x=.16, z=-.1, r=.95, blades=2, cowl=None), doors=[], windows=(0, 0, 0), window=(0, 0),
    legs=True)

SPECS["GLF6"] = dict(
    length=30.41, half_w=1.3, half_h=1.34, nose_len=4.6, nose_z=-.42, tail_from=18.6, tail_top=1.02, tail_low=.62,
    wing=[(0, 11.2, 7.0, -1.02, .12), (1.3, 12.3, 5.9, -.95, .115), (5.2, 15.0, 3.9, -.5, .1), (14.0, 21.0, 1.6, .55, .095), (14.6, 21.5, 1.35, .8, .09), (14.95, 22.1, 1.05, 1.5, .09), (15.18, 22.8, .6, 2.35, .08)],
    stab=[(0, 26.6, 2.9, 4.72, .1), (4.9, 29.4, 1.25, 4.62, .09), (5.35, 29.8, .8, 4.6, .08)],
    fin=[(.9, 21.6, 7.0, .07), (1.6, 23.3, 5.4, .1), (4.7, 26.4, 3.3, .1), (4.95, 26.6, 3.0, .08)],
    engine=dict(y=2.18, x=18.6, z=.5, r=.93, length=3.7, core=.9, chevrons=0, rear=True), doors=[4.6], windows=(6.0, 15.4, .3), window=(.62, .46), pane=1.33)
SPECS["C30J"] = dict(
    length=29.79, half_w=2.1, half_h=2.2, nose_len=3.7, nose_z=-.75, tail_from=16.4, tail_top=1.75, tail_low=1.0, high=True, grey=True,
    wing=[(0, 11.0, 4.9, 2.2, .18), (6.0, 11.0, 4.9, 2.24, .17), (19.3, 11.75, 2.45, 2.72, .13), (20.0, 12.0, 1.7, 2.74, .11), (20.2, 12.3, .9, 2.74, .1)],
    stab=[(0, 24.3, 4.4, 1.7, .11), (7.6, 25.6, 2.3, 1.75, .11), (8.03, 25.9, 1.6, 1.75, .1)],
    fin=[(1.4, 18.0, 10.0, .04), (2.3, 21.6, 7.0, .11), (8.4, 26.2, 2.9, .11), (8.9, 26.6, 2.3, .08)],
    prop=dict(y=5.0, more=[10.15], x=7.55, z=1.75, r=2.055, blades=6, cowl=[(.0, .4, .42), (.5, .52, .7), (1.8, .58, .86), (3.4, .56, .84), (5.6, .42, .5), (7.4, .06, .06)]),
    doors=[5.0], windows=(0, 0, 0), window=(0, 0), pods=dict(x0=9.6, x1=18.4, y=1.95, z=-1.45, r=.72))
SPECS["C17"] = dict(
    length=53.04, half_w=3.35, half_h=3.43, nose_len=7.0, nose_z=-1.1, tail_from=28.5, tail_top=2.6, tail_low=1.3, high=True, grey=True,
    wing=[(0, 16.6, 12.6, 3.3, .15), (3.4, 18.3, 10.8, 3.3, .145), (10.2, 22.0, 7.4, 2.85, .12), (24.0, 30.2, 3.3, 2.0, .1), (24.8, 30.8, 2.9, 2.35, .09), (25.6, 32.0, 1.9, 4.1, .08), (25.87, 32.8, 1.1, 4.9, .08)],
    stab=[(0, 46.4, 5.6, 9.9, .1), (9.0, 50.6, 2.5, 9.7, .09), (9.9, 51.4, 1.6, 9.68, .08)],
    fin=[(2.3, 37.6, 13.0, .08), (3.4, 40.2, 10.6, .11), (9.8, 45.9, 6.2, .11), (10.3, 46.4, 5.6, .08)],
    engine=dict(y=7.3, more=[13.6], x=17.6, z=.35, r=1.42, length=5.0, core=1.6, chevrons=0), doors=[6.4], windows=(0, 0, 0), window=(0, 0), pods=dict(x0=17.0, x1=31.5, y=3.3, z=-2.2, r=1.15))
SPECS["EC35"] = dict(
    length=10.2, half_w=.8, half_h=1.0, nose_len=1.5, nose_z=-.4, tail_from=5.0, tail_top=.5, tail_low=.24, high=True, boxy=.82,
    body=[(0, -.36, -.52, .12), (.12, -.12, -.7, .34), (.4, .16, -.84, .54), (.9, .55, -.94, .7), (1.5, .86, -.99, .78), (2.4, 1.02, -1.0, .8), (3.6, 1.0, -.98, .78), (4.4, .92, -.74, .62), (5.2, .74, -.14, .36), (6.1, .62, .12, .22), (8.0, .55, .22, .17), (8.95, .5, .24, .13)],
    wing=[(0, 6.95, .62, .4, .1), (1.2, 6.95, .56, .4, .1), (1.3, 7.0, .4, .4, .08)], stab=[(0, 7.1, .3, .4, .1), (.2, 7.1, .3, .4, .1)],
    fin=[(-.62, 9.05, .7, .1), (-.2, 8.75, 1.3, .16), (.9, 8.8, 1.25, .16), (1.3, 9.15, .8, .1), (2.0, 9.6, .52, .09)],
    doors=[], windows=(0, 0, 0), window=(0, 0), rotor=dict(x=3.15, z=1.95, r=5.1, blades=4))

# The same wings and tail on an older or longer sister.
def shift(st, at, by): return [tuple(v + by if i == at else v for i, v in enumerate(q)) for q in st]
SPECS["A321"] = {**SPECS["A21N"], "engine": dict(y=5.75, x=15.0, z=-1.85, r=1.03, length=3.6, core=1.4, chevrons=0)}
_m = SPECS["B38M"]
SPECS["B739"] = {**_m, "length": 42.1, "tail_from": 28.98, "wing": shift([w for w in _m["wing"] if w[0] < 17] + [(17.1, 22.6, 1.4, 1.0, .09), (17.3, 23.2, 1.0, 2.1, .09), (17.5, 23.9, .5, 3.1, .09)], 1, 1.4),
                 "stab": shift(_m["stab"], 1, 2.58), "fin": shift(_m["fin"], 1, 2.58), "doors": [4.4, 33.8], "windows": (5.8, 32.8, .45), "engine": dict(y=4.85, x=14.0, z=-1.62, r=.96, length=3.3, core=1.3, chevrons=0)}

def sister(base, front, back, **more):
    """The same plane with `front` metres more fuselage ahead of the wing and `back` metres more behind it."""
    b = SPECS[base]; far = front + back; mid = b["wing"][0][1] + b["wing"][0][2] / 2
    return {**b, "length": b["length"] + far, "tail_from": b["tail_from"] + far, "wing": shift(b["wing"], 1, front), "stab": shift(b["stab"], 1, far), "fin": shift(b["fin"], 1, far),
            "engine": {**b["engine"], "x": b["engine"]["x"] + front}, "doors": [d if d < mid * .55 else d + (front if d < mid * 1.5 and d < b["tail_from"] * .8 else far) for d in b["doors"]], "windows": (b["windows"][0], b["windows"][1] + far, b["windows"][2]), **more}
_ceo = lambda b, f: {**SPECS["A321"]["engine"], "x": 15.0 + f}
SPECS["A20N"] = sister("A21N", -4.27, -2.67, doors=[5.0, 27.66]); SPECS["A320"] = sister("A21N", -4.27, -2.67, doors=[5.0, 27.66], engine=_ceo("A21N", -4.27)); SPECS["A319"] = sister("A21N", -5.87, -4.8, doors=[5.0, 23.93], engine=_ceo("A21N", -5.87))
SPECS["B738"] = sister("B739", -1.6, -1.03)
SPECS["B788"] = sister("B789", -3.05, -3.04); SPECS["B78X"] = sister("B789", 3.05, 2.42); SPECS["A35K"] = sister("A359", 4.0, 2.99)
SPECS["B77L"] = sister("B77W", -5.33, -4.8)

def outline(s, x):
    """Top, bottom and half width of the fuselage at x."""
    L, H, W = s["length"], s["half_h"], s["half_w"]
    if "body" in s:
        b = s["body"]; x = min(max(x, b[0][0]), b[-1][0])
        for p, q in zip(b, b[1:]):
            if p[0] <= x <= q[0]: t = (x - p[0]) / (q[0] - p[0]); return tuple(p[i] + (q[i] - p[i]) * t for i in (1, 2, 3))
    top, low, w = H, -H, W
    if x < s["nose_len"]:
        a = max(0.0, x / s["nose_len"])
        # The windscreen side is a longer curve than the chin.
        top = s["nose_z"] + (H - s["nose_z"]) * (1 - (1 - a) ** 2.15) ** .62
        b = min(1, x / (s["nose_len"] * .8)); low = s["nose_z"] - (H + s["nose_z"]) * (1 - (1 - b) ** 2.2) ** .55
        c = min(1, x / (s["nose_len"] * .86)); w = W * (1 - (1 - c) ** 2.2) ** .56
    if x > s["tail_from"]:
        a = min(1.0, (x - s["tail_from"]) / (L - s["tail_from"]))
        top = H - (H - s["tail_top"]) * a ** 2.2
        low = -H + (s["tail_low"] + H) * (1 - (1 - a) ** 1.45) ** 1.32
        w = W * (1 - a ** 1.75) + .3 * a ** 1.75
    return top, low, w

def mesh(name, verts, faces, uvs=None, mats=(), face_mat=None, sharp=None):
    m = bpy.data.meshes.new(name); m.from_pydata(verts, [], faces); m.update()
    for mt in mats: m.materials.append(mt)
    if uvs:
        layer = m.uv_layers.new(name="UVMap")
        for p in m.polygons:
            for k, li in enumerate(p.loop_indices): layer.data[li].uv = uvs[p.index][k]
    for p in m.polygons:
        p.use_smooth = True
        if face_mat: p.material_index = face_mat(p.index)
    o = bpy.data.objects.new(name, m); bpy.context.collection.objects.link(o)
    if sharp: m.set_sharp_from_angle(angle=math.radians(sharp))
    return o

def fuselage(s, mats):
    L, n = s["length"], 40
    xs = [s["nose_len"] * (i / 22) ** 2.1 for i in range(23)]
    xs += [s["nose_len"] + (s["tail_from"] - s["nose_len"]) * i / 10 for i in range(1, 11)]
    xs += [s["tail_from"] + (L - s["tail_from"]) * i / 18 for i in range(1, 19)]
    if "body" in s: xs = sorted({p[0] for p in s["body"]} | {s["body"][0][0] + (s["body"][-1][0] - s["body"][0][0]) * i / 40 for i in range(41)})
    bx = s.get("boxy", 1); rnd = lambda q: math.copysign(abs(q) ** bx, q)
    v, f, u = [], [], []
    for x in xs:
        t, l, w = outline(s, x); zc, h = (t + l) / 2, max((t - l) / 2, .002); w = max(w, .002)
        for k in range(n):
            a = 2 * math.pi * k / n   # 0 at the top, round by the right side
            v.append((x, w * rnd(math.sin(a)), zc + h * rnd(math.cos(a))))
    for i in range(len(xs) - 1):
        for k in range(n):
            j = (k + 1) % n
            f.append((i * n + k, i * n + j, (i + 1) * n + j, (i + 1) * n + k))
            a, b = k / n, (k + 1) / n
            u.append([(xs[i] / L, a), (xs[i] / L, b), (xs[i + 1] / L, b), (xs[i + 1] / L, a)])
    e = len(xs) - 1; f.append(tuple(e * n + k for k in range(n))); u.append([(1, .5)] * n)
    if "body" in s: f.append(tuple(range(n))[::-1]); u.append([(xs[0] / L, .5)] * n)
    return mesh("fuselage", v, f, u, mats)

def airfoil(n=13):
    """Upper then lower surface of a flat-topped modern wing section, from the trailing edge round and back."""
    pts = []
    xs = [(1 - math.cos(math.pi * i / (n - 1))) / 2 for i in range(n)]
    t = lambda x: 5 * (.2969 * math.sqrt(x) - .126 * x - .3516 * x * x + .2843 * x ** 3 - .1036 * x ** 4)
    camber = lambda x: .018 * math.sin(math.pi * x) + .012 * max(0, x - .55)
    for x in reversed(xs): pts.append((x, camber(x) + t(x) * .92))
    for x in xs[1:-1]: pts.append((x, camber(x) - t(x) * 1.08))
    return pts

def surface(name, stations, mats, side=1, upright=False, twist=0.0):
    """A wing, tailplane or fin through its stations."""
    foil, v, f, u = airfoil(), [], [], []
    n = len(foil); far = stations[-1][0]; x0 = min(s[1] for s in stations); x1 = max(s[1] + s[2] for s in stations)
    # More stations along the curve, so a flexed wing bends smoothly.
    rows = []
    for a, b in zip(stations, stations[1:]):
        k = 4 if b[0] - a[0] > 5 else 2 if b[0] - a[0] > 1.5 else 1
        rows += [tuple(p + (q - p) * i / k for p, q in zip(a, b)) for i in range(k)]
    rows.append(stations[-1])
    for q, r in enumerate(rows):
        ny, nz = 0.0, 1.0
        if upright: z, x, c, th = r; y = 0.0
        else:
            y, x, c, z, th = r; p0, p1 = rows[max(0, q - 1)], rows[min(len(rows) - 1, q + 1)]
            dy, dz = p1[0] - p0[0], p1[3] - p0[3]; ln = math.hypot(dy, dz) or 1; ny, nz = -dz / ln, dy / ln
        drop = twist * (1 - y / far) if not upright else 0
        for px, pz in foil:
            off = pz * c * th / .1 * .1
            v.append((x + px * c, off, z) if upright else (x + px * c, side * (y + off * ny), z + off * nz - (px - .3) * c * drop))
    for i in range(len(rows) - 1):
        for k in range(n):
            j = (k + 1) % n; q = (i * n + k, i * n + j, (i + 1) * n + j, (i + 1) * n + k)
            top = k < 12
            q = q if (side > 0) != upright else q[::-1]
            f.append(q)
            uv = []
            for w in q:
                out = (v[w][2] if upright else abs(v[w][1])) / far; along = (v[w][0] - x0) / (x1 - x0)
                uv.append((along, out * .5 + (0 if (top or upright) else .5)))
            u.append(uv)
    e = (len(rows) - 1) * n; f.append(tuple(e + k for k in range(n))); u.append([(0, 1)] * n)
    return mesh(name, v, f, u, mats, sharp=50)

def ring(name, cx, cy, cz, prof, mats, seg=36, mat_of=None, chev=0, depth=0.0):
    v, f = [], []
    for i, (x, r) in enumerate(prof):
        for k in range(seg):
            a = 2 * math.pi * k / seg
            dx = depth * (abs((k * chev / seg) % 1 - .5) * 2 - .5) if chev and i in (len(prof) // 2,) else 0
            v.append((cx + x + dx, cy + r * math.sin(a), cz + r * math.cos(a)))
    for i in range(len(prof) - 1):
        for k in range(seg):
            j = (k + 1) % seg; f.append((i * seg + k, i * seg + j, (i + 1) * seg + j, (i + 1) * seg + k))
    return mesh(name, v, f, None, mats, (lambda i: mat_of(i // seg)) if mat_of else None, sharp=40)

def engine(s, side, M):
    for k, y in enumerate([s["engine"]["y"], *s["engine"].get("more", [])]): one_engine(s, side, M, y, k)

def one_engine(s, side, M, out, k):
    e = dict(s["engine"]); W = s["wing"]; lead = lambda y: next(a[1] + (b[1] - a[1]) * (y - a[0]) / (b[0] - a[0]) for a, b in zip(W, W[1:]) if a[0] <= y <= b[0])
    if k: e["x"] += lead(out) - lead(e["y"]); e["z"] -= .25
    r, L, y = e["r"], e["length"], out * side
    # Inside of the intake, round the metal lip, along the cowl to the back edge.
    cowl = [(1.25, r * .775), (.55, r * .79), (.16, r * .83), (0, r * .885), (.06, r * .945), (.3, r * .985), (1.0, r * 1.0), (2.3, r * 1.0), (3.9, r * .93), (L, r * .765), (L - .02, r * .745), (3.6, r * .74)]
    ring("cowl", e["x"], y, e["z"], cowl, [M["livery"], M["metal"], M["dark"]], 48, lambda i: 2 if i < 1 else 1 if i < 5 else 0 if i < 9 else 2)
    ring("core", e["x"], y, e["z"], [(3.4, r * .6), (L, r * .5), (L + e["core"] * .45, r * .36), (L + e["core"] * .43, r * .33), (L + e["core"] * .4, r * .2), (L + e["core"], .02)], [M["hot"]], 32)
    # Fan: twisted blades in front of a dark disc, and the spinner with its white swirl left out.
    ring("disc", e["x"], y, e["z"], [(1.3, r * .8), (1.32, .01)], [M["dark"]], 24)
    v, f, n = [], [], 18
    for b in range(n):
        for q, rr in ((-.5, .3), (.5, .3), (.62, .77), (-.62, .77)):
            a = 2 * math.pi * (b + q * .95) / n
            v.append((e["x"] + 1.12 + q * (.34 if rr > .5 else .12), y + r * rr * math.sin(a), e["z"] + r * rr * math.cos(a)))
        f.append((b * 4, b * 4 + 1, b * 4 + 2, b * 4 + 3))
    mesh("fan", v, f, None, [M["fan"]])
    ring("spinner", e["x"], y, e["z"], [(.42, .01), (.5, r * .1), (.75, r * .22), (1.12, r * .31)], [M["dark"]], 20)
    if e.get("rear"):   # on the sides of the tail, held by a short stub
        a, b = s["half_w"] * .8 * side, (abs(y) - r * .9) * side
        v = [(e["x"] + x, yy, e["z"] + z) for yy in (a, b) for x, z in ((.9, 0), (1.5, .16), (3.0, .13), (3.6, 0), (3.0, -.13), (1.5, -.12))]
        mesh("stub", v, [(i, (i + 1) % 6, 6 + (i + 1) % 6, 6 + i) for i in range(6)], None, [M["body"]], sharp=40); return
    # The pylon, a thin blade from the cowl up into the wing.
    w = .1 * r; x0, z0 = e["x"], e["z"]; prof = [(1.2, r * .93), (3.0, r * 1.07), (4.9, r * 1.04), (7.4, r * .84), (L + 1.2, r * .3), (3.4, r * .7)]
    v = [(x0 + x, y + d * w, z0 + z) for d in (-1, 1) for x, z in prof]; n = len(prof)
    f = [tuple(range(n))[::-1], tuple(range(n, 2 * n))] + [(k, (k + 1) % n, n + (k + 1) % n, n + k) for k in range(n)]
    mesh("pylon", v, f, None, [M["grey"]], sharp=30)

def rod(name, a, b, r, M, flat=1.0, seg=10):
    """A strut or a leg between two points, thinner across than along when flat is under 1."""
    v, f = [], []
    for x, y, z in (a, b): v += [(x + r * math.cos(2 * math.pi * k / seg), y, z + r * flat * math.sin(2 * math.pi * k / seg)) for k in range(seg)]
    f = [(k, (k + 1) % seg, seg + (k + 1) % seg, seg + k) for k in range(seg)]
    return mesh(name, v, f, None, [M])

def prop(s, side, M):
    for out in [s["prop"]["y"], *s["prop"].get("more", [])]: one_prop(s, side, M, out)

def one_prop(s, side, M, out):
    p = s["prop"]; x, y, z, r = p["x"], out * side, p["z"], p["r"]; big = p["cowl"][1][2] / .52 if p["cowl"] else 1
    if p["cowl"]:
        v, f, n = [], [], 28
        for dx, w, h in p["cowl"]: v += [(x + .35 + dx, y + w * math.copysign(abs(math.sin(a)) ** .85, math.sin(a)), z - (h - .3) * .45 + h * math.cos(a)) for a in (2 * math.pi * k / n for k in range(n))]
        for i in range(len(p["cowl"]) - 1): f += [(i * n + k, i * n + (k + 1) % n, (i + 1) * n + (k + 1) % n, (i + 1) * n + k) for k in range(n)]
        mesh("cowl", v, f, None, [M["livery"]])
        ring("intake", x + .36, y, z - .32 * big, [(.02, .02), (.0, .17 * big), (.2, .2 * big)], [M["dark"]], 18)
        ring("exhaust", x + 5.2, y + .36 * side, z + .05, [(0, .17), (.7, .15), (.66, .02)], [M["hot"]], 14)
    k = r / 1.965
    ring("spinner", x, y, z, [(-.42 * k, .01), (-.3 * k, .13 * k), (0, .26 * k), (.34 * k, .31 * k), (.36 * k, .02)], [M["metal"]], 20)
    v, f = [], []
    for b in range(p["blades"]):
        a = 2 * math.pi * (b + .22) / p["blades"]
        for i, (q, c, tw) in enumerate([(.12, .07, 1.1), (.3, .115, .9), (.6, .13, .6), (.88, .11, .42), (1.0, .05, .36)]):
            for sx, sg in ((-1, -1), (1, 1)):
                o = sx * c * r * .5; dx, dt = o * math.sin(tw), o * math.cos(tw)
                v.append((x + .1 * k + dx, y + r * q * math.sin(a) + dt * math.cos(a), z + r * q * math.cos(a) - dt * math.sin(a)))
        o = len(v) - 10; f += [(o + 2 * i, o + 2 * i + 1, o + 2 * i + 3, o + 2 * i + 2) for i in range(4)]
    mesh("blades", v, f, None, [M["dark"]])

def pods(s, M):
    """The ATR's wheel fairings on the lower sides."""
    p = s["pods"]
    for side in (1, -1):
        ln = p["x1"] - p["x0"]; ring("pod", p["x0"], p["y"] * side * .84, p["z"], [(ln * t, max(.01, p["r"] * math.sin(math.pi * t) ** .5)) for t in (i / 14 for i in range(15))], [M["belly"]], 20)

def legs(M):
    for side in (1, -1):
        rod("strut", (2.62, .5 * side, -.42), (2.72, 2.62 * side, .7), .09, M["grey"], .35)
        rod("leg", (3.0, .42 * side, -.5), (3.18, 1.2 * side, -1.12), .08, M["grey"], .4)
        tyre(3.2, 1.27 * side, -1.16, .23, M)
    rod("fork", (1.12, 0, -.45), (1.0, 0.001, -1.1), .05, M["metal"]); tyre(1.0, 0, -1.2, .19, M)

def helicopter(s, M):
    """Engine cover, mast and blades, the fan in the tail, end plates and skids."""
    R = s["rotor"]; ln = 3.5
    ring("cover", 1.75, 0, .98, [(ln * t, max(.01, .5 * math.sin(math.pi * min(1, t * 1.02)) ** .5)) for t in (i / 14 for i in range(15))], [M["livery"]], 24)
    for side in (1, -1): ring("exhaust", 4.55, .24 * side, 1.12, [(0, .16), (.62, .15), (.6, .02)], [M["hot"]], 14)
    v = [(R["x"] + .11 * math.cos(2 * math.pi * k / 12), .11 * math.sin(2 * math.pi * k / 12), z) for z in (1.2, R["z"] + .06) for k in range(12)]
    mesh("mast", v, [(k, (k + 1) % 12, 12 + (k + 1) % 12, 12 + k) for k in range(12)] + [tuple(range(12, 24))], None, [M["dark"]])
    v, f = [], []
    for b in range(R["blades"]):
        a = 2 * math.pi * (b + .32) / R["blades"]; c, d = math.cos(a), math.sin(a)
        for q, w in ((.03, .06), (.14, .07), (.18, .15), (.94, .15), (1, .09)):
            for off, up in ((-w, 0), (w * .2, .035), (w, .004), (w * .2, -.02)): v.append((R["x"] + R["r"] * q * c - off * d, R["r"] * q * d + off * c, R["z"] + up + .32 * q ** 1.6))
        o = len(v) - 20; f += [(o + 4 * i + k, o + 4 * i + (k + 1) % 4, o + 4 * i + 4 + (k + 1) % 4, o + 4 * i + 4 + k) for i in range(4) for k in range(4)]
    mesh("blades", v, f, None, [M["dark"]], sharp=35)
    for side in (1, -1):   # the fan in the tail: a dark disc in a pale ring on each face, with its blades
        cx, cz, y, n = 9.42, .34, .125 * side, 28
        def disc(name, r0, r1, dy, m): mesh(name, [(cx + r * math.cos(2 * math.pi * k / n), y + dy * side, cz + r * math.sin(2 * math.pi * k / n)) for r in (r0, r1) for k in range(n)], [(k, (k + 1) % n, n + (k + 1) % n, n + k) for k in range(n)], None, [m])
        disc("duct", .5, .59, .012, M["metal"]); disc("hole", .001, .5, .0, M["dark"]); disc("hub", .001, .15, .02, M["grey"])
        v = []
        for b in range(10):
            a = 2 * math.pi * b / 10
            v += [(cx + r * math.cos(a) - w * math.sin(a), y + .008 * side, cz + r * math.sin(a) + w * math.cos(a)) for r, w in ((.14, -.03), (.14, .03), (.49, .04), (.49, -.04))]
        mesh("fanblades", v, [tuple(range(4 * b, 4 * b + 4)) for b in range(10)], None, [M["fan"]])
        plate = [(6.75, 1.22, -.05), (7.3, 1.22, -.1), (7.75, 1.22, .95), (7.35, 1.22, 1.0)]; m = 4
        mesh("plate", [(x, (yy + d) * side, z) for d in (-.02, .02) for x, yy, z in plate], [(3, 2, 1, 0), (4, 5, 6, 7)] + [(k, (k + 1) % m, m + (k + 1) % m, m + k) for k in range(m)], None, [M["livery"]], sharp=30)
        sx = [(.75, -1.42), (.95, -1.56), (1.3, -1.6), (4.6, -1.6)]
        for p, q in zip(sx, sx[1:]): tube((p[0], 1.02 * side, p[1]), (q[0], 1.02 * side, q[1]), .045, M["dark"])
        for x in (1.75, 3.75): tube((x, .4 * side, -.92), (x, .82 * side, -1.12), .04, M["dark"]); tube((x, .82 * side, -1.12), (x, 1.02 * side, -1.58), .04, M["dark"])

def tube(a, b, r, m, seg=8):
    """A round pipe between two points."""
    d = [q - p for p, q in zip(a, b)]; ln = math.sqrt(sum(q * q for q in d)); d = [q / ln for q in d]
    h = (0, 0, 1) if abs(d[2]) < .9 else (1, 0, 0); cr = lambda p, q: (p[1] * q[2] - p[2] * q[1], p[2] * q[0] - p[0] * q[2], p[0] * q[1] - p[1] * q[0])
    u = cr(d, h); l = math.sqrt(sum(q * q for q in u)); u = [q / l for q in u]; w = cr(d, u); v = []
    for p in (a, b): v += [tuple(p[i] + r * (math.cos(t) * u[i] + math.sin(t) * w[i]) for i in range(3)) for t in (2 * math.pi * k / seg for k in range(seg))]
    mesh("tube", v, [(k, (k + 1) % seg, seg + (k + 1) % seg, seg + k) for k in range(seg)], None, [m])

def tyre(x, y, z, r, M):
    n, v, f = 20, [], []
    prof = [(-.07, .55), (-.075, .85), (-.045, 1), (.045, 1), (.075, .85), (.07, .55)]
    for dy, q in prof: v += [(x + r * q * math.cos(2 * math.pi * k / n), y + dy, z + r * q * math.sin(2 * math.pi * k / n)) for k in range(n)]
    for i in range(5): f += [(i * n + k, i * n + (k + 1) % n, (i + 1) * n + (k + 1) % n, (i + 1) * n + k) for k in range(n)]
    f += [tuple(range(n)), tuple(range(5 * n, 6 * n))]; mesh("tyre", v, f, None, [M["dark"]], sharp=40)

def fairing(s, M):
    """The belly bulge where the wing meets the fuselage, and the canoe-shaped covers under the flaps."""
    x0, x1 = s["wing"][0][1] - 2.4, s["wing"][0][1] + s["wing"][0][2] + 4.2
    v, f, n, m = [], [], 24, 20
    for i in range(m + 1):
        t = i / m; k = max(.02, math.sin(math.pi * t) ** .55); x = x0 + (x1 - x0) * t
        for j in range(n):
            a = 2 * math.pi * j / n
            v.append((x, s["half_w"] * 1.07 * k * math.sin(a), -s["half_h"] * .52 + s["half_h"] * .66 * k * math.cos(a)))
    for i in range(m):
        for j in range(n): f.append((i * n + j, i * n + (j + 1) % n, (i + 1) * n + (j + 1) % n, (i + 1) * n + j))
    mesh("belly", v, f, None, [M["belly"]])
    W = s["wing"]
    for side in (1, -1):
        for y in (q * W[-1][0] for q in (.21, .45, .61, .75)):
            for a, b in zip(W, W[1:]):
                if a[0] <= y <= b[0]:
                    t = (y - a[0]) / (b[0] - a[0]); le, c, z = (a[i] + (b[i] - a[i]) * t for i in (1, 2, 3))
            ln = W[0][2] * .1 + c * .4
            ring("canoe", le + c * .56, y * side, z - c * .035 - .14, [(0, .01), (ln * .12, .055 * ln), (ln * .35, .095 * ln), (ln * .7, .07 * ln), (ln, .01)], [M["grey"]], 12)

# --- Paint ------------------------------------------------------------------------------------------------------

def paint_fuselage(s, path, W=2048, H=1024):
    """Drawn at twice the size and brought down. Across is nose to tail, down is once round from the top."""
    k = 2; im = Image.new("RGB", (W * k, H * k), (156, 163, 170) if s.get("grey") else (241, 243, 245)); d = ImageDraw.Draw(im); L = s["length"]
    X = lambda x: x / L * W * k
    def V(x, z, side):
        """Row of a point at height z on one side at x."""
        t, l, _ = outline(s, x); c = max(-1, min(1, (z - (t + l) / 2) / max(.001, (t - l) / 2))); a = math.acos(c) / (2 * math.pi)
        return (a if side > 0 else 1 - a) * H * k
    def box(x, z, w, h, **kw):
        for sd in (1, -1):
            y0, y1 = sorted((V(x, z + h / 2, sd), V(x, z - h / 2, sd))); d.rounded_rectangle((X(x - w / 2), y0, X(x + w / 2), y1), radius=w * .42 / L * W * k, **kw)
    if "legs" in s:   # a light plane: big cabin windows and one stripe down the side
        d.line([(X(x / 10), V(x / 10, .08 - .0 * x, 1)) for x in range(3, 80)], fill=(27, 74, 150), width=26); d.line([(X(x / 10), V(x / 10, .08, -1)) for x in range(3, 80)], fill=(27, 74, 150), width=26)
        glass = (22, 29, 40)
        d.polygon([(X(1.78), 0), (X(2.3), 0), (X(2.3), V(2.3, .46, 1)), (X(1.86), V(1.86, .33, 1))], fill=glass); d.polygon([(X(1.78), H * k), (X(2.3), H * k), (X(2.3), V(2.3, .46, -1)), (X(1.86), V(1.86, .33, -1))], fill=glass)
        d.polygon([(X(3.72), 0), (X(4.3), 0), (X(4.3), V(4.3, .4, 1)), (X(3.8), V(3.8, .5, 1))], fill=glass); d.polygon([(X(3.72), H * k), (X(4.3), H * k), (X(4.3), V(4.3, .4, -1)), (X(3.8), V(3.8, .5, -1))], fill=glass)
        for sd in (1, -1):
            for q in ([(1.98, .26), (2.42, .56), (2.92, .56), (2.92, .24)], [(3.02, .24), (3.02, .56), (3.5, .54), (3.66, .28)]): d.polygon([(X(x), V(x, z, sd)) for x, z in q], fill=glass)
            d.line([(X(x), V(x, z, sd)) for x, z in [(1.95, .2), (1.98, -.42), (2.95, -.42), (2.97, .6)]], fill=(150, 157, 165), width=5)
        im.resize((W, H), Image.LANCZOS).save(path); return
    if "rotor" in s:
        blue, glass = (20, 58, 128), (20, 27, 38)
        for sd in (1, -1):
            poly = lambda q, c: d.polygon([(X(x), V(x, z, sd)) for x, z in q], fill=c)
            line = lambda q, c=(150, 157, 165), w=5: d.line([(X(x), V(x, z, sd)) for x, z in q], fill=c, width=w)
            poly([(x / 10, -.42 + max(0, x - 38) * .032) for x in range(0, 90)] + [(x / 10, max(-.99, outline(s, x / 10)[1])) for x in range(89, -1, -1)], blue)
            y0 = 0 if sd > 0 else H * k
            d.polygon([(X(.16), V(.16, -.34, sd)), (X(.16), y0), (X(1.42), y0), (X(1.36), V(1.36, .62, sd)), (X(1.12), V(1.12, -.3, sd))], fill=glass)
            poly([(1.28, -.3), (1.52, .6), (2.32, .68), (2.32, -.3)], glass); poly([(2.5, -.12), (2.5, .66), (3.35, .66), (3.35, -.12)], glass)
            line([(1.2, -.36), (1.2, -.85), (2.4, -.9), (2.4, .74)]); line([(2.4, .74), (3.45, .74), (3.45, -.9), (2.4, -.9)])
        im.resize((W, H), Image.LANCZOS).save(path); return
    # Light grey underneath, with a soft edge.
    for sd in (1, -1):
        pts = [(X(x), V(x, -.59 * s["half_h"] if x < s["tail_from"] else -.59 * s["half_h"] + (x - s["tail_from"]) * .16, sd)) for x in [i * L / 60 for i in range(61)]]
        d.polygon(pts + [(W * k, H * k / 2), (0, H * k / 2)], fill=(142, 149, 157) if s.get("grey") else (206, 211, 216))
    im = im.filter(ImageFilter.GaussianBlur(5)); d = ImageDraw.Draw(im)
    seam = (140, 147, 154) if s.get("grey") else (214, 218, 222)
    for x in (L * q for q in (.086, .2, .325, .45, .57, .69, .82, .91)): d.line((X(x), 0, X(x), H * k), fill=seam, width=3)
    for z in (.64 * s["half_h"], -.19 * s["half_h"]):
        for sd in (1, -1): d.line([(X(x), V(x, z, sd)) for x in [6 + i for i in range(int(L) - 18)]], fill=seam, width=2)
    a, b, z = s["windows"]; w, h = s["window"]; x = a
    while x < b:
        if all(abs(x - q) > .95 for q in s["doors"]):
            box(x, z, w + .13, h + .13, fill=(196, 201, 207)); box(x, z, w, h, fill=(24, 30, 40))
        x += s.get("pane", .61)
    for q in s["doors"]:
        k3 = s["half_h"] / 2.97; box(q, .32 * k3, 1.12 if k3 > .9 else .86, 1.98 * (k3 ** .25), outline=(120, 128, 138), width=4); box(q, .72 * k3, .22, .32, fill=(30, 36, 46))
    for x in (L * .232, L * .723):   # cargo doors, right side only
        y0, y1 = V(x, -.32 * s["half_h"], 1), V(x, -.77 * s["half_h"], 1); d.rounded_rectangle((X(x - 1.35), y0, X(x + 1.35), y1), radius=16, outline=(150, 157, 165), width=4)
    # Four windscreen panes, wrapped round the nose.
    glass = (14, 18, 26)
    for sd in (1, -1):
        for pane in ([(1.98, 1.02, 0), (2.75, 1.72, 0), (3.0, 1.62, .9), (2.3, .82, .95)], [(2.42, .8, 1), (3.12, 1.6, 1), (4.35, 1.62, 1), (4.05, .74, 1)]):
            pts = []
            for x, zz, out in pane:
                x *= s["nose_len"] / 8.6; zz *= s["half_h"] / 2.97
                y = V(x, zz, sd)
                if out == 0: y = (0 if sd > 0 else H * k) + (sd * 9)
                pts.append((X(x), y))
            d.polygon(pts, fill=glass)
            d.line(pts + pts[:1], fill=(120, 126, 134), width=4)
    im.resize((W, H), Image.LANCZOS).save(path)

def paint_wing(s, stations, path, size=1024, slats=True):
    """Leading edge metal, slat, flap, aileron and spoiler lines. Top half: upper side; bottom half: underside."""
    k = 2; im = Image.new("RGB", (size * k, size * k), (198, 203, 209)); d = ImageDraw.Draw(im)
    x0 = min(q[1] for q in stations); x1 = max(q[1] + q[2] for q in stations); far = stations[-1][0]
    def P(y, share, half):
        for a, b in zip(stations, stations[1:]):
            if a[0] <= y <= b[0]: t = (y - a[0]) / (b[0] - a[0]); le, c = a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t; break
        return ((le + c * share - x0) / (x1 - x0) * size * k, size * k - (y / far * .5 + half * .5) * size * k)
    ys = [far * i / 60 for i in range(61)]
    for half in (0, 1):
        body = (190, 196, 203) if half == 0 else (178, 184, 191)
        d.polygon([P(y, 0, half) for y in ys] + [P(y, 1, half) for y in ys[::-1]], fill=body)
        if not slats:
            d.line([P(y, .7, half) for y in ys], fill=(150, 156, 163), width=4); continue
        d.polygon([P(y, -.03, half) for y in ys[6:]] + [P(y, .075, half) for y in ys[:5:-1]], fill=(226, 230, 234))
        line = lambda pts, c=(128, 135, 143), w=4: d.line(pts, fill=c, width=w)
        line([P(y, .13, half) for y in ys[6:56]]); line([P(y, .74, half) for y in ys[6:54]])
        for y in (.1, .22, .36, .5, .62, .74, .86): line([P(far * y, 0, half), P(far * y, .13, half)])
        for y in (.33, .41, .66, .88): line([P(far * y, .74, half), P(far * y, 1, half)])
        if half == 0:
            line([P(y, .6, 0) for y in ys[8:40]])
            for y in (.14, .22, .3, .42, .5, .58, .66): line([P(far * y, .6, 0), P(far * y, .74, 0)])
            d.polygon([P(y, .745, 0) for y in ys[6:40]] + [P(y, 1, 0) for y in ys[39:5:-1]], fill=(204, 209, 214))
        for y in range(3, int(far), 2): line([P(min(y, far), .16, half), P(min(y, far), .58, half)], (181, 187, 194) if half == 0 else (168, 174, 181), 2)
    im.resize((size, size), Image.LANCZOS).save(path)

def shadow_picture(o, length, path, n=256, r=44.0):
    """The plane from above as a soft black shape on nothing, 88 m across, nose to the left."""
    im = Image.new("L", (n * 2, n * 2), 0); d = ImageDraw.Draw(im); k = n / r
    vs = [(n + (v.co.x - length / 2) * k, n - v.co.y * k) for v in o.data.vertices]
    for p in o.data.polygons: d.polygon([vs[i] for i in p.vertices], fill=255)
    a = im.resize((n, n), Image.LANCZOS).filter(ImageFilter.GaussianBlur(2.4)); out = Image.new("RGBA", (n, n), (0, 3, 8, 0)); out.putalpha(a); out.save(path)

def material(name, colour=(1, 1, 1), rough=.4, metal=0.0, image=None, coat=0.0):
    m = bpy.data.materials.new(name); m.use_nodes = True; b = m.node_tree.nodes["Principled BSDF"]
    b.inputs["Base Color"].default_value = (*colour, 1); b.inputs["Roughness"].default_value = rough; b.inputs["Metallic"].default_value = metal
    if coat: b.inputs["Coat Weight"].default_value = coat; b.inputs["Coat Roughness"].default_value = .06
    if image:
        t = m.node_tree.nodes.new("ShaderNodeTexImage"); t.image = bpy.data.images.load(os.path.abspath(image)); m.node_tree.links.new(t.outputs["Color"], b.inputs["Base Color"])
    m.use_backface_culling = False
    return m

def build(code, out):
    s = SPECS[code]; os.makedirs(out, exist_ok=True)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    a, b, c = (os.path.join(out, f"{code}-{n}.png") for n in ("body", "wing", "stab"))
    paint_fuselage(s, a); paint_wing(s, s["wing"], b); paint_wing(s, s["stab"], c, 256, False)
    M = dict(body=material("paint", rough=.28, image=a, coat=.6), wing=material("wing", rough=.42, metal=.15, image=b), stab=material("stab", rough=.38, image=c),
             livery=material("livery", (.012, .06, .32), .25, coat=.6), metal=material("metal", (.86, .87, .89), .16, 1), dark=material("dark", (.012, .013, .016), .55),
             fan=material("fan", (.09, .095, .105), .3, .8), hot=material("hot", (.23, .21, .19), .34, .9), grey=material("grey", (.52, .55, .59), .4), belly=material("belly", (.61, .64, .67), .34, coat=.4))
    if s.get("grey"): M["livery"] = M["belly"] = M["grey"]
    fuselage(s, [M["body"]])
    if "high" not in s: fairing(s, M)
    if "pods" in s: pods(s, M)
    if "rotor" in s: helicopter(s, M)
    if "legs" in s: legs(M); prop(s, 0, M)
    for side, n in ((1, "right"), (-1, "left")):
        surface(f"wing-{n}", s["wing"], [M["wing"]], side, twist=.035); surface(f"stab-{n}", s["stab"], [M["stab"]], side)
        if "engine" in s: engine(s, side, M)
        elif "prop" in s and s["prop"]["y"]: prop(s, side, M)
    surface("fin", s["fin"], [M["livery"]], upright=True)
    # Same middle and the way glTF expects it: the app turns the plane about its centre.
    root = bpy.data.objects.new(code, None); bpy.context.collection.objects.link(root)
    for o in list(bpy.context.collection.objects):
        if o is not root and o.parent is None: o.parent = root
    root.location = (-s["length"] / 2, 0, 0)
    # One mesh per paint, so the graphics chip gets a handful of draws and not dozens.
    ms = [o for o in bpy.context.collection.objects if o.type == "MESH"]
    bpy.context.view_layer.update()
    with bpy.context.temp_override(active_object=ms[0], object=ms[0], selected_objects=ms, selected_editable_objects=ms): bpy.ops.object.join()
    o = ms[0]; o.name = code
    bpy.context.view_layer.objects.active = o
    return o

if __name__ == "__main__":
    code, out = sys.argv[-2], sys.argv[-1]
    o = build(code, out); tris = sum(len(p.vertices) - 2 for p in o.data.polygons)
    glb = os.path.join(out, f"{code}.glb")
    bpy.ops.export_scene.gltf(filepath=glb, export_format="GLB", export_image_format="WEBP", export_image_quality=84, export_yup=True, export_apply=True, export_tangents=False)
    bpy.ops.wm.usd_export(filepath=os.path.join(out, f"{code}.usdz"), convert_orientation=True, export_global_up_selection="Y", export_global_forward_selection="NEGATIVE_Z", export_materials=True, generate_preview_surface=True, export_textures_mode="NEW")
    shadow_picture(o, SPECS[code]["length"], os.path.join(out, f"{code}-shadow.png"))
    print(code, tris, "triangles", os.path.getsize(glb), "bytes glb", os.path.getsize(os.path.join(out, f"{code}.usdz")), "bytes usdz")
