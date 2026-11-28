#!/usr/bin/env python3
"""ROM-free checks. No SDK or device claim: Java parsing and pure catalog only."""
from pathlib import Path
import os
import subprocess
import tempfile
import sys

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "android/app/src/main/java/org/goldenballoon/mobile"

def run(args, **kw):
    print("+", " ".join(map(str, args)), flush=True)
    env = dict(os.environ)
    env.setdefault("LC_ALL", "C.UTF-8")
    env.setdefault("LANG", "C.UTF-8")
    kw.setdefault("env", env)
    return subprocess.run(list(map(str, args)), cwd=ROOT, check=True, **kw)

def main():
    with tempfile.TemporaryDirectory(prefix="goldenballoon-check-") as temp:
        out = Path(temp)
        suites = [
            ("video_config", ["tests/test_video_config.c", "platform/video_config.c", "platform/pacing_policy.c", "platform/config_ini.c"]),
            ("audio_volume", ["tests/test_audio_volume.c", "platform/audio_volume.c"]),
            ("pad_router", ["tests/test_pad_router.c", "platform/pad_router.c"]),
            ("android_output", ["tests/test_android_output.c", "platform/android/android_output.c"]),
            ("gles_affine", ["tests/test_android_gles_shader.c", "platform/fast3d/gfx_gles_shader.c"]),
        ]
        for name, sources in suites:
            target = out / name
            run(["cc", "-std=c11", "-Wall", "-Wextra", "-Werror", "-Iplatform", "-Iplatform/fast3d", *sources, "-lm", "-pthread", "-o", target])
            run([target])

        # The online lobby catalog and the game's Character enum have different
        # orders. Exercise the existing canonical translation table independently
        # of a live two-device lobby; that visual/network integration still needs
        # a multiplayer runtime test.
        character_map = out / "online_character_map"
        run(["cc", "-std=c11", "-Wall", "-Wextra", "-Werror",
             "-DMDKR_ENABLE_ONLINE_BETA=1", "-Igame/include", "-Igame/src",
             "tests/test_v44_online_character_map.c",
             "game/src/online/online_character_map.c", "-o", character_map])
        run([character_map])

        # Exercise the actual Java ZIP import/export and transaction recovery
        # logic on the host. These minimal Android stubs intentionally do not
        # claim to validate MediaStore or Android lifecycle behaviour.
        host_stubs = sorted((ROOT / "tests/android/host-stubs").rglob("*.java"))
        run(["javac", "-d", out, *host_stubs,
             JAVA / "SaveDataManager.java",
             ROOT / "tests/android/SaveDataManagerHostTest.java"])
        run(["java", "-cp", out, "org.goldenballoon.mobile.SaveDataManagerHostTest"])

        run([
            "java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-encoding", "UTF-8", "-d", out,
            ROOT / "tests/android/JavaSyntaxCheck.java",
            ROOT / "tests/android/CatalogCheck.java",
            JAVA / "SettingsCatalog.java",
        ])
        run(["java", "-cp", out, "JavaSyntaxCheck", *sorted(JAVA.glob("*.java"))])

        # Do not use the JVM's stdout as a machine-readable protocol.
        # Colab/JDK may emit container diagnostics around startup.  The Java
        # helper writes a dedicated UTF-8 TSV instead, so only catalog data is
        # piped to the C validator.
        catalog_file = out / "settings-catalog.tsv"
        run(["java", "-cp", out, "org.goldenballoon.mobile.CatalogCheck", catalog_file])
        if not catalog_file.is_file() or catalog_file.stat().st_size == 0:
            raise RuntimeError("CatalogCheck did not produce settings-catalog.tsv")
        catalog = catalog_file.read_text(encoding="utf-8")

        checker = out / "check_catalog"
        run([
            "cc", "-std=c11", "-Wall", "-Wextra", "-Werror", "-Iplatform", "-D__ANDROID__",
            "tests/android/check_catalog.c", "platform/video_config.c",
            "platform/pacing_policy.c", "platform/config_ini.c", "-lm", "-o", checker,
        ])
        run([checker], input=catalog, text=True)

    run([sys.executable, "-m", "unittest", "discover", "-s", "services/android-controller", "-p", "test_*.py", "-v"])
    print("PASS: ROM-free checks. Full Android compile, device/GPU, JNI lifecycle and TLS internet session remain unverified.")

if __name__ == "__main__":
    main()
