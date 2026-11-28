import os
import shutil
import subprocess
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


def test_native_magic_codes_parser_contract(tmp_path):
    cc = shutil.which(os.environ.get("CC", "cc"))
    if not cc:
        import pytest
        pytest.skip("a C compiler is required for the native parser test")

    # Build the same parser twice so its production wrapper is tested against
    # both real game-code profiles, not just via the test-only layout function.
    for profile, defines in (("v80", []), ("v77", ["-DVERSION_us_v77"])):
        binary = tmp_path / f"magic_codes_table_test_{profile}"
        command = [
            cc, "-std=c11", "-Wall", "-Wextra", "-Werror",
            "-ffunction-sections", "-fdata-sections", *defines,
            "-Iplatform", "-Igame/include",
            "tests/native/magic_codes_table_test.c", "platform/asset_swap.c",
            "-Wl,--gc-sections", "-o", str(binary),
        ]
        compiled = subprocess.run(command, cwd=ROOT, text=True, capture_output=True)
        assert compiled.returncode == 0, compiled.stdout + compiled.stderr
        ran = subprocess.run([str(binary)], cwd=ROOT, text=True, capture_output=True)
        assert ran.returncode == 0, ran.stdout + ran.stderr
        assert "PASS (both layouts" in ran.stdout, ran.stdout
        assert f"wrapper={profile}" in ran.stdout, ran.stdout
