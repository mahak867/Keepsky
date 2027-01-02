"""Proves on an emulator that the build for testers brings itself up to date and keeps what is in it.

    python3 tools/update_proof.py FOLDER      with app-100.apk, app-101.apk, app-102.apk and forged-101.apk in it

The app asks http://10.0.2.2:8099/update.json, which is this script. Pictures go to out/update.
"""
import functools
import hashlib
import http.server
import json
import pathlib
import re
import subprocess
import sys
import threading
import time
import xml.etree.ElementTree as ET

APP = "xyz.mahakf.keepsky.test"
folder = pathlib.Path(sys.argv[1])
web = pathlib.Path("out/web"); web.mkdir(parents=True, exist_ok=True)
shots = pathlib.Path("out/update"); shots.mkdir(parents=True, exist_ok=True)
seen: list[str] = []


def adb(*words, quiet=True, timeout=90):
    r = subprocess.run(["adb", *words], capture_output=True, timeout=timeout)
    out = r.stdout.decode(errors="replace") + r.stderr.decode(errors="replace")
    if not quiet: print(out.strip())
    return out


def sh(command, **more): return adb("shell", command, **more)


def shot(name):
    raw = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout
    (shots / f"{name}.png").write_bytes(raw)


def screen():
    for _ in range(8):
        sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml", timeout=60)
        text = adb("exec-out", "cat", "/sdcard/ui.xml").replace("\u2019", "'")
        if "<hierarchy" in text:
            # A slow emulator's own launcher stalls now and then, and says so over everything else.
            if "isn't responding" in text:
                box = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', text)
                if box: a, b, c, d = map(int, box.groups()); sh(f"input tap {(a + c) // 2} {(b + d) // 2}")
                time.sleep(3)
                continue
            return [(n.get("text") or n.get("content-desc") or "", [int(v) for v in re.findall(r"\d+", n.get("bounds"))], n.get("checked")) for n in ET.fromstring(text[text.index("<?xml"):text.rindex(">") + 1]).iter("node")]
        time.sleep(1)
    return []


def find(words, exact=False, tries=20):
    for _ in range(tries):
        for text, box, _ in screen():
            if (text.lower() == words.lower()) if exact else (words.lower() in text.lower()): return box
        time.sleep(1)
    return None


def tap(words, exact=False, tries=20, must=True):
    box = find(words, exact, tries)
    if box is None:
        if must: fail(f'"{words}" is nowhere on the screen')
        return False
    sh(f"input tap {(box[0] + box[2]) // 2} {(box[1] + box[3]) // 2}")
    time.sleep(1.5)
    return True


def alive(): return "emulator" in adb("devices").split("attached")[-1]


def last_words():
    """What the phone and the machine under it said last, when the emulator is gone."""
    print("".join((shots / "log.txt").read_text(errors="replace").splitlines(keepends=True)[-120:]))
    print(subprocess.run("sudo dmesg | tail -15", shell=True, capture_output=True, text=True).stdout)


def fail(why):
    if not alive(): last_words(); sys.exit(f"NOT PROVEN: the emulator itself stopped. {why}")
    shot("failed")
    print("On screen:", [t for t, _, _ in screen() if t][:60])
    print(sh("logcat -d -t 300 '*:W'")[-6000:])
    sys.exit(f"NOT PROVEN: {why}")


def version(): return int((re.findall(r"versionCode=(\d+)", sh(f"dumpsys package {APP}")) or ["0"])[0])


def wait_version(code, seconds=120, helping=True):
    """Waits for [code], and taps through whatever the phone asks on the way, noting each question."""
    end = time.time() + seconds
    while time.time() < end:
        if version() == code: return True
        if helping:
            texts = [t for t, _, _ in screen()]
            for question, answer in (("allow from this source", "Allow from this source"), ("isn't allowed to install", "Settings"), ("not allowed to install", "Settings"), ("update this app", "Update"), ("update this app", "Update anyway")):
                # The app's own hint names the switch too, inside a longer sentence.
                if any(question == t.lower() if question == "allow from this source" else question in t.lower() for t in texts):
                    if question not in seen: seen.append(question); shot(f"asked-{len(seen)}")
                    tap(answer, exact=True, tries=1, must=False)
                    if question == "allow from this source":
                        sh("input keyevent BACK"); time.sleep(4); shot("allowed")
                        # Some versions of Android close the app when it is allowed, and then it is opened again by hand.
                        if not any("My flights" in t or "update this app" in t for t, _, _ in screen()): start()
        time.sleep(1)
    return False


def serve(file):
    for f in web.iterdir(): f.unlink()
    raw = (folder / file).read_bytes()
    code = int(re.findall(r"\d+", file)[0])
    (web / f"keepsky-{code}.apk").write_bytes(raw)
    (web / "update.json").write_text(json.dumps({"versionCode": code, "versionName": f"0.1.0 ({code})", "apk": f"keepsky-{code}.apk", "size": len(raw), "sha256": hashlib.sha256(raw).hexdigest()}))


def start():
    sh(f"am start -W -n {APP}/app.keepsky.MainActivity")
    time.sleep(3)


def reveal(words):
    """Scrolls until [words] stand clear of the phone's own buttons, which a tap would hit instead."""
    for _ in range(8):
        box = find(words, tries=1)
        if box and box[3] < 2100: return
        sh(f"input swipe 500 1500 500 {1100 if box else 700} 400"); time.sleep(1.5)
    fail(f"{words} can't be scrolled to")


