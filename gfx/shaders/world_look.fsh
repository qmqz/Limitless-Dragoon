#version 330 core

smooth in vec2 vertUv;

layout(location = 0) out vec4 frag;

uniform sampler2D screen;

// Smaller and smaller copies of the picture, used for the glow
uniform sampler2D blur0;
uniform sampler2D blur1;
uniform sampler2D blur2;
uniform sampler2D blur3;

uniform vec2 pixel; // Size of one pixel in UV space
uniform float blurScale; // How many screen pixels wide one pixel of blur0 is

// All of these are 0 when the effect is off
uniform float glow;
uniform float colours;
uniform float grain;
uniform float corners;

uniform float grainSize; // In screen pixels
uniform float seed;

float lum(vec3 c) {
  return dot(c, vec3(0.299, 0.587, 0.114));
}

float hash(vec2 p) {
  vec3 q = fract(vec3(p.xyx) * 0.1031);
  q += dot(q, q.yzx + 33.33);
  return fract((q.x + q.y) * q.z);
}

// The small blur hides the blocks of the smaller copies
vec3 bright(sampler2D tex, float scale) {
  vec3 c = vec3(0.0);

  for(int y = -1; y <= 1; y++) {
    for(int x = -1; x <= 1; x++) {
      float weight = (x == 0 ? 2.0 : 1.0) * (y == 0 ? 2.0 : 1.0) / 16.0;
      c += weight * texture(tex, vertUv + vec2(float(x), float(y)) * pixel * scale).rgb;
    }
  }

  return max(c - 0.35, 0.0) * 1.6;
}

void main() {
  vec3 c = texture(screen, vertUv).rgb;

  if(glow > 0.0) {
    vec3 g = bright(blur0, blurScale) * 0.3 + bright(blur1, blurScale * 2.0) * 0.3 + bright(blur2, blurScale * 4.0) * 0.25 + bright(blur3, blurScale * 8.0) * 0.25;
    g = min(g * glow, 1.0);
    c = c + g - c * g;
  }

  if(colours > 0.0) {
    float l = lum(c);
    vec3 graded = mix(c, c * c * (3.0 - 2.0 * c), 0.35);
    graded = mix(vec3(lum(graded)), graded, 1.12);
    graded += mix(vec3(-0.015, 0.0, 0.03), vec3(0.03, 0.012, -0.025), smoothstep(0.1, 0.7, l)) * smoothstep(0.0, 0.1, l);
    c = clamp(mix(c, graded, colours), 0.0, 1.0);
  }

  if(corners > 0.0) {
    vec2 v = vertUv * (1.0 - vertUv);
    c *= mix(1.0 - 0.55 * corners, 1.0, pow(clamp(v.x * v.y * 15.0, 0.0, 1.0), 0.35));
  }

  if(grain > 0.0) {
    float n = hash(floor(vertUv / pixel / grainSize) + seed) - 0.5;
    float l = lum(c);
    // Pure black is left alone so that there's no grain on the bars next to the picture
    c += n * 0.09 * grain * (1.0 - l * 0.6) * smoothstep(0.0, 0.04, l);
  }

  frag = vec4(clamp(c, 0.0, 1.0), 1.0);
}
