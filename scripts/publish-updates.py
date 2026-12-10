#!/usr/bin/env python3
"""Prepare signed APK metadata and publish a new GitHub Releases catalog."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import runpy
import shutil
import subprocess
import tempfile

SIGNING = runpy.run_path(str(Path(__file__).with_name("verify-signed-apks.py")))
MODULES = dict(SIGNING["artifact_modules"](core_only=True) + SIGNING["artifact_modules"](addons_only=True))
CHANNELS = {"debug": ".debug", "release": ""}
PACKAGE_IDS = {package + suffix for package in MODULES.values() for suffix in CHANNELS.values()}
LEGACY_PACKAGE_IDS = {package + suffix for module, package in MODULES.items()
                      if module not in SIGNING["FEATURE_MODULES"] for suffix in CHANNELS.values()}
TARGETS = {
    "all-official": tuple(MODULES),
    "add-ons": tuple(module for module in MODULES if module != "app"),
    "home-screens": ("app", "addon-files", "addon-home-assistant", "addon-proxmox"),
    "home-assistant-only": ("addon-home-assistant",),
    "proxmox-only": ("addon-proxmox",),
    "core-and-files": ("app", "addon-files"),
    "files-only": ("addon-files",),
    "most-used-only": ("addon-most-used",),
    "core-only": ("app",),
    **{module.removeprefix("addon-") + "-only": (module,) for module in SIGNING["FEATURE_MODULES"]},
}
MANIFEST = "updates-v2.json"
LEGACY_MANIFEST = "updates-v1.json"
APK_LIMIT = 256 * 1024 * 1024
TAG = re.compile(r"modular-updates-[0-9]{1,20}-[0-9]{1,6}")


def release_entry(path, package, tag):
    badging = subprocess.check_output([SIGNING["android_tool"]("aapt2"), "dump", "badging", path], text=True)
    details = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'",
                        badging, re.MULTILINE)
    if not details or details[1] != package:
        raise ValueError(f"Wrong APK package: {path}")
    with path.open("rb") as apk:
        digest = hashlib.file_digest(apk, "sha256").hexdigest()
    return dict(packageName=package, versionCode=int(details[2]), versionName=details[3], tag=tag,
                size=path.stat().st_size, sha256=digest)


def checked_manifest(data):
    version = data.get("schemaVersion")
    if version not in (1, 2) or not isinstance(data.get("packages"), list):
        raise ValueError("Unexpected update manifest schema")
    allowed_packages = LEGACY_PACKAGE_IDS if version == 1 else PACKAGE_IDS
    entries = {}
    for row in data["packages"]:
        package = row["packageName"]
        if (package not in allowed_packages or package in entries
                or type(row["versionCode"]) is not int or row["versionCode"] <= 0
                or not 0 < len(row["versionName"].strip()) <= 80
                or not TAG.fullmatch(row["tag"])
                or type(row["size"]) is not int or not 0 < row["size"] <= APK_LIMIT
                or not re.fullmatch(r"[0-9a-f]{64}", row["sha256"])):
            raise ValueError(f"Invalid update manifest entry: {package}")
        entries[package] = row
    return entries


def merge_catalog(previous, proposed, *, skip_stale_debug=False):
    catalog = checked_manifest(previous)
    incoming = checked_manifest(proposed)
    added = []
    for name, row in incoming.items():
        old = catalog.get(name)
        if old and row["versionCode"] < old["versionCode"]:
            if skip_stale_debug and name.endswith(CHANNELS["debug"]):
                continue
            raise ValueError(f"{name} versionCode is older than the published version")
        if not old or row["versionCode"] > old["versionCode"]:
            catalog[name] = row
            added.append(name)
    return dict(schemaVersion=2, packages=[catalog[key] for key in sorted(catalog)]), added


def legacy_catalog(catalog):
    entries = checked_manifest(catalog)
    return dict(schemaVersion=1, packages=[row for name, row in entries.items() if name in LEGACY_PACKAGE_IDS])


def build_tasks(target, channel, include_reference=False):
    modules = TARGETS[target]
    if include_reference and target == "core-and-files":
        modules += ("reference-sort-alphabetical", "addon-most-used")
    return [f":{module}:assemble{variant.capitalize()}"
            for module in modules for variant in SIGNING["selected_variants"](channel)]


def stage(target, tag, directory, channel="both"):
    if not TAG.fullmatch(tag):
        raise ValueError("Unexpected release tag")
    directory.mkdir(parents=True, exist_ok=True)
    entries = []
    for module in TARGETS[target]:
        for variant in SIGNING["selected_variants"](channel):
            name = f"{module}-{variant}.apk"
            path = Path(module, "build", "outputs", "apk", variant, name)
            entries.append(release_entry(path, MODULES[module] + CHANNELS[variant], tag))
            shutil.copyfile(path, directory / name)
    data = dict(schemaVersion=2, packages=entries)
    checked_manifest(data)
    (directory / MANIFEST).write_text(json.dumps(data, indent=2) + "\n")


def previous_release(repository, directory):
    response = subprocess.run(["gh", "api", f"repos/{repository}/releases/latest"],
                              capture_output=True, text=True)
    if response.returncode:
        if "HTTP 404" in response.stderr:
            return dict(schemaVersion=2, packages=[])
        raise RuntimeError("Could not read the current GitHub release")
    release = json.loads(response.stdout)
    manifest = MANIFEST if any(asset["name"] == MANIFEST for asset in release["assets"]) else LEGACY_MANIFEST
    subprocess.run(["gh", "release", "download", release["tag_name"], "--repo", repository,
                    "--pattern", manifest, "--dir", directory], check=True)
    return json.loads((Path(directory) / manifest).read_text())


def publish(directory, *, skip_stale_debug=False):
    repository = os.environ["GITHUB_REPOSITORY"]
    source = os.environ["GITHUB_SHA"]
    proposed = json.loads((directory / MANIFEST).read_text())
    with tempfile.TemporaryDirectory() as scratch:
        previous = previous_release(repository, scratch)
    catalog, added = merge_catalog(previous, proposed, skip_stale_debug=skip_stale_debug)
    if not added:
        print("No selected package is newer than its published version.")
        return
    if not previous["packages"] and len(added) != len(PACKAGE_IDS):
        raise ValueError("The first update release requires the all-official build target.")
    incoming = checked_manifest(proposed)
    tag, = {incoming[package]["tag"] for package in added}
    assets = []
    notes = ["### Updated APKs", ""]
    for module, base in MODULES.items():
        for channel, suffix in CHANNELS.items():
            package = base + suffix
            if package in added:
                assets.append(directory / f"{module}-{channel}.apk")
                notes.append(f"- `{module}-{channel}.apk` · {incoming[package]['versionName']}")
    notes += ["", "Modular Settings checks this release catalog and installs each package separately."]
    # The current catalog carries forward download tags for every earlier package.
    # gh release create stages the assets before making the release public.
    (directory / MANIFEST).write_text(json.dumps(catalog, indent=2) + "\n")
    (directory / LEGACY_MANIFEST).write_text(json.dumps(legacy_catalog(catalog), indent=2) + "\n")
    subprocess.run(["gh", "release", "create", tag, "--repo", repository, "--target", source, "--latest",
                    "--title", f"Modular APK updates ({tag.removeprefix('modular-updates-')})",
                    "--notes", "\n".join(notes), directory / MANIFEST, directory / LEGACY_MANIFEST, *assets], check=True)


def main():
    parser = argparse.ArgumentParser()
    commands = parser.add_subparsers(dest="command", required=True)
    prepare = commands.add_parser("stage")
    prepare.add_argument("--target", choices=TARGETS, required=True)
    prepare.add_argument("--tag", required=True)
    prepare.add_argument("--channel", choices=("both", *CHANNELS), default="both")
    prepare.add_argument("directory", type=Path)
    tasks = commands.add_parser("build-tasks")
    tasks.add_argument("--target", choices=TARGETS, required=True)
    tasks.add_argument("--channel", choices=("both", *CHANNELS), default="both")
    tasks.add_argument("--include-reference", action="store_true")
    release = commands.add_parser("publish")
    release.add_argument("--skip-stale-debug", action="store_true")
    release.add_argument("directory", type=Path)
    args = parser.parse_args()
    if args.command == "stage":
        stage(args.target, args.tag, args.directory, args.channel)
    elif args.command == "build-tasks":
        print(*build_tasks(args.target, args.channel, args.include_reference))
    else:
        publish(args.directory, skip_stale_debug=args.skip_stale_debug)


if __name__ == "__main__":
    main()
