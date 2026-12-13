"""Disposable CI emulator only. Never runs against a connected handheld."""
from pathlib import Path
import subprocess
import time
import xml.etree.ElementTree as ET
import re

out = Path(__file__).resolve().parents[1] / "build"
pkg = "dev.slimp.konkrmcu"


def adb(*args):
    return subprocess.check_output(["adb", "-e", *map(str, args)], timeout=45)


def shell(*args):
    return adb("shell", *args).decode().strip()


def capture(name):
    (out / ("screen-" + name + ".png")).write_bytes(adb("exec-out", "screencap", "-p"))


def screen(label):
    for _ in range(5):
        time.sleep(1)
        shell("uiautomator", "dump", "/data/local/tmp/ui.xml")
        tree = ET.fromstring(shell("cat", "/data/local/tmp/ui.xml"))
        labels = {n.get("text"): n for n in tree.iter("node")}
        if any(value and value.casefold()==label.casefold() for value in labels):
            assert "Support development" not in labels
            return labels
    capture("error")
    raise AssertionError(list(labels))


def tap(node):
    x, y, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    shell("input", "tap", (x+x2)//2, (y+y2)//2)


def start():
    shell("am", "start", "-W", "-n", pkg+"/.MainActivity")
    return screen("Check compatibility")


assert shell("getprop", "ro.kernel.qemu") == "1"
# Restrict locale setup and lifecycle events to the disposable AVD.
adb("root")
adb("wait-for-device")
shell("setprop","persist.sys.locale","ru-RU")
# Wait for the framework to finish booting before installing or launching.
adb("reboot")
time.sleep(4)
adb("wait-for-device")
for _ in range(120):
    time.sleep(1)
    try:
        if shell("getprop","sys.boot_completed")!="1":
            continue
        config=shell("am","get-config")
        if "ru-rRU" in config or "ru-RU" in config:
            break
    except subprocess.CalledProcessError:
        continue
else:
    raise AssertionError("Russian system locale unavailable")
print("System configuration",shell("am","get-config").splitlines()[0])
adb("install", "-r", out/"KONKR-MCU-Flasher-0.1.0-alpha.apk")
shell("wm","size","1080x1920")
shell("wm","density","270")
shell("settings", "put", "system", "accelerometer_rotation", "0")
shell("settings", "put", "system", "user_rotation", "0")
shell("input","keyevent","KEYCODE_WAKEUP")
shell("wm","dismiss-keyguard")
home=start()
capture("portrait")
tap(home["Check compatibility"])
checks=screen("Compatibility checks")
assert any("Failed" in label for label in checks if label)
assert any("Not checked" in label for label in checks if label)
assert any("Unsupported platform" in label for label in checks if label)
capture("checks")
shell("input","keyevent","KEYCODE_BACK")
shell("settings","put","system","user_rotation","1")
time.sleep(2)
labels=screen("Install community firmware")
for label in ("Install community firmware","Restore original firmware"):
    assert labels[label].get("enabled")=="false"
assert "Blocked" in labels
capture("landscape")
shell("input","keyevent","KEYCODE_SLEEP")
time.sleep(2)
shell("input","keyevent","KEYCODE_WAKEUP")
shell("wm","dismiss-keyguard")
screen("Check compatibility")
for _ in range(2):
    shell("input","swipe","800","900","800","100","220")
    time.sleep(.6)
tap(screen("Test controller")["Test controller"])
labels=screen("Controller test")
assert any("Disconnected" in label for label in labels if label)
capture("controller")
shell("input","swipe","800","900","800","100","220")
key="I tested all controls and they work"
assert screen(key)[key].get("enabled")=="false"
shell("input","keyevent","KEYCODE_BACK")
tap(screen("About")["About"])
screen("Close")
capture("about")
shell("am","force-stop",pkg)
start()
print("PASS English UI on Russian Android, blocked actions, rotation, sleep, no-controller gate and cold restart")

adb("install","-r",out/"KONKR-RX-Diagnostics-0.1.0-alpha.apk")
shell("am","start","-W","-n","dev.slimp.konkrrx/dev.slimp.konkrmcu.MainActivity")
labels=screen("KONKR RX Diagnostics")
assert "Hardware launch locked" in labels
assert "Install community firmware" not in labels
capture("rx")
tap(screen("Test controller")["Test controller"])
screen("Controller test")
print("PASS independent RX APK, locked dashboard and controller activity")
