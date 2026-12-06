#!/usr/bin/env python3
import runpy
import unittest
from pathlib import Path

PUBLISHER = runpy.run_path(str(Path(__file__).with_name("publish-updates.py")))
MERGE = PUBLISHER["merge_catalog"]
MODULES = PUBLISHER["MODULES"]


def entry(module, version, run, debug=False):
    package = MODULES[module] + (".debug" if debug else "")
    return dict(packageName=package, versionCode=version, versionName=f"version-{version}",
                tag=f"modular-updates-{run}-1", size=512, sha256="a" * 64)


def manifest(*rows):
    return dict(schemaVersion=1, packages=list(rows))


class CatalogPublishingTest(unittest.TestCase):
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

    def test_rejects_duplicate_and_bad_hash(self):
        old = entry("addon-proxmox", 3, 1)
        with self.assertRaises(ValueError):
            MERGE(manifest(old, old), manifest())
        with self.assertRaises(ValueError):
            MERGE(manifest(), manifest({**old, "sha256": "bad"}))


if __name__ == "__main__":
    unittest.main()
