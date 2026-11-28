#!/usr/bin/env python3
"""Pinned SDK-only Android multi-ABI build used by the external Google Colab compiler."""
import argparse
import hashlib
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys
import tarfile
import urllib.error
import urllib.request
import time
import zipfile

ROOT = Path(__file__).resolve().parents[2]
CACHE = ROOT / 'third_party' / 'archives'
TOOLS = Path(os.environ.get('GB_BUILD_TOOLS', str(ROOT / '.build-tools'))).resolve()
SDL_VERSION = '2.32.8'
NDK = '28.2.13676358'
SUPPORTED_ABIS = ('arm64-v8a', 'armeabi-v7a')
HB = '36cb489cb02ce4b92099669ba9f9bea348eff93f'
SB = 'cfe430e7375a7845b679adae9d51dac6deaa8858'
DEPENDENCIES = [
    (f'SDL2-{SDL_VERSION}.tar.gz', f'https://www.libsdl.org/release/SDL2-{SDL_VERSION}.tar.gz', '0ca83e9c9b31e18288c7ec811108e58bac1f1bb5ec6577ad386830eac51c787e'),
    (f'harfbuzz-{HB}.tar.gz', f'https://github.com/harfbuzz/harfbuzz/archive/{HB}.tar.gz', '0afa12c8ef4bc4ffebd99e5d2a4a2c56dfe329c661feda08a9bc878b7352be89'),
    (f'sheenbidi-{SB}.tar.gz', f'https://github.com/Tehreer/SheenBidi/archive/{SB}.tar.gz', '9546f423820d4618c704a30c51c191b0b002aa79100e0ec34cb2cf461fd6353e'),
]

def sha(path):
    h = hashlib.sha256()
    with path.open('rb') as f:
        for b in iter(lambda: f.read(1024*1024), b''): h.update(b)
    return h.hexdigest()

def download(name, url, digest, directory=CACHE):
    directory.mkdir(parents=True, exist_ok=True)
    dest = directory / name
    if dest.exists():
        if sha(dest) == digest:
            return dest
        print('Discarding cached file with wrong SHA-256:', dest, flush=True)
        dest.unlink()
    tmp = dest.with_suffix(dest.suffix + '.partial')
    last_error = None
    for attempt in range(1, 5):
        tmp.unlink(missing_ok=True)
        print(f'Downloading {name} (attempt {attempt}/4)', flush=True)
        request = urllib.request.Request(
            url, headers={'User-Agent': 'GoldenBalloon-Android-Builder/3'})
        try:
            with urllib.request.urlopen(request, timeout=180) as src, tmp.open('wb') as out:
                shutil.copyfileobj(src, out, length=1024 * 1024)
            actual = sha(tmp)
            if actual != digest:
                raise RuntimeError(
                    f'SHA-256 mismatch: {name}; expected {digest}, got {actual}')
            tmp.replace(dest)
            return dest
        except (OSError, urllib.error.URLError, RuntimeError) as ex:
            last_error = ex
            tmp.unlink(missing_ok=True)
            if attempt < 4:
                delay = min(2 ** attempt, 8)
                print(f'Download failed: {ex}; retrying in {delay}s...', flush=True)
                time.sleep(delay)
    raise RuntimeError(f'Unable to download {name} after 4 attempts: {last_error}')

def unpack_zip(archive, directory):
    with zipfile.ZipFile(archive) as z:
        for info in z.infolist():
            path = Path(info.filename)
            if path.is_absolute() or '..' in path.parts: raise RuntimeError('Unsafe archive path')
        z.extractall(directory)
        if os.name != 'nt':
            for info in z.infolist():
                p = directory/info.filename
                mode = info.external_attr >> 16
                if p.is_file() and mode & 0o111: p.chmod(0o755)

def prepare():
    for spec in DEPENDENCIES: download(*spec)
    sdl = ROOT/'third_party'/'SDL2'
    if not (sdl/'CMakeLists.txt').is_file():
        with tarfile.open(CACHE/DEPENDENCIES[0][0]) as t:
            for member in t.getmembers():
                p = Path(member.name)
                if p.is_absolute() or '..' in p.parts:
                    raise RuntimeError('Unsafe SDL archive member')
            # SDL ships two legitimate internal symlinks. The data filter
            # rejects links escaping the extraction root and special devices.
            if not hasattr(tarfile, 'data_filter'):
                raise RuntimeError('Update Python to a security-patched 3.12+ for safe SDL extraction.')
            t.extractall(sdl.parent, filter='data')
        (sdl.parent/f'SDL2-{SDL_VERSION}').rename(sdl)
    from sdl_controller_patch import apply_controller_patch
    apply_controller_patch(sdl)
    print('SDL2, HarfBuzz and SheenBidi ready (verified SHA-256).', flush=True)

def run(args, **kw):
    print('+', ' '.join(map(str,args)), flush=True)
    subprocess.run(list(map(str,args)), check=True, **kw)

def run_retry(args, attempts=3, **kw):
    last_error = None
    for attempt in range(1, attempts + 1):
        try:
            run(args, **kw)
            return
        except (subprocess.CalledProcessError, OSError) as ex:
            last_error = ex
            if attempt >= attempts:
                break
            delay = min(2 ** attempt, 8)
            print(f'Command failed (attempt {attempt}/{attempts}): {ex}; retrying in {delay}s...', flush=True)
            time.sleep(delay)
    raise last_error

