#!/usr/bin/env python3
"""Regression guard for the V3.0 Android fullscreen/surface contract."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
game = (ROOT / "android/app/src/main/java/org/goldenballoon/mobile/GameActivity.java").read_text(encoding="utf-8")
bridge = (ROOT / "platform/android/android_bridge.c").read_text(encoding="utf-8")
video = (ROOT / "platform/video_config.c").read_text(encoding="utf-8")


def require(ok: bool, message: str) -> None:
    if not ok:
        raise SystemExit("FAIL: " + message)

# V3.1.1 regression: a 640/960 fixed SurfaceHolder buffer made some devices
# present the game as a small image. The physical SDL/Android surface must be
# layout-sized; low-end profiles are allowed to reduce only internal rendering.
require("setFixedSize(" not in game, "GameActivity must never shrink the physical SurfaceView buffer")
require("setSizeFromLayout()" in game, "GameActivity must restore SurfaceHolder sizing from Android layout")
require("restoreSurfaceLayoutSize();" in game, "surface-layout reset helper is not used")
require("onConfigurationChanged" in game, "screen/configuration changes must restore layout-sized Surface output")
require("setSystemUiVisibility(prefs.flag(\"fullscreen\",true) ? 5894" in game,
        "V3.0 fullscreen preference behavior was lost")
require("nativeAutoPerformance(true,fps,scale)" in game,
        "automatic profile must lower internal performance settings, not Surface size")
require("MDKR_VIDEO_RENDER_SCALE" in bridge and "auto_scale" in bridge,
        "internal render-scale path is missing")
require("0.5f" in video and "#ifdef __ANDROID__" in video,
        "Android internal low-resolution render scale is not enabled")

print("PASS: V4 keeps the V3.0 full-layout SurfaceView contract; compatibility scaling is internal only.")
