// Sampled in place of the town plate. Outside the painted water it returns the plate untouched.
uniform sampler2D townMirror;  // scenery turned upside down at its own foot line
uniform sampler2D townMask;    // r: water, g: distance from the bank
uniform sampler2D townSlopes;  // the world map's looping wave atlas
uniform sampler2D townPlate;
uniform vec4 townArea;         // where the two maps sit on the plate
uniform vec4 townView;         // plate size in native pixels, projection distance, camera pitch
uniform vec4 townLight;        // reflection strength, lit windows, wave size, strongest reflection
uniform vec3 townTint;         // colour the water lends the mirror image
uniform float townTime;        // seconds

vec2 townFrame(vec2 uv, float frame) {
  vec2 atlas = vec2(textureSize(townSlopes, 0));
  vec2 tile = atlas / vec2(8.0, 4.0);
  vec2 at = tile * vec2(mod(frame, 8.0), floor(frame / 8.0)) + 1.0 + (tile - 2.0) * uv;
  return textureLod(townSlopes, at / atlas, 0.0).rg - 0.5;
}

vec2 townWave(vec2 p, float phase) {
  float frame = fract(phase) * 32.0, before = floor(frame);
  vec2 uv = fract(p);
  return mix(townFrame(uv, before), townFrame(uv, mod(before + 1.0, 32.0)), frame - before);
}

vec3 townLinear(vec3 c) { return pow(max(c, 0.0), vec3(2.2)); }

vec4 sampleTown(vec4 plain) {
  if(plain.a == 0.0) return plain; // clear parts of a cutout
  vec2 at = (vertUv - townArea.xy) / townArea.zw;
  if(any(lessThan(at, vec2(0.0))) || any(greaterThan(at, vec2(1.0)))) return plain;
  vec4 field = texture(townMask, at);
  if(field.r < 0.004) return plain;

  // Follow the eye ray down to the water so waves shrink and flatten with distance.
  vec2 screen = (vertUv - 0.5) * townView.xy / townView.z;
  float s = sin(townView.w), c = cos(townView.w);
  vec3 ray = vec3(screen.x, screen.y * c + s, c - screen.y * s);
  float travel = 600.0 / max(ray.y, 0.05);
  vec2 p = ray.xz * travel / townLight.z;
  float detail = 1.0 - smoothstep(1.5, 6.0, length(fwidth(p)));

  const mat2 turn = mat2(0.848, 0.530, -0.530, 0.848);
  vec2 drift = vec2(2.0, -5.0) * townTime;
  vec2 broad = townWave((p + drift) / 610.0, townTime / 11.0);
  vec2 fine = transpose(turn) * townWave(turn * (p - 0.6 * drift) / 240.0 + 0.31, townTime / 7.0);
  vec2 slope = 0.95 * broad + 0.75 * detail * fine;

  // Water lies calmer against the stone.
  float shore = field.g * 255.0 / 4.0; // half-plate pixels from the bank
  float open = smoothstep(0.0, 14.0, shore);
  float bend = mix(0.35, 1.0, open);

  // Two overlapping passes carry the painted light along instead of leaving it fixed.
  vec2 pull = vec2(0.006, 0.004) * smoothstep(3.0, 26.0, shore);
  float cycle = townTime / 5.0, f0 = fract(cycle), f1 = fract(cycle + 0.5);
  vec2 lens = slope * vec2(0.010, 0.007) * open;
  vec3 bed0 = texture(townPlate, vertUv + lens + pull * (f0 - 0.5)).rgb;
  vec3 bed1 = texture(townPlate, vertUv + lens + pull * (f1 - 0.5)).rgb;
  if(textureSize(townPlate, 0).x < 1000) {
    // The original art has filler colours behind its cutouts: never carry those into the water.
    if(distance(bed0, plain.rgb) > 0.35) bed0 = plain.rgb;
    if(distance(bed1, plain.rgb) > 0.35) bed1 = plain.rgb;
  }
  vec3 bed = mix(bed0, bed1, abs(2.0 * f0 - 1.0));
  bed = townLinear(bed);

  vec3 eye = normalize(vec3(-ray.x, ray.y, -ray.z));
  vec3 normal = normalize(vec3(-slope.x, 1.0, -slope.y));
  float facing = max(dot(normal, eye), 0.0);
  float fresnel = 0.02 + 0.98 * pow(1.0 - facing, 5.0);

  vec2 ripple = vec2(slope.x * 0.014, slope.y * 0.036) * bend / (townArea.zw * townView.xy / 384.0);
  vec3 mirror = townLinear(texture(townMirror, clamp(at + ripple, 0.002, 0.998)).rgb);
  // Lit windows stay bright on dark water.
  float lamp = townLight.y * smoothstep(0.18, 0.55, mirror.r) * smoothstep(0.02, 0.20, mirror.r - mirror.b);
  float amount = clamp(townLight.x + 2.0 * (fresnel - 0.05) + 0.35 * lamp, 0.06, townLight.w);
  // The mirror image lies on top of the painted colour, tinted slightly by it.
  vec3 water = bed * (1.0 - 0.55 * amount) + mirror * mix(townTint, vec3(1.0), lamp) * (1.0 + 0.8 * lamp) * amount;

  vec3 sun = normalize(vec3(-0.48, 0.62, 0.62));
  float glint = pow(max(dot(normal, normalize(eye + sun)), 0.0), 220.0) * detail * open;
  water += 0.35 * smoothstep(0.04, 0.20, bed.b) * glint * mix(vec3(0.85, 0.82, 0.72), vec3(0.10, 0.14, 0.22), townLight.y);

  return vec4(mix(plain.rgb, pow(clamp(water, 0.0, 1.0), vec3(1.0 / 2.2)), field.r), plain.a);
}
