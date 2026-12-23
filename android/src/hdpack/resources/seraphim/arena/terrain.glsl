  vs_out.vertUv = inUv;
  vs_out.arenaPoint=vec4(0);
  if(forestStage) {
    int idx=int(inPos.w);
    // The missing outer corners of both sides of grass clump #2
    // point to vertex 0 of a tree. Rebuild the 900-unit fourth arm.
    if(idx==0 && vs_out.vertClut==vec2(448,248) && pos.x>18000.) {
      bool top=gl_VertexID==559 || gl_VertexID==1627;
      pos.xyz=vec3(-6000.,top?-900.:0.,3100.);
      vs_out.vertUv=vec2(63.,top?192.:239.);
    }
    uint code=texelFetch(arenaPage,ivec2(idx%256,240+idx/256),0).r;
    if(vs_out.vertClut==vec2(448,248)){
        // Span both arms of a crossing with one continuous tuft.
        vs_out.vertUv.x=idx==0||code==1u?0.:(code==2u?63.:31.5);
    }
    float moss=float(code)/65535.;
    vs_out.arenaPoint=vec4(pos.xyz,moss);
  }
  vs_out.surfaceFrame=vec4(0,1,0,1);
  if(!forestStage){
    vs_out.arenaPoint.xyz=pos.xyz;
    int vi=int(inPos.w);
    // 062. Coincident landing and bridge vertices carried different baked
    // illumination. Match just the three mismatches to the bridge side.
    if(vs_out.vertClut==vec2(448,247) && pos.y==0. && pos.z==0. &&
       texelFetch(arenaPage,ivec2(250,255),0).r==0xCAFE03Eu){
        if(pos.x==0.) vs_out.vertColour.rgb*=vec3(169,172,157)/vec3(180,180,175);
        if(pos.x==-2000. || pos.x==2845.) vs_out.vertColour.rgb*=133./146.;
    }

    // 069. The front and return of the spiked strut disagree at vertex 6.
    // Align the fold with the foot of the upright and share the collar width.
    if(vs_out.vertClut==vec2(448,253) &&
       texelFetch(arenaPage,ivec2(250,255),0).r==0xCAFE045u){
        if(vi==6) vs_out.vertUv.x=113.;
        if(vi==11) vs_out.vertUv.x=143.;
        if(vi==2) vs_out.vertUv.x=96.;
    }

    // 083's overhanging rock vertices fold the face back into itself.
    if(texelFetch(arenaPage,ivec2(250,255),0).r==0xCAFE053u &&
       vs_out.vertClut==vec2(448.,243.) && pos.x==-6000. && pos.z==8000.){
        if(pos.y==-3000.) pos.x=-6880.;
        if(pos.y==-6000.) pos.x=-7620.;
    }
    if(texelFetch(arenaPage,ivec2(250,255),0).r==0xCAFE053u &&
       vs_out.vertClut==vec2(448.,243.)){
        if(pos.z==12000. && pos.x==-5000. && pos.y==-3750.) pos.x=-5620.;
        if(pos.z==12000. && pos.x==-5000. && pos.y==-6500.) pos.x=-6330.;
        if(pos.z==12000. && pos.x==-5000. && pos.y==-9250.) pos.x=-7360.;
        if(pos.z==14000. && pos.x==-5000. && pos.y==-3938.) pos.x=-4490.;
        if(pos.z==16000. && pos.x==-3000. && pos.y==-4125.) pos.x=-4430.;
    }

    // 066. At the left tree the two root quads used unrelated bark UVs.
    // Share the lower trunk ring and leave the last 19 rows for the buttress.
    if(pos.x<=-8000. && pos.x>=-12000. && pos.z>=16000. && pos.z<=20000. &&
       texelFetch(arenaPage,ivec2(250,255),0).r==0xCAFE042u){
        if(vs_out.vertClut==vec2(448,240)){
            if(pos.y==163.) vs_out.vertUv=vec2(pos.x==-11998. ? 0. : (pos.x==-9788. ? 30. : 62.),44.);
            if(pos.y==2000.) vs_out.vertUv.x=pos.x==-12000. ? 0. : (pos.z==16000. ? 30. : 62.);
        }
        // Pick covered leaf texels at the two corners where the crown meets bark.
        if(vs_out.vertClut==vec2(448,242) && pos.y==-3871. && inUv==vec2(57,146)) vs_out.vertUv.x=49.;
    }
    // Stage 013. Join the two half-height bark strips on either side of the fork.
    // Move only the exposed edge of each strip to the adjoining trunk ring.
    if(vs_out.vertClut==vec2(448,246) && gl_VertexID<240 &&
       texelFetch(arenaPage,ivec2(250,255),0).r==0xCAFE013u) {
        uint repair=texelFetch(arenaPage,ivec2(gl_VertexID,255),0).r;
        if(repair!=0u && int(repair&1023u)==int(inPos.w)){
            pos.y+=(repair&1024u)!=0u ? 1000. : -1000.;
            vi=int(repair>>11);
        }
    }
    vs_out.arenaPoint.xyz=pos.xyz;

    if(vi>=0 && vi<3584) {
        uint attrib=texelFetch(arenaPage,ivec2(vi%256,240+vi/256),0).r;
        if(attrib!=0u) vs_out.surfaceFrame=vec4((uvec4(attrib)>>uvec4(0,8,16,24))&255u)/vec4(255,255,255,160);
    }
    // 026. Interpolate a local ray over the five-vertex stone only. Leave
    // the vertex depths intact. The material trims its own silhouette.
    if(vi>=359 && vi<=363 && vs_out.vertClut==vec2(448.,243.) &&
       texelFetch(arenaPage,ivec2(250,255),0).r==0xCAFE026u){
        mat4 model26=inverse(camera*t.model);
        vec3 eye26=model26[3].xyz;
        vec3 centre26=vec3(-264.,-2396.,11437.);
        vec3 axis26=normalize(model26[2].xyz);
        vec3 local26=pos.xyz-centre26;
        pos.xyz+=1.22*(local26-dot(local26,axis26)*axis26);
        vs_out.arenaPoint.xyz=pos.xyz;
        vs_out.surfaceFrame=vec4(pos.xyz-eye26,-1.);
    }
  }
