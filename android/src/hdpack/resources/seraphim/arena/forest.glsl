uniform bool forestStage;
uniform sampler2D treeArt;
uniform sampler2D grassArt;
uniform sampler2D sparseArt;
uniform sampler2D canopyArt;
// Project the entire arc in stage space. Identical coordinates at shared
// vertices keep the leaves continuous even when neighboring UVs reverse.
vec4 woodland(float angle,float t) {
    float s=fract(9.*angle/6.28318530718+.028*sin(5.*angle)+.007*sin(11.*angle)+.21);
    float x=.86*s;
    float y=.10+.89*t;
    vec4 a=textureLod(canopyArt,vec2(x,y),0.);
    if(x<.14) {
        vec4 b=textureLod(canopyArt,vec2(x+.86,y),0.);
        float k=smoothstep(.018,.122,x);
        a=mix(b,a,k);
    }
    return a;
}

// Mirror inside a single material with enough inset to keep the original
// TIM border and guard texels out of the bilinear footprint.
vec3 layer(float x, vec2 p) {
  vec2 local=abs(fract(p*.5)*2.-1.);
  return textureLod(arenaSheet,(vec2(x,64.)+2.+60.*local)/256.,0.).rgb;
}
vec3 tone(ivec2 sampleAt,vec3 ref) {
  uint rgb=texelFetch(tex15,sampleAt,0).r;
  return vec3(rgb&31u,(rgb>>5)&31u,(rgb>>10)&31u)/ref;
}
bool forestMaterial(inout vec4 texel) {
  if(vertBpp!=0 || vertTpage!=vec2(448,0) || vertClut.x!=448.)return false;
  int row=int(vertClut.y)-240;
  vec2 uv=vertUv+uvOffset;
  if(row==7 || row==1 || row==2) {
    vec4 a;
    if(row==7) {
      float angle=atan(arenaPoint.z,arenaPoint.x);
      a=woodland(angle,(uv.y-128.)/62.);
    } else {
      // Reunite the four discontiguous TIM quadrants before sampling.
      vec2 q = row==2 ? vec2(1,0) : uv.y>=64. ? vec2(1,1) : uv.x>=128. ? vec2(0,1) : vec2(0,0);
      vec2 local=clamp((uv-64.*floor((uv+.5)/64.))/63.,0.,1.);
      a=textureLod(sparseArt,(q+local)*vec2(.5,.489),0.);
    }
    if(a.a<.46)discard;
    vec3 c=mix(vec3(dot(a.rgb,vec3(.29,.59,.12))),a.rgb,.77);
    texel.rgb=c*tone(ivec2(462,243),vec3(24.,23.,19.))*(row==7?1.09:1.02);
    return true;
  }
  if(row==8||row==10) {
    bool tree=row==10;
    vec2 t=tree?(uv-vec2(128.,192.))/47.:(uv-vec2(0.,192.))/vec2(63.,47.);
    if(tree) t.y*=.985;
    else {
        t.x=(t.x-.5)*1.17+.5;
        t.y=1.-(1.-t.y)*1.15;
        t.y*=.976;
    }
    if(any(lessThan(t,vec2(0.)))||any(greaterThan(t,vec2(1.))))discard;
    vec4 a=tree?textureLod(treeArt,t,0.):textureLod(grassArt,t,0.);
    if(a.a<.48)discard;
    vec3 c=mix(vec3(dot(a.rgb,vec3(.29,.59,.12))),a.rgb,tree?.88:.68);
    if(!tree)c*=mix(1.18,.87,smoothstep(.57,1.,t.y));
    texel.rgb=c*tone(ivec2(462,243),vec3(24.,23.,19.))*(tree?1.22:.91);
    return true;
  }
  if(row>=3 && row<=5){
    vec2 p=arenaPoint.xz/2450.;
    vec2 q=mat2(.8,.6,-.6,.8)*p;
    vec3 loam=layer(64.,p);
    vec3 moss=layer(192.,q);
    vec3 understory=layer(128.,p*1.25+vec2(.32,.71));
    float m=clamp(arenaPoint.w,0.,1.);
    float k=smoothstep(.05,.95,m+(understory.g-.29)*.75);
    vec3 albedo=mix(loam,moss,k);
    albedo=mix(albedo,understory,.15+1.9*k*(1.-k));
    const vec2 roots[8]=vec2[8](vec2(3679,-6257),vec2(-6000,4000),vec2(17700,-5901),vec2(0,14830),vec2(-3025,-11401),vec2(4718,-15333),vec2(-8000,-8000),vec2(-2000,8000));
    float distSq=1e10;
    for(int i=0;i<8;i++){
      vec2 d=arenaPoint.xz-roots[i];
      distSq=min(distSq,dot(d,d));
    }
    albedo*=1.-.45*exp2(-distSq/265000.);
    texel.rgb=albedo*tone(ivec2(462,243),vec3(24.,23.,19.));
    return true;
  }
  return false;
}



