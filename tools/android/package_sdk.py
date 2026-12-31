#!/usr/bin/env python3
"""SDK-only packaging: CMake -> javac -> D8 -> aapt2 -> zipalign -> apksigner.
No Gradle/Maven required. Imported by build.py --sdk-only.
"""
import os
from pathlib import Path
import platform
import shutil
import zipfile
import xml.etree.ElementTree as ET

from build import ROOT, NDK, TOOLS, run
from verify_apk import verify

def build_sdk(sdk, jobs=2, release=False, native_dir=None, abis=None):
    abis = list(abis or ('arm64-v8a', 'armeabi-v7a'))
    supported = {'arm64-v8a', 'armeabi-v7a'}
    if not abis or any(abi not in supported for abi in abis):
        raise ValueError('Unsupported Android ABI list: ' + ','.join(abis))
    windows=os.name=='nt'
    host={'Linux':'linux-x86_64','Darwin':'darwin-x86_64','Windows':'windows-x86_64'}[platform.system()]
    exe_suffix='.exe' if windows else ''
    build_tools=sdk/'build-tools/35.0.0'
    java_home=os.environ.get('JAVA_HOME')
    def java_tool(name):
        return Path(java_home)/'bin'/(name+exe_suffix) if java_home else name
    ndk=sdk/'ndk'/NDK
    llvm=ndk/'toolchains/llvm/prebuilt'/host
    cmake=sdk/'cmake/3.22.1/bin'/('cmake'+exe_suffix)
    ninja=sdk/'cmake/3.22.1/bin'/('ninja'+exe_suffix)
    work = ROOT / 'out/sdk-package'
    if work.exists():
        shutil.rmtree(work)
    work.mkdir(parents=True, exist_ok=True)
    native_base=Path(native_dir).resolve() if native_dir else ROOT/'out'
    native_builds=[]
    for abi in abis:
        if native_dir and len(abis) == 1:
            native=native_base
        else:
            native=native_base/f'native-{abi}'
        run([cmake,'-S',ROOT,'-B',native,'-G','Ninja',
             f'-DCMAKE_MAKE_PROGRAM={ninja}',
             f'-DCMAKE_TOOLCHAIN_FILE={ndk}/build/cmake/android.toolchain.cmake',
             f'-DANDROID_ABI={abi}','-DANDROID_PLATFORM=android-26',
             '-DANDROID_STL=c++_shared','-DANDROID_ARM_NEON=ON',
             '-DCMAKE_BUILD_TYPE=RelWithDebInfo'])
        run([cmake,'--build',native,'--target','mdkr64','mdkr64_us10','-j',jobs])
        native_builds.append((abi,native))
    app=ROOT/'android/app/src/main'
    android_jar=sdk/'platforms/android-35/android.jar'
    ns='http://schemas.android.com/apk/res/android';ET.register_namespace('android',ns)
    manifest=ET.parse(app/'AndroidManifest.xml');root=manifest.getroot()
    root.set('package','org.goldenballoon.mobile')
    version_code=os.environ.get('GB_VERSION_CODE','40900')
    version_name=os.environ.get('GB_VERSION_NAME','V4.9')
    if not version_code.isdigit() or int(version_code) <= 40899:
        raise RuntimeError('V4.9 GB_VERSION_CODE must be numeric and greater than 40899; keep GB_VERSION_NAME=V4.9.')
    root.set('{'+ns+'}versionCode',version_code);root.set('{'+ns+'}versionName',version_name)
    application=root.find('application')
    application.set('{'+ns+'}label','Golden Balloon V4.9')
    application.set('{'+ns+'}largeHeap','true')
    application.set('{'+ns+'}debuggable','false' if release else 'true')
    application.set('{'+ns+'}extractNativeLibs','false')
    application.find('provider').set('{'+ns+'}authorities','org.goldenballoon.mobile.files')
    manifest.write(work/'AndroidManifest.xml',encoding='utf-8',xml_declaration=True)
    resources=work/'resources.zip'
    run([build_tools/('aapt2'+exe_suffix),'compile','--dir',app/'res','-o',resources])
    gen=work/'generated';gen.mkdir(exist_ok=True)
    # ANGLE is optional. V4.7's built-in engine route is OpenGL ES; no Vulkan
    # probe library is built or packaged.
    angle_root = ROOT/'third_party'/'angle'
    angle_pairs = [(angle_root/abi/'libEGL_gbangle.so', angle_root/abi/'libGLESv2_gbangle.so')
                   for abi in abis]
    angle_present = any(any(p.exists() for p in pair) for pair in angle_pairs)
    angle_enabled = all(all(p.is_file() for p in pair) for pair in angle_pairs)
    if angle_present and not angle_enabled:
        raise RuntimeError('Incomplete ANGLE bundle: provide libEGL_gbangle.so and libGLESv2_gbangle.so for every requested ABI.')
    (gen/'org/goldenballoon/mobile').mkdir(parents=True, exist_ok=True)
    signaling_url = os.environ.get('GB_SIGNALING_URL', 'https://goldenballoon-p2p-signaling.onrender.com').strip().rstrip('/')
    if signaling_url and not signaling_url.startswith('https://'):
        raise RuntimeError('GB_SIGNALING_URL must be HTTPS; do not ship an insecure public signaling endpoint.')
    escaped_signaling_url = signaling_url.replace('\\', '\\\\').replace('"', '\\"')
    (gen/'org/goldenballoon/mobile/BuildFeatures.java').write_text(
        'package org.goldenballoon.mobile;\n'
        'final class BuildFeatures { private BuildFeatures() {}\n'
        ' static final boolean ANGLE = %s;\n'
        ' static final String SIGNALING_URL = "%s";\n}\n' % (('true' if angle_enabled else 'false'), escaped_signaling_url),
        encoding='utf-8')
    unsigned=work/'unsigned.apk'
    run([build_tools/('aapt2'+exe_suffix),'link','-I',android_jar,'--manifest',work/'AndroidManifest.xml','--min-sdk-version','26','--target-sdk-version','35','--java',gen,'-o',unsigned,resources])
    classes=work/'classes'
    if classes.exists(): shutil.rmtree(classes)
    classes.mkdir()
    sources=list((app/'java').rglob('*.java'))+list((ROOT/'third_party/SDL2/android-project/app/src/main/java').rglob('*.java'))+list(gen.rglob('*.java'))
    source_list=work/'sources.txt'
    source_list.write_text('\n'.join('"'+str(p).replace('\\','/')+'"' for p in sources))
    run([java_tool('java'),'-m','jdk.compiler/com.sun.tools.javac.Main','-encoding','UTF-8','--release','8','-classpath',android_jar,'-d',classes,'@'+str(source_list)])
    jar=work/'classes.jar'
    with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
        for f in sorted(classes.rglob('*.class')): z.write(f,f.relative_to(classes).as_posix())
    dex=work/'dex';dex.mkdir(exist_ok=True)
    for f in dex.glob('*.dex'): f.unlink()
    # Call D8's Java entry directly, including on Windows (no .bat quoting).
    run([java_tool('java'),'-cp',build_tools/'lib/d8.jar','com.android.tools.r8.D8','--min-api','26','--lib',android_jar,'--output',dex,jar])
    libdir=work/'lib';libdir.mkdir(exist_ok=True)
    native_specs=[]
    for abi,native in native_builds:
        triple='aarch64-linux-android' if abi == 'arm64-v8a' else 'arm-linux-androideabi'
        specs = [
            native/'libmain.so',
            native/'libmain_us10.so',
            native/'sdl2/libSDL2.so',
            llvm/'sysroot/usr/lib'/triple/'libc++_shared.so',
        ]
        if angle_enabled:
            specs.extend([angle_root/abi/'libEGL_gbangle.so', angle_root/abi/'libGLESv2_gbangle.so'])
        native_specs.append((abi, native, specs))
    abi_suffix='multiabi' if len(abis)>1 else abis[0]
    symbols=ROOT/'out'/f'GoldenBalloon-Android-{abi_suffix}-symbols.zip'
    with zipfile.ZipFile(symbols,'w',zipfile.ZIP_DEFLATED) as z:
        for abi,_,sources in native_specs:
            for src in sources: z.write(src,f'{abi}/{src.name}')
    with zipfile.ZipFile(unsigned,'a') as z:
        for f in sorted(dex.glob('*.dex')): z.write(f,f.name,compress_type=zipfile.ZIP_DEFLATED)
        for abi,_,sources in native_specs:
            for src in sources:
                copy=libdir/f'{abi}-{src.name}';shutil.copy2(src,copy)
                run([llvm/'bin'/('llvm-strip'+exe_suffix),
                     '--strip-unneeded',copy])
                z.write(copy,f'lib/{abi}/{src.name}',compress_type=zipfile.ZIP_STORED)
    aligned=work/'aligned.apk'
    run([build_tools/('zipalign'+exe_suffix),'-P','16','-f','4',unsigned,aligned])
    out=ROOT/'out'/(
        f'GoldenBalloon-Android-{abi_suffix}-release-unsigned.apk' if release
        else f'GoldenBalloon-Android-{abi_suffix}-debug.apk')
    signing_key=os.environ.get('GB_SIGNING_KEYSTORE')
    if signing_key:
        if not os.environ.get('GB_SIGNING_ALIAS') or not os.environ.get('GB_SIGNING_STORE_PASSWORD'):
            raise RuntimeError('Set GB_SIGNING_ALIAS and GB_SIGNING_STORE_PASSWORD for release signing.')
        out=ROOT/'out'/f'GoldenBalloon-Android-{abi_suffix}-signed.apk'
        run([java_tool('java'),'-jar',build_tools/'lib/apksigner.jar','sign','--ks',signing_key,
             '--ks-key-alias',os.environ['GB_SIGNING_ALIAS'],'--ks-pass','env:GB_SIGNING_STORE_PASSWORD',
             '--key-pass','env:GB_SIGNING_KEY_PASSWORD' if os.environ.get('GB_SIGNING_KEY_PASSWORD') else 'env:GB_SIGNING_STORE_PASSWORD',
             '--out',out,aligned])
        run([java_tool('java'),'-jar',build_tools/'lib/apksigner.jar','verify','--verbose',out])
    elif release: shutil.copy2(aligned,out)
    else:
        # Stable local debug key across builds, never bundled in the source ZIP.
        key=TOOLS/'goldenballoon-debug.keystore';key.parent.mkdir(parents=True,exist_ok=True)
        if not key.exists():
            run([java_tool('keytool'),'-genkeypair','-keystore',key,'-alias','androiddebugkey','-storepass','android','-keypass','android','-keyalg','RSA','-keysize','2048','-validity','10000','-dname','CN=Android Debug,O=Android,C=US'])
        run([java_tool('java'),'-jar',build_tools/'lib/apksigner.jar','sign','--ks',key,'--ks-key-alias','androiddebugkey','--ks-pass','pass:android','--key-pass','pass:android','--out',out,aligned])
        run([java_tool('java'),'-jar',build_tools/'lib/apksigner.jar','verify','--verbose',out])
    run([build_tools/('zipalign'+exe_suffix),'-c','-P','16','4',out])
    verify(out, abis)
    print('APK:',out,'\nNative symbols:',symbols)
