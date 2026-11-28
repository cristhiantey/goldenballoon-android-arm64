# Diddy Kong Racing ROM revisions in Golden Balloon V4.7.1 PATCH36

This file documents the app's current input policy. Android ships separate game-code profiles for US 1.0 (`VERSION_us_v77`) and US 1.1/EU 1.1 (`VERSION_us_v80`). Clean imported bases remain pinned to their full-image fingerprints. Managed XDelta outputs use a separate `modified` policy: the declared US base revision, DKR title/country/revision header, a dynamically located master asset LUT, and the asset structures consumed by the engine must all validate. Header recognition alone is never sufficient.

| ROM build | Launcher/runtime input | Reference digest | Legacy XDelta base | Notes |
| --- | --- | --- | --- | --- |
| `us.v77` — US 1.0 | Admitted by the audited path | SHA-1 `0cb115d8716dbbc2922fda38e533b9fe63bb9670` | Yes; loose `.xdelta` and ZIPs without `rom-base.json` use the verified imported clean ROM; an explicit manifest must match | Own LUT offsets; native text lookup falls back to English if a translated index is missing. Real-ROM end-to-end play is not tested in this environment. |
| `us.v80` — US 1.1 | Admitted | SHA-256 `7de1a8fb2a9558cfc3d9ad4497df698c1e89cf7095ac1531557df2af40ba8bcf` | Yes | Same rule as US 1.0: a ZIP without `rom-base.json` inherits the fingerprint-verified imported US 1.1 ROM; an explicit manifest remains pinned. |
| `pal.v80` — European 1.1 | Admitted by ROM validator | SHA-256 `584d59412b3a8c675f5569516a0406128028929e31544490a4dbc3ab16a038b9` | No | Legacy XDelta manager is explicitly limited to US 1.0 / US 1.1. |
| `pal.v77` — European 1.0 | Refused | — | No | Regional revision not validated. |
| `jpn.v79` — Japanese | Refused | — | No | Language/font/EEPROM semantics need a separate REGION_JP audit. |

## Legacy package base manifest

To pin a ZIP to US 1.0, put this file at the ZIP root as `rom-base.json`:

```json
{
  "schema": 1,
  "baseRomBuild": "us.v77",
  "baseRomSha1": "0cb115d8716dbbc2922fda38e533b9fe63bb9670"
}
```

For US 1.1, set `baseRomBuild` to `us.v80` and `baseRomSha256` to the SHA-256 in the table. Unknown builds or incorrect fingerprints are rejected. ZIPs without the file inherit the revision of the clean, fingerprint-verified `game.rom` already imported in the app; this is the same rule used for standalone `.xdelta` files. Every XDelta output must retain that source revision and pass structural LUT validation. The original ROM remains untouched; only a private working copy is patched.

## Limits

The supported flag is an audited input policy, not a guarantee that every mod is compatible. US 1.0's data is not byte-identical to US 1.1. The code has an explicit guard for the known shorter GAME_TEXT table, but runtime pixel parity, every course, audio, save data and arbitrary community mods still require testing against a clean image. No real ROM is included with the source and none is bundled by this patch.

The online native matchmaking fingerprint policy is unchanged; US 1.0 is not newly declared online-compatible by this patch.


## PATCH25–PATCH27: runtime engine selection and startup diagnostics

US 1.0 is not treated as an asset-table relocation alone. The Android package builds the same engine sources twice: `mdkr64` / `libmain.so` with `VERSION_us_v80`, and `mdkr64_us10` / `libmain_us10.so` with `VERSION_us_v77`. `DeviceProbe` asks the strict native validator for the `decompBuild` only after full-image digest and LUT validation succeeds. `GameActivity` independently rechecks the local ROM fingerprint and loads exactly one engine profile. A managed Legacy mod inherits its base build from the validated active marker, so the patched output is not misidentified as a clean ROM.

The launcher shows the verified cartridge revision and native code profile; PATCH29 colors supported revisions green and states the matching mod/XDelta base limits. The game shows a badge during startup and logs both `Compiled game-code profile` and `Validated ROM revision` in `session.log`. Unknown/modified clean images are not assigned a release label. PAL 1.1 uses the v80 code profile with PAL resource offsets; PAL 1.0 and Japanese builds remain unsupported.

PATCH25 source tests cover target definitions, APK library membership, validation-to-selection wiring, indicator text and native logging. These tests do not replace an Android NDK build plus a real-device run using a legally dumped clean cartridge image.


## PATCH27 startup-diagnostics status

