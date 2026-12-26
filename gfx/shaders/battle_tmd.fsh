#version 330 core

in GS_OUT {
  smooth vec2 vertUv;
  flat vec2 vertTpage;
  flat vec2 vertClut;
  flat int vertBpp;
  smooth vec4 vertColour;
  flat int vertFlags;

  flat int translucency;

  flat float widthMultiplier;
  flat int widthMask;
  flat int indexShift;
  flat int indexMask;

  smooth float depth;
  smooth float depthOffset;
};

layout(std140) uniform projectionInfo {
  float znear;
  float zfar;
  float zdiffInv;
  float projectionMode;
};

layout(std140) uniform scissor {
  float scissorX;
  float scissorY;
  float scissorW;
  float scissorH;
};

// Only the last vectors are used here. The first one of those is the number of textures that are being scrolled in VRAM, the rest are their
// position, size (packed into one number), and how many rows they still have to go before they get to where they are now.
layout(std140) uniform clutAnimation {
  vec4[1024] clutAnimations;
};

const int TEXTURE_SCROLLS = 1013;

uniform vec3 recolour;
uniform vec2 uvOffset;
uniform float discardTranslucency;
uniform int tmdTranslucency;
uniform int ctmdFlags;
uniform sampler2D tex24;
uniform usampler2D tex15;

layout(location = 0) out vec4 outColour;

vec2 textureScroll(const vec2 texel) {
  int count = int(clutAnimations[TEXTURE_SCROLLS].x);
  if(count == 0 || vertBpp > 1) {
    return vec2(0.0);
  }

  vec2 pos = vec2(vertTpage.x + texel.x * widthMultiplier, vertTpage.y + texel.y);

  for(int i = 1; i <= count; i++) {
    vec4 scroll = clutAnimations[TEXTURE_SCROLLS + i];
    vec2 size = vec2(floor(scroll.z / 1024.0), mod(scroll.z, 1024.0));

    if(all(greaterThanEqual(pos, scroll.xy)) && all(lessThan(pos, scroll.xy + size))) {
      // The region wraps around
      return vec2(0.0, scroll.y + mod(pos.y - scroll.y + scroll.w, size.y) - pos.y);
    }
  }

  return vec2(0.0);
}

void main() {
  // Older Intel iGPUs are buggy and don't implement scissoring properly, causing the Shirley fight to lock up when
  // she transforms into another character. This is a workaround and reimplements scissoring at the shader level.
  if(gl_FragCoord.x < scissorX || gl_FragCoord.x >= scissorX + scissorW || gl_FragCoord.y < scissorY || gl_FragCoord.y >= scissorY + scissorH) {
    discard;
  }

  // Linearize depth for perspective transforms so that we can render ortho models at specific depths
  if(projectionMode == 2) {
    gl_FragDepth = (depth - znear) * zdiffInv + depthOffset;
  } else {
    gl_FragDepth = gl_FragCoord.z;
  }

  bool ctmd = (ctmdFlags & 0x20) != 0;
  bool uniformLit = (ctmdFlags & 0x10) != 0;
  bool translucent = (vertFlags & 0x8) != 0 || (ctmdFlags & 0x2) != 0;
  bool textured = (vertFlags & 0x2) != 0;
  outColour = vertColour;

  int translucencyMode = translucency + 1;
  if(translucent && (!textured || uniformLit)) {
    translucencyMode = tmdTranslucency + 1;
  }

  // Textured
  if(textured) {
    vec2 effectiveUvOffset = uvOffset + textureScroll(vertUv);
    vec4 texColour;
    if(vertBpp == 0 || vertBpp == 1) {
      // Calculate CLUT index
      // Both the VRAM word and its 4/8-bit lane come from the offset texel.
      float texelX = floor(vertUv.x + effectiveUvOffset.x);
      ivec2 uv = ivec2(vertTpage.x + texelX * widthMultiplier, vertTpage.y + vertUv.y + effectiveUvOffset.y);
      uint indexWord = texelFetch(tex15, uv, 0).r;
      int p = (int(indexWord) >> ((int(texelX) & widthMask) << indexShift)) & indexMask;

      // Pull actual pixel colour from CLUT
      uint pixel = texelFetch(tex15, ivec2(vertClut.x + p, vertClut.y), 0).r;
      texColour.a = float(pixel >> 15 & 0x1fu) / 31.0;
      texColour.b = float(pixel >> 10 & 0x1fu) / 31.0;
      texColour.g = float(pixel >>  5 & 0x1fu) / 31.0;
      texColour.r = float(pixel       & 0x1fu) / 31.0;
    } else if(vertBpp == 2) {
      ivec2 uv = ivec2(vertTpage.x + (vertUv.x + effectiveUvOffset.x), vertTpage.y + vertUv.y + effectiveUvOffset.y);
      uint pixel = texelFetch(tex15, uv, 0).r;
      texColour.a = float(pixel >> 15 & 0x1fu) / 31.0;
      texColour.b = float(pixel >> 10 & 0x1fu) / 31.0;
      texColour.g = float(pixel >>  5 & 0x1fu) / 31.0;
      texColour.r = float(pixel       & 0x1fu) / 31.0;
    } else {
      texColour = texture(tex24, vertUv + effectiveUvOffset);
    }

    // Discard if (0, 0, 0)
    if(texColour.a == 0 && texColour.r == 0 && texColour.g == 0 && texColour.b == 0) {
      discard;
    }

    // If translucent primitive and texture pixel translucency bit is set, pixel is translucent so we defer rendering
    if(discardTranslucency == 1 && translucent && texColour.a != 0 || discardTranslucency == 2 && (!translucent || texColour.a == 0)) {
      discard;
    }

    outColour = clamp(outColour * texColour, 0.0, 1.0);
  } else {
    // Untextured translucent primitives don't have a translucency bit so we always discard during the appropriate discard modes
    if(discardTranslucency == 1 && translucent || discardTranslucency == 2 && !translucent) {
      discard;
    }
  }

  outColour.rgb *= recolour;

  if(translucent && translucencyMode == 1) { // (B+F)/2 translucency
    outColour.a = 0.5;
  } else {
    outColour.a = 1.0;
  }
}
