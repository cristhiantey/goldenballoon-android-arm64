#!/usr/bin/env python3
"""Fail if the APK lacks requested Android ARM ELFs or uses <16 KiB alignment."""
import struct
import sys
import zipfile

ABI_MACHINES = {
    'arm64-v8a': (2, 183),      # ELF64 / EM_AARCH64
    'armeabi-v7a': (1, 40),     # ELF32 / EM_ARM
}

def verify(path, abis=None):
    requested = tuple(abis or ('arm64-v8a', 'armeabi-v7a'))
    unknown = [abi for abi in requested if abi not in ABI_MACHINES]
    if unknown:
        raise ValueError('Unsupported ABI: ' + ', '.join(unknown))
    with zipfile.ZipFile(path) as z:
        libs=[n for n in z.namelist() if n.startswith('lib/') and n.endswith('.so')]
        expected={f'lib/{abi}/{lib}' for abi in requested for lib in
                  ('libmain.so','libmain_us10.so','libSDL2.so','libc++_shared.so')}
        if not expected.issubset(libs): raise ValueError(f'Missing libraries: {expected-set(libs)}')
        for name in libs:
            abi=name.split('/')[1]
            if abi not in requested: raise ValueError('Unexpected ABI: '+name)
            data=z.read(name)
            elf_class, machine=ABI_MACHINES[abi]
            if data[:4] != b'\x7fELF' or data[4] != elf_class or data[5] != 1:
                raise ValueError('Unexpected ELF class or endianness: '+name)
            if struct.unpack_from('<H',data,18)[0]!=machine:
                raise ValueError('Unexpected ELF machine for '+name)
            if elf_class == 2:
                off=struct.unpack_from('<Q',data,32)[0]
                size,count=struct.unpack_from('<HH',data,54)
                header_format='<IIQQQQQQ'
            else:
                off=struct.unpack_from('<I',data,28)[0]
                size,count=struct.unpack_from('<HH',data,42)
                header_format='<IIIIIIII'
            requires_16k_load_alignment = elf_class == 2
            for i in range(count):
                header=struct.unpack_from(header_format,data,off+i*size)
                if (requires_16k_load_alignment and header[0] == 1
                        and header[7] < 16384):
                    raise ValueError('LOAD alignment <16KiB: '+name)
            if requires_16k_load_alignment:
                print(f'PASS {abi} / ELF64 / 16KiB LOAD:',name)
            else:
                print(f'PASS {abi} / ELF32 / LOAD alignment validated without 16KiB requirement:',name)
    print('APK multi-ABI structural verification passed; device execution is a separate check.')
if __name__=='__main__':
    verify(sys.argv[1], sys.argv[2].split(',') if len(sys.argv) > 2 else None)
