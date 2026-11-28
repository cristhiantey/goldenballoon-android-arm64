/* DKR ROM identification mirror of platform/rom_id.c.
 * Keep the revision rows synchronized with tests/check_rom_revision.py.
 * This is metadata-only code: no cartridge bytes or N64 signature constants
 * are embedded here. Input must already be canonical big-endian (.z64) data.
 */
(function (root) {
  'use strict';

  const revisions = [
    { name: 'US 1.0 (NTSC-U, Rev 0)', build: 'us.v77', country: 'E', revision: 0, crc1: 0x53D440E7, crc2: 0x7519B011, lutStart: 0x0ECB60, lutEnd: 0x0ECC30, romEnd: 0xAC9630, supported: true },
    { name: 'European (PAL, Rev 0)', build: 'pal.v77', country: 'P', revision: 0, crc1: 0xFD73F775, crc2: 0x9724755A, lutStart: 0x0ECBF0, lutEnd: 0x0ECCC0, romEnd: 0xAC96C0, supported: false },
    { name: 'Japanese (NTSC-J)', build: 'jpn.v79', country: 'J', revision: 0, crc1: 0x7435C9BB, crc2: 0x39763CF4, lutStart: 0x0EE5D0, lutEnd: 0x0EE6A0, romEnd: 0xB8E4E0, supported: false },
    { name: 'US 1.1 (NTSC-U, Rev 1)', build: 'us.v80', country: 'E', revision: 1, crc1: 0xE402430D, crc2: 0xD2FCFC9D, lutStart: 0x0ED0E0, lutEnd: 0x0ED1B0, romEnd: 0xB8CFD0, supported: true },
    { name: 'European 1.1 (PAL, Rev 1)', build: 'pal.v80', country: 'P', revision: 1, crc1: 0x596E145B, crc2: 0xF7D9879F, lutStart: 0x0ED170, lutEnd: 0x0ED240, romEnd: 0xB8D060, supported: true }
  ];

  function byteAt(data, offset) { return data[offset] & 0xFF; }
  function be32(data, offset) {
    return (((byteAt(data, offset) << 24) >>> 0) |
      (byteAt(data, offset + 1) << 16) |
      (byteAt(data, offset + 2) << 8) |
      byteAt(data, offset + 3)) >>> 0;
  }
  function titleMatches(data) {
    const expected = 'Diddy Kong Racing';
    for (let i = 0; i < expected.length; i++) {
      if (String.fromCharCode(byteAt(data, 0x20 + i)).toLowerCase() !== expected[i].toLowerCase()) return false;
    }
    for (let i = expected.length; i < 20; i++) {
      const c = byteAt(data, 0x20 + i);
      if (c !== 0x20 && c !== 0) return false;
    }
    return true;
  }
  function identifyDkrRom(input, expectedBuild) {
    const data = input instanceof Uint8Array ? input : new Uint8Array(input);
    const out = {
      verdict: 'not-dkr', revisionName: null, decompBuild: null,
      assetLutStart: 0, assetLutEnd: 0, romEnd: 0,
      refCrc1: 0, refCrc2: 0, crc1: 0, crc2: 0,
      matchedByCrc: false, gameCode: '', title: '', version: 0
    };
    if (!data || data.length < 0x40) return out;

    out.crc1 = be32(data, 0x10);
    out.crc2 = be32(data, 0x14);
    out.version = byteAt(data, 0x3F);
    out.gameCode = String.fromCharCode(byteAt(data, 0x3B), byteAt(data, 0x3C), byteAt(data, 0x3D), byteAt(data, 0x3E));
    out.title = Array.from(data.slice(0x20, 0x34), c => (c >= 0x20 && c < 0x7F) ? String.fromCharCode(c) : '?').join('');

    // CRC has priority over all header hints, including an explicit base name.
    let row = revisions.find(r => r.crc1 === out.crc1 && r.crc2 === out.crc2) || null;
    if (row) {
      out.matchedByCrc = true;
    } else {
      if (byteAt(data, 0x3B) !== 'N'.charCodeAt(0) || !titleMatches(data)) return out;
      const country = String.fromCharCode(byteAt(data, 0x3E));
      const revision = byteAt(data, 0x3F) & 0x0F;
      const cartIdIsDkr = byteAt(data, 0x3C) === 'D'.charCodeAt(0) && byteAt(data, 0x3D) === 'Y'.charCodeAt(0);
      if (country !== 'E' && country !== 'P' && !cartIdIsDkr) return out;
      if (expectedBuild) {
        row = revisions.find(r => r.build === expectedBuild) || null;
        if (!row || row.country !== country || row.revision !== revision) {
          out.verdict = 'unknown-revision';
          return out;
        }
      } else {
        row = revisions.find(r => r.country === country && r.revision === revision) || null;
      }
      if (!row) {
        out.verdict = 'unknown-revision';
        return out;
      }
    }

    out.revisionName = row.name;
    out.decompBuild = row.build;
    out.assetLutStart = row.lutStart;
    out.assetLutEnd = row.lutEnd;
    out.romEnd = row.romEnd;
    out.refCrc1 = row.crc1;
    out.refCrc2 = row.crc2;
    out.verdict = row.supported ? 'supported' : 'other-revision';
    return out;
  }

  const api = { revisions, identifyDkrRom };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.DkrRomId = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
