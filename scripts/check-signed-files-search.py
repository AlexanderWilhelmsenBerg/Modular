import re
import subprocess
import time
from xml.etree import ElementTree

variant = "debug"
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

def seek(*labels, timeout=35, scroll=False, description=False):
    screen = re.findall(r"(\d+)x(\d+)", shell("wm", "size"))
    width, height = map(int, screen[-1])
    deadline = time.monotonic() + timeout
    searched = {label.lower() for label in labels}
    last_tree = None
    while time.monotonic() < deadline:
        last_tree = tree()
        target = (next((node for node in last_tree.iter('node')
                        if node.get('content-desc', '').lower() in searched), None)
                  if description else find(last_tree, searched))
        if target is not None:
            return target
        if scroll:
            shell("input", "swipe", str(width//2), str(height*7//8), str(width//2), str(height//4), "350")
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


def type_text(text):
    shell("input", "text", text.replace(" ", "%s"))

files = base + ".addon.files.debug"
try:
    print(adb("install", "core.apk"), adb("install", "files.apk"), flush=True)
    assert version(core) == 7 and version(files) == 12
    shell("appops", "set", files, "MANAGE_EXTERNAL_STORAGE", "allow")
    shell("mkdir", "-p", "/sdcard/Download/Phase2-Navigation")
    shell("cmd", "package", "set-home-activity", core + "/" + base + ".MainActivity")
    shell("am", "force-stop", "com.google.android.apps.nexuslauncher")
    launcher()
    shell("input", "keyevent", "KEYCODE_HOME")
    for attempt in range(3):
        root = tree()
        gears = [node for node in root.iter("node") if node.get("content-desc") == "Settings"
                 and node.get("package") == core]
        if gears:
            tap(max(gears, key=lambda node: int(re.findall(r"\d+", node.get("bounds", ""))[-2])))
        try:
            seek("Modular settings", timeout=6)
            break
        except AssertionError:
            if attempt == 2:
                raise
    tap(seek("Search", scroll=True))
    tap(seek("Modular Files", scroll=True, timeout=45))
    shell("input", "keyevent", "KEYCODE_BACK")
    shell("input", "keyevent", "KEYCODE_BACK")
    tap(seek("Search apps", timeout=30, description=True))
    type_text("Downloads")
    tap(seek("Search Downloads", timeout=35))
    tap(seek("Search apps", description=True))
    type_text("Phase2-Nav")
    assert find(tree(), {"phase2-navigation"}) is None
    tap(seek("Search"))
    tap(seek("Phase2-Navigation", timeout=30))
    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        foreground = shell("dumpsys", "activity", "activities").split("topResumedActivity=")[-1][:220]
        if files in foreground:
            break
        time.sleep(0.6)
    assert files in foreground, foreground
    seek("Phase2-Navigation", timeout=25)
    print("Signed Core discovered the opt-in Files scope and opened the selected Downloads folder.", flush=True)
except Exception:
    print(adb("logcat", "-d", "-s", "LauncherSearch:D", check=False)[-5000:], flush=True)
    print("Foreground:", shell("dumpsys", "activity", "activities").split("topResumedActivity=")[-1][:220], flush=True)
    raise
