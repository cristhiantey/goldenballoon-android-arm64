#version 450
layout(location=0) in vec2 tex0;
layout(location=1) in vec2 tex1;
layout(location=2) in vec4 vFog;
layout(location=3) in vec4 inputs[7];
layout(set=0,binding=0) uniform sampler2D texture0;
layout(set=0,binding=1) uniform sampler2D texture1;
layout(location=0) out vec4 color;
layout(push_constant) uniform Draw { uvec4 config; } pc;
vec4 sampleTile(sampler2D t,vec2 uv,bool threePoint){
    if(!threePoint)return texture(t,uv);
    vec2 size=vec2(textureSize(t,0)),p=uv*size-0.5,f=fract(p),base=floor(p);
    if(f.x+f.y>=1.0){base+=vec2(1);f-=vec2(1);}
    vec4 a=texture(t,(base+0.5)/size);
    return a+abs(f.x)*(texture(t,(base+vec2(sign(f.x),0)+0.5)/size)-a)
            +abs(f.y)*(texture(t,(base+vec2(0,sign(f.y))+0.5)/size)-a);
}
vec4 term(uint n,vec4 t0,vec4 t1,vec4 combined,float noise){
    if(n>=1u&&n<=7u)return inputs[n-1u]*(((pc.config.z&(1u<<15))!=0u)?gl_FragCoord.w:1.0);
    if(n==8u)return t0;if(n==9u)return vec4(t0.a);
    if(n==10u)return t1;if(n==11u)return vec4(t1.a);
    if(n==12u)return vec4(1);if(n==13u)return combined;
    if(n==14u)return vec4(noise);return vec4(0);
}
vec4 combine(uint word,vec4 t0,vec4 t1,vec4 prev,float noise){
    vec4 a=term(word&15u,t0,t1,prev,noise),b=term((word>>4)&15u,t0,t1,prev,noise);
    vec4 c=term((word>>8)&15u,t0,t1,prev,noise),d=term((word>>12)&15u,t0,t1,prev,noise);
    return (a-b)*c+d;
}
void main(){
    uint f=pc.config.z;
    float affine=((f&(1u<<14))!=0u)?gl_FragCoord.w:1.0;
    vec4 t0=sampleTile(texture0,tex0*affine,(f&(1u<<12))!=0u);
    vec4 t1=sampleTile(texture1,tex1*affine,(f&(1u<<13))!=0u);
    float noise=fract(sin(dot(floor(gl_FragCoord.xy),vec2(12.9898,78.233))+float(pc.config.w))*43758.5453);
    vec4 result=vec4(0);
    for(int cycle=0;cycle<(((f&16u)!=0u)?2:1);cycle++){
        uint word=pc.config[cycle];
        // Combiner IDs are already canonicalized by the shared frontend.
        vec4 a=t0,b=t1;
        vec3 rgb=combine(word&65535u,a,b,result,noise).rgb;
        float alpha=((f&1u)!=0u)?combine(word>>16,a,b,result,noise).a:1.0;
        result=vec4(rgb,alpha);
        if(cycle==0&&(f&16u)!=0u)result=clamp(result,-1.01,1.01);
    }
    if((f&2u)!=0u){vec4 fog=vFog*(((f&(1u<<16))!=0u)?gl_FragCoord.w:1.0);result.rgb=mix(result.rgb,fog.rgb,clamp(fog.a,0.0,1.0));}
    if((f&5u)==5u){if(result.a>0.3)result.a=1;else discard;}
    if((f&9u)==9u)result.a*=floor(noise+0.5);
    if((f&(1u<<24))!=0u)result.a=0;
    color=clamp(result,0.0,1.0);
}
