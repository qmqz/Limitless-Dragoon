#version 330 core

layout(location = 0) in vec2 inPos;
layout(location = 1) in vec2 inUv;

uniform mat4 invViewProj;

smooth out vec3 viewRay;

void main() {
  gl_Position = vec4(inPos.xy, 1.0, 1.0);
  // inPos is NDC [-1, 1] at z = 1 (far plane); with w = 1 this interpolates linearly across the quad
  vec4 world = invViewProj * vec4(inPos.xy, 1.0, 1.0);
  viewRay = world.xyz;
}
