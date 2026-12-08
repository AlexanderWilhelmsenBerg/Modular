import hashlib
import json
import os
import re
from pathlib import Path
import subprocess
import time
from xml.etree import ElementTree

variant = os.environ["VARIANT"]
base = "io.github.alexanderwilhelmsenberg.modular"
suffix = ".debug" if variant == "debug" else ""
core = base + suffix
files = base + ".addon.files" + suffix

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

def installed_sha256(package):
    result = shell("pm", "path", package).strip().splitlines()
    assert len(result) == 1 and result[0].startswith("package:"), result
    source = result[0].removeprefix("package:")
    digest = shell("sha256sum", source).split()[0]
    assert re.fullmatch(r"[a-f0-9]{64}", digest), digest
    return digest

def launcher():
    shell("am", "start", "-W", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER",
          "-n", core + "/" + base + ".MainActivity")

try:
    print(adb("install", "core.apk"), adb("install", "files-before.apk"), flush=True)
    assert version(core) == 4 and version(files) == 10
    published = {entry["packageName"]: entry
                 for entry in json.loads(Path("updates-v1.json").read_text())["packages"]}
    core_before = installed_sha256(core)
    assert core_before == published[core]["sha256"]
    assert installed_sha256(files) != published[files]["sha256"]
    shell("cmd", "package", "set-home-activity", core + "/" + base + ".MainActivity")
    launcher()
    tap(seek("Settings"))
    seek("1 update available", timeout=45, scroll=True)
    tap(seek("Updates", scroll=True))
    seek("Installed 0.1.9" + ("-debug" if suffix else "") + " · Available 0.1.10" + ("-debug" if suffix else ""), scroll=True)
    tap(seek("Update Files", scroll=True))
    # This emulator has never granted install permission to Modular.
    allow = seek("Allow from this source")
    tap(allow)
    assert "allow" in shell("appops", "get", core, "REQUEST_INSTALL_PACKAGES")
    shell("input", "keyevent", "KEYCODE_BACK")
    tap(seek("Update", "Install", timeout=150))
    deadline = time.monotonic() + 60
    while version(files) != 11 and time.monotonic() < deadline:
        time.sleep(.8)
    assert version(files) == 11 and version(core) == 4
    core_after = installed_sha256(core)
    files_after = installed_sha256(files)
    evidence = {
        "channel": variant, "coreVersionCode": version(core), "coreBeforeSha256": core_before,
        "coreAfterSha256": core_after, "filesVersionCode": version(files), "filesSha256": files_after,
    }
    Path("update-fingerprint.json").write_text(json.dumps(evidence, indent=2) + "\n")
    assert core_before == core_after
    assert files_after == published[files]["sha256"]
    launcher()
    tap(seek("Settings"))
    tap(seek("Updates", scroll=True))
    seek("You’re up to date.", timeout=45)
    print(f"{variant}: Settings badge, permission handoff, signed Files update, and cleared badge passed", flush=True)
except Exception:
    with open("update-failure.png", "wb") as screenshot:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=screenshot, timeout=30)
    print("Foreground:", shell("dumpsys", "activity", "activities").split("topResumedActivity=")[-1][:240], flush=True)
    print(ElementTree.tostring(tree(), encoding="unicode")[:12000], flush=True)
    raise
