// Continue the game's scissor and depth prologue. RGB is the animated map
// palette. Alpha is the uncoloured height of the original reflection field.
// Integer temporal harmonics let all three moving samples cross phase 0
// without a dissolve, a stalled frame or a jump at the texture boundary.
    const float tau=6.28318530718;
    vec2 p=vertUv;
    float a=tau*phase;
    vec2 swell=sin(vec2(dot(p,vec2(2.38,1.57))-a,dot(p,vec2(1.83,-3.1))+a));
    vec2 chop=cos(vec2(dot(p,vec2(3.51,-4.22))+2.0*a,dot(p,vec2(4.67,1.64))-a));
    vec2 drift=vec2(0.055,0.046)*swell+vec2(0.020,0.024)*chop;

    // Two oblique currents carry a third, shorter capillary wave. Bend the
    // reflected bands at their intersections rather than sliding one decal.
    // Traverse both source axes on the dominant current. The brightest
    // columns of the retail wave no longer follow fixed lanes on screen.
    vec2 r=mat2(0.38,1.01,-1.20,0.45)*p+vec2(0.32,0.55);
    vec2 s=mat2(1.36,0.78,-0.46,1.83)*p+vec2(0.07,0.82);
    vec4 small=texture(tex24,s-vec2(0.0,phase)-drift.yx*0.46);
    vec4 crossWave=texture(tex24,r+vec2(phase,0.0)+drift.yx*0.80);
    vec2 refractUv=mat2(0.65,-0.65,0.97,0.97)*p+drift
                    +vec2(0.045,0.038)*(vec2(crossWave.a,small.a)-0.25);
    vec4 mainWave=texture(tex24,refractUv-vec2(phase));

    float w=0.31+0.12*chop.x+0.07*swell.y;
    vec3 reflection=mix(mainWave.rgb,crossWave.rgb,w);
    reflection=mix(reflection,small.rgb,0.115);
    // Short, soft specular peaks form where a travelling ripple meets a
    // raised crest. Avoid outlining the entire wave with a bright contour.
    float ridge=0.69*mainWave.a+0.48*crossWave.a+0.35*small.a;
    float shine=smoothstep(0.69,1.24,ridge)*smoothstep(0.15,0.78,small.a+0.21*crossWave.a);
    vec3 tint=sqrt(max(mainWave.rgb,crossWave.rgb));
    vec3 light=reflection*(0.80+0.36*small.a)+0.55*shine*tint;
    outColour=vec4(clamp(light*vertColour.rgb,0.0,1.0)*recolour,1.0);
}