def parse_abis(value):
    requested = []
    for item in str(value).split(','):
        abi = item.strip()
        if abi and abi not in requested:
            requested.append(abi)
    unknown = [abi for abi in requested if abi not in SUPPORTED_ABIS]
    if not requested or unknown:
        raise RuntimeError(
            'ABI inválida. Usa una o ambas: ' + ', '.join(SUPPORTED_ABIS))
    return requested

def sdk_install(sdk):
    if platform.system()!='Linux' or platform.machine() not in ('x86_64','AMD64'):
        raise RuntimeError('--install-sdk in this revision is intended for Google Colab Linux x86_64.')
    manager = sdk / 'cmdline-tools/latest/bin/sdkmanager'
    if not manager.exists():
        arc = download(
            'commandlinetools-linux-11076708_latest.zip',
            'https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip',
            '2d2d50857e4eb553af5a6dc3ad507a17adf43d115264b1afc116f95c92e5e258',
            TOOLS)
        parent = sdk / 'cmdline-tools'
        latest = parent / 'latest'
        staging = parent / 'cmdline-tools'
        parent.mkdir(parents=True, exist_ok=True)
        # Recover cleanly from a previous interrupted extraction.
        if staging.exists():
            shutil.rmtree(staging)
        if latest.exists() and not manager.exists():
            shutil.rmtree(latest)
        unpack_zip(arc, parent)
        if not staging.is_dir():
            raise RuntimeError('Android command-line tools archive has an unexpected layout.')
        staging.rename(latest)
        manager = latest / 'bin/sdkmanager'
        if not manager.is_file():
            raise RuntimeError('sdkmanager missing after command-line tools extraction.')
        for f in (latest / 'bin').iterdir():
            if f.is_file():
                f.chmod(0o755)
    # --install-sdk explicitly requests installation and acceptance of SDK licenses.
    run_retry([manager, f'--sdk_root={sdk}', '--licenses'], attempts=2, input='y\n' * 100, text=True)
    run_retry([manager, f'--sdk_root={sdk}', f'ndk;{NDK}', 'platforms;android-35',
               'build-tools;35.0.0', 'cmake;3.22.1'],
              attempts=3, input='y\n' * 100, text=True)
    # Recover SDK managers/mirrors that leave the NDK archive's top directory
    # intact while nevertheless registering the package as installed.
    ndk_root = sdk / 'ndk' / NDK
    if not (ndk_root / 'build/cmake/android.toolchain.cmake').is_file():
        nested = ndk_root / 'android-ndk-r28c'
        props = nested / 'source.properties'
        if props.is_file() and f'Pkg.Revision = {NDK}' in props.read_text():
            for item in list(nested.iterdir()):
                target = ndk_root / item.name
                if target.exists():
                    raise RuntimeError(f'Conflicting NDK extraction path: {target}')
                item.rename(target)
            nested.rmdir()

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--prepare',action='store_true',help='Only unpack and verify source dependencies')
    parser.add_argument('--install-sdk',action='store_true',help='Install pinned Linux SDK/NDK and accept Android SDK licenses')
    parser.add_argument('--sdk-only',action='store_true',help='Build entirely with SDK/NDK tools, without Gradle or Maven')
    parser.add_argument('--native-build-dir',type=Path,help='Existing CMake tree for --sdk-only')
    parser.add_argument('--release',action='store_true',help='Build unsigned release APK (debug is installable by default)')
    parser.add_argument('--jobs',type=int,default=2)
    parser.add_argument('--sdk',type=Path)
    parser.add_argument('--abis',default=os.environ.get('GB_ANDROID_ABIS','arm64-v8a,armeabi-v7a'),
                        help='ABIs separadas por coma (por defecto: arm64-v8a,armeabi-v7a)')
    args=parser.parse_args()
    if args.jobs<1: parser.error('--jobs must be positive')
    abis=parse_abis(args.abis)
    prepare()
    if args.prepare: return
    if not os.environ.get('JAVA_HOME') and not shutil.which('java'):
        raise RuntimeError('JDK 17 required. Set JAVA_HOME to your JDK 17 directory.')
    sdk=(args.sdk or Path(os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT') or TOOLS/'android-sdk')).resolve()
    if args.install_sdk: sdk_install(sdk)
    required=[sdk/'ndk'/NDK/'build/cmake/android.toolchain.cmake',sdk/'platforms/android-35/android.jar',sdk/'build-tools/35.0.0',sdk/'cmake/3.22.1']
    if not all(p.exists() for p in required):
        raise RuntimeError('SDK packages missing. Run the external Google Colab compiler with --install-sdk so it installs NDK 28.2.13676358, API 35, build-tools 35.0.0 and CMake 3.22.1.')
    if not args.sdk_only:
        raise RuntimeError(
            'This source package supports only the SDK-only build path. '
            'Use the external Google Colab compiler, which invokes --sdk-only.')
    from package_sdk import build_sdk
    build_sdk(sdk, args.jobs, args.release, args.native_build_dir, abis)

if __name__=='__main__':
    try: main()
    except (RuntimeError,ValueError,subprocess.CalledProcessError,OSError) as ex:
        print('\nBUILD FAILED:',ex,file=sys.stderr);sys.exit(1)
