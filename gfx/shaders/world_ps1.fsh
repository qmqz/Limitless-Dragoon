#version 330 core

smooth in vec2 vertUv;

layout(location = 0) out vec4 frag;

uniform sampler2D screen;
uniform vec2 resolution; // How many blocks the picture is divided into

// The pattern the PlayStation's GPU used to hide having only 32 shades of each colour
const float DITHER[16] = float[16](
  -4.0,  0.0, -3.0,  1.0,
   2.0, -2.0,  3.0, -1.0,
  -3.0,  1.0, -4.0,  0.0,
   3.0, -1.0,  2.0, -2.0
);

void main() {
  vec2 cell = min(floor(vertUv * resolution), resolution - 1.0);
  vec3 c = texture(screen, (cell + 0.5) / resolution).rgb;
  ivec2 i = ivec2(cell) & 3;
  c = floor(clamp(c * 255.0 + DITHER[(3 - i.y) * 4 + i.x], 0.0, 255.0) / 8.0) / 31.0;
  frag = vec4(c, 1.0);
}
