/**
 * segment_consts.c — native definitions for symbols that are LINKER-generated on
 * the N64 (ROM/BSS bounds, RSP microcode blobs) plus a few libultra data tables
 * that the HLE renderer/VI shim never actually read.
 *
 * The retail offsets documented by the five per-version splat configs
 * (ver/splat/dkr.*.yaml) are kept as identification hints in platform/rom_id.c:
 *
 *     build     retail assets.lut   retail assets base   retail ROM end
 *     us.v77         0x0ECB60            0x0ECC30            0xAC9630
 *     pal.v77        0x0ECBF0            0x0ECCC0            0xAC96C0
 *     jpn.v79        0x0EE5D0            0x0EE6A0            0xB8E4E0
 *     us.v80         0x0ED0E0            0x0ED1B0            0xB8CFD0
 *     pal.v80        0x0ED170            0x0ED240            0xB8D060
 *
 * These are NOT runtime defaults. Modified ROMs may relocate the master LUT and
 * change the asset payload length. The validator tries the retail hint first,
 * then scans aligned offsets; rom_io.c publishes the selected LUT start/end and
 * validated ROM end before game code starts. No gameplay consumer may assume a
 * fixed release offset. See docs/ROM_REVISIONS.md for the validation contract.
 */
#include <ultra64.h>
#include "address_domains.h"
#include "decomp_names.h"
#include "memory.h"

/* ---- Memory / ROM bound symbols (referenced by game code) --------------- *
 * On N64 these are placed by the linker at specific VRAM/ROM addresses; here
 * they are ordinary globals. The values are irrelevant on native — the pool is
 * a malloc'd arena (see memory.c NATIVE_PORT path) and the ROM-end symbol only
 * feeds the (disabled) cheat-menu checksum. */
MemoryPoolSlot gMainMemoryPool;   /* was main_BSS_END on N64 */
u8 *main_BSS_START[1];
MdkrRomOffset gDkrRomEnd = 0u;

/* ---- RSP microcode blobs ------------------------------------------------ *
 * The F3DDKR HLE interprets display lists directly, so the actual microcode is
 * never executed. These only have to exist and be distinct non-NULL symbols so
 * the gfx-task setup in rcp_dkr.c can assign them into OSTask fields. */
long long int rspbootTextStart[1], rspbootTextEnd[1];
long long int rspF3DDKRDramStart[1],     rspF3DDKRDramEnd[1];
long long int rspF3DDKRXbusStart[1],     rspF3DDKRXbusEnd[1];
long long int rspF3DDKRDataXbusStart[1], rspF3DDKRDataXbusEnd[1];
long long int rspF3DDKRFifoStart[1],     rspF3DDKRFifoEnd[1];
long long int rspF3DDKRDataFifoStart[1], rspF3DDKRDataFifoEnd[1];

/* aspMain N-Audio microcode (audiomgr.c assigns it into the audio OSTask). The
 * synth's Acmd output is HLE'd by platform/mixer.c later; the blob is never run. */
long long int aspMainTextStart[1], aspMainTextEnd[1];
long long int aspMainDataStart[1], aspMainDataEnd[1];

/* ---- VI mode tables (data the no-op osViSetMode ignores) ---------------- */
OSViMode osViModeTable[42];
OSViMode osViModeNtscLpn1, osViModeNtscLan1;
OSViMode osViModePalLpn1,  osViModePalLan1;
OSViMode osViModeMpalLpn1, osViModeMpalLan1;

/* Anti-piracy sentinel (camera.c reads D_B0000578 & 0xFFFF == 0x8965). On the
 * N64 this is a magic cart address; seed the expected value so the check that
 * would otherwise flag piracy stays satisfied. The name is an alias for
 * D_B0000578 (game/include/decomp_names.h), so this still defines that symbol. */
s32 gAntiPiracySentinel = 0x8965;
