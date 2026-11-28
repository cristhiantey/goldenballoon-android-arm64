#!/usr/bin/env python3
"""Verify native/browser DKR revision metadata and header-identification parity."""
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
C_FILE = ROOT / "platform/rom_id.c"
JS_FILE = ROOT / "dist/web/rom-id.js"

C_ROW = re.compile(
    r'\{\s*"([^"]+)"\s*,\s*"([^"]+)"\s*,\s*\'([A-Z])\'\s*,\s*'
    r'0x([0-9A-Fa-f]+)\s*,\s*0x([0-9A-Fa-f]+)\s*,\s*'
    r'0x([0-9A-Fa-f]+)\s*,\s*0x([0-9A-Fa-f]+)\s*,\s*'
    r'0x([0-9A-Fa-f]+)\s*,\s*0x([0-9A-Fa-f]+)\s*,\s*([01])\s*\}'
)
JS_ROW = re.compile(
    r"\{\s*name:\s*'([^']+)'\s*,\s*build:\s*'([^']+)'\s*,\s*"
    r"country:\s*'([A-Z])'\s*,\s*revision:\s*(\d+)\s*,\s*"
    r"crc1:\s*0x([0-9A-Fa-f]+)\s*,\s*crc2:\s*0x([0-9A-Fa-f]+)\s*,\s*"
    r"lutStart:\s*0x([0-9A-Fa-f]+)\s*,\s*lutEnd:\s*0x([0-9A-Fa-f]+)\s*,\s*"
    r"romEnd:\s*0x([0-9A-Fa-f]+)\s*,\s*supported:\s*(true|false)\s*\}"
)

JS_PROGRAM = r"""
const { identifyDkrRom } = require('./dist/web/rom-id.js');
function header(country, a, b, version, dkrTitle, crc1=0, crc2=0) {
  const h = new Uint8Array(0x40); h[0x3B]=78; h[0x3C]=a.charCodeAt(0);
  h[0x3D]=b.charCodeAt(0); h[0x3E]=country.charCodeAt(0); h[0x3F]=version;
  for(let i=0;i<20;i++) h[0x20+i]=32;
  const title=dkrTitle?'Diddy Kong Racing':'Banjo Kazooie';
  for(let i=0;i<title.length;i++) h[0x20+i]=title.charCodeAt(i);
  const put=(o,v)=>{h[o]=(v>>>24)&255;h[o+1]=(v>>>16)&255;h[o+2]=(v>>>8)&255;h[o+3]=v&255;};
  put(0x10,crc1);put(0x14,crc2);return h;
}
const cases = [
 ['edited_us10','us.v77',header('E','N','E',0x10,true)],
 ['wrong_title','us.v77',header('E','N','E',0x10,false)],
 ['pal_mismatch','us.v77',header('P','P','L',0x10,true)],
 ['jpn_mismatch','us.v77',header('J','D','Y',0x10,true)],
 ['crc_priority','us.v77',header('E','N','E',0x10,false,0xE402430D,0xD2FCFC9D)],
 ['edited_us11','us.v80',header('E','N','E',0x11,true)],
 ['pal11_no_hint',null,header('P','P','L',0x11,true)],
 ['jpn_no_hint',null,header('J','D','Y',0x10,true)]
];
for(const [name,build,h] of cases){
 const id=identifyDkrRom(h,build);
 console.log([name,id.verdict,id.decompBuild||'-',id.matchedByCrc?1:0].join('\t'));
}
"""


def main() -> int:
    c_text = C_FILE.read_text(encoding="utf-8")
    js_text = JS_FILE.read_text(encoding="utf-8")
    c_rows = [
        (name, build, country, int(rev, 16), int(crc1, 16), int(crc2, 16),
         int(lut_start, 16), int(lut_end, 16), int(rom_end, 16), supported == "1")
        for name, build, country, rev, crc1, crc2, lut_start, lut_end, rom_end, supported
        in C_ROW.findall(c_text)
    ]
    js_rows = [
        (name, build, country, int(rev), int(crc1, 16), int(crc2, 16),
         int(lut_start, 16), int(lut_end, 16), int(rom_end, 16), supported == "true")
        for name, build, country, rev, crc1, crc2, lut_start, lut_end, rom_end, supported
        in JS_ROW.findall(js_text)
    ]
    if len(c_rows) != 5 or len(js_rows) != 5:
        print(f"FAIL: expected five revision rows; C={len(c_rows)} JS={len(js_rows)}", file=sys.stderr)
        return 1
    if c_rows != js_rows:
        for i, (native, browser) in enumerate(zip(c_rows, js_rows)):
            if native != browser:
                print(f"FAIL: revision row {i} differs\n C: {native}\nJS: {browser}", file=sys.stderr)
        return 1
    print("PASS: native and browser revision tables match (5 builds, CRC/LUT/ROM_END/support flags).")

    # Compare real fallback decisions, not just duplicated revision metadata.
    node = shutil.which("node")
    cc = shutil.which("cc") or shutil.which("gcc")
    if not node or not cc:
        print("SKIP: Node.js or a C compiler unavailable; behavioral mirror check not run.")
        return 0
    with tempfile.TemporaryDirectory(prefix="dkr-rom-mirror-") as temp:
        exe = Path(temp) / "rom_id_mirror"
        built = subprocess.run(
            [cc, "-std=c99", "-Wall", "-Wextra", "-Werror", "-Iplatform",
             "tests/test_rom_id_mirror.c", "platform/rom_id.c", "-o", str(exe)],
            cwd=ROOT, text=True, capture_output=True, check=False,
        )
        if built.returncode != 0:
            print(built.stderr, file=sys.stderr)
            return 1
        native = subprocess.run([str(exe)], cwd=ROOT, text=True, capture_output=True, check=False)
        browser = subprocess.run([node, "-e", JS_PROGRAM], cwd=ROOT, text=True,
                                 capture_output=True, check=False)
        if native.returncode != 0 or browser.returncode != 0:
            print(native.stderr + browser.stderr, file=sys.stderr)
            return 1
        if native.stdout != browser.stdout:
            print("FAIL: native/browser header-identification decisions differ", file=sys.stderr)
            print("C:\n" + native.stdout + "JS:\n" + browser.stdout, file=sys.stderr)
            return 1
        print(f"PASS: C and browser identification decisions match ({len(native.stdout.splitlines())} header cases, CRC priority and edited headers).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
