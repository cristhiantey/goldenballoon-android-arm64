#!/usr/bin/env python3
"""Round-trip xdelta3 secondary-compression matrix on synthetic N64-sized inputs.

Set XDELTA3 to the tested xdelta3 executable. This validates the stock VCDIFF
format/method matrix; Android JNI/ROM-table validation still requires the NDK build.
"""
from __future__ import annotations
import os
import random
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

SIZE_12 = 12 * 1024 * 1024
SIZE_16 = 16 * 1024 * 1024
METHODS = ("none", "djw", "lzma", "fgk")


def run(args: list[str]) -> None:
    proc = subprocess.run(args, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if proc.returncode:
        raise RuntimeError(f"Command failed ({proc.returncode}): {' '.join(args)}\n{proc.stdout[-4000:]}")


def patterned(size: int) -> bytearray:
    # Highly reproducible and compressible synthetic data; no copyrighted ROM bytes.
    out = bytearray(size)
    for i in range(size):
        out[i] = ((i * 31) ^ (i >> 5) ^ ((i // 4096) * 17)) & 0xff
    return out


def main() -> int:
    binary = os.environ.get("XDELTA3") or shutil.which("xdelta3")
    if not binary:
        print("SKIP: no se encontró xdelta3. Instala xdelta3 o define XDELTA3=/ruta/al/binario; no se declara PASS.")
        return 77
    with tempfile.TemporaryDirectory(prefix="gb-xdelta-matrix-") as td:
        root = Path(td)
        base = patterned(SIZE_12)
        # Mutations at different offsets exercise a delta, not just a byte-for-byte copy.
        target12 = bytearray(base)
        for pos in (0x1000, 0x190000, 0x5a0000, SIZE_12 - 0x4000):
            for k in range(4096):
                target12[pos + k] ^= (k * 13 + pos) & 0xff
        target16 = bytearray(target12)
        target16.extend(patterned(SIZE_16 - SIZE_12))
        source = root / "source-12MiB.bin"
        source.write_bytes(base)
        print(f"Synthetic source: {source.stat().st_size} bytes")
        count = 0
        for target_size, target_data in ((SIZE_12, target12), (SIZE_16, target16)):
            target = root / f"target-{target_size // (1024 * 1024)}MiB.bin"
            target.write_bytes(target_data)
            for method in METHODS:
                patch = root / f"patch-{target_size // (1024 * 1024)}-{method}.xdelta"
                decoded = root / f"decoded-{target_size // (1024 * 1024)}-{method}.bin"
                run([binary, "-e", "-S", method, "-s", str(source), str(target), str(patch)])
                if patch.stat().st_size < 4 or patch.read_bytes()[:4] != b"\xd6\xc3\xc4\x00":
                    raise RuntimeError(f"Patch magic invalid for output={target_size}, secondary={method}")
                run([binary, "-d", "-s", str(source), str(patch), str(decoded)])
                if decoded.stat().st_size != target_size:
                    raise RuntimeError(f"Wrong output size for output={target_size}, secondary={method}: {decoded.stat().st_size}")
                if decoded.read_bytes() != target_data:
                    raise RuntimeError(f"Round-trip mismatch for output={target_size}, secondary={method}")
                count += 1
                print(f"PASS xdelta3 secondary={method} output={target_size // (1024 * 1024)} MiB patch={patch.stat().st_size} bytes")
                patch.unlink(); decoded.unlink()
            target.unlink()
        print(f"PASS {count} xdelta3 round-trips (8 expected)")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as exc:
        print(f"FAIL: {exc}", file=sys.stderr)
        sys.exit(1)
