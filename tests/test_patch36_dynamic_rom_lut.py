from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[1]


def _run(args, **kwargs):
    return subprocess.run(args, cwd=ROOT, text=True, capture_output=True, check=False, **kwargs)


def test_dynamic_rom_lut_native_fixture_matrix(tmp_path):
    cc = shutil.which("cc") or shutil.which("gcc")
    assert cc, "a C compiler is required for the native ROM fixture"
    exe = tmp_path / "rom_dynamic_lut_test"
    sources = [
        "tests/test_rom_dynamic_lut.c",
        "platform/rom_id.c",
        "platform/rom_validation.c",
        "platform/sha1.c",
        "platform/sha256.c",
    ]
    build = _run([cc, "-std=c99", "-Wall", "-Wextra", "-Werror", "-Iplatform", *sources, "-o", str(exe)])
    assert build.returncode == 0, build.stderr

    valid = _run([str(exe), "valid"])
    assert valid.returncode == 0, valid.stderr + valid.stdout
    assert "lut=0xE1240" in valid.stdout
    assert "end=0xB5A740" in valid.stdout
    assert "count=50" in valid.stdout

    expected_failures = {
        "ambiguous": "LUT ambigua",
        "truncated": "LUT truncada",
        "badcount": "LUT truncada",
        "nonmonotonic": "LUT truncada",
        "wronggame": "no se identifica como Diddy Kong Racing",
        "pal": "no coincide con el país/revisión",
        "jpn": "no coincide con el país/revisión",
        "crcpriority": "no coincide con la cabecera/CRC",
    }
    for case, message in expected_failures.items():
        result = _run([str(exe), case])
        assert result.returncode == 0, f"{case}: {result.stderr}{result.stdout}"
        assert message in result.stdout, f"{case}: expected {message!r}, got {result.stdout!r}"


def test_browser_and_native_revision_mirrors_match():
    result = _run(["python3", "tests/check_rom_revision.py"])
    assert result.returncode == 0, result.stderr + result.stdout
    assert "5 builds" in result.stdout


def test_no_rom_guard_passes_and_does_not_embed_u32_magic():
    script = _run(["bash", "tools/check_no_rom.sh"])
    assert script.returncode == 0, script.stderr + script.stdout
    assert "no ROM images" in script.stdout
    rom_id = (ROOT / "platform/rom_id.c").read_text(encoding="utf-8")
    assert "0x40123780u" not in rom_id.lower()
    assert "0x80371240u" not in rom_id.lower()