The native source now logs the actual selected Android image, compiled code profile, verified ROM build, integrity verdict and LUT bounds. If `ASSET_MISC_MAGIC_CODES` fails validation, the log names the first failed structural predicate and includes the resource index, word/byte boundaries, actual resource and decode lengths, decoded entry count, index-block length and failing offset. The PATCH27 logs subsequently collected from a verified device showed the v77 layout mismatch precisely. PATCH28 corrects that predicate, but a full clean-ROM start to the first rendered frame and gameplay regression remain mandatory before end-to-end compatibility is claimed.


## PATCH28: revision-correct magic-code table

The supplied v77 runtime trace reported `entryCount=29`, `index_bytes=176`, and `first_string_offset=118`. This is not a decrypt-length or ARM/OpenGL failure: `118 = (1 + 29 * 2) * sizeof(u16)`, the v77 table format already consumed by `game/src/menu.c` under `VERSION_77`. The v80 format has three offsets per entry, giving `(1 + 29 * 3) * sizeof(u16) = 176`. The previous native validator applied the v80 invariant to both compiled profiles and rejected a valid v77 structure.

PATCH28 makes `asset_swap_misc_magic_codes_checked()` select two offsets per entry when compiled with `VERSION_us_v77` and three for the v80 engine. An explicit-layout helper supports unit tests for both formats. Bounds checks, NUL checks, rollback-on-invalid-input behavior, the full ROM fingerprint check, and the existing v80 layout remain intact. The next startup may still uncover other v77-only asset differences; a complete runtime test is still required.


## PATCH29: ROM-aware XDelta and compatibility badge

A standalone `.xdelta` has no manifest that can identify its base. PATCH29 obtained its base from `game.rom` only after strict full-image validation. In that patch, ZIPs with `rom-base.json` were explicitly pinned, while ZIPs without a manifest retained a historical US 1.1 default. PATCH33 supersedes that fallback: ZIPs without `rom-base.json` now inherit the revision of the imported clean ROM after full fingerprint and structural validation, just like a loose `.xdelta`. An explicit `rom-base.json` remains pinned and cannot be overridden by the imported ROM.

The native output buffer is capped at `DKR_ROM_SIZE_BYTES` (12 MiB), the only accepted ROM output size, instead of allocating 64 MiB for every patch step. XDelta's separate 64 MiB decode-window hard limit remains unchanged. Launcher and boot badge now use green for a fingerprint-verified supported revision and neutral styling for unverified inputs. The user-facing copy narrows compatibility to mods that declare the matching revision; it does not claim every community patch will work.

**Runtime caveat:** the crash reports attached to this workspace predate the current PATCH28 US 1.0 test and have no native tombstone for the reported post-animation exit. PATCH28's specific v77 magic-code layout fix remains in the source; PATCH29 improves the XDelta base selection and memory cap, but this workspace cannot confirm that either change resolves the later gameplay-stage exit. A fresh `crash-exception-latest.txt`/session export or Android tombstone is still needed to identify that separate failure.


## PATCH34: XDelta/VCDIFF format and ZIP variant handling

The importer identifies a standard VCDIFF stream by its `D6 C3 C4 00` signature rather than relying on the selected filename. Common suffixes include `.xdelta`, `.xdelta3`, `.xd3`, `.vcdiff`, `.vcd`, `.delta` and `.patch`; a valid stream with another suffix is also recognized. The bundled xdelta3 v3.2.0 decoder is compiled with the `none`, DJW, FGK and LZMA secondary decoders. This is not a promise that every historical fork, proprietary delta container or unknown secondary codec is supported.

A ZIP with `patches.txt` or `patches.manifest` is an explicitly ordered patch chain. A ZIP containing multiple VCDIFF files without such a manifest is a set of independent alternatives and requires an explicit user choice; only the selected patch is applied to the verified clean ROM. The `DKR-Haunter1(sixtyfour)` package supplied for PATCH34 contains two such alternatives, and its README specifies an original DKR v1.0 unbyteswapped image.

The import panel reports the result only after native decode and output validation. The green `MOD COMPATIBLE` state includes the detected base (`us.v77` or `us.v80`), and requires the original image fingerprint, 12 MiB output size and resource table to pass. Unknown formats, mismatched ROM revisions, corrupt patches and output sizes outside the current engine limit are rejected without changing `game.rom`.


## PATCH35: automatic VCDIFF package inspection

Before decoding, the Android importer reports whether the selected input is one raw VCDIFF patch, a ZIP with one patch, independent patch variants, or an explicitly declared ordered chain. The scan examines ZIP entry contents and is not based only on file extensions. For common xdelta3 VCDIFF application headers, it may display a source-filename hint for US 1.0/US 1.1; that hint is not trusted as proof. The clean `game.rom` fingerprint, native decoder, 12 MiB output size, DKR resource-table validation, and preserved `decompBuild` remain authoritative.

