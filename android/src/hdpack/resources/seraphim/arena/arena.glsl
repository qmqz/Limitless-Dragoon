uniform sampler2D arenaSheet;
uniform usampler2D arenaPage;
uniform int arenaTracks;
uniform ivec4 arenaBounds[10];
uniform int arenaShift[10];

// Called after the engine resolves transparency and both STP passes from live
// VRAM. Only the albedo changes. Preserve the native zero test even while dark.
vec3 arenaColour(vec3 live) {
    if(vertBpp != 0 || vertTpage != vec2(448, 0)) return live;
    vec2 uv = vertUv + uvOffset;
    if(any(lessThan(uv, vec2(0))) || any(greaterThanEqual(uv, vec2(256, 240)))) return live;
    ivec2 now = ivec2(uv);
    for(int i = 0; i < arenaTracks; i++) {
        ivec4 area = arenaBounds[i];
        ivec2 local = now - area.xy;
        if(all(greaterThanEqual(local, ivec2(0))) && all(lessThan(local, area.zw))) {
            if(arenaShift[i] < 0) return live;
            uv.y = float(area.y + (local.y + arenaShift[i]) % area.w) + fract(uv.y);
            // Avoid reading from the next atlas tile at the animation wrap.
            uv.y = clamp(uv.y, float(area.y) + 0.0625, float(area.y + area.w) - 0.0625);
            break;
        }
    }
    ivec2 src = ivec2(uv);
    uint info = texelFetch(arenaPage, src, 0).r;
    uint refIndex = info & 15u;
    uint current = texelFetch(tex15, ivec2(448 + (now.x >> 2), now.y), 0).r;
    if(((current >> ((now.x & 3) * 4)) & 15u) != refIndex) return live;
    int palette = int((info >> 4) & 63u);
    if(ivec2(vertClut) != ivec2(448 + 16 * (palette & 3), 240 + palette / 4)) return live;
    uint rgb = info >> 10;
    vec3 base = vec3(rgb & 31u, (rgb >> 5) & 31u, (rgb >> 10) & 31u) / 31.0;
    // Preserve the UVs inside each material. Only clamp the final half HD
    // texel of a linear footprint that would cross an unrelated atlas island.
    vec4 guards = vec4((uvec4(info) >> uvec4(26,27,28,29)) & uvec4(1u));
    vec2 st = fract(uv);
    vec4 distanceToGuard = mix(vec4(1.0),vec4(st,1.0-st),guards);
    float join = min(min(distanceToGuard.x,distanceToGuard.y),min(distanceToGuard.z,distanceToGuard.w));
    uv = clamp(uv,vec2(src) + guards.xy*0.0625,vec2(src) + 1.0 - guards.zw*0.0625);
    // 077 lightning scrolls across the V axis. Both end rows belong to the
    // same strip. A palette guard there paints blocks across every fork.
    float bridge77=0.;
    if(vertClut==vec2(448.,240.) && now.y<64 && now.x<128 &&
       texelFetch(arenaPage,ivec2(250,255),0).r==0xCAFE14Du) {
        vec2 raw77=vertUv+uvOffset;
        uv.y=mod(float(src.y)+fract(raw77.y)+raw77.y/63.,64.);
        bridge77=mod(uv.y+1.,64.);
        if(bridge77<2.) {
            uv.y=63.;
            bridge77*=.5;
        } else bridge77=0.;
        join=min(distanceToGuard.x,distanceToGuard.z);
    }
    vec4 hd = textureLod(arenaSheet, uv / 256.0, 0.0);
    if(bridge77>0.) hd=mix(hd,textureLod(arenaSheet,vec2(uv.x,1.)/256.,0.),bridge77);
    if(hd.a < 0.99) return live;
    // A fitted atlas may have dark matte color *inside* its boundary. Anchor
    // the contact strip to the actual material before revealing the HD detail.
    hd.rgb = mix(base * (248.0/255.0),hd.rgb,smoothstep(0.18,0.95,join));
    // 062. The bridge and landing are flush. Continue both mirrored marble
    // strips across z=0 and return to the wider swirl below the baked facets.
    if((palette==28 || palette==48) &&
       texelFetch(arenaPage,ivec2(250,255),0).r==0xCAFE03Eu &&
       arenaPoint.z>-1980. && arenaPoint.z<250. && uv.y>=128.){
        vec2 q=abs(arenaPoint.xz);
        float x=q.x<2000.?q.x:2000.-abs(q.x-4000.);
        vec2 st=(q.x<2000.?vec2(208.,128.):vec2(64.,176.))+
                clamp(vec2(x,q.y)*(47./2000.),.18,47.);
        vec3 stone=textureLod(arenaSheet,st/256.,0.).rgb;
        float weight=(1.-smoothstep(1240.,1980.,q.y))*(1.-smoothstep(4000.,5680.,q.x));
        hd.rgb=mix(hd.rgb,stone,weight*(1.-smoothstep(40.,250.,arenaPoint.z)));
    }

    // Use each palette channel's actual response to counterattack darkening.
    // Preserve HD detail when the original pixel is black but carries STP.
    vec3 gain = (live + 0.00001) / (base + 0.00001);
    float level = dot(live,vec3(1)) / max(0.00001,dot(base,vec3(1)));
    if(all(equal(base,live))) return hd.rgb;
    if(any(greaterThan(live,base + 0.04))) return live;
    return hd.rgb * mix(vec3(level),gain,greaterThan(base,vec3(0.001)));
}
