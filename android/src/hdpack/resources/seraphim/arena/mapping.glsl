uniform sampler2D stone0,stone2,stone3;

// Crossfade opposite margins, keeping continuous derivatives through the wrap.
vec3 slab(sampler2D src, vec2 p, vec2 dx, vec2 dy) {
    vec2 u=fract(p)*.89;
    dx*=.89;dy*=.89;
    vec2 blend=smoothstep(vec2(.0),vec2(.11),u);
    vec3 a=textureGrad(src,u,dx,dy).rgb;
    if(u.x<.11) a=mix(textureGrad(src,u+vec2(.89,0.),dx,dy).rgb,a,blend.x);
    if(u.y<.11){
        vec3 b=textureGrad(src,u+vec2(0.,.89),dx,dy).rgb;
        if(u.x<.11)b=mix(textureGrad(src,u+.89,dx,dy).rgb,b,blend.x);
        a=mix(b,a,blend.y);
    }
    return a;
}
vec3 rock(sampler2D src,vec3 p,vec3 w,vec3 dx,vec3 dy){
    vec3 a=vec3(0);
    if(w.y>.003)a+=slab(src,p.xz,dx.xz,dy.xz)*w.y;
    if(w.x>.003)a+=slab(src,p.zy+.43,dx.zy,dy.zy)*w.x;
    if(w.z>.003)a+=slab(src,p.xy+.21,dx.xy,dy.xy)*w.z;
    return a;
}
vec3 readRock(int k,vec3 p,vec3 w,vec3 dx,vec3 dy){
    if(k==0)return rock(stone0,p,w,dx,dy);
    if(k==1)return rock(stone1,p,w,dx,dy);
    if(k==2)return rock(stone2,p,w,dx,dy);
    return rock(stone3,p,w,dx,dy);
}
void reliefBase4951(inout vec3 colour, bool painted){
    if(vertBpp!=0 || vertTpage!=vec2(448.,0.) || texelFetch(arenaPage,ivec2(251,255),0).r!=0x52DA005u)return;
    int pal=(int(vertClut.y)-240)*4+(int(vertClut.x)-448)/16;
    uint stageKey=texelFetch(arenaPage,ivec2(250,255),0).r;
    // 044. Carry the surrounding wall's relief and tile through each
    // window perimeter. Keep the original illumination on the opening.
    bool window44=stageKey==0xCAFE02Cu && (pal==28 || pal==32);
    float rock44=1.;
    if(window44 || (stageKey==0xCAFE02Cu && pal==20 &&
                    arenaPoint.y>2100. && arenaPoint.y<9900.)){
        if(vertUv.y+uvOffset.y<111.99)return;
        ivec2 at=ivec2(vertUv+uvOffset);
        uint original=texelFetch(arenaPage,at,0).r&15u;
        uint live=texelFetch(tex15,ivec2(448+(at.x>>2),at.y),0).r;
        if(((live>>((at.x&3)*4))&15u)!=original)return;
        bool upper=pal==32;
        vec2 q=clamp(vertUv+uvOffset-(upper?vec2(0,160):vec2(192,144)),vec2(0.),vec2(63.,47.));
        if(!window44)q=clamp(vertUv+uvOffset-vec2(0,112),vec2(0.),vec2(63.,47.));
        // Wrap the neighbouring rock pattern through the sides of the aperture.
        vec2 span=vec2(63.,47.);
        vec2 r=q*(span-8.)/span+vec2(4.,116.);
        vec2 across=r+mix(8.-span,span-8.,lessThan(q,span*.5));
        vec2 w=.5*(1.-smoothstep(vec2(0.),vec2(4.),min(q,span-q)));
        vec3 wallColour=textureLod(arenaSheet,r/256.,0.).rgb;
        if(w.x>0.)wallColour=mix(wallColour,textureLod(arenaSheet,vec2(across.x,r.y)/256.,0.).rgb,w.x);
        if(w.y>0.){
            vec3 edge=textureLod(arenaSheet,vec2(r.x,across.y)/256.,0.).rgb;
            if(w.x>0.)edge=mix(edge,textureLod(arenaSheet,across/256.,0.).rgb,w.x);
            wallColour=mix(wallColour,edge,w.y);
        }
        if(!window44){
            vec3 wallGain=sceneryChannels(texelFetch(tex15,ivec2(463,245),0).r)/vec3(16.,17.,18.);
            vec2 dist=min(q,span-q);
            float seam44=1.-smoothstep(0.,7.,min(dist.x,dist.y));
            colour=mix(colour,wallColour*wallGain,seam44*(1.-smoothstep(3000.,3900.,abs(arenaPoint.y-6000.))));
        } else {
            float dy=upper ? 47.-q.y : q.y;
            float edge=min(min(q.x,63.-q.x),47.-dy);
            rock44=1.-smoothstep(0.,8.,edge);
            vec3 gain=sceneryChannels(texelFetch(tex15,ivec2(vertClut)+ivec2(15,0),0).r)/vec3(27.,30.,31.);
            // The two cracks on the upper panel end at different U than
            // their lower continuations. Register the offsets close to the join.
            float dx=1.4*smoothstep(12.,18.,q.x)*(1.-smoothstep(18.,24.,q.x))
                     -1.7*smoothstep(39.,49.,q.x)*(1.-smoothstep(49.,58.,q.x));
            float x=q.x+.25+q.x/126.+dx*(upper?1.:-1.)*(1.-smoothstep(0.,5.,dy));
            float h=dy*(46.4/47.);
            vec2 sampleUV=upper ? vec2(x,207.55-h) : vec2(192.+x,144.8+h);
            vec3 art44=textureLod(arenaSheet,sampleUV/256.,0.).rgb;
            if(dy<.8){
                float sx=q.x+.25+q.x/126.;
                vec3 top=textureLod(arenaSheet,vec2(sx+dx,207.55)/256.,0.).rgb;
                vec3 bottom=textureLod(arenaSheet,vec2(192.+sx-dx,144.8)/256.,0.).rgb;
                art44=mix(.5*(top+bottom),art44,smoothstep(0.,.8,dy));
            }
            colour=gain*mix(art44,wallColour,rock44);
            if(rock44==0.)return;
            pal=20;
        }
    }

    // Stage 080. The upper bank reuses the flat snow/brush UVs. Carry
    // the adjacent earth projection over these facets up to the treeline.
    bool bank80=stageKey==0xCAFE050u && pal==12 && arenaPoint.z>3900.
             && arenaPoint.x>0. && arenaPoint.y< -260.;
    if(bank80) pal=28;
    if(stageKey==0xCAFE038u && pal==0 && painted){
        vec3 q=arenaPoint.xyz/6100.;
        vec3 weights=pow(abs(facet),vec3(4.));
        weights/=max(.001,dot(weights,vec3(1.)));
        vec3 crag=rock(stone2,q,weights,.72*dFdx(q),.72*dFdy(q));
        float relief38=dot(crag,vec3(.25,.60,.15))*(255./98.);
        colour*=clamp(1.+.64*(relief38-1.),.55,1.6);
        return;
    }
    // Welded vertex weights stay continuous across the cliff triangles.
    bool wall=(stageKey==0xCAFE053u && pal==12)||(stageKey==0xCAFE054u && pal==4);

    // 066. Continue the crown's lower leaf texture onto the two bark faces
    // of the left tree. Its outer corners share UV (49,146), the fork (23,138).
    if(stageKey==0xCAFE042u && pal==0 && arenaPoint.x < -9295. && arenaPoint.x >= -11999. &&
       arenaPoint.z >= 17163. && arenaPoint.z <= 20001.){
        vec3 p66=arenaPoint.xyz;
        float down=p66.y+3871.;
        if(down>=0. && down<850.){
            float u=vertUv.x;
            float side=abs(u-30.)/(u<30. ? 30. : 32.);
            vec2 leaf=mix(vec2(23.,10.),vec2(49.,18.),side);
            leaf+=vec2(.0065,-.011)*down;
            vec2 sample66=vec2(.5,341.5)+leaf*(340./63.);
            vec4 crown=textureLod(sceneryArt,sample66/vec2(textureSize(sceneryArt,0)),0.);
            vec3 base66=sceneryChannels(9675u);
            vec3 gain66=sceneryChannels(texelFetch(tex15,ivec2(461,242),0).r)/base66;
            float edge66=smoothstep(.3,.7,crown.a)*(1.-smoothstep(140.,850.,down));
            colour=mix(colour,crown.rgb*gain66/max(.01,crown.a),edge66);
        }

    }
    if(pal<0 || pal>=64)return;
    uint data=texelFetch(arenaPage,ivec2(pal,254),0).r;
    if(data==0u || (painted && (data & 4u)==0u))return;
    ivec2 at=ivec2(vertUv+uvOffset);
    for(int i=0;i<arenaTracks;i++){
        ivec2 d=at-arenaBounds[i].xy;
        if(all(greaterThanEqual(d,ivec2(0)))&&all(lessThan(d,arenaBounds[i].zw)))return;
    }
    if(any(lessThan(at,ivec2(0)))||any(greaterThanEqual(at,ivec2(256,240))))return;
    uint original=texelFetch(arenaPage,at,0).r&15u;
    uint live=texelFetch(tex15,ivec2(448+(at.x>>2),at.y),0).r;
    if(((live>>((at.x&3)*4))&15u)!=original)return;
    int slot=int(data&3u);
    float period=float(data>>16);
    float amount=float((data>>8)&255u)/255.;
    vec4 frame=surfaceFrame/arenaQ;
    vec3 w=max(frame.xyz,vec3(0));
    vec3 geo=facet;
    w=mix(w,geo,.37)*smoothstep(vec3(.04),vec3(.47),geo);
    w=w*w;
    if(dot(w,w)<.001) w=geo; w/=max(.001,w.x+w.y+w.z);
    vec3 p=arenaPoint.xyz/period;
    // Perturb the sampling coordinates without moving the projected surface.
    if((data&8u)==0u){
        p+=.061*sin(p.zxy*1.47+.8)+.034*sin(p.yzx*2.29);
    }
    vec3 dx=.68*dFdx(p),dy=.68*dFdy(p);
    vec3 a=readRock(slot,p,w,dx,dy);
    if((data&8u)==0u){
        vec3 q=p*1.873+.37;
        vec3 b=readRock(slot,q,w,dx*1.873,dy*1.873);
        a=mix(a,b,.28+.14*sin(dot(p,vec3(.81,1.27,.73))));
    }
    if(wall) {
        vec3 v=arenaPoint.xyz;
        float end=stageKey==0xCAFE053u?16400.:13000.;
        float band=smoothstep(-12000.,-8100.,v.x)*(1.-smoothstep(-3500.,0.,v.x))
                  *smoothstep(-2300.,1700.,v.z)*(1.-smoothstep(end,end+2800.,v.z));
        // Use a shared oblique plane around the tight bend. Avoid projecting
        // the horizontal ground texture up the lower wall.
        vec2 tangent=stageKey==0xCAFE053u ? vec2(.47,.883) : vec2(.59,.8074);
        // Blend the two samples instead of warping coordinates near the ends.
        vec3 c=v/period;
        c.z=dot(tangent,c.xz);
        c+=.061*sin(c.zxy*1.47+.8)+.034*sin(c.yzx*2.29);
        vec2 uv=c.zy, du=.68*dFdx(uv), dv=.68*dFdy(uv);
        if(band>0.){
            vec3 baseRock=slab(stone0,uv+.43,du,dv);
            vec3 strata=slab(stone0,uv*1.873+.80,du*1.873,dv*1.873);
            a=mix(a,mix(baseRock,strata,.28+.14*sin(dot(c,vec3(.81,1.27,.73)))),band);
        }
        frame.w=mix(frame.w,1.,.75*band);
    }
    // Match the original palette and live darkening without inheriting its UV folds.
    uint enc=texelFetch(arenaPage,ivec2(pal+64,254),0).r;
    vec3 ref=vec3((uvec3(enc)>>uvec3(0,8,16))&255u)/255.;
    int sampleIdx=int(enc>>24);
    if(bank80) sampleIdx=10;
    vec3 rgb=sceneryChannels(texelFetch(tex15,(window44 ? ivec2(448,245) : ivec2(vertClut))+ivec2(sampleIdx,0),0).r);
    uint key=texelFetch(arenaPage,ivec2(pal+128,254),0).r;
    vec3 orig=sceneryChannels(bank80?0x6739u:key);
    if(bank80)amount=smoothstep(3900.,5100.,arenaPoint.z)*smoothstep(260.,650.,-arenaPoint.y);
    if(any(greaterThan(rgb,orig+1.)))return;
    float level=dot(rgb,vec3(1))/max(1.,dot(orig,vec3(1)));
    vec3 light=mix(vec3(level),rgb/max(orig,vec3(1)),greaterThan(orig,vec3(0)));
    // 041. The path border meets both U margins of the adjacent grass,
    // in either direction. Share the same grass sample at their common edge.
    if(stageKey==0xCAFE029u && (pal==12 || pal==16)){
        vec2 uv41=vertUv+uvOffset;
        float d41=pal==12 ? uv41.y-64. : min(uv41.x-192.,255.-uv41.x);
        if(d41<8.){
            vec2 meadow=abs(fract(arenaPoint.xz/4860.+vec2(.31,.16))*2.-1.);
            vec2 tile41=vec2(194.,66.)+59.*meadow;
            vec3 green=textureLod(arenaSheet,tile41/256.,0.).rgb;
            colour=mix(green*light,colour,smoothstep(1.,8.,d41));
        }
    }
    float luma=dot(a,vec3(.25,.6,.15))*255./float(key>>16);
    vec3 detail=vec3(clamp(1.+(luma-1.)*1.36,.25,2.4));
    vec3 material=ref*light*detail;
    if((data&16u)!=0u)material=colour*detail;
// Local coordinates of the two cruciform fittings on the west cell wall.
if((data&32u)!=0u){
    vec3 v=arenaPoint.xyz+vec3(6608.,1221.,arenaPoint.z<0.?3982.:-2351.);
    float arm=abs(v.z);
    bool neck=abs(v.y)>arm;
    vec2 r=vec2(v.x,neck?v.z:v.y);
    vec2 n=r/max(1.,length(r));
    float along=neck ? abs(v.y):arm;
    float day=dot(n,normalize(vec2(.64,-.76)));
    float highlight=pow(max(0.,day),14.);
    float joint=smoothstep(12.,64.,abs(arm-abs(v.y)));
    float flange=abs(along-(neck?792.:1025.));
    float band=1.-smoothstep(49.,61.,flange);
    float ridge=exp(-.007*pow(abs(flange-48.),2.));
    float bolt=length(vec2(flange,430.*sin(5.*atan(n.y,n.x))));
    float pin=1.-smoothstep(12.,24.,bolt);
    float f=.50+.45*max(0.,day)+.20*n.x+.53*highlight;
    f*=.65+.35*joint;
    f*=1.+.34*band+.55*ridge+.42*pin-.50*exp(-.004*pow(abs(flange-75.),2.));
    material*=f;
    material+=light*vec3(.19,.16,.12)*pin*band;
    frame.w=1.;
}
if((data&64u)!=0u) {
    // Twenty regular angular sections of the wooden arena. Leave upper rail and stairs in place.
    vec3 v=arenaPoint.xyz;
    if(v.y < -5461.)return;
    vec2 st=vec2(atan(v.z,v.x)*(20./6.28318530718),(-v.y+100.)/3620.);
    vec2 wood=vec2(fract(st.x),abs(fract(st.y*.5)*2.-1.));
    vec2 src=(vec2(.95,64.9)+wood*vec2(61.96,62.2))/256.;
    material=textureLod(arenaSheet,src,0.).rgb*light;
    material*=.8+.2*smoothstep(0.,.018,min(wood.x,1.-wood.x));
    frame.w=1.;
}
if((data&128u)!=0u) {
    vec2 uv=p.xz*vec2(1.,1.25);
    vec2 tile=fract(uv)*vec2(.996,.817)+.002;
    vec3 mortar=textureGrad(stone1,tile,dFdx(uv)*.62,dFdy(uv)*.62).rgb;
    float grain=dot(mortar,vec3(.25,.60,.15))*255./float(key>>16);
    material=ref*light*max(.22,1.+(grain-1.)*1.28);
    frame.w=1.;
}
    if(window44) amount*=rock44;
    // 026. Round the angular tips on the five-vertex stone in model space.
    // Sample the same crag master and preserve live palette darkening.
    if(stageKey==0xCAFE026u && pal==12 && frame.w<0.){
        vec3 ray26=normalize(frame.xyz);
        vec3 v26=arenaPoint.xyz-vec3(-264.,-2396.,11437.);
        vec3 plane26=v26-ray26*dot(v26,ray26);
        float r26=length(plane26);
        vec3 axis26=normalize(vec3(-.66,.49,.57));
        vec3 rim26=plane26/660.;
        float grain26=dot(slab(stone0,vec2(rim26.x+rim26.z*.4,rim26.y+rim26.z*.6)*.64,
                              dFdx(rim26.xy)*.64,dFdy(rim26.xy)*.64),vec3(.25,.60,.15));
        float size26=600.+98.*abs(dot(rim26,axis26))+85.*(grain26-.38)+26.*sin(dot(rim26,vec3(7.,5.,-1.)))+19.*cos(dot(rim26,vec3(4.,-9.,6.)));
        if(r26>size26)discard;
        vec3 local26=plane26-ray26*sqrt(max(0.,size26*size26-r26*r26));
        vec3 n26=normalize(local26);
        vec3 weights26=pow(abs(n26),vec3(3.));
        weights26/=dot(weights26,vec3(1.));
        vec3 st26=local26/2120.+vec3(.35,.37,.48);
        vec3 sample26=rock(stone0,st26,weights26,.65*dFdx(st26),.65*dFdy(st26));
        float direct26=max(0.,dot(n26,normalize(vec3(-.5,-1.,-.2))));
        float edge26=.65+.35*max(0.,-dot(n26,ray26));
        material=sample26*light*(.69+.91*direct26)*edge26;
        frame.w=1.;
        amount=1.;
    }

    if(wall) amount=1.;
    colour=mix(colour,material,amount)*mix(1.,frame.w,min(amount*1.6,1.));
    // Match the trunk at the cut edge, without remapping the hanging moss.
    if(pal==24 && texelFetch(arenaPage,ivec2(250,255),0).r==0xCAFE013u && at.y<176) {
        float fork=smoothstep(4800.,6200.,-arenaPoint.y);
        // Vertical grain across the fork and adjoining branch faces. Local
        // coordinates stay continuous even where two faces meet at 120 degrees.
        vec3 trunk=arenaPoint.xyz/vec3(3500.,4550.,3500.);
        vec2 q=vec2(.36*trunk.x+.93*trunk.z,trunk.y);
        vec3 fibre=slab(stone1,q,.72*dFdx(q),.72*dFdy(q));
        vec2 under=trunk.xz+vec2(.13,.52);
        vec3 endgrain=slab(stone1,under,.72*dFdx(under),.72*dFdy(under));
        fibre=mix(fibre,endgrain,smoothstep(.38,.82,facet.y));
        float bark=dot(fibre,vec3(.25,.6,.15))*255./float(key>>16);
        vec3 tint=ref*light*clamp(.83+(bark-1.)*.70,.30,1.42);
        colour=mix(colour,tint,fork);
    }


}





