vec3 fog38(vec2 p,int shift){
    p.y=mod(p.y+float(shift),64.);
    return textureLod(arenaSheet,clamp(p,vec2(128.08,.08),vec2(191.92,63.92))/256.,0.).rgb;
}
uniform sampler2D stone1;
uniform sampler2D sceneryArt;
uniform int sceneryCount;
uniform ivec4 sceneryRegions[32];  // TIM origin, inclusive span
uniform ivec4 sceneryTiles[32];    // atlas origin, inclusive span
uniform ivec4 sceneryPalettes[32]; // CLUT, bright index, original word, opaque

vec3 sceneryChannels(uint word) {
    return vec3(word & 31u, (word >> 5) & 31u, (word >> 10) & 31u);
}

// Entries tagged 0x38 in sceneryPalettes.w use unmasked HD masters.
// The low bytes encode a per-channel tone curve. No extra texture unit.
bool coverage70to78(inout vec4 texel, ivec4 area, ivec4 tile, ivec4 data,
                    ivec2 clut, vec2 uv) {
    bool scroll = (data.z & 32768) != 0;
    ivec2 now = clamp(ivec2(uv), area.xy, area.xy + area.zw);
    ivec2 src = now;
    vec2 pos = clamp(uv - vec2(area.xy), vec2(0.), vec2(area.zw));
    if(scroll) {
        int shift = -1;
        for(int i = 0; i < arenaTracks; ++i)
            if(arenaBounds[i] == ivec4(area.xy, area.zw + 1)) shift = arenaShift[i];
        if(shift < 0) return false;
        src.y = area.y + (now.y - area.y + shift) % 64;
        pos.y = mod(pos.y + float(shift), 64.);
    }
    uint expected = texelFetch(arenaPage, src, 0).r;
    uint indexWord = texelFetch(tex15, ivec2(448 + (now.x >> 2), now.y), 0).r;
    if(((indexWord >> ((now.x & 3) * 4)) & 15u) != (expected & 15u)) return false;

    // One live palette response for both the old interior and exposed edges.
    uint bright = texelFetch(tex15, clut + ivec2(data.y, 0), 0).r;
    if(((bright ^ uint(data.z)) & 32768u) != 0u) return false;
    vec3 base = sceneryChannels(uint(data.z)), live = sceneryChannels(bright);
    if(any(greaterThan(live, base + 1.))) return false;
    float level = dot(live, vec3(1.)) / max(1., dot(base, vec3(1.)));
    vec3 gain = mix(vec3(level), live / max(base, vec3(1.)), greaterThan(base, vec3(0.)));
    vec2 origin = vec2(tile.xy) + .5;
    vec2 extent = vec2(tile.zw);
    vec2 size = vec2(textureSize(sceneryArt, 0));
    vec2 p = pos / 64.;
    if(scroll) p.x = pos.x / 63.;
    vec3 master = textureLod(sceneryArt, (origin + p * extent) / size, 0.).rgb;
    // The bright ends of the two mist panels meet at U=128/255.
    // Drop the first contaminated column and blend both to the same sample.
    uint panelTag=texelFetch(arenaPage,ivec2(250,255),0).r;
    bool mistJoin=panelTag>=0xCAFE047u && panelTag<=0xCAFE04Eu && area.x>=128 && area.y==0;
    float weld=0.;
    if(mistJoin){
        bool left=area.x==128;
        float d=left?p.x:1.-p.x;
        weld=1. - smoothstep(0.,.14,d);
        p.y=fract(p.y + (uv.y/63.)/64.);
        vec2 coord=origin+p*extent;
        coord.x+=left ? 2.*(1.-p.x) : -p.x;
        vec2 across=vec2(origin.x+(left?625.:-311.)+(left?-1.:1.)*d*312.,coord.y);
        master=textureLod(sceneryArt,coord/size,0.).rgb;
        if(weld>0.) master=mix(master,textureLod(sceneryArt,across/size,0.).rgb,.5*weld);
        float wrap=1.-smoothstep(0.,.075,min(p.y,1.-p.y));
        if(wrap>0.){
            coord.y=across.y=origin.y+(1.-p.y)*extent.y;
            vec3 alt=textureLod(sceneryArt,coord/size,0.).rgb;
            if(weld>0.) alt=mix(alt,textureLod(sceneryArt,across/size,0.).rgb,.5*weld);
            master=mix(master,alt,.5*wrap);
        }
    }

    if(!scroll) {
        // 070, CLUT 24. The original fitted surface carries the floor
        // shading. Only the contour and its holes need the uncut master.
        if(master.g < .19) discard;
        vec4 fitted = textureLod(arenaSheet, uv / 256., 0.);
        // The sheet's Guard step darkened entire 8x8 perimeter cells.
        // Retain its interior detail and use the master for those dark steps.
        vec3 edge = master * 1.07;
        vec3 colour = mix(edge, max(edge, fitted.rgb), smoothstep(.47, .67, master.g));
        texel = vec4(colour * gain, 0.);
    } else {
        // Interpolate the two end samples over the narrow wrap interval.
        // The TMD's original additive/subtractive blend mode stays in force.
        float d = min(pos.y, 64. - pos.y);
        float seam = 128. / extent.y;
        if(!mistJoin && d < seam) {
            vec2 q = vec2(p.x, float(p.y < .5));
            vec3 opposite = textureLod(sceneryArt, (origin + q * extent) / size, 0.).rgb;
            master = mix(opposite, master, .5 + .5 * smoothstep(0., seam, d));
        }
        vec3 k = vec3((ivec3(data.w) >> ivec3(0, 8, 16)) & ivec3(255)) / 64.;
        if(mistJoin) k=mix(k,vec3(80.,81.,82.)/64.,weld);
        vec3 colour = master * k / (1. + master * (k - 1.));
        if(max(max(colour.r, colour.g), colour.b) < .004) discard;
        texel = vec4(colour * gain, 1. / 31.);
    }
    return true;
}

