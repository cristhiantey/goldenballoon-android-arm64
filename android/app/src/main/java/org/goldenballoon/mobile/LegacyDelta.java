package org.goldenballoon.mobile;

/** JNI facade for the hash-pinned xdelta3 decoder built into libmain on Android. */
final class LegacyDelta {
    private LegacyDelta() {}
    static native String nativeApplyXdelta(String sourceRom, String patchFile, String outputRom, boolean allowModifiedSource, String expectedBuild);
}
