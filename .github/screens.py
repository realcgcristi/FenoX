import os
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


def installed(expected):
    info = adb("shell", "dumpsys", "package", package).decode()
    if not re.search(r"(?m)^\s*versionName=" + re.escape(expected) + r"\s*$", info):
        raise RuntimeError(f"Expected installed FenoX {expected}")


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
        if "Allow FenoX to send you notifications?" in labels:
            prompt = labels.get("ALLOW")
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
    labels = [node.get("text") or node.get("content-desc") for node in window().iter("node")]
    print([value[:80] for value in labels if value], flush=True)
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


def swipe(x1, y1, x2, y2, duration=520):
    adb("shell", "input", "swipe", *map(str, (x1, y1, x2, y2, duration)))
    time.sleep(1)


def drag(start, end):
    adb("shell", "input", "draganddrop", *start, *end, "2200")
    time.sleep(1)


def explore():
    tap("Quick Look · FenoX.png")
    find("Open")
    screen("quick-look")
    swipe(610, 785, 80, 785)
    find("File 2 of 2")
    find("Type.kt")
    screen("quick-code")
    tap("Previous file")
    find("File 1 of 2")
    back()
    drag(find("FenoX.png"), find("Type.kt"))
    find("2 selected")
    screen("range")
    back()
    tap("Sources")
    find("Type.kt")
    swipe(140, 970, 580, 970)
    find("FenoX.png")
    swipe(580, 970, 140, 970)
    find("Quick Look · Type.kt")
    tap("More options")
    tap("Folder history")
    find("Previous folder")
    screen("history")
    tap("Previous folder")
    find("FenoX.png")
    tap("More options")
    tap("Dual panes")
    find("Hold and drag to the other pane")
    screen("dual")
    drag(find("FenoX.png"), ("340", "1150"))
    find("Move here")
    screen("drop")
    tap("Copy here")
    time.sleep(2)
    adb("shell", "cmp", "/sdcard/FenoX.png", "/sdcard/Download/FenoX.png")
    tap("Select Type.kt")
    tap("Transfer")
    tap("Cancel")
    back()
    tap("Close")
    find("Type.kt")


def customize():
    tap("Customize home")
    find("Pin Downloads")
    screen("customize")
    tap("Pin Downloads")
    find("Unpin Downloads")
    tap("Move Documents down")
    tap("Hide Apps")
    tap("OK")
    find("Pinned")
    screen("pinned")
    tap("Customize home")
    tap("Reset shortcuts")
    tap("OK")
    find("Apps")


def large():
    adb("shell", "mkdir -p /sdcard/Download/Alphabet && cd /sdcard/Download/Alphabet && "
        "for c in A B C D E F G H I J K L M N O P Q R S T U V W X Y Z; do "
        "for i in 1 2 3 4 5 6 7 8 9 10; do echo $c$i > $c$i.txt; done; done")
    tap("Settings")
    tap("Compact mode")
    back()
    tap("Downloads")
    tap("Alphabet")
    find("A1.txt")
    screen("compact")
    x, y = find("Fast scroll")
    scroll = subprocess.Popen(["adb", "shell", "input", "swipe", x, y, x, "1500", "4600"])
    time.sleep(2.4)
    Path("fast.png").write_bytes(adb("exec-out", "screencap", "-p"))
    if scroll.wait(timeout=12):
        raise RuntimeError("Could not drag the scrollbar")
    time.sleep(1)
    find("Z10.txt")
    screen("last")
    back()
    back()
    tap("Settings")
    tap("Compact mode")
    back()


def covers():
    objects = [
        "<< /Type /Catalog /Pages 2 0 R >>",
        "<< /Type /Pages /Count 1 /Kids [3 0 R] >>",
        "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 400] /Contents 4 0 R "
        "/Resources << /Font << /F1 5 0 R >> >> >>",
        "",
        "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
    ]
    content = "0.12 g 0 255 300 145 re f 1 g BT /F1 36 Tf 20 300 Td (FenoX) Tj ET"
    objects[3] = f"<< /Length {len(content)} >>\nstream\n{content}\nendstream"
    pdf = "%PDF-1.4\n"
    offsets = []
    for index, obj in enumerate(objects, 1):
        offsets.append(len(pdf))
        pdf += f"{index} 0 obj\n{obj}\nendobj\n"
    start = len(pdf)
    pdf += f"xref\n0 {len(objects) + 1}\n0000000000 65535 f \n"
    pdf += "".join(f"{offset:010d} 00000 n \n" for offset in offsets)
    pdf += f"trailer << /Size {len(objects)+1} /Root 1 0 R >>\nstartxref\n{start}\n%%EOF\n"
    Path("/tmp/Guide.pdf").write_text(pdf)
    adb("push", "/tmp/Guide.pdf", "/sdcard/Download/Guide.pdf")
    adb("push", "candidate.apk", "/sdcard/Download/FenoX.apk")
    adb("shell", "mkdir", "-p", "/sdcard/Download/Icons")
    adb("push", "app/src/main/res/mipmap-xxxhdpi/ic_launcher.png", "/sdcard/Download/Icons/Icon.png")
    back()
    find("FenoX.apk")
    find("Guide.pdf")
    screen("covers")
    tap("Quick Look · Guide.pdf")
    find("Zoom in")
    screen("pdf")
    back()
    tap("Grid view")
    screen("cover-grid")
    tap("More options")
    tap("Dual panes")
    adb("shell", "wm", "size", "1467x1200")
    find("Hold and drag to the other pane")
    screen("dual-wide")


