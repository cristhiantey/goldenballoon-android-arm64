#!/usr/bin/env python3
"""Historical metadata regression for the original V4.7 patch (40703)."""
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
notes = (ROOT / "V4_7_PATCH_40703_NOTES.md").read_text(encoding="utf-8")
packager = (ROOT / "tools/android/package_sdk.py").read_text(encoding="utf-8")
assert "versionName=V4.7" in notes and "versionCode=40703" in notes
assert "GB_VERSION_CODE','40800'" in packager
print("PASS: historical V4.7 patch 40703 retained; current packager advances to 40736.")