def still_there(when):
    if not find("BA 117"): fail(f"the flight is gone {when}")
    shot(f"flights-{when}")
    tap("Settings", exact=True)
    reveal("Miles instead")
    sizes = screen()
    at = next((b for t, b, _ in sizes if "Miles instead" in t), None)
    on = at and any(c == "true" and b[1] <= (at[1] + at[3]) // 2 <= b[3] for _, b, c in sizes)
    shot(f"settings-{when}")
    if not on: fail(f"the setting is gone {when}")
    sh("input keyevent BACK"); time.sleep(1)


handler = functools.partial(http.server.SimpleHTTPRequestHandler, directory=str(web))
server = http.server.ThreadingHTTPServer(("0.0.0.0", 8099), handler)
threading.Thread(target=server.serve_forever, daemon=True).start()

subprocess.Popen(["adb", "logcat", "-v", "time", "*:I"], stdout=open(shots / "log.txt", "w"), stderr=subprocess.STDOUT)
sh("settings put global hide_error_dialogs 1")
time.sleep(15)
for k in ("animator_duration_scale", "window_animation_scale", "transition_animation_scale"): sh(f"settings put global {k} 0")

# As from a browser: installed by hand, and not by the app itself.
adb("push", str(folder / "app-100.apk"), "/data/local/tmp/first.apk")
print(sh("pm install -i com.google.android.packageinstaller /data/local/tmp/first.apk").strip())
if version() != 100: fail("the first version didn't install")
start(); shot("first-start")
tap("Skip", exact=True); tap("Skip", exact=True, tries=3, must=False)
sh("am start -n " + f"{APP}/app.keepsky.MainActivity" + " -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'BA 117 LHR to JFK Sun 14 Mar 2027, 11:25 Arrives 14:20\nBA 178 JFK to LHR Sun 21 Mar 2027, 08:00 Arrives 19:55'")
time.sleep(3); shot("sharing")
tap("Add 2 flights")
time.sleep(4); shot("added")
if not find("BA 117"): fail("the flight wasn't added")
start()
tap("Settings", exact=True)
reveal("Miles instead")
tap("Miles instead"); sh("input keyevent BACK"); time.sleep(1)
still_there("before")

# 1. A newer version that somebody else signed.
serve("forged-101.apk")
sh(f"am force-stop {APP}"); start()
tap("Update", exact=True)
wait_version(101, 45)
if not find("doesn't come from Keepsky"): fail("the forged version wasn't refused")
shot("forged-refused")
if version() != 100: fail("the forged version was installed")
print("PROVEN: a version signed with another key is refused")

# 2. The real one, on a tap.
serve("app-101.apk")
sh(f"am force-stop {APP}"); start()
if not find("A new version is ready"): fail("nothing said that there is a new version")
shot("new-version")
tap("Update", exact=True)
if not wait_version(101): fail("the tap didn't bring the new version")
print("PROVEN: updated on a tap. The phone asked:", seen or "nothing")
time.sleep(4); sh("cmd statusbar expand-notifications"); time.sleep(4); shot("updated-note"); sh("cmd statusbar collapse")
start(); still_there("after-tap")
print("PROVEN: the flight and the setting survived")

# 3. The next one, with the app closed and nobody there. The clock goes on by seven hours, since it looks every six.
serve("app-102.apk")
sh("input keyevent HOME"); time.sleep(2)
adb("root"); time.sleep(3); adb("wait-for-device")
subprocess.Popen(["adb", "logcat", "-v", "time", "-T", "1", "*:I"], stdout=open(shots / "log.txt", "a"), stderr=subprocess.STDOUT)
sh("settings put global auto_time 0"); sh("cmd battery unplug; cmd battery set level 90")
sh(f"date @{int(time.time()) + 7 * 3600}"); time.sleep(3)
done = False
tried = set()
for _ in range(12):
    # "JOB #u0a148/3: …", or with the name of who planned it in front, as WorkManager does from Android 14 on.
    for line in [l for l in sh("dumpsys jobscheduler").splitlines() if re.search(r"^\s*JOB .*/\d+: ", l) and APP in l]:
        job = re.search(r"/(\d+): ", line).group(1)
        said = [sh(f"cmd jobscheduler run -f {who} {APP} {job}").strip() for who in ("", "-n androidx.work.systemjobscheduler")]
        if line not in tried: tried.add(line); print(line.strip()[:160], "->", said)
    if wait_version(102, 12, helping=False): done = True; break
shot("alone")
if not done:
    print("\n".join(l for l in sh("dumpsys jobscheduler").splitlines() if APP in l)[:4000])
    print("\n".join([l for l in (shots / "log.txt").read_text(errors="replace").splitlines() if "WM-" in l or "eepsky" in l][-40:]))
    fail("the next version didn't come by itself")
print("PROVEN: the next version came by itself, without a tap")
start(); still_there("after-alone")
print("PROVEN: the flight and the setting survived again")

# Not part of the proof: a planned flight's own page, where the emulator's own drawing program has stopped before.
def host(): print(subprocess.run("sudo dmesg | tail -25; free -m", shell=True, capture_output=True, text=True).stdout)
try:
    subprocess.run(["adb", "logcat", "-G", "8M"])
    tap("BA 117", must=False)
    for i in range(4):
        time.sleep(3)
        if not alive() or not (shot(f"flight-page-{i}") or (shots / f"flight-page-{i}.png").stat().st_size):
            print(f"The emulator stopped on a planned flight's page, {3 * (i + 1)} seconds after the tap"); host(); last_words(); break
    else: print("The page of a planned flight opened"); host()
except subprocess.TimeoutExpired:
    print("The emulator stopped answering on a planned flight's page"); host()
