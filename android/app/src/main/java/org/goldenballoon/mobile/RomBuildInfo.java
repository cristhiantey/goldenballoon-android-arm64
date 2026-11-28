package org.goldenballoon.mobile;

/** Maps an already fingerprint-verified ROM build to its native game-code profile. */
final class RomBuildInfo {
    static final String US10 = "us.v77";
    static final String US11 = "us.v80";
    static final String EU11 = "pal.v80";

    private static final int VERIFIED_GREEN = 0xff86efac;
    private static final int UNVERIFIED_TEXT = 0xffcbd5e1;
    private static final int VERIFIED_GREEN_BG = 0xdd14532d;
    private static final int UNVERIFIED_BG = 0xdd334155;

    private RomBuildInfo() {}

    static boolean isVerifiedBuild(String build) {
        return US10.equals(build) || US11.equals(build) || EU11.equals(build);
    }

    static int indicatorColor(String build) {
        return isVerifiedBuild(build) ? VERIFIED_GREEN : UNVERIFIED_TEXT;
    }

    static int indicatorBackground(String build) {
        return isVerifiedBuild(build) ? VERIFIED_GREEN_BG : UNVERIFIED_BG;
    }

    static String romLabel(String build) {
        if (US10.equals(build)) return "Diddy Kong Racing · US 1.0 (us.v77)";
        if (US11.equals(build)) return "Diddy Kong Racing · US 1.1 (us.v80)";
        if (EU11.equals(build)) return "Diddy Kong Racing · Europa 1.1 (pal.v80)";
        return "ROM: revisión no verificada";
    }

    static String engineLibrary(String build) {
        return US10.equals(build) ? "main_us10" : "main";
    }

    static String engineLabel(String build) {
        if (US10.equals(build)) return "Motor US 1.0 (VERSION_us_v77)";
        if (US11.equals(build)) return "Motor US 1.1 (VERSION_us_v80)";
        if (EU11.equals(build)) return "Motor v80 para recursos EU 1.1";
        return "Motor no seleccionado: revisión desconocida";
    }

    static String indicator(String build) {
        if (US10.equals(build)) {
            return "ROM COMPATIBLE · US 1.0 verificada\n" +
                   "Mods: paquetes compatibles con us.v77\n" +
                   "XDelta: los .xdelta y ZIP sin manifiesto usan esta ROM verificada";
        }
        if (US11.equals(build)) {
            return "ROM COMPATIBLE · US 1.1 verificada\n" +
                   "Mods: paquetes compatibles con us.v80\n" +
                   "XDelta: los .xdelta y ZIP sin manifiesto usan esta ROM verificada";
        }
        if (EU11.equals(build)) {
            return "ROM COMPATIBLE · Europa 1.1 verificada\n" +
                   "Mods nativos: paquetes compatibles con PAL\n" +
                   "Legacy/XDelta: base PAL no admitida";
        }
        return "ROM/base: revisión no verificada\n" +
               "Motor cargado: perfil no confirmado\n" +
               "Mods: compatibilidad no confirmada";
    }
}
