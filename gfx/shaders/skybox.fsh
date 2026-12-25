#version 330 core

smooth in vec3 viewRay;

uniform vec3 skyZenith;
uniform vec3 skyHorizon;
uniform vec3 skyNadir;
uniform vec3 sunColour;
uniform vec3 sunDir;
uniform vec3 cloudColour;
uniform float time;
uniform float cloudCoverage;
uniform float starIntensity;
uniform float brightness;

layout(location = 0) out vec4 outColour;

float hash21(vec2 p) {
  p = fract(p * vec2(123.34, 456.21));
  p += dot(p, p + 45.32);
  return fract(p.x * p.y);
}

float valueNoise(vec2 p) {
  vec2 i = floor(p);
  vec2 f = fract(p);
  vec2 u = f * f * (3.0 - 2.0 * f);
  float a = hash21(i);
  float b = hash21(i + vec2(1.0, 0.0));
  float c = hash21(i + vec2(0.0, 1.0));
  float d = hash21(i + vec2(1.0, 1.0));
  return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float cloudFbm(vec2 p) {
  float v = 0.0;
  float amp = 0.5333;
  // 4 rotated octaves summing to 1.0 for crisp, organic cumulus shapes
  const mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
  v += amp * valueNoise(p);
  p = rot * p * 2.07 + vec2(17.3, 9.1);
  amp *= 0.5;
  v += amp * valueNoise(p);
  p = rot * p * 2.03 + vec2(-11.7, 23.4);
  amp *= 0.5;
  v += amp * valueNoise(p);
  p = rot * p * 2.01 + vec2(31.2, -14.8);
  amp *= 0.5;
  v += amp * valueNoise(p);
  return v;
}

float hash31(vec3 p) {
  p = fract(p * vec3(443.897, 441.423, 437.195));
  p += dot(p, p.yzx + 19.19);
  return fract((p.x + p.y) * p.z);
}

void main() {
  // Flip Y because PS1/Severed Chains world space uses -Y as up
  vec3 dir = normalize(vec3(viewRay.x, -viewRay.y, viewRay.z));
  float up = dir.y;

  // Rayleigh-like zenith-to-horizon gradient above the horizon (guard pow base > 0 for GLES)
  float elev = clamp(up, 0.0, 1.0);
  float horizonCurve = pow(max(1.0 - elev, 1e-5), 2.8);
  vec3 sky = mix(skyZenith, skyHorizon * 0.90, horizonCurve);

  // Subtle warm atmospheric haze right along the horizon
  float horizonBand = exp(-abs(up) * 14.0);
  sky = mix(sky, mix(skyHorizon, sunColour, 0.22), horizonBand * 0.35);

  // Below the horizon, blend smoothly into deep sea/mist colour so there is never a harsh edge
  if(up < 0.0) {
    float below = smoothstep(0.0, -0.32, up);
    sky = mix(sky, skyNadir, below);
  }

  // Sun glow and soft solar disc (matches WorldFX oceanSun azimuth; integer powers avoid pow(0, y) UB on mobile)
  float sunDot = max(dot(dir, sunDir), 0.0);
  float s2 = sunDot * sunDot;
  float s4 = s2 * s2;
  float s5 = s4 * sunDot;
  float s12 = s4 * s4 * s4;
  float s36 = s12 * s12 * s12;
  float sunHalo = s5 * 0.08 + s36 * 0.24;
  float sunDisc = smoothstep(0.9985, 0.9995, sunDot) * 0.95;
  float sunMask = smoothstep(-0.08, 0.06, up);
  sky += sunColour * (sunHalo + sunDisc) * sunMask;

  // Twilight/night stars (only active on Gloriano / Endiness)
  if(starIntensity > 0.001 && up > 0.02) {
    vec3 cell = floor(dir * 190.0);
    float rnd = hash31(cell);
    if(rnd > 0.986) {
      float twinkle = 0.65 + 0.35 * sin(time * 2.4 + rnd * 62.8318);
      float starFade = smoothstep(0.02, 0.32, up);
      float strength = smoothstep(0.986, 0.999, rnd) * twinkle * starFade * starIntensity;
      vec3 starTint = mix(vec3(0.82, 0.88, 1.0), vec3(1.0, 0.93, 0.80), fract(rnd * 97.0));
      sky += starTint * strength;
    }
  }

  // 3D-projected drifting cumulus clouds on a curved sky dome
  float cloudOcc = 0.0;
  if(cloudCoverage > 0.001 && up > 0.01) {
    vec2 domeUv = dir.xz / (up + 0.18);
    vec2 drift = vec2(time * 0.010, time * 0.004);
    vec2 cloudPos = domeUv * 0.72 + drift;
    float density = cloudFbm(cloudPos);

    // Threshold tuned for normalized 4-octave FBM (mean ~0.50) so distinct puffy cloud banks form
    float threshold = mix(0.66, 0.44, cloudCoverage);
    float cloud = smoothstep(threshold, threshold + 0.16, density);

    if(cloud > 0.001) {
      // Cheap 1-tap directional self-shadowing toward the sun for 3D cloud volume
      vec2 sunStep = sunDir.xz * 0.08;
      float sunSide = cloudFbm(cloudPos + sunStep);
      float lit = clamp(0.62 + (density - sunSide) * 2.2 + sunDot * 0.25, 0.28, 1.0);

      vec3 cloudShadow = mix(skyZenith * 0.72, skyHorizon * 0.82, 0.55);
      // Warm golden-amber forward scattering on clouds near the sun, crisp white further away
      vec3 sunWarmth = sunColour * vec3(1.0, 0.80, 0.42);
      vec3 cloudBright = mix(cloudColour * 1.02, sunWarmth * 1.08, s4 * 0.65) + sunWarmth * (s12 * 0.28);
      // Subtle warm golden rim on the sunlit underside near the sun
      cloudShadow = mix(cloudShadow, sunWarmth * 0.72, s4 * 0.40);
      vec3 litCloud = mix(cloudShadow, cloudBright, lit);

      // Fade clouds gently into the horizon mist to prevent aliasing at up -> 0
      float horizonFade = smoothstep(0.01, 0.16, up);
      cloudOcc = cloud * horizonFade;
      sky = mix(sky, litCloud, cloudOcc * 0.90);
    }
  }

  // Subtle crepuscular sun shafts (god-rays) fanning from the sun through cloud gaps
  if(sunDot > 0.35 && up > -0.02) {
    vec3 toSun = dir - sunDir * dot(dir, sunDir);
    vec3 sunRight = normalize(cross(vec3(0.0, 1.0, 0.0), sunDir));
    vec3 sunUp = cross(sunDir, sunRight);
    float angle = atan(dot(toSun, sunUp), dot(toSun, sunRight));

    float rays = 0.50
      + 0.28 * sin(angle * 7.0 + time * 0.08)
      + 0.14 * sin(angle * 13.0 - time * 0.06 + 1.4)
      + 0.08 * sin(angle * 19.0 + time * 0.04 + 2.7);
    rays = smoothstep(0.48, 0.96, rays);

    float radialFalloff = s4 * (1.0 - smoothstep(0.988, 1.0, sunDot));
    float shaftMask = smoothstep(-0.02, 0.14, up) * (1.0 - cloudOcc * 0.50);
    // Warm golden-amber sunbeams (rich amber avoids blue+yellow desaturating to grey-white)
    vec3 goldTint = sunColour * vec3(1.0, 0.78, 0.28);
    float shaftAlpha = clamp(rays * radialFalloff * shaftMask * 0.48, 0.0, 0.52);
    sky = mix(sky, goldTint, shaftAlpha) + vec3(0.10, 0.06, 0.0) * shaftAlpha;
  }

  // Subtle interleaved gradient dithering to eliminate 8-bit banding on OLED displays
  float dither = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
  sky = clamp(sky * brightness + dither / 255.0, 0.0, 1.0);

  outColour = vec4(sky, 1.0);
}
