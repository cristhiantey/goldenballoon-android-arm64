#!/usr/bin/env python3
"""Regenerate checked-in SPIR-V. glslangValidator required only when editing GLSL."""
from pathlib import Path
import argparse, struct, subprocess, tempfile
p=argparse.ArgumentParser();p.add_argument('--compiler',default='glslangValidator');args=p.parse_args()
root=Path(__file__).resolve().parents[2]/'platform/fast3d/vulkan'
text=['/* Generated SPIR-V 1.0 from retail.vert / retail.frag. */','#include <stdint.h>']
with tempfile.TemporaryDirectory() as tmp:
 for stage in ('vert','frag'):
  dest=Path(tmp)/(stage+'.spv')
  subprocess.run([args.compiler,'-V','--target-env','vulkan1.0',str(root/('retail.'+stage)),'-o',str(dest)],check=True)
  b=dest.read_bytes();values=struct.unpack('<'+'I'*(len(b)//4),b)
  text.append('static const uint32_t retail_'+stage+'_spv[] = {')
  text+=['    '+','.join('0x%08xu'%v for v in values[i:i+8])+',' for i in range(0,len(values),8)];text.append('};')
(root/'retail_spv.h').write_text('\n'.join(text)+'\n')
