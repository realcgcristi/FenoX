import re
import subprocess
import time
from pathlib import Path
from xml.etree import ElementTree

package = "com.realcgcristi.FenoX"


def adb(*args):
    return subprocess.check_output(["adb", *args])


def screen(name):
    time.sleep(2)
    if not adb("shell", "pidof", package).strip():
        raise RuntimeError("FenoX stopped")
    Path(f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p"))


def find(label):
    for _ in range(5):
        dump = adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
        if b"dumped" in dump:
            tree = ElementTree.fromstring(adb("exec-out", "cat", "/sdcard/window.xml"))
            if any("Quickstep" in node.get("text", "") and "responding" in node.get("text", "") for node in tree.iter("node")):
                print("Waiting for the emulator launcher")
                wait = next(node for node in tree.iter("node") if node.get("text") == "Wait")
                left, top, right, bottom = map(int, re.findall(r"\d+", wait.get("bounds")))
                adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
                time.sleep(2)
                continue
            for node in tree.iter("node"):
                if label in (node.get("text"), node.get("content-desc")):
                    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
                    return [str((left + right) // 2), str((top + bottom) // 2)]
        time.sleep(1)
    screen("missing")
    raise RuntimeError(f"Missing control {label}")


def tap(label, hold=False):
    point = find(label)
    if hold:
        adb("shell", "input", "swipe", *point, *point, "800")
    else:
        adb("shell", "input", "tap", *point)
    time.sleep(1)


def back():
    adb("shell", "input", "keyevent", "BACK")
    time.sleep(1)


adb("shell", "am", "start", "-W", "-n", package + "/com.local.filemanager.MainActivity")
find("Grant access")
screen("access")
adb("shell", "appops", "set", package, "MANAGE_EXTERNAL_STORAGE", "allow")
adb("shell", "mkdir", "-p", "/sdcard/Download")
adb("shell", "am", "force-stop", package)
adb("shell", "am", "start", "-W", "-n", package + "/com.local.filemanager.MainActivity")
find("Main storage")
screen("home")
tap("Settings")
find("Appearance")
screen("settings")
back()
tap("Main storage")
find("Download")
screen("browser")
tap("Download", hold=True)
find("Copy")
screen("selection")
tap("Copy")
find("Copy here")
time.sleep(4)
screen("clipboard")
tap("Clear clipboard")
back()
adb("push", "app/src/main/kotlin/com/local/filemanager/ui/theme/Type.kt", "/sdcard/Download/Type.kt")
adb("push", "app/src/main/res/mipmap-xxxhdpi/ic_launcher.png", "/sdcard/Download/FenoX.png")
adb("shell", "mkdir", "-p", "/sdcard/Download/Sources")
adb("push", "app/src/main/kotlin/com/local/filemanager/ui/theme/Type.kt", "/sdcard/Download/Sources/Type.kt")
tap("Downloads")
find("FenoX.png")
screen("thumbnails")
tap("Grid view")
find("List view")
screen("grid")
tap("List view")
tap("Search")
adb("shell", "input", "text", "Type")
tap("Search subfolders")
find("Type.kt")
screen("search")
tap("Clear search")
tap("Navigate up")
tap("Type.kt")
find("Undo")
screen("editor")
tap("More options")
find("Go to line")
screen("editor-options")
tap("Syntax colors")
screen("editor-mono")
back()
tap("FenoX.png", hold=True)
tap("Delete")
tap("Move to Trash")
find("Moved to Trash")
back()
tap("Trash")
find("Restore FenoX.png")
screen("trash")
tap("Restore FenoX.png")
find("Trash is empty")
adb("shell", "test", "-s", "/sdcard/Download/FenoX.png")
back()
find("Main storage")
adb("shell", "cmd", "uimode", "night", "yes")
time.sleep(2)
find("Main storage")
screen("dark")
adb("shell", "settings", "put", "system", "font_scale", "1.3")
adb("shell", "wm", "size", "960x1920")
time.sleep(2)
find("Main storage")
screen("large-text")
adb("shell", "wm", "size", "2200x1800")
screen("tablet")
adb("shell", "settings", "put", "system", "font_scale", "1.0")
adb("shell", "wm", "size", "reset")
time.sleep(2)
tap("Settings")
tap("Liquid Glass")
find("Reduce transparency")
screen("glass-settings")
back()
find("Downloads")
screen("glass-dark")
adb("shell", "cmd", "uimode", "night", "no")
time.sleep(2)
find("Downloads")
screen("glass-home")
tap("Main storage")
find("Download")
screen("glass-browser")
adb("shell", "input", "swipe", "800", "1840", "800", "1370", "450")
screen("glass-scroll")
back()
tap("Downloads")
find("FenoX.png")
screen("glass-files")
back()
