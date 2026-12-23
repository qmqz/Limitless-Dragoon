#version 330 core

smooth in vec2 vertUv;

layout(location = 0) out vec4 frag;

uniform sampler2D screen;
uniform vec2 pixel; // Size of one pixel in UV space

float lum(vec3 c) {
  return dot(c, vec3(0.299, 0.587, 0.114));
}

vec3 at(vec2 offset) {
  return texture(screen, vertUv + offset * pixel).rgb;
}

// Finds jagged edges by brightness and blurs along them, leaving everything else alone (FXAA)
void main() {
  vec3 colour = at(vec2(0.0));
  float m = lum(colour);
  float nw = lum(at(vec2(-1.0, 1.0)));
  float ne = lum(at(vec2(1.0, 1.0)));
  float sw = lum(at(vec2(-1.0, -1.0)));
  float se = lum(at(vec2(1.0, -1.0)));
  float darkest = min(m, min(min(nw, ne), min(sw, se)));
  float brightest = max(m, max(max(nw, ne), max(sw, se)));

  if(brightest - darkest < max(0.04, brightest * 0.125)) {
    frag = vec4(colour, 1.0);
    return;
  }

  vec2 dir = vec2(-((nw + ne) - (sw + se)), (nw + sw) - (ne + se));
  float reduce = max((nw + ne + sw + se) * 0.03125, 0.0078);
  dir = clamp(dir / (min(abs(dir.x), abs(dir.y)) + reduce), -8.0, 8.0);

  vec3 narrow = 0.5 * (at(dir * (1.0 / 3.0 - 0.5)) + at(dir * (2.0 / 3.0 - 0.5)));
  vec3 wide = narrow * 0.5 + 0.25 * (at(dir * -0.5) + at(dir * 0.5));
  float l = lum(wide);
  frag = vec4(l < darkest || l > brightest ? narrow : wide, 1.0);
}