def transfers():
    base = "/sdcard/Download"
    target = base + "/Inbox"
    adb("shell", "pm", "grant", package, "android.permission.POST_NOTIFICATIONS")
    adb("shell", f"mkdir -p {target} {base}/Bulk && cd {base} && echo original > Queue.txt && "
        "cd Bulk && for i in $(seq 1 4000); do echo $i > $i.txt; done")
    tap("Downloads")
    tap("Bulk", hold=True)
    tap("Copy")
    tap("Inbox")

    def pause():
        x, y = find("Copy here")
        adb("shell", f"input tap {x} {y}; sleep 0.8; input tap 560 1445")
        find("Resume")
        adb("shell", f"test ! -e {target}/Bulk")

    pause()
    screen("paused-transfer")
    tap("More options")
    tap("Show hidden files")
    find("This folder is empty")
    back()
    tap("Queue.txt", hold=True)
    tap("Cut")
    tap("Inbox")
    tap("Move here")
    find("Resume")
    tap("Paused · Inbox")
    find("File transfers")
    find("Queue.txt")
    screen("queue")
    tap("Close")
    adb("shell", f"cd {base} && mv Queue.txt Original.txt && echo replacement > Queue.txt")
    tap("Cancel transfer of Bulk")
    time.sleep(4)
    adb("shell", f"cd {target} && test ! -e Bulk && test ! -e Queue.txt && test -z \"$(ls -A)\"")
    adb("shell", f"cd {base} && grep -q replacement Queue.txt && grep -q original Original.txt")
    print("Queue skipped replacement. No partial files after cancel.", flush=True)
    back()
    tap("Bulk", hold=True)
    tap("Copy")
    tap("Inbox")
    pause()
    tap("Resume")
    adb("shell", "input", "keyevent", "HOME")
    for _ in range(90):
        if adb("shell", f"test -f {target}/Bulk/4000.txt && echo done || echo waiting").strip() == b"done":
            break
        time.sleep(1)
    else:
        raise RuntimeError("Copy did not finish in the background")
    adb("shell", f"cd {target}/Bulk && test $(ls | wc -l) -eq 4000 && cmp 4000.txt {base}/Bulk/4000.txt")
    adb("shell", "am", "start", "-W", "-n", package + "/com.local.filemanager.MainActivity")
    find("Bulk")
    screen("copied")
    tap("Clear clipboard")
    back()
    tap("Original.txt", hold=True)
    tap("Cut")
    tap("Inbox")
    tap("Move here")
    find("Original.txt")
    adb("shell", f"test ! -e {base}/Original.txt && grep -q original {target}/Original.txt")
    screen("moved")
    print("Background copy and move verified.", flush=True)


flow = sys.argv[1] if len(sys.argv) > 1 else "debug"
if flow != "debug":
    adb("install", "previous.apk" if flow == "upgrade" else "candidate.apk")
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
if flow == "transfers":
    transfers()
    covers()
    diagnostics.terminate()
    sys.exit(0)
if flow == "upgrade":
    tap("Settings")
    tap("Liquid Glass")
    find("Reduce transparency")
    time.sleep(2)
    installed(os.environ["PREVIOUS_VERSION"])
    if b"Success" not in adb("install", "-r", "candidate.apk"):
        raise RuntimeError("Could not upgrade")
    installed(os.environ["CANDIDATE_VERSION"])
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
for _ in range(5):
    if any(n.get("text") == "Check for updates" for n in window().iter("node")):
        break
    swipe(370, 1320, 370, 380, 500)
tap("Check for updates")
find("Close")
screen("updates")
back()
for _ in range(5):
    if any(n.get("text") == "Appearance" for n in window().iter("node")):
        break
    swipe(375, 460, 375, 1400, 450)
tap("Liquid Glass")
find("Reduce transparency")
tap("Reduce transparency")
screen("solid")
tap("Reduce transparency")
tap("Material 3")
find("Appearance")
tap("Navigate up")
customize()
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
explore()
tap("Grid view")
find("List view")
screen("grid")
tap("Sort")
tap("More columns")
find("4 columns")
back()
screen("denser-grid")
tap("Sort")
tap("Fewer columns")
back()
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
back()
back()
find("Downloads")
large()
diagnostics.terminate()
