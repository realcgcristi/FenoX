import hashlib
import json
import os
import re
import sqlite3
import subprocess
import sys
import tempfile
import time
from datetime import datetime, timezone
from pathlib import Path
from xml.etree import ElementTree

package = "com.realcgcristi.FenoX"
component = package + "/com.local.filemanager.MainActivity"
downloads = "/sdcard/Download"
output = Path("device-review")


def adb(*args, data=None):
    return subprocess.check_output(["adb", *map(str, args)], input=data, timeout=60)


def shell(*args):
    return adb("shell", *args).decode().strip()


def isolated():
    avd = os.environ.get("FENOX_TEST_AVD")
    if not avd or (sys.argv[1] != "performance" and avd != "fenox-checks"):
        raise SystemExit("Use the disposable fenox-checks AVD only")
    serial = adb("get-serialno").decode().strip()
    if not re.fullmatch("emulator-[0-9]+", serial) or not any(
        shell("getprop", name) == "1" for name in ("ro.kernel.qemu", "ro.boot.qemu")
    ):
        raise SystemExit("Expected one Android emulator")
    if adb("emu", "avd", "name").decode().splitlines()[0] != avd:
        raise SystemExit("Wrong AVD")
    shell("run-as", package, "id")
    shell(f"mkdir -p {downloads} && test -z \"$(ls -A {downloads})\"")
    shell("wm", "size", "720x1600")
    shell("wm", "density", "320")
    output.mkdir(exist_ok=True)


def reset(clear=True):
    if clear:
        shell("pm", "clear", package)
    shell("appops", "set", package, "MANAGE_EXTERNAL_STORAGE", "allow")
    shell("pm", "grant", package, "android.permission.POST_NOTIFICATIONS")


def launch():
    info = shell("am", "start", "-W", "-n", component, "-a", package + ".shortcut", "--es", "shortcut", "downloads")
    if "Status: ok" not in info:
        raise RuntimeError(info)
    time.sleep(1.5)
    shell("pidof", package)
    return int(re.search(r"TotalTime: (\d+)", info)[1])


def find(label, timeout=20):
    end = time.monotonic() + timeout
    while time.monotonic() < end:
        raw = adb("exec-out", "uiautomator", "dump", "/dev/tty")
        if b"<hierarchy" in raw and b"</hierarchy>" in raw:
            xml = raw[raw.index(b"<hierarchy"):raw.index(b"</hierarchy>") + 12]
            for node in ElementTree.fromstring(xml).iter("node"):
                text = node.get("text", "")
                matched = re.fullmatch(r"\d+\.txt", text) if label is None else any(
                    label.casefold() == value.casefold() for value in (text, node.get("content-desc", ""))
                )
                if matched:
                    x, y, right, bottom = map(int, re.findall(r"-?\d+", node.get("bounds")))
                    return (right + x) // 2, (bottom + y) // 2
        time.sleep(.25)
    raise RuntimeError(f"Could not find {label}")


def tap(label, hold=False):
    point = find(label)
    if hold:
        shell("input", "swipe", *point, *point, 1200)
    else:
        shell("input", "tap", *point)
    time.sleep(.45)


def metrics():
    frames = shell("dumpsys", "gfxinfo", package)
    memory = shell("dumpsys", "meminfo", package)
    values = {"timestamp": datetime.now(timezone.utc).isoformat()}
    for key, text, pattern in [
        ("frames", frames, r"Total frames rendered: (\d+)"),
        ("janky", frames, r"Janky frames: (\d+)"),
        ("p95_ms", frames, r"95th percentile: (\d+)ms"),
        ("pss_kb", memory, r"TOTAL PSS:\s+(\d+)"),
    ]:
        match = re.search(pattern, text)
        if match:
            values[key] = int(match[1])
    return values


def compare(before, after):
    from PIL import Image, ImageChops

    with Image.open(before) as a, Image.open(after) as b:
        if a.size != b.size or b.size != (720, 1600):
            raise RuntimeError(f"Unexpected screenshot dimensions {a.size}, {b.size}")
        # omit the clock, system icons and navigation bar
        area = (0, 76, 720, 1500)
        first = a.crop(area).convert("RGB")
        second = b.crop(area).convert("RGB")
        if max(second.convert("L").histogram()) > second.width * second.height * .995:
            raise RuntimeError(f"Blank screenshot {after}")
        red, green, blue = ImageChops.difference(first, second).split()
        counts = ImageChops.lighter(red, ImageChops.lighter(green, blue)).histogram()
        return sum(counts[33:]) / sum(counts)


def styles():
    settings = (Path(__file__).resolve().parents[1] / "app/src/main/kotlin/com/local/filemanager/data/SettingsStore.kt").read_text()
    block = settings.split("enum class Style(", 1)[1].split(";", 1)[0]
    names = re.findall(r'\b(\w+)\("', block)
    if len(set(names)) != len(names) or len(names) < 30:
        raise RuntimeError(f"Unexpected style list {names}")
    return names


def capture(style):
    shell("am", "force-stop", package)
    shell("run-as", package, "mkdir", "-p", "shared_prefs")
    prefs = ElementTree.Element("map")
    for key, value in [("style", style), ("theme_mode", "Light"), ("transition_mode", "Instant")]:
        ElementTree.SubElement(prefs, "string", name=key).text = value
    adb("shell", "-T", "run-as", package, "sh", "-c", "'cat > shared_prefs/fm_settings.xml'",
        data=ElementTree.tostring(prefs))
    saved = ElementTree.fromstring(shell("run-as", package, "cat", "shared_prefs/fm_settings.xml"))
    if saved.findtext("string[@name='style']") != style:
        raise RuntimeError("Could not set " + style)
    elapsed = launch()
    find("Projects")
    return elapsed, adb("exec-out", "screencap", "-p")


def themes():
    shell("settings", "put", "secure", "immersive_mode_confirmations", "confirmed")
    reset()
    shell(f"cd {downloads} && mkdir Projects && echo sample > Projects/Notes.txt && echo sample > Guide.txt")
    adb("push", Path(__file__).resolve().parents[1] / "app/src/main/res/mipmap-xxxhdpi/ic_launcher.png", downloads + "/Icon.png")
    report = {}
    failures = []
    for name in styles():
        path = output / f"files{name}.png"
        previous = Path("previous-themes") / path.name
        elapsed, data = capture(name)
        path.write_bytes(data)
        row = report[name] = {"launch_ms": elapsed, **metrics()}
        if previous.is_file():
            row["previous"] = compare(previous, path)
        again = output / f"repeat{name}.png"
        again.write_bytes(capture(name)[1])
        row["repeat"] = compare(path, again)
        if row["repeat"] > .08 or row.get("previous", 0) > .12:
            failures.append(name)
        else:
            again.unlink()
        print(name, row, flush=True)
        (output / "themes.json").write_text(json.dumps(report, indent=2))
    if failures:
        raise RuntimeError("Review theme changes in " + ", ".join(failures))


def benchmark():
    reset(clear=False)
    shell("am", "force-stop", package)
    shell(f"cd {downloads} && mkdir Library && cd Library && for i in $(seq 1 10000); do echo $i > $i.txt; done")
    elapsed = launch()
    point = find("Library")
    shell("dumpsys", "gfxinfo", package, "reset")
    start = time.monotonic()
    shell("input", "tap", *point)
    find(None, timeout=90)
    result = {"launch_ms": elapsed, "first_row_observed_ms": round((time.monotonic() - start) * 1000), **metrics()}
    (output / "performance.json").write_text(json.dumps(result, indent=2))
    print(result)


def stop(label, condition):
    x, y = find(label)
    shell(f"input tap {x} {y}; for i in $(seq 1 1200); do "
          f"if {condition}; then am force-stop {package}; exit 0; fi; sleep .025; done; exit 1")
    if shell(f"pidof {package} || true"):
        raise RuntimeError("FenoX did not stop")


def verify(source, moved=False):
    paths = f"{source}/*.txt" + (" Moved/*.txt" if moved else "")
    lines = shell(f"cd {downloads} && sha256sum {paths}").splitlines()
    expected = {f"{i}.txt": hashlib.sha256(f"fixture-{i}\n".encode()).hexdigest() for i in range(1, 1201)}
    for line in lines:
        digest, path = line.split()
        if expected.pop(Path(path).name, None) != digest:
            raise RuntimeError(f"Duplicate or damaged item {path}")
    if expected:
        raise RuntimeError(f"Missing {len(expected)} items in {source}")


def snapshot():
    tap("Backup")
    find(None)
    shell("input", "keycombination", "KEYCODE_CTRL_LEFT", "KEYCODE_K")
    find("Quick actions")
    shell("input", "text", "snapshots")
    tap("Folder snapshots")


def history(expected):
    shell("am", "force-stop", package)
    with tempfile.TemporaryDirectory() as work:
        db = Path(work) / "versions.db"
        files = shell("run-as", package, "ls", "no_backup").splitlines()
        for name in ("versions.db", "versions.db-wal"):
            if name in files:
                (Path(work) / name).write_bytes(adb("exec-out", "run-as", package, "cat", f"no_backup/{name}"))
        with sqlite3.connect(f"file:{db}?mode=ro", uri=True) as conn:
            if conn.execute("PRAGMA integrity_check").fetchone()[0] != "ok":
                raise RuntimeError("Damaged backup index")
            counts = tuple(conn.execute(f"SELECT count(*) FROM {table}").fetchone()[0] for table in ("versions", "entries"))
            if counts != expected:
                raise RuntimeError(f"Expected {expected} versions and entries, found {counts}")


def interrupt():
    for source in ("CopySource", "MoveSource", "Backup"):
        reset()
        shell(f"cd {downloads} && mkdir {source} && cd {source} && "
              "for i in $(seq 1 1200); do echo fixture-$i > $i.txt; done")
        if source == "CopySource":
            shell("mkdir", f"{downloads}/Copied")
            launch()
            tap(source, hold=True)
            tap("Copy")
            tap("Copied")
            stop("Copy here", f"ls {downloads}/Copied/.fenox-*.part/*.txt >/dev/null 2>&1")
            launch()
            shell("test", "!", "-e", f"{downloads}/Copied/{source}")
        elif source == "MoveSource":
            shell("mkdir", f"{downloads}/Moved")
            launch()
            tap(source)
            find(None)
            shell("input", "keycombination", "KEYCODE_CTRL_LEFT", "KEYCODE_A")
            tap("Cut")
            shell("input", "keyevent", "BACK")
            tap("Moved")
            stop("Move here", f"ls {downloads}/Moved/*.txt >/dev/null 2>&1")
            launch()
            shell(f"ls {downloads}/Moved/*.txt >/dev/null && ls {downloads}/{source}/*.txt >/dev/null")
        else:
            launch()
            snapshot()
            stop("Back up now", f"run-as {package} ls no_backup/versions 2>/dev/null | grep -Eq '^[a-f0-9]{{64}}$'")
            history((0, 0))
            launch()
            snapshot()
            tap("Back up now")
            find("Back up now", timeout=120)
            history((1, 1200))
        verify(source, moved=source == "MoveSource")
        with (output / "interruptions.txt").open("a") as log:
            log.write(f"{datetime.now(timezone.utc).isoformat()} {source} passed\n")
        print(f"Verified interruption during {source}", flush=True)


if __name__ == "__main__":
    action = {"themes": themes, "interrupt": interrupt, "performance": benchmark}[sys.argv[1]]
    isolated()
    try:
        action()
    except Exception:
        (output / "failure.png").write_bytes(adb("exec-out", "screencap", "-p"))
        raise
