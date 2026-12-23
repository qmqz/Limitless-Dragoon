#version 330 core

smooth in vec2 vertUv;

layout(location = 0) out vec4 frag;

uniform sampler2D screen;
uniform vec2 pixel; // Size of one pixel in UV space
uniform float strength;

vec3 at(vec2 offset) {
  return texture(screen, vertUv + offset * pixel).rgb;
}

// Sharpens less where there's already a lot of contrast so that edges don't get halos
void main() {
  vec3 c = at(vec2(0.0));
  vec3 n = at(vec2(0.0, 1.0));
  vec3 s = at(vec2(0.0, -1.0));
  vec3 e = at(vec2(1.0, 0.0));
  vec3 w = at(vec2(-1.0, 0.0));
  vec3 darkest = min(c, min(min(n, s), min(e, w)));
  vec3 brightest = max(c, max(max(n, s), max(e, w)));
  vec3 amount = sqrt(clamp(min(darkest, 1.0 - brightest) / max(brightest, 0.0001), 0.0, 1.0)) * -0.2 * strength;
  frag = vec4(clamp((c + (n + s + e + w) * amount) / (1.0 + 4.0 * amount), 0.0, 1.0), 1.0);
}
