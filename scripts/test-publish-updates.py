#!/usr/bin/env python3
import runpy
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

PUBLISHER = runpy.run_path(str(Path(__file__).with_name("publish-updates.py")))
MERGE = PUBLISHER["merge_catalog"]
MODULES = PUBLISHER["MODULES"]


def entry(module, version, run, debug=False):
    package = MODULES[module] + (".debug" if debug else "")
    return dict(packageName=package, versionCode=version, versionName=f"version-{version}",
                tag=f"modular-updates-{run}-1", size=512, sha256="a" * 64)


def manifest(*rows, version=2):
    return dict(schemaVersion=version, packages=list(rows))


class CatalogPublishingTest(unittest.TestCase):
    def test_selects_only_the_requested_gradle_variants(self):
        tasks = PUBLISHER["build_tasks"]
        self.assertEqual(tasks("core-only", "debug"), [":app:assembleDebug"])
        self.assertEqual(tasks("files-only", "release"), [":addon-files:assembleRelease"])
        self.assertEqual(tasks("core-only", "both"), [":app:assembleDebug", ":app:assembleRelease"])
        self.assertEqual(tasks("core-and-files", "debug", include_reference=True), [
            ":app:assembleDebug", ":addon-files:assembleDebug",
            ":reference-sort-alphabetical:assembleDebug", ":addon-most-used:assembleDebug",
        ])

    def test_staging_one_channel_never_reads_or_copies_the_other(self):
        stage = PUBLISHER["stage"]
        for variant in ("debug", "release"):
            with self.subTest(variant=variant), TemporaryDirectory() as directory:
                apk = f"app-{variant}.apk"
                expected = entry("app", 5, 10, debug=variant == "debug")
                with patch.dict(stage.__globals__, {"release_entry": lambda *_: expected}), \
                     patch("shutil.copyfile") as copy:
                    destination = Path(directory)
                    stage("core-only", expected["tag"], destination, variant)
                copy.assert_called_once_with(Path(f"app/build/outputs/apk/{variant}/{apk}"), destination / apk)
                self.assertIn(expected["packageName"], (destination / PUBLISHER["MANIFEST"]).read_text())

    def test_independent_update_does_not_change_other_packages_or_channel(self):
        core = entry("app", 4, 1)
        files_release = entry("addon-files", 11, 1)
        files_debug = entry("addon-files", 11, 1, debug=True)
        next_files = entry("addon-files", 12, 2, debug=True)
        merged, changed = MERGE(manifest(core, files_debug, files_release), manifest(next_files))
        self.assertCountEqual(merged["packages"], [core, next_files, files_release])
        self.assertEqual(changed, [next_files["packageName"]])

    def test_version_code_must_increase_for_publication(self):
        old = entry("app", 4, 1)
        same = entry("app", 4, 2)
        self.assertEqual(MERGE(manifest(old), manifest(same)), (manifest(old), []))
        with self.assertRaisesRegex(ValueError, "older than"):
            MERGE(manifest(old), manifest(entry("app", 3, 2)))

    def test_automatic_debug_publication_skips_older_packages_and_keeps_release(self):
        core = entry("app", 8, 1, debug=True)
        release = entry("app", 7, 1)
        new_files = entry("addon-files", 13, 2, debug=True)
        older_core = entry("app", 7, 2, debug=True)
        merged, changed = MERGE(manifest(core, release), manifest(older_core, new_files), skip_stale_debug=True)
        self.assertCountEqual(merged["packages"], [core, release, new_files])
        self.assertEqual(changed, [new_files["packageName"]])
        with self.assertRaisesRegex(ValueError, "older than"):
            MERGE(manifest(release), manifest(entry("app", 6, 2)), skip_stale_debug=True)

    def test_rejects_duplicate_and_bad_hash(self):
        old = entry("addon-proxmox", 3, 1)
        with self.assertRaises(ValueError):
            MERGE(manifest(old, old), manifest())
        with self.assertRaises(ValueError):
            MERGE(manifest(), manifest({**old, "sha256": "bad"}))

    def test_expanded_catalog_keeps_older_core_updates_compatible(self):
        core = entry("app", 9, 2, debug=True)
        calendar = entry("addon-calendar", 1, 3, debug=True)
        next_catalog, changed = MERGE(manifest(core, version=1), manifest(calendar), skip_stale_debug=True)
        self.assertCountEqual(next_catalog["packages"], [core, calendar])
        self.assertEqual(changed, [calendar["packageName"]])
        self.assertEqual(PUBLISHER["legacy_catalog"](next_catalog), manifest(core, version=1))
        with self.assertRaises(ValueError):
            MERGE(manifest(), manifest(calendar, version=1))
        self.assertEqual(PUBLISHER["build_tasks"]("calendar-only", "debug"), [":addon-calendar:assembleDebug"])


if __name__ == "__main__":
    unittest.main()
