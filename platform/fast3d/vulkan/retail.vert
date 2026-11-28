#version 450
layout(location=0) in vec4 position;
layout(location=1) in vec2 uv0;
layout(location=2) in vec2 uv1;
layout(location=3) in vec4 fog;
layout(location=4) in vec4 colors[7];
layout(location=0) out vec2 tex0;
layout(location=1) out vec2 tex1;
layout(location=2) out vec4 vFog;
layout(location=3) out vec4 inputs[7];
layout(push_constant) uniform Draw { uvec4 config; } pc;
void main(){
    // Frontend supplies GL clip coordinates; flip Y for Vulkan's positive
    // viewport and map depth while preserving the GLES far-plane fallback.
    gl_Position=vec4(position.x,-position.y,(position.z*0.3+position.w)*0.5,position.w);
    uint flags=pc.config.z;
    tex0=uv0;tex1=uv1;vFog=fog;
    if((flags&(1u<<14))!=0u){tex0*=position.w;tex1*=position.w;}
    if((flags&(1u<<16))!=0u)vFog*=position.w;
    for(int i=0;i<7;i++)inputs[i]=colors[i]*(((flags&(1u<<15))!=0u)?position.w:1.0);
}
