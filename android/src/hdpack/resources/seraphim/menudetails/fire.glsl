// Only 5719's four live 4-bit mask cells. The three nonuniform mask
// palettes are grayscale. Match the RGB conversion used by tmd.fsh.
float maskSample(ivec2 p, int base) {
    int x = clamp(p.x,0,63);
    int v = (p.y & 63) + 256;
    uint packedFire = texelFetch(tex15,ivec2(base+(x>>2),v),0).r;
    int index = int((packedFire >> uint(4*(x&3))) & 15u);
    uint rgb = texelFetch(tex15,ivec2(vertClut)+ivec2(index,0),0).r;
    return float(rgb&31u)/31.;
}

// Monotone Hermite interpolation keeps zero plateaus and maxima intact.
// Each slope uses the harmonic mean of the adjacent secants. This avoids
// rings at the luminous edge and keeps the scrolling seam differentiable.
float tangentFire(float a,float b) {
    if(a*b<=0.) return 0.;
    return 2.*a*b/(a+b);
}
float fitFire(vec4 p,float t) {
    vec3 d=p.yzw-p.xyz;
    float lo=tangentFire(d.x,d.y),hi=tangentFire(d.y,d.z);
    return mix(p.y,p.z,t*t*(3.-2.*t)) + t*(1.-t)*((1.-t)*lo-t*hi);
}
vec4 sampleFire(vec4 original) {
    if(vertBpp!=0 || vertClut.x!=960. || vertClut.y<320. || vertClut.y>323.)return original;
    // Cells 7,8,9 occupy words 960,976,992. Cell 10 is the one at 944.
    int base=944+16*((int(vertClut.y)-319)&3);
    vec2 uv=(vertUv+uvOffset)+vec2((vertTpage.x-float(base))*4.,vertTpage.y-256.);
    if(uv.x<0. || uv.y<0. || uv.x>=64. || uv.y>=64.) return original;
    vec2 centre=uv-vec2(.5);
    vec2 t=fract(centre);
    ivec2 a=ivec2(floor(centre))-ivec2(1);
    vec4 rows;
    for(int i=0;i<4;i++) {
        vec4 v;
        for(int j=0;j<4;j++)v[j]=maskSample(a+ivec2(j,i),base);
        rows[i]=fitFire(v,t.x);
    }
    float intensity=clamp(fitFire(rows,t.y),0.,1.);
    return intensity>0. ? vec4(vec3(intensity),1./31.) : vec4(0.);
}