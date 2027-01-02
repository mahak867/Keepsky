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
sh(S); time.sleep(5); tap("Skip"); tap("Skip", 3)
sh(S + " -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'BA 117 LHR to JFK Sun 14 Mar 2027, 11:25 Arrives 14:20'")
time.sleep(3); tap("Add 1 flight") if find("Add 1 flight", 4) else tap("Add"); time.sleep(3); shot("added", True)
sh("logcat -c")
if find("Departs in") is None: sh(S); time.sleep(2)
tap("BA 117")
ok = True
for i in range(6):
    time.sleep(2)
    if not shot(f"page-{i}", i == 5): ok = False; break
print("RESULT", "page stays" if ok else "emulator stopped", flush=True)
if ok: print(sh("logcat -d '*:E'")[-3000:])
