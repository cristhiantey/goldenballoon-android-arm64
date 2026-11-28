from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
jni = (ROOT / "platform/android/legacy_delta_jni.c").read_text()
cmake = (ROOT / "cmake/gb_legacy_delta.cmake").read_text()

# xdelta3 3.2.0's in-memory decoder returns the POSIX ENOSPC value when the
# caller-provided output array is too small. XD3_NOSPACE is not part of its API.
assert '#include <errno.h>' in jni
assert 'result != ENOSPC' in jni
assert 'case ENOSPC: code_name = "ENOSPC";' in jni
assert 'result == ENOSPC' in jni
assert 'XD3_NOSPACE' not in jni
assert 'ff322e592383227b0d65ddfde7e0e5bbc504dc15' in cmake

# The retry path must retain the bounded output growth behavior.
assert 'output_capacity *= 2u' in jni
assert 'GB_LEGACY_MAX_OUTPUT' in jni
print("PASS: JNI uses xdelta3 3.2.0 ENOSPC API and bounded output growth.")
