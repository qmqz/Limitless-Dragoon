// DRGN0/6680 stores a second effect immediately to the left of the smoke.
// Clamp across the strip and wrap only along its live 56-row scroll.
vec4 smokeTexel(ivec2 p) {
    p.x = clamp(p.x, 224, 255);
    p.y = (p.y + 56) % 56;
    uint packedWord = texelFetch(tex15, ivec2(vertTpage) + ivec2(p.x >> 2, p.y), 0).r;
    int index = int((packedWord >> (4 * (p.x & 3))) & 15u);
    uint pixel = texelFetch(tex15, ivec2(vertClut) + ivec2(index, 0), 0).r;
    return vec4(pixel & 31u, (pixel >> 5u) & 31u, (pixel >> 10u) & 31u, pixel >> 15u) / 31.0;
}

vec4 sampleSmoke() {
    // Mix resolved colours, never indices. Zero is clear and every coloured
    // palette entry has the translucency bit set. The engine handles the pass.
    vec2 p = vertUv + uvOffset - vec2(0.5);
    ivec2 q = ivec2(floor(p));
    vec2 f = fract(p);
    return mix(mix(smokeTexel(q), smokeTexel(q + ivec2(1, 0)), f.x),
               mix(smokeTexel(q + ivec2(0, 1)), smokeTexel(q + ivec2(1, 1)), f.x), f.y);
}
