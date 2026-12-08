import json
import os
import re
import subprocess
import time
from xml.etree import ElementTree

variant = os.environ["VARIANT"]
base = "io.github.alexanderwilhelmsenberg.modular"
suffix = ".debug" if variant == "debug" else ""
core = base + suffix

def adb(*args, check=True):
    result = subprocess.run(["adb", *args], capture_output=True, text=True, check=check, timeout=45)
    return result.stdout

def shell(*args, check=True):
    return adb("shell", *args, check=check)

def tree():
    shell("uiautomator", "dump", "/sdcard/updater.xml", check=False)
    xml = adb("exec-out", "cat", "/sdcard/updater.xml", check=False)
    try:
        return ElementTree.fromstring(xml)
    except ElementTree.ParseError:
        return ElementTree.Element("empty")

def find(nodes, labels):
    return next((node for node in nodes.iter("node") if any(
        node.attrib.get(key, "").lower() in labels for key in ("text", "content-desc")
    )), None)

def seek(*labels, timeout=35, scroll=False):
    deadline = time.monotonic() + timeout
    searched = {label.lower() for label in labels}
    last_tree = None
    while time.monotonic() < deadline:
        last_tree = tree()
        target = find(last_tree, searched)
        if target is not None:
            return target
        if scroll:
            shell("input", "swipe", "160", "510", "160", "232", "260")
        time.sleep(.35)
    print("Visible UI:", [n.attrib.get("text") or n.attrib.get("content-desc")
                          for n in last_tree.iter("node")], flush=True)
    raise AssertionError(f"Missing {labels}")

def tap(node):
    x1,y1,x2,y2 = map(int, re.findall(r"\d+", node.attrib["bounds"]))
    shell("input", "tap", str((x1+x2)//2), str((y1+y2)//2))

def version(package):
    match = re.search(r"\bversionCode=(\d+)\b", shell("dumpsys", "package", package))
    return int(match[1]) if match else None

def launcher():
    activity = core + "/" + base + ".MainActivity"
    print(shell("am", "start", "-W", "-a", "android.intent.action.MAIN", "-c",
                "android.intent.category.LAUNCHER", "-n", activity).strip(), flush=True)


try:
    print(adb("install", "core.apk"), flush=True)
    assert version(core) == 5
    shell("cmd", "package", "set-home-activity", core + "/" + base + ".MainActivity")
    launcher()
    tap(seek("Settings"))
    seek("1 update available", timeout=45)
    tap(seek("Updates"))
    seek("Installed 0.1.4" + ("-debug" if suffix else "") + " · Available 0.1.5" + ("-debug" if suffix else ""))
    tap(seek("Update Modular Core", scroll=True))
    # This emulator has never granted install permission to Modular.
    allow = seek("Allow from this source")
    tap(allow)
    assert "allow" in shell("appops", "get", core, "REQUEST_INSTALL_PACKAGES")
    shell("input", "keyevent", "KEYCODE_BACK")
    tap(seek("Update", "Install", timeout=150))
    deadline = time.monotonic() + 60
    while version(core) != 6 and time.monotonic() < deadline:
        time.sleep(.8)
    assert version(core) == 6
    print(f"{variant}: Settings offered and installed the signed Core APK (versionCode 6)", flush=True)

    # Android's package installer finishes its own activity after swapping Core.
    # Wait for it to settle and reopen the launcher the way a user can from its app icon.
    time.sleep(3)
    print("Resolved HOME:", shell("cmd", "package", "resolve-activity", "--brief",
                                   "-a", "android.intent.action.MAIN", "-c",
                                   "android.intent.category.HOME").strip(), flush=True)
    for attempt in range(3):
        launcher()
        try:
            tap(seek("Settings", timeout=8))
            break
        except AssertionError:
            if attempt == 2:
                raise
    tap(seek("Updates", scroll=True))
    seek("You’re up to date.", timeout=45)
    shell("input", "keyevent", "KEYCODE_BACK")
    tap(seek("Advanced", scroll=True))
    tap(seek("Backup & restore", scroll=True))
    tap(seek("Save to Downloads", scroll=True))
    deadline = time.monotonic() + 45
    backup_path = None
    while time.monotonic() < deadline:
        files = shell("ls", "-1", "/sdcard/Download", check=False).splitlines()
        names = [name for name in files if re.fullmatch(r"Modular-backup-[0-9-]+\.json", name)]
        if len(names) == 1:
            backup_path = names[0]
            break
        time.sleep(.6)
    assert backup_path is not None, "No published backup appeared in Downloads"
    seek(f"Saved {backup_path} to Downloads.")
    backup = json.loads(adb("exec-out", "cat", f"/sdcard/Download/{backup_path}"))
    assert backup["format"] == "modular-launcher-backup" and backup["version"] == 1
    print(f"{variant}: Settings badge, 0.1.5 installation, and valid backup file in Downloads passed", flush=True)
except Exception:
    print("Foreground:", shell("dumpsys", "activity", "activities").split("topResumedActivity=")[-1][:240], flush=True)
    print(adb("logcat", "-d", "-b", "crash", "-t", "100", check=False), flush=True)
    print(ElementTree.tostring(tree(), encoding="unicode")[:4000], flush=True)
    raise
