import re
import subprocess
import sys
import time
import wave
from pathlib import Path
from xml.etree import ElementTree

package = "com.realcgcristi.FenoX"


def adb(*args):
    return subprocess.check_output(["adb", *args])


def window():
    for _ in range(10):
        dump = adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
        if b"dumped" not in dump:
            time.sleep(1)
            continue
        tree = ElementTree.fromstring(adb("exec-out", "cat", "/sdcard/window.xml"))
        labels = {node.get("text", ""): node for node in tree.iter("node")}
        prompt = None
        if any("Quickstep" in text and "responding" in text for text in labels):
            prompt = labels.get("Close app")
        if any(text.startswith(("Process system ", "System UI ")) and "responding" in text for text in labels):
            prompt = labels.get("Wait")
        if "Viewing full screen" in labels:
            prompt = labels.get("Got it")
        if prompt is None:
            return tree
        adb("shell", "input", "tap", *center(prompt))
        time.sleep(2)
    Path("missing.png").write_bytes(adb("exec-out", "screencap", "-p"))
    raise RuntimeError("The emulator window did not settle")


def center(node):
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    return [str((left + right) // 2), str((top + bottom) // 2)]


def active():
    windows = adb("shell", "dumpsys", "window", "windows").decode(errors="replace")
    if any("mCurrentFocus" in line and ("ANR" in line or "Not Responding" in line) for line in windows.splitlines()):
        window()


def screen(name):
    time.sleep(2)
    active()
    if subprocess.run(["adb", "shell", "pidof", package], stdout=subprocess.DEVNULL).returncode:
        subprocess.run(["adb", "logcat", "-b", "crash", "-d", "-t", "60"])
        raise RuntimeError("FenoX stopped")
    Path(f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p"))
    print(name, flush=True)


def find(label):
    for _ in range(5):
        for node in window().iter("node"):
            if label in (node.get("text"), node.get("content-desc")):
                return center(node)
        time.sleep(1)
    screen("missing")
    raise RuntimeError(f"Missing control {label}")


def tap(label, hold=False):
    point = find(label)
    if hold:
        adb("shell", "input", "swipe", *point, *point, "1800")
    else:
        adb("shell", "input", "tap", *point)
    time.sleep(1)


def back():
    active()
    adb("shell", "input", "keyevent", "BACK")
    time.sleep(1)


with open("/tmp/fenox-logcat.txt", "w") as log:
    diagnostics = subprocess.Popen(["adb", "logcat", "-T", "1", "AndroidRuntime:E", "libc:F", "ActivityManager:W", "*:S"], stdout=log)
adb("shell", "wm", "size", "720x1600")
adb("shell", "wm", "density", "280")
time.sleep(2)
adb("shell", "am", "start", "-W", "-n", package + "/com.local.filemanager.MainActivity")
find("Grant access")
screen("access")
adb("shell", "appops", "set", package, "MANAGE_EXTERNAL_STORAGE", "allow")
adb("shell", "mkdir", "-p", "/sdcard/Download")
adb("shell", "am", "force-stop", package)
adb("shell", "am", "start", "-W", "-n", package + "/com.local.filemanager.MainActivity")
find("Main storage")
screen("home")
if len(sys.argv) > 1:
    tap("Settings")
    tap("Liquid Glass")
    find("Reduce transparency")
    time.sleep(2)
    if b"versionName=1.3" not in adb("shell", "dumpsys", "package", package):
        raise RuntimeError("Missing previous version")
    if b"Success" not in adb("install", "-r", sys.argv[1]):
        raise RuntimeError("Could not upgrade")
    if b"versionName=1.4" not in adb("shell", "dumpsys", "package", package):
        raise RuntimeError("Unexpected upgrade version")
    adb("shell", "am", "start", "-W", "-n", package + "/com.local.filemanager.MainActivity")
    find("Main storage")
    tap("Settings")
    find("Reduce transparency")
    find("Compact mode")
    screen("upgraded")
    tap("Material 3")
    back()
tap("Settings")
find("Appearance")
screen("settings")
adb("shell", "input", "swipe", "370", "1320", "370", "380", "500")
time.sleep(1)
tap("Check for updates")
find("View releases")
screen("updates")
back()
adb("shell", "input", "swipe", "375", "460", "375", "1400", "450")
time.sleep(1)
tap("Liquid Glass")
find("Reduce transparency")
tap("Reduce transparency")
screen("solid")
tap("Reduce transparency")
tap("Material 3")
find("Appearance")
tap("Navigate up")
tap("Main storage")
download = find("Download")
screen("browser")
tap("Download", hold=True)
find("Copy")
screen("selection")
tap("Copy")
find("Copy here")
time.sleep(4)
screen("clipboard")
adb("shell", "input", "tap", *download)
find("Can’t paste a folder into itself")
screen("blocked")
back()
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
tap("Type")
tap("Code")
find("Type.kt")
screen("filtered")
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
adb("shell", "wm", "size", "640x1280")
time.sleep(2)
find("Main storage")
screen("large-text")
adb("shell", "wm", "size", "1467x1200")
screen("tablet")
adb("shell", "settings", "put", "system", "font_scale", "1.0")
adb("shell", "wm", "size", "720x1600")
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
adb("shell", "input", "swipe", "520", "1230", "520", "910", "450")
screen("glass-scroll")
back()
tap("Downloads")
find("FenoX.png")
screen("glass-files")
tap("Sort")
find("Reset folder view")
screen("glass-sort")
back()
tap("Grid view")
find("List view")
screen("glass-grid")
back()
tap("Downloads")
find("List view")
tap("List view")
find("Grid view")
tap("Type.kt", hold=True)
find("Copy")
screen("glass-selection")
tap("More")
find("Copy path")
screen("glass-options")
back()
back()
tap("Type.kt")
find("Undo")
screen("glass-editor")
back()
tap("FenoX.png")
find("Zoom in")
screen("glass-photo")
back()
back()
adb("shell", "wm", "size", "1467x1200")
time.sleep(2)
tap("Main storage")
find("Download")
screen("glass-wide")
back()
adb("shell", "wm", "size", "720x1600")
time.sleep(2)
find("Downloads")

with wave.open("/tmp/Silence.wav", "wb") as track:
    track.setparams((1, 2, 8000, 0, "NONE", "NONE"))
    track.writeframes(bytes(8000 * 2 * 120))
adb("push", "/tmp/Silence.wav", "/sdcard/Download/Silence.wav")
recording = subprocess.Popen(["adb", "shell", "screenrecord", "--size", "240x480", "--time-limit", "4", "/sdcard/Download/Screen.mp4"])
time.sleep(1)
adb("shell", "input", "swipe", "460", "930", "460", "660", "700")
adb("shell", "input", "swipe", "460", "660", "460", "1070", "700")
if recording.wait(timeout=20):
    raise RuntimeError("Could not record the playback sample")
tap("Downloads")
find("Screen.mp4")
screen("media-previews")
tap("Screen.mp4")
time.sleep(6)
find("Mute")
tap("Mute")
find("Unmute")
screen("video")
back()
tap("Silence.wav")
time.sleep(4)
adb("shell", "input", "keyevent", "KEYCODE_MEDIA_PAUSE")
find("Now playing")
find("Play")
tap("Forward 10 seconds")
tap("Playback speed")
tap("1.25×")
tap("Sleep timer")
tap("5 min")
tap("Play")
for attempt in range(12):
    time.sleep(1)
    session = adb("shell", "dumpsys", "media_session").decode(errors="replace")
    if re.search(r"state=(?:PLAYING\b|3\b)", session):
        break
    if attempt == 5:
        tap("Play")
else:
    screen("missing")
    raise RuntimeError("Audio did not resume")
screen("audio")
adb("shell", "input", "keyevent", "KEYCODE_MEDIA_PAUSE")
tap("Sleep timer")
tap("Cancel timer")
find("Play")
screen("paused")
diagnostics.terminate()
