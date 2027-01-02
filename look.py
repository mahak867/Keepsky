import base64, io, re, subprocess, time
from PIL import Image
A = "xyz.mahakf.keepsky.test"
def run(*a, t=60):
    try: return subprocess.run(["adb", *a], capture_output=True, timeout=t).stdout
    except subprocess.TimeoutExpired: return b""
def sh(c): return run("shell", c).decode(errors="replace")
def find(w, tries=10):
    for _ in range(tries):
        sh("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml"); x = run("exec-out", "cat", "/sdcard/u.xml").decode(errors="replace")
        for m in re.finditer(r'(?:text|content-desc)="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x):
            if w in m.group(1): return [int(v) for v in m.groups()[1:]]
        time.sleep(1)
def tap(w, tries=10):
    b = find(w, tries); print("tap", w, b, flush=True)
    if b: sh(f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}"); time.sleep(1.5)
def shot(n, show=False):
    raw = run("exec-out", "screencap", "-p")
    print(n, len(raw), flush=True)
    if show and raw:
        i = Image.open(io.BytesIO(raw)).convert("RGB"); i.thumbnail((400, 900)); o = io.BytesIO(); i.save(o, "JPEG", quality=60)
        print(f"PIC {n} " + base64.b64encode(o.getvalue()).decode(), flush=True)
    return bool(raw)
time.sleep(10)
print(run("install", "app.apk", t=120).decode())
S = f"am start -W -n {A}/app.keepsky.MainActivity"
def where(n):
    time.sleep(4)
    d = sh("dumpsys window windows")
    i = d.find("Window{"); blocks = re.split(r"\n  Window #\d+ ", d)
    for b in blocks:
        if A + "/app.keepsky.MainActivity" in b.split("\n")[0]:
            keep = [l.strip() for l in b.split("\n") if re.search(r"Frames:|mFrame|frame=|layoutInDisplayCutoutMode|fl=|fitSides|fitTypes|CUTOUT", l)]
            print("WHERE", n, " || ".join(keep)[:900], flush=True)
    shot(n, True)
    top = run("exec-out", "screencap", "-p")
    if top:
        im = Image.open(io.BytesIO(top)).convert("RGB"); w, hh = im.size
        print("TOPROWS", n, [im.getpixel((w // 3, y)) for y in (2, 40, 80, 120, 135, 140, 160, 200)], flush=True)
print("CUTOUT", sh("dumpsys display | grep -i cutout | head -3")[:600]); print(sh("wm size; wm density; cmd overlay list | grep -i cutout"))
sh(S); time.sleep(5); tap("Skip"); tap("Skip", 3); where("1-first-start")
sh("input keyevent HOME"); time.sleep(2); sh(f"am kill {A}"); time.sleep(1); sh(S); where("2-after-system-closed-app")
sh("settings put global always_finish_activities 1; input keyevent HOME"); time.sleep(3); sh(S); where("3-activity-made-again")
sh("settings put global always_finish_activities 0")
sh("cmd uimode night no"); where("4-light"); sh("cmd uimode night yes"); where("5-dark")
sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(3); sh("settings put system user_rotation 0"); where("6-turned-and-back")
print(sh(f"cmd locale set-app-locales {A} --locales de-DE")); where("7-other-language")
sh("wm density 380"); where("8-density"); sh("wm density reset")
sh(f"am force-stop {A}"); sh(S); where("9-fresh")
print("RESULT done")
