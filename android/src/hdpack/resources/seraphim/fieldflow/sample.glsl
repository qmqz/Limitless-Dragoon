uniform ivec2 fieldMode;
uniform vec2 fieldPhase;
uniform sampler2D waveMaps;

// Always resolve through the live palette. Some maps animate their CLUT, and
// adjacent entries need not be monotonically ordered.
vec3 psxColour(int index) {
    uint p=texelFetch(tex15,ivec2(vertClut)+ivec2(index,0),0).r;
    return vec3(p&31u,(p>>5u)&31u,(p>>10u)&31u)/31.0;
}
vec3 sourceTexel(ivec2 p,int row) {
    p.x=clamp(p.x,192,255);
    p.y=(p.y+56)%56 + row*56;
    uint bits=texelFetch(tex15,ivec2(vertTpage)+ivec2(p.x>>2,p.y),0).r;
    return psxColour(int((bits >> ((p.x&3)*4)) & 15u));
}
vec3 indexed(float value) {
    float s=clamp(value,0.0,1.0)*15.0;
    int i=int(s);
    return mix(psxColour(i),psxColour(min(i+1,15)),fract(s));
}
vec3 localField(int row) {
    // Preserve the original, often reversed, UV layouts on wisps, shafts,
    // flecks and coloured light. Read each texel before interpolation.
    vec2 p=vertUv + uvOffset - vec2(0.5,56*row+0.5);
    vec2 uv=(p-vec2(192.0,0.0))/vec2(64,56)-vec2(0.0,fieldPhase[row]);
    vec4 flow=texture(waveMaps,uv);
    vec2 curl=flow.rg-flow.ba;
    p+=.22*curl;
    ivec2 q=ivec2(floor(p));
    vec2 f=fract(p);
    vec3 a=sourceTexel(q,row), b=sourceTexel(q+ivec2(1,0),row);
    vec3 c=sourceTexel(q+ivec2(0,1),row), d=sourceTexel(q+ivec2(1,1),row);
    vec3 diag0=a-d, diag1=b-c;
    float guide=clamp(2.0*(length(diag1)-length(diag0)),-.8,.8);
    // Prefer the connected diagonal at a hard slope, without outlines.
    float crossWeight=guide*min(min(f.x*f.y,(1.0-f.x)*(1.0-f.y)),min((1.0-f.x)*f.y,f.x*(1.0-f.y)));
    return mix(mix(a,b,f.x),mix(c,d,f.x),f.y) + crossWeight*(a+d-b-c);
}
vec3 liquid(int row,int mode) {
    int tile=mode&3;
    float t=fieldPhase[row];
    float a=6.28318530718*t;
    vec2 p=vertUv;
    vec2 swell=sin(vec2(dot(p,vec2(2.38,1.57))-a,dot(p,vec2(1.83,-3.1))+a));
    vec2 chop=cos(vec2(dot(p,vec2(3.51,-4.22))+2.0*a,dot(p,vec2(4.67,1.64))-a));
    vec2 drift=vec2(.055,.046)*swell+vec2(.020,.024)*chop;
    if(mode>=4){
        // Preserve the local red and amber ramp. The narrow hotter ridges
        // and folded cooler skin share one scroll period.
        vec2 q=p-vec2(0,t)+drift;
        float hot=texture(waveMaps,q)[tile];
        float skin=texture(waveMaps,1.79*p-vec2(0,2.0*t)-drift)[tile];
        float v=.91*hot+.17*skin+.065*swell.y*hot;
        // 421 alone ramps back to black after colour 11. Keep the
        // upper shoulder bright at its crest instead of outlining it.
        if(mode==8 && v>.44) v=.44+.265*(1.0-exp((.44-v)/.265));
        return indexed(v);
    }
    // WaterFX v03 crossing currents, aligned to each area's prevailing flow.
    vec2 r=mat2(.38,1.01,-1.20,.45)*p+vec2(.32,.55);
    vec2 s=mat2(1.36,.78,-.46,1.83)*p+vec2(.07,.82);
    float small=texture(waveMaps,s-vec2(0,t)-drift.yx*.46)[tile];
    float crossing=texture(waveMaps,r+vec2(t,0)+drift.yx*.80)[tile];
    vec2 uv=mat2(.65,-.65,.97,.97)*p+drift+vec2(.045,.038)*(vec2(crossing,small)-.25);
    float wave=texture(waveMaps,uv-vec2(t))[tile];
    vec3 primary=indexed(wave),crossed=indexed(crossing);
    vec3 base=mix(mix(primary,crossed,.31+.12*chop.x+.07*swell.y),indexed(small),.115);
    float ridge=.69*wave+.48*crossing+.35*small;
    float shine=smoothstep(.69,1.24,ridge)*smoothstep(.15,.78,small+.21*crossing);
    return base*(.80+.36*small)+.55*shine*sqrt(max(primary,crossed));
}
vec4 sampleField(int row) {
    int op=fieldMode[row];
    vec3 rgb=op<0?localField(row):liquid(row,op);
    return vec4(rgb,any(greaterThan(rgb,vec3(0)))?1.0:0.0);
}

