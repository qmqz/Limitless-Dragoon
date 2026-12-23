#version 330 core

smooth in vec2 vertUv;

layout(location = 0) out vec4 frag;

uniform sampler2D screen;

void main() {
  frag = vec4(texture(screen, vertUv).rgb, 1.0);
}
