// Only 5719's four live 4-bit mask cells. The three nonuniform mask
// palettes are grayscale. Match the RGB conversion used by tmd.fsh.
float maskClut(int index, ivec2 clutBase) {
    uint rgb = texelFetch(tex15, clutBase + ivec2(index, 0), 0).r;
    return float(rgb & 31u) / 31.;
}

// Fetch 4 consecutive 4-bit mask texels in a row using at most 2 VRAM word
// loads instead of 4 (each 16-bit word packs 4 consecutive 4-bit pixels).
vec4 maskRow(int ax, int ay, int base, ivec2 clutBase) {
    int x0 = clamp(ax, 0, 63);
    int x1 = clamp(ax + 1, 0, 63);
    int x2 = clamp(ax + 2, 0, 63);
    int x3 = clamp(ax + 3, 0, 63);
    int v = (ay & 63) + 256;
    int w0 = x0 >> 2;
    int w3 = x3 >> 2;
    uint word0 = texelFetch(tex15, ivec2(base + w0, v), 0).r;
    uint word1 = (w3 != w0) ? texelFetch(tex15, ivec2(base + w3, v), 0).r : word0;
    int i0 = int((word0 >> uint(4 * (x0 & 3))) & 15u);
    int i1 = int((((x1 >> 2) == w0 ? word0 : word1) >> uint(4 * (x1 & 3))) & 15u);
    int i2 = int((((x2 >> 2) == w0 ? word0 : word1) >> uint(4 * (x2 & 3))) & 15u);
    int i3 = int((word1 >> uint(4 * (x3 & 3))) & 15u);
    float c0 = maskClut(i0, clutBase);
    float c1 = (i1 == i0) ? c0 : maskClut(i1, clutBase);
    float c2 = (i2 == i1) ? c1 : maskClut(i2, clutBase);
    float c3 = (i3 == i2) ? c2 : maskClut(i3, clutBase);
    return vec4(c0, c1, c2, c3);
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
    ivec2 clutBase=ivec2(vertClut);
    vec4 rows;
    for(int i=0;i<4;i++) {
        rows[i]=fitFire(maskRow(a.x,a.y+i,base,clutBase),t.x);
    }
    float intensity=clamp(fitFire(rows,t.y),0.,1.);
    return intensity>0. ? vec4(vec3(intensity),1./31.) : vec4(0.);
}