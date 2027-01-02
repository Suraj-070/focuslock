"""Runs FocusLock on a virtual phone: opens each screen, takes a picture, and checks blocking."""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.suraj.focuslock"
FIRST = "com.android.chrome"
SECOND = "com.google.android.deskclock"


def adb(*args, **kw):
    return subprocess.run(["adb", *args], capture_output=True, **kw).stdout


def sh(command, **kw):
    return adb("shell", command, **kw).decode(errors="replace")


def nodes():
    for _ in range(4):
        sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml")
        xml = sh("cat /sdcard/ui.xml")
        if xml.startswith("<?xml"):
            return list(ET.fromstring(xml.encode()).iter("node"))
        time.sleep(1)
    return []


def label(n):
    return (n.get("text") or n.get("content-desc") or "").strip()


def find(text):
    """The middle of the element with exactly this label, or else one containing it."""
    all_nodes = nodes()
    wanted = text.lower()
    match = [n for n in all_nodes if label(n).lower() == wanted] or [
        n for n in all_nodes if wanted in label(n).lower()
    ]
    if not match:
        return None
    # The tab bar comes after the headings, so a tab name means the last match.
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", match[-1].get("bounds")))
    return (x1 + x2) // 2, (y1 + y2) // 2


def shot(name):
    with open(f"screens/{name}.png", "wb") as f:
        f.write(adb("exec-out", "screencap", "-p"))


def fail(message):
    shot("failure")
    with open("screens/log.txt", "wb") as f:
        f.write(adb("logcat", "-d", "-t", "600"))
    print("FAILED:", message)
    print("On screen:", [label(n) for n in nodes() if label(n)])
    print(sh("logcat -d -b crash"))
    sys.exit(1)


def expect(text, seconds=15):
    end = time.time() + seconds
    while time.time() < end:
        at = find(text)
        if at:
            return at
        time.sleep(1)
    fail(f"did not see '{text}'")


def tap(text, hold=0):
    for _ in range(4):
        at = find(text)
        if at:
            x, y = at
            if hold:
                sh(f"input swipe {x} {y} {x} {y} {hold}")
            else:
                sh(f"input tap {x} {y}")
            time.sleep(1.5)
            return
        sh("input swipe 540 1800 540 900 300")  # scroll down and look again
        time.sleep(1)
    fail(f"nothing to tap called '{text}'")


def launch(package):
    sh(f"monkey -p {package} -c android.intent.category.LAUNCHER 1")
    time.sleep(4)


os.makedirs("screens", exist_ok=True)
adb("install", "-r", "app/build/outputs/apk/debug/app-debug.apk", check=True)
for command in (
    f"appops set {PKG} GET_USAGE_STATS allow",
    f"appops set {PKG} SYSTEM_ALERT_WINDOW allow",
    f"pm grant {PKG} android.permission.POST_NOTIFICATIONS",
    f"dumpsys deviceidle whitelist +{PKG}",
):
    sh(command)

launch(PKG)
expect("Welcome to FocusLock")
shot("00-setup")
sh(f"am force-stop {PKG}")

# Skip first-run setup and block two apps.
settings = f"""<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="onboarded" value="true" />
    <boolean name="typeUnlock" value="false" />
    <set name="apps_Study"><string>{FIRST}</string><string>{SECOND}</string></set>
    <set name="watched"><string>{FIRST}</string></set>
</map>
"""
sh(f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/focus.xml'", input=settings.encode())
sh("logcat -c")

launch(PKG)
expect("Start focusing")
shot("01-today")
for number, tab in ((2, "Insights"), (3, "Apps"), (4, "You")):
    tap(tab)
    shot(f"{number:02}-{tab.lower()}")
for number, page in enumerate(
    ("My progress", "Schedules", "Appearance", "Strict and unlock", "Block screen", "Blocker health", "More"), 5
):
    tap(page)
    shot(f"{number:02}-{page.split()[0].lower()}")
    sh("input keyevent BACK")
    time.sleep(1)
    sh("input swipe 540 900 540 1800 300")
    time.sleep(1)

# Each tab keeps its own page: tapping You again goes back to its first one.
tap("Schedules")
tap("Today")
tap("You")
expect("New schedule")
tap("You")
expect("Blocker health")

tap("Today")
tap("Start focusing")
shot("12-new-session")
tap("Hold to start", hold=1500)
expect("Emergency unlock")
shot("13-running")

launch(FIRST)
expect("is locked")
shot("14-block-screen")
tap("Emergency unlock")
tap("Just bored")
time.sleep(3)
if find("is locked"):
    fail("the app stayed blocked after an emergency unlock")

launch(SECOND)
expect("is locked")  # the other app must still be blocked
sh("input keyevent HOME")
time.sleep(1)

launch(PKG)
expect("Lock now")
shot("15-unlocked")
tap("Lock now")
launch(FIRST)
expect("is locked")  # blocked again

crashes = sh("logcat -d -b crash")
if PKG in crashes:
    fail("the app crashed")
print("All screens opened and blocking works.")
