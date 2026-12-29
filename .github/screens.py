import re
import subprocess
import time
from pathlib import Path
from xml.etree import ElementTree


def adb(*args):
    return subprocess.check_output(["adb", *args])


def screen(name):
    time.sleep(2)
    if not adb("shell", "pidof", "com.local.filemanager").strip():
        raise RuntimeError("FenoX stopped")
    Path(f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p"))


def tap(label, hold=False):
    for _ in range(3):
        adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
        tree = ElementTree.fromstring(adb("exec-out", "cat", "/sdcard/window.xml"))
        for node in tree.iter("node"):
            if label in (node.get("text"), node.get("content-desc")):
                left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
                point = [str((left + right) // 2), str((top + bottom) // 2)]
                if hold:
                    adb("shell", "input", "swipe", *point, *point, "800")
                else:
                    adb("shell", "input", "tap", *point)
                return
        time.sleep(1)
    raise RuntimeError(f"Missing control {label}")


def back():
    adb("shell", "input", "keyevent", "BACK")
    time.sleep(1)


tap("Settings")
screen("settings")
back()
tap("Main storage")
screen("browser")
tap("Download", hold=True)
screen("selection")
back()
back()
adb("push", "app/src/main/kotlin/com/local/filemanager/ui/theme/Type.kt", "/sdcard/Download/Type.kt")
tap("Downloads")
tap("Type.kt")
screen("editor")
back()
back()