// These adjacent rock faces are split between several atlas palettes.
// Carry the same crag grain across the fold in local stage coordinates.
vec3 cliff4951(vec3 v, vec2 tangent, float span){
    vec3 c=v/span;
    vec2 p=vec2(dot(c.xz,tangent),c.y);
    p+=.061*sin(p.yx*1.47+.8)+.034*sin(p*2.29);
    vec2 dx=.68*dFdx(p),dy=.68*dFdy(p);
    vec3 a=slab(stone0,p+.43,dx,dy);
    vec3 b=slab(stone0,p*1.873+.8,dx*1.873,dy*1.873);
    float grain=dot(mix(a,b,.28+.14*sin(dot(c,vec3(.81,1.27,.73)))),vec3(.25,.6,.15))*255./98.;
    return vec3(clamp(1.+(grain-1.)*1.36,.25,2.4));
}
void join4951(inout vec3 colour, uint tag, int pal, vec2 uv, vec3 v){
    bool wall49=tag==0xCAFE049u && texelFetch(arenaPage,ivec2(251,255),0).r==0x052DA005u && (pal==28 || pal==32 || pal==36 || pal==40);
    bool wall51=tag==0xCAFE051u && (pal==0 || pal==4 || pal==12);
    bool ridge51=tag==0xCAFE051u && (pal==20 || pal==16) && v.z>14000.;
    if(!(wall49 || wall51 || ridge51))return;
    ivec2 at=ivec2(uv);
    if(any(lessThan(at,ivec2(0)))||any(greaterThanEqual(at,ivec2(256,240))))return;
    uint original=texelFetch(arenaPage,at,0).r&15u;
    uint word=texelFetch(tex15,ivec2(448+(at.x>>2),at.y),0).r;
    if(((word>>((at.x&3)*4))&15u)!=original)return;
    int idx=wall49?15:ridge51?8:pal==0?10:13;
    uint base=wall49?(pal==28?9514u:pal==32?16981u:20151u):ridge51?29630u:pal==0?28606u:25469u;
    vec3 src=sceneryChannels(base);
    vec3 live=sceneryChannels(texelFetch(tex15,ivec2(vertClut)+ivec2(idx,0),0).r);
    if(any(greaterThan(live,src+1.)))return;
    vec3 gain=live/src;
    if(ridge51){
        // The overhang is one continuous source image split between palettes.
        // Map the meeting vertices to the same source column throughout.
        bool peak=uv.y>180.;
        float h=clamp((uv.y-64.)/31.,0.,1.);
        float l=clamp((uv.y-95.)/32.,0.,1.);
        float u=pal==20?uv.x-178.+2.*l:uv.x-173.-h+5.*l;
        float x=peak?(uv.x<148.?(uv.x-129.)*18./19.:18.+(uv.x-148.)*26./27.):u;
        // Run both strips in the same direction through the horizontal join.
        float dy=peak?uv.y-223.:uv.y-64.;
        if(x< -5. || dy< -5.)return;
        vec2 sz=vec2(textureSize(sceneryArt,0));
        float side=smoothstep(-5.,-.5,x);
        float vFace=dy+1.15*(1.-smoothstep(0.,8.,dy));
        vec2 st=vec2(min(469.,235.+x*5.08),clamp(vFace*4.90,0.,308.));
        vec3 face=textureLod(sceneryArt,(vec2(.5,1556.5)+st)/sz,0.).rgb;
        if(dy<1.15){
            float rx=x<18.?1.+x*19./18.:20.+(x-18.)*27./26.;
            float vRidge=dy-1.15*smoothstep(-7.,0.,dy);
            vec2 stR=vec2(clamp(rx*233./47.,0.,233.),152.+vRidge*152./31.);
            vec4 ridge=textureLod(sceneryArt,(vec2(313.5,1090.5)+stR)/sz,0.);
            if(ridge.a>.95)face=mix(ridge.rgb,face,smoothstep(-1.15,1.15,dy));
            else if(peak)return;
            if(peak)side*=smoothstep(0.,3.,x);
        }
        colour=mix(colour,face*gain,side*smoothstep(-5.,-3.,dy));
        return;
    }
    if(wall49){
        float band=smoothstep(-20100.,-14300.,v.x)*(1.-smoothstep(-8700.,-5200.,v.x))
            *smoothstep(4800.,7500.,v.z)*smoothstep(-12900.,-9700.,v.y)*(1.-smoothstep(-3100.,-800.,v.y));
        vec3 rock49=cliff4951(v,vec2(.76,.65),4900.);
        if(facet.y>.9)rock49=cliff4951(v.xzy,vec2(1.,0.),4900.);
        colour=mix(colour,rock49*gain*vec3(103.,93.,85.)/255.,band);
    }else{
        float band=smoothstep(6800.,9900.,v.z)*smoothstep(-6900.,-4700.,v.y)
            *smoothstep(-2300.,0.,v.x)*(1.-smoothstep(3800.,5900.,v.x));
        // Account for the depth of the two steep lips along the profile.
        vec3 c=v;
        c.y-=.52*clamp(-3400.-v.y,0.,1364.);
        c.y+=.65*clamp(v.y+1700.,0.,1700.);
        vec3 rock51=cliff4951(c,vec2(.44,-.898),4220.);
        vec3 shelf=cliff4951(v.xzy,vec2(1.,0.),4750.);
        rock51=mix(rock51,shelf,1.-smoothstep(0.,1100.,-v.y));
        colour=mix(colour,rock51*gain*vec3(127.,112.,97.)/255.,band);
    }
}

void relief(inout vec3 colour, bool painted){
    reliefBase4951(colour,painted);
    if(vertBpp!=0 || vertTpage!=vec2(448.,0.))return;
    uint tag=texelFetch(arenaPage,ivec2(250,255),0).r;
    if(tag==0xCAFE049u || tag==0xCAFE051u)
        join4951(colour,tag,(int(vertClut.y)-240)*4+(int(vertClut.x)-448)/16,vertUv+uvOffset,arenaPoint.xyz);
}
