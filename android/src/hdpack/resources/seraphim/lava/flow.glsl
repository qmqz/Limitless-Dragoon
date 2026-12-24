/* Replaces the 24-bit texture sample only in our local copy of the TMD shader.
   Periods are integral in the two flow clocks. Implicit derivatives soften
   subpixel ridges on the far side of each pool. */
uniform sampler2D furnace;
uniform float travel;
uniform float phase;
uniform int effect;

vec4 villude(vec2 xy) {
    vec2 drift = vec2(0.0, travel);
    float turn = 6.283185307 * travel;
    vec2 eddy = vec2(cos(turn),sin(turn));
    vec2 swirl = texture(tex24, xy * .82 - drift + .134 * eddy).ba - .5;
    vec2 wind = texture(tex24, xy * .47 + .091 * eddy.yx).ab - .5;
    if (effect == 0) {
        // The fast vapour curls up through a more slowly dispersing plume.
        vec2 q = xy - drift + .13*swirl + .22*wind;
        vec4 fog = texture(tex24, q);
        float fine = texture(tex24, 1.79*q - drift + .068*eddy).g;
        float a = .81 * fog.g + .19 * fine;
        return texture(furnace, vec2(clamp(a*.88,.0,1.), phase));
    }
    // The camera-facing rock has reversed UV slopes. Use the softer v03
    // field here, as sharp molten ridges stretch over these steep faces.
    if (effect==4 || effect==5) {
        float cool = texture(tex24,xy-drift).r;
        if (effect==4) return vec4(.36*texture(furnace,vec2(cool,phase)).rgb,1.);
        float light = 1.-smoothstep(.06,.70,cool);
        return vec4(light*vec3(.146,.083,.028),1.);
    }
    // A coarse current and a separate strain field advect the cooling skin.
    // The two do not just slide together as a single rigid decal.
    vec2 q = xy - drift + .040*swirl + .085*wind;
    vec4 skin = texture(tex24,q);
    float fold = texture(tex24,1.81*q - .06*eddy).r;
    float temp = clamp(.93*skin.r + .23*fold + .11*wind.x + .045*swirl.y,.0,1.);
    vec3 source = texture(furnace,vec2(temp,phase)).rgb;
    float ember = smoothstep(.21,.88,temp);
    float core = smoothstep(.54,.97,temp);
    float rim = smoothstep(.38,.82,temp);
    if (effect == 1) {
        vec3 emission = vec3(.294,.205,.051)*ember + vec3(.295,.295,.170)*core;
        return vec4(.53*source + emission,1.);
    }
    if (effect == 2 || effect == 6) {
        // Subtractive plates are darkest in the gaps between molten folds.
        float cool = smoothstep(.27,.69,1.-temp-.16*skin.b);
        vec3 crust = vec3(.091,.122,.103)*cool*cool;
        vec3 slag = texture(furnace,vec2(.53*cool*cool,phase)).rgb;
        return vec4(crust + .45*slag,1.);
    }
    return vec4(vec3(.38,.30,.072)*rim + vec3(.25,.26,.14)*core,1.);
}