The supplied `dkr-oot64-1.1(sixtyfour).zip` has one VCDIFF patch (`DKR-OOT-64-1.1.xdelta`, 429,910 bytes). Its application header contains a source filename identifying Diddy Kong Racing (U) (M2) (V1.0); the README title is “Diddy Kong Racing - Ocarina of Time”. The `1.1` in that file describes the mod release, not the base ROM revision. The user's screenshot shows the installed output on `us.v77` (US 1.0), size 12 MiB and SHA-256 verified. The source filename is only a metadata hint; compatibility is confirmed by the actual ROM fingerprint and successful native decode/validation.


## PATCH36 — dynamically located LUTs for managed DKR mods

PATCH36 separates **clean-ROM admission** from **managed-mod output validation**. A clean imported base must still be exactly 12 MiB and match the official full-image digest shown above. A decoded XDelta output may grow or shrink (4-byte aligned, no larger than the 64 MiB N64 cartridge address space) and is validated with the `modified` policy; it is not required to retain the clean dump's digest or exact retail size.

### Revision identity and VCDIFF base declaration

Identification keeps CRC1+CRC2 as the strongest signal. When the CRC pair is not one of the known retail fingerprints, the fallback requires the exact internal title `Diddy Kong Racing`, N64 cartridge media, a supported country (`E` or `P`) and a low version nibble matching a known revision row. For these US/PAL header candidates, cart ID bytes and the high version nibble may differ, which accommodates edited mod headers such as `NEDE`/`0x10`. This does not admit arbitrary N64 titles. Japan remains outside the modified-header path.

For a Legacy XDelta chain, `LegacyModManager` reads the bounded VCDIFF application header for `baserom.<build>` or `expected_build=...` declarations. If a declaration exists, all patches in the chain must agree; only `us.v77` and `us.v80` are admitted, so explicit PAL/JPN/unknown declarations fail with a Spanish base-revision error, and the declaration must match the fingerprint-verified imported clean ROM. The same expected build is passed to the JNI decoder and pinned across every intermediate and final output. If no declaration exists, the verified clean-ROM build remains authoritative. The Legacy chain is limited to US 1.0 and US 1.1; PAL 1.1's existing clean-ROM admission does not make it a supported XDelta base.

### Dynamic master asset LUT

`dkr_rom_locate_lut()` first probes the retail LUT offset for the declared base build. If that candidate is invalid, it scans the ROM at 4-byte boundaries. A candidate must satisfy all of these conditions:

- The master table occupies exactly `0xD0` bytes. All five known retail revision rows use the same `lutEnd - lutStart = 0xD0` span.
- The section count is nonzero and at most 512, while the encoded count/offset words must fit within `0xD0` (so at most 50 sections fit this format).
- The first payload offset is zero; all following offsets are monotonic and the final offset fits after `lutEnd` within the supplied image.
- The retail-shaped 50-section candidate is preferred. More than one equally preferred candidate is an explicit ambiguity error; where no 50-section candidate exists, exactly one other valid candidate is required.

On success, the validator sets `assetLutStart`, `assetLutEnd = assetLutStart + 0xD0`, `assetLutCount` and `validatedRomEnd` from the selected candidate. It also verifies the base revision's minimum `ROM_END` against the actual file size. `rom_io.c` is the sole runtime publisher of the selected LUT range and validated end; `game/src/asset_loading.c` and `platform/segment_consts.c` no longer seed US 1.1 offsets as defaults.

### Structural checks and failure behavior

The validator bounds-checks every master-LUT section boundary before reading it, verifies the required text, object-model, object-header/object and audio sections exist, and checks the offsets actually consumed by `GAME_TEXT_TABLE`, `OBJECT_MODELS_TABLE` and `AUDIO_TABLE` against their containing sections. Text entries retain the 960-byte per-entry ceiling. Runtime sub-entry access continues to validate the requested index and byte range, and `GAME_TEXT` lookup keeps its index/section bounds and fallback behavior. An absent, truncated, non-monotonic, out-of-file or ambiguous LUT is rejected with a Spanish diagnostic rather than passed to the game engine.

The XDelta JNI path validates clean source images strictly, validates intermediate/final images with `modified`, supports up to 32 chained patches and grows decoded output up to 64 MiB. The original `game.rom` remains untouched. `tools/check_no_rom.sh` must continue to pass; no ROM body or N64 cartridge magic constant is part of the source tree.

### Verification scope

The synthetic native fixture models the reported edited header (`NEDE`, version `0x10`), a 50-section relocated LUT at `0xE1240`, and an end offset of `0xB5A740`. This proves the parser/validator path against that structure, not the real patch. The user's clean `us.v77` ROM and `kazooie_-_syeo.xdelta` are not included here, so applying that exact VCDIFF and observing `0xE1240` on its real decoded output remains an integration check. The repository tests also do not prove rendering, audio, save-data behavior, or a complete Android device session.