bool sceneryMaterial(inout vec4 texel) {
    if(vertBpp != 0 || vertTpage != vec2(448,0)) return false;
    vec2 uv = vertUv + uvOffset;
    // Restore the cutout before the retail zero test. These two surfaces
    // are excluded from the regular static atlas because they animate or mix STP.
    uint tag=texelFetch(arenaPage,ivec2(250,255),0).r;
    // 086/087. Both use the same additive beam construction. The outer
    // 32 rows taper to a tip. The last 16 repeat between the two tips.
    if((tag==0xCAFE056u && vertClut==vec2(448,249)) ||
       (tag==0xCAFE057u && vertClut==vec2(448,253))){
        ivec2 at=clamp(ivec2(uv),ivec2(224,128),ivec2(255,239));
        uint index=texelFetch(arenaPage,at,0).r&15u;
        uint live=texelFetch(tex15,ivec2(448+(at.x>>2),at.y),0).r;
        if(((live>>((at.x&3)*4))&15u)!=index)return false;
        uint peak=texelFetch(tex15,ivec2(vertClut)+ivec2(15,0),0).r;
        if((peak&32768u)==0u)return false;
        vec3 gain=sceneryChannels(peak)/15.;
        if(any(greaterThan(gain,vec3(1.05))))return false;
        float start=tag==0xCAFE056u ? 128. : 192.;
        float y=uv.y-start;
        float u=clamp(uv.x-224.,0.,31.);
        // Keep a shared cross-section at every joint, clear of the
        // opposite tip's black matte and the adjacent atlas cell.
        float x=224.5+u;
        float body=y>31.5 ? mix(36.,45.,clamp((y-32.)/15.,0.,1.)) : 40.;
        body=mix(40.,body,smoothstep(0.,3.,min(y-32.,47.-y)));
        vec3 beam=textureLod(arenaSheet,vec2(x,start+body)/256.,0.).rgb;
        if(y<31.5){
            vec3 tip=textureLod(arenaSheet,vec2(x,start+max(y,3.))/256.,0.).rgb;
            beam=mix(beam,tip,smoothstep(0.,7.,y))*(1.-smoothstep(25.,31.,y));
        }
        beam*=smoothstep(0.,3.5,min(u,31.-u));
        texel=vec4(beam*gain,1./31.);
        return true;
    }
    // 086. The firefly is a 3x3 dot in the TIM. Replace it with a round glow
    // that keeps its position, its scroll and roughly its total light.
    if(tag==0xCAFE056u && vertClut==vec2(448,246)){
        int shift=-1;
        for(int k=0;k<arenaTracks;k++)
            if(arenaBounds[k]==ivec4(192,128,32,64))shift=arenaShift[k];
        if(shift<0)return false;
        uint peak=texelFetch(tex15,ivec2(449,246),0).r;
        if((peak&32768u)==0u)return false;
        vec3 gain=sceneryChannels(peak)/vec3(7.,15.,1.);
        if(any(greaterThan(gain.rg,vec2(1.05))))return false;
        // Offset from the dot's centre in texels, wrapped along the scroll.
        vec2 d=vec2(uv.x-204.5,uv.y-128.+float(shift)-19.5);
        d.y-=64.*floor(d.y/64.+.5);
        // The panels are stretched and sheared. Measure in stage space, where
        // the original is about 64.5 units per texel, so the glow stays round.
        vec3 px=dFdx(arenaPoint.xyz),py=dFdy(arenaPoint.xyz);
        vec2 ux=dFdx(vertUv),uy=dFdy(vertUv); // uv may jump where a smoothed scroll wraps
        float area=ux.x*uy.y-uy.x*ux.y;
        float r=length(d);
        if(abs(area)>1e-9)
            r=length(((px*uy.y-py*ux.y)*d.x+(py*ux.x-px*uy.x)*d.y)/area)/64.5;
        float glow=.95*exp(-r*r/1.3)+.24*exp(-r*r/6.);
        glow*=1.-smoothstep(4.,6.5,r);
        if(glow<.004)discard;
        texel=vec4(vec3(7.,15.,0.)/31.*vec3(gain.rg,0.)*glow,1./31.);
        return true;
    }
    // 030. The octagon meets the runners in short, skewed wedges. Use the
    // full rosette arc on those triangles, indexed around the same centre.
    if(tag==0xCAFE01Eu && vertClut==vec2(464,243) && abs(arenaPoint.z)<4875.){
        vec2 q=abs(arenaPoint.xz);
        float a=atan(q.y,q.x);
        float x=150.*(1.-abs(a/.39269908-2.));
        float radius=length(q);
        float t=clamp((radius-3440.)/1820.,0.,1.);
        float y=mix(201.,10.,t)+x*x*mix(.00113,.00163,t);
        vec3 rim=textureLod(arenaSheet,vec2(320.+x,1408.+y)/2048.,0.).rgb;
        // Keep the eight spokes aligned to the central octagon. Both sides
        // of the inner border now use the same radial transition.
        float wedge=abs(mod(a+.39269908,1.57079633)-.78539816)/.39269908-1.;
        float inradius=1842./cos(.39269908*wedge);
        float f=clamp((3440.-radius)/(3440.-inradius),0.,1.);
        vec2 spoke=vec2(704.+wedge*mix(163.,87.,f),1414.+240.*f);
        vec3 field=textureLod(arenaSheet,spoke/2048.,0.).rgb;
        vec3 gain=sceneryChannels(texelFetch(tex15,ivec2(472,243),0).r)/sceneryChannels(0x36FAu);
        texel.rgb=mix(field,rim,smoothstep(3390.,3480.,radius))*gain;
        return true;
    }
    // 045. Both rings form the same tapered shell. The extra interleaved
    // triangles were mapped as separate full panels. Follow the common axis.
    if(tag==0xCAFE02Du && (vertClut==vec2(448,250) || vertClut==vec2(448,251))){
        vec2 q=vec2(arenaPoint.x/10731.,(arenaPoint.y+4000.)/9658.);
        float angle=atan(q.x,q.y);
        float radial=length(q);
        float depth=25567.-arenaPoint.z;
        float r=210.*radial+175.*depth/5533.;
        float a=abs(mod(angle+.52359878,2.0943951)-1.04719755)-.52359878;
        float b=abs(mod(angle+.26179939,1.04719755)-.52359878)-.26179939;
        float u=min(380.,r);
        vec2 inner=vec2(1856.,384.)+vec2(sin(a)*(u+42.)*.86,cos(a)*(u+42.)-42.);
        inner.y=max(453.,inner.y);
        float v=clamp(r-350.,0.,354.);
        vec2 outer=vec2(1728.,768.)+vec2(sin(b)*(v+340.)*.82,cos(b)*(v+340.)-340.);
        outer.y=max(769.,outer.y);
        vec3 c=textureLod(arenaSheet,inner/2048.,0.).rgb;
        vec3 d=textureLod(arenaSheet,outer/2048.,0.).rgb;
        vec3 gain=sceneryChannels(texelFetch(tex15,ivec2(463,250),0).r)/sceneryChannels(0x5F67u);
        texel.rgb=mix(c,d,smoothstep(359.,380.,r))*gain;
        return true;
    }

    // 049 occupies stone0 and stone1 already. Five HD strips occupy the
    // extension of its scenery atlas, separate from the seven static tiles.
    if(tag==0xCAFE049u && vertClut.x==448. && vertClut.y>=242. && vertClut.y<=246.){
        int strip=int(vertClut.y)-242;
        ivec4 bounds=ivec4(64+32*strip,0,32,48);
        vec2 st=uv-vec2(bounds.xy);
        if(any(lessThan(st,vec2(-.0001))) || any(greaterThan(st,vec2(31.0001,47.0001)))) return false;
        int shift=-1;
        for(int i=0;i<arenaTracks;i++){
            if(arenaBounds[i]==bounds) shift=arenaShift[i];
        }
        if(shift<0) return false; // Unrecognized VRAM replacement.
        st.y=mod(st.y+.5+float(shift),48.)-.5;
        vec2 pixel=vec2(237.5,.5+235.*float(strip))
                  +clamp(st/vec2(31.,47.),0.,1.)*vec2(156.,233.);
        vec3 albedo=textureLod(sceneryArt,pixel/vec2(textureSize(sceneryArt,0)),0.).rgb;
        // The HD master uses a black matte. Reject it before palette dimming.
        if(albedo.r<13.5/255.) discard;
        const uint original[5]=uint[5](13809u,14866u,15923u,18037u,20152u);
        const vec3 grade[5]=vec3[5](
            vec3(1.08794,1.06462,1.07221),vec3(.95103,.94680,.96397),
            vec3(.99985,.97782,.98383),vec3(1.00572,.99296,.99882),
            vec3(.96310,.93995,.92578));
        vec3 base=sceneryChannels(original[strip]);
        vec3 now=sceneryChannels(texelFetch(tex15,ivec2(vertClut)+ivec2(15,0),0).r);
        texel=vec4(albedo*grade[strip]*(now/base),0.);
        return true;
    }
    if(tag==0xCAFE026u && vertClut==vec2(448,245)){
        int shift=-1;
        for(int i=0;i<arenaTracks;i++){
            if(arenaBounds[i]==ivec4(128,128,48,48))shift=arenaShift[i];
        }
        if(shift<0)return false;
        vec2 st=uv-128.;
        st.y=mod(st.y+.5+float(shift),48.)-.5;
        vec3 rock=textureLod(stone1,(vec2(757.,757.)+clamp(st/47.,0.,1.)*vec2(282.,282.))/vec2(1512.,1040.),0.).rgb;
        if(rock.r<.029)discard;
        vec3 gain=sceneryChannels(texelFetch(tex15,ivec2(462,245),0).r)/sceneryChannels(16913u);
        texel=vec4(rock*gain,0.);
        return true;
    }
    if(tag==0xCAFE038u && vertClut==vec2(448,244)){
        vec2 st=clamp((uv-vec2(0.,64.))/vec2(31.,63.),0.,1.);
        vec3 a=textureLod(stone1,(vec2(1.,314.)+st*vec2(154.,311.))/1254.,0.).rgb;
        vec3 gain=sceneryChannels(texelFetch(tex15,ivec2(456,244),0).r)/sceneryChannels(28572u);
        float core=max(a.r-a.b,a.g-.32);
        if(core>.24){texel=vec4(a*gain,0.);return true;}
        // This quad replaces one cell of a moving 3-row cloud cylinder.
        // Extend the four adjacent cloud edges into the empty corners.
        int shift=0;
        for(int i=0;i<arenaTracks;i++)if(arenaBounds[i]==ivec4(128,0,64,64)) shift=max(arenaShift[i],0);
        vec2 edge=min(st,1.-st);
        vec2 left=vec2(191.-st.x*18.,63.*st.y);
        vec2 right=vec2(128.+(1.-st.x)*18.,63.*st.y);
        vec2 top=vec2(128.+63.*st.x,63.-st.y*42.);
        vec2 bottom=vec2(128.+63.*st.x,(1.-st.y)*42.);
        vec2 side=mix(left,right,smoothstep(.29,.71,st.x));
        vec2 end=mix(top,bottom,smoothstep(.29,.71,st.y));
        vec3 fog=mix(fog38(side,shift),fog38(end,shift),smoothstep(-.08,.08,edge.x-edge.y));
        vec3 cloudGain=sceneryChannels(texelFetch(tex15,ivec2(463,242),0).r)/15.;
        texel=vec4(mix(fog*cloudGain,a*gain,smoothstep(.045,.235,core)),1./31.);
        return true;
    }

    for(int i = 0; i < sceneryCount; ++i) {
        ivec4 data = sceneryPalettes[i];
        ivec2 clut = ivec2(448 + (data.x & 3) * 16, 240 + data.x / 4);
        if(vertClut != vec2(clut)) continue;
        ivec4 area = sceneryRegions[i];
        vec2 local = uv - vec2(area.xy);
        // Include only the selected endpoints, allowing interpolation roundoff.
        if(any(lessThan(local, vec2(-0.0001))) ||
           any(greaterThan(local, vec2(area.zw) + 0.0001))) continue;

        // CLUT 8 additive torch halo and CLUT 12 scrolling plume in 029/082.
        // Only the appended records carry these flags. Keep the base shader
        // on solid pixels, script substitutions and unrecognized animation.
        if(data.w==0x3408 || data.w==0x340C) {
            bool moving=data.w==0x340C;
            ivec2 at=clamp(ivec2(uv),area.xy,area.xy+area.zw);
            ivec2 ref=at;
            if(moving) {
                int shift=-1;
                for(int k=0;k<arenaTracks;k++) {
                    if(arenaBounds[k]==ivec4(160,0,64,64))shift=arenaShift[k];
                }
                if(shift<0)return false;
                ref.y=(at.y+shift)%64;
                local.y=mod(local.y+float(shift),64.);
            }
            uint index=texelFetch(arenaPage,ref,0).r&15u;
            uint word=texelFetch(tex15,ivec2(448+(at.x>>2),at.y),0).r;
            if(index!=((word>>((at.x&3)*4))&15u))return false;
            if(index!=0u && texel.a==0.)return false;
            float radius=length(local-vec2(15.5,16.));
            if(!moving && radius<=10.)return false;
            uint liveColour=texelFetch(tex15,clut+ivec2(data.y,0),0).r;
            if((liveColour&32768u)==0u)return false;
            vec3 gain=sceneryChannels(liveColour)/sceneryChannels(uint(data.z));
            if(any(greaterThan(gain,vec3(1.05))))return false;

            // Sample the unmasked master at its original TIM registration.
            // Exclude the atlas boundary row, where the next tile begins.
            ivec4 region=sceneryTiles[i];
            vec2 size=vec2(textureSize(sceneryArt,0));
            vec2 xy=vec2(region.xy)+clamp(local*(1254./256.),vec2(1.5,.5),vec2(region.zw)-1.5);
            vec3 colour=textureLod(sceneryArt,xy/size,0.).rgb;
            if(moving) {
                // Average opposing ends at the wrap, returning to the
                // original scroll within three rows on either side.
                float seam=min(local.y,64.-local.y);
                if(seam<3.) {
                    float opposite=clamp((64.-local.y)*(1254./256.),.5,float(region.w)-1.5);
                    vec2 oppositeXY=vec2(xy.x,float(region.y)+opposite);
                    vec3 other=textureLod(sceneryArt,oppositeXY/size,0.).rgb;
                    colour=mix(colour,other,.5*(1.-smoothstep(0.,3.,seam)));
                }
            }
            // Black is the additive identity. Remove compression noise at
            // the fringe without applying the original binary coverage.
            colour*=smoothstep(.010,.045,colour.r);
            if(!moving) {
                if(local.y>24.)colour*=smoothstep(2.75,4.,abs(local.x-16.));
                colour*=1.-smoothstep(14.,15.5,radius);
            }
            if(colour.r<.001 && (moving || radius>=14.))discard;
            float body=smoothstep(.19,.37,colour.r);
            colour*=gain;
            // Retain the existing calibrated albedo in the body of the
            // plume. Only the dark wisps need coverage from the HD master.
            if(moving) {

                if(body>0.)colour=mix(colour,arenaColour(texel.rgb),body);
            } else if(radius<14.)colour=mix(arenaColour(texel.rgb),colour,smoothstep(10.,14.,radius));
            texel=vec4(colour,1./31.);
            return true;
        }


        if((data.w >> 24) == 0x38)
            return coverage70to78(texel, area, sceneryTiles[i], data, clut, uv);
        // Stage 051 only. Bit 8 marks the additive dust strip in scenery/51.bin.
        // Its U axis runs from the ground to the tip. All native holes are
        // in the outer six columns. Avoid changing the calibrated centre.
        if(data.w == 11 && data.x == 36 && area == ivec4(224,64,31,63)) {
            float margin = min(local.x, 32. - local.x);
            if(margin >= 8.) return false;
            int shift = -1;
            for(int t = 0; t < arenaTracks; ++t)
                if(arenaBounds[t] == ivec4(224,64,32,64)) shift = arenaShift[t];
            // Track.locate checks the entire rectangle against live VRAM.
            if(shift < 0 || shift >= 64) return false;
            vec3 base = sceneryChannels(uint(data.z));
            vec3 current = sceneryChannels(texelFetch(tex15, clut + ivec2(data.y,0), 0).r);
            if(any(greaterThan(current, base + 1.))) return false;

            float v = mod(local.y + float(shift), 64.);
            ivec4 tile = sceneryTiles[i];
            vec2 origin = vec2(tile.xy) + .5;
            vec2 atlasSize = vec2(textureSize(sceneryArt, 0));
            vec2 pos = clamp(vec2(local.x / 31., v / 64.), 0., 1.) * vec2(tile.zw);
            vec3 dust = textureLod(sceneryArt, (origin + pos) / atlasSize, 0.).rgb;
            // Both sides approach the same sample pair at the live row wrap.
            float seam = min(v, 64. - v);
            if(seam < 2.) {
                pos.y = float(tile.w) - pos.y;
                vec3 opposite = textureLod(sceneryArt, (origin + pos) / atlasSize, 0.).rgb;
                dust = mix(dust, opposite, .5 * (1. - smoothstep(0., 2., seam)));
            }
            if(margin > 6.1) {
                vec2 p = vec2(uv.x, 64. + clamp(v, .0625, 63.9375));
                vec3 centre = textureLod(arenaSheet, p / 256., 0.).rgb;
                dust = mix(dust, centre, smoothstep(6.1, 8., margin));
            }
            texel = vec4(dust * (current / base), 1. / 31.);
            return true;
        }


        // Leave scroll strips and script-replaced pixels to the existing
        // animation-aware surface path, even inside a larger rectangle.
        ivec2 src = clamp(ivec2(uv), area.xy, area.xy + area.zw);
        for(int t = 0; t < arenaTracks; ++t) {
            ivec4 track = arenaBounds[t];
            ivec2 d = src - track.xy;
            if(all(greaterThanEqual(d, ivec2(0))) && all(lessThan(d, track.zw))) return false;
        }
        uint original = texelFetch(arenaPage, src, 0).r & 15u;
        uint live = texelFetch(tex15, ivec2(448 + (src.x >> 2), src.y), 0).r;
        if(((live >> ((src.x & 3) * 4)) & 15u) != original) return false;

        // Use one bright palette sample across the whole patch, including
        // newly visible pixels where the old sample had no colour at all.
        vec3 base = sceneryChannels(uint(data.z));
        vec3 now = sceneryChannels(texelFetch(tex15, clut + ivec2(data.y,0), 0).r);
        if(any(greaterThan(now, base + 1.))) return false;
        float level = dot(now, vec3(1)) / max(1., dot(base, vec3(1)));
        vec3 gain = mix(vec3(level), now / max(base, vec3(1)), greaterThan(base, vec3(0)));

        // Keep the bilinear footprint between the first and last texel
        // centres. Native vertex UV interpolation also handles mirrored faces.
        ivec4 tile = sceneryTiles[i];
        vec2 f = clamp(local / max(vec2(area.zw), vec2(1)), 0., 1.);
        vec2 pixel = vec2(tile.xy) + 0.5 + f * vec2(tile.zw);

        // Stage 085. One padded texel surrounds both mirrored web tiles.
        if(tag==0xCAFE055u && data.x==24){
            vec2 lo=vec2(tile.xy)+.5, hi=lo+vec2(tile.zw);
            vec2 edge=pixel-lo;
            pixel+=1.75*(1.-smoothstep(vec2(0.),vec2(6.),edge));
            pixel-=1.75*(1.-smoothstep(vec2(0.),vec2(6.),hi-pixel));
        }
        vec4 art = textureLod(sceneryArt, pixel / vec2(textureSize(sceneryArt, 0)), 0.);
        // Stage 059. Each web is a 2x2 grid. The two halves of the
        // master meet at U=191/192. Along V=128 the facing sheet reverses U.
        if(data.w == 0x5903) {
            vec2 sizePx = vec2(textureSize(sceneryArt,0));
            float u = (tile.x == 0 ? f.x : 1. + f.x);
            float x = .5 + 313. * u;
            art.rgb = textureLod(sceneryArt, vec2(x,pixel.y)/sizePx,0.).rgb;
            if(f.y < .075) {
                vec3 other = textureLod(sceneryArt,vec2(627.-x,pixel.y)/sizePx,0.).rgb;
                art.rgb = mix(art.rgb,other,.5*(1.-smoothstep(0.,.075,f.y)));
            }
            // Free edges terminate in open air. Taper the additive light.
            art.rgb *= smoothstep(0.,.095,min(min(u,2.-u),1.-f.y));
        }

        // Web pairs in scenery/83 and 84 are additive. Sample the unmasked
        // master before the zero test. Other repairs share the flag bits.
        if(data.w == 11 && (
            (data.x == 0  && area == ivec4(0,0,47,63)) ||
            (data.x == 4  && area == ivec4(48,0,47,63)) ||
            (data.x == 28 && area == ivec4(128,192,47,47)) ||
            (data.x == 32 && area == ivec4(176,192,47,47)))) {
            vec2 sizePx = vec2(textureSize(sceneryArt, 0));
            vec2 edge = 1. - smoothstep(vec2(0.), vec2(5.), min(f,1.-f)*vec2(tile.zw));
            float halfWidth = float(tile.z+1);
            float flippedY = float(tile.y)+.5+(1.-f.y)*float(tile.w);
            if(edge.y > 0.) {
                // The next row swaps A/B. Average the touching ends.
                vec2 across = vec2(pixel.x + (tile.x == 0 ? halfWidth : -halfWidth), flippedY);
                art.rgb = mix(art.rgb,textureLod(sceneryArt,across/sizePx,0.).rgb,.5*edge.y);
            }
            if(edge.x > 0.) {
                // Keep the continuous center seam. The outside pair wraps
                // to that seam inverted, including the two reversed 083 joins.
                bool outsidePair = (tile.x == 0) == (f.x < .5);
                vec2 seam = vec2(halfWidth, outsidePair ? flippedY : pixel.y);
                art.rgb = mix(art.rgb,textureLod(sceneryArt,seam/sizePx,0.).rgb,edge.x);
            }
            // Remove the dark matte in additive light. Match the original
            // average contribution before the existing live CLUT gain.
            if(art.b <= 4./255.) discard;
            vec3 balance = area.w == 63 ? vec3(1.278,1.101,1.354) : vec3(1.057,1.097,1.079);
            art.rgb = min(vec3(1.),art.rgb * balance * smoothstep(4./255.,24./255.,art.b));
        }

        // Filter only the column coverage. Keep the centre texel's detail.
        if(tag==0xCAFE038u && data.x==0){
            vec2 sz=vec2(textureSize(sceneryArt,0));
            vec2 lo=vec2(tile.xy)+.5, hi=lo+vec2(tile.zw);
            vec4 sm=vec4(0.);
            for(int a=-2;a<=2;a++) for(int b=-2;b<=2;b++){
                vec2 off=vec2(a,b);
                sm+=textureLod(sceneryArt,clamp(pixel+off*1.22,lo,hi)/sz,0.)*exp(-.42*dot(off,off));
            }
            if(sm.a<3.55) discard;
            texel=vec4(mix(sm.rgb/sm.a,art.rgb/max(art.a,.01),smoothstep(.15,.95,art.a))*gain,0.);
            return true;
        }

        if((data.w & 1) == 0) {
            if(art.a < 0.46) discard;
            art.rgb /= art.a; // Cutout RGB was premultiplied before interpolation.
        }
        if((data.w & 4) != 0) texel.a = art.a < .8 ? 1. / 31. : 0.;
        else if((data.w & 2) != 0 && texel == vec4(0.)) texel.a = 1. / 31.;
        texel.rgb = art.rgb * gain;
        return true;
    }
    return false;
}

