#version 330 core
uniform sampler2D source;
in vec2 uv;
out vec4 colour;
const vec3 Y = vec3(0.299, 0.587, 0.114);

// Cardinal cubic reconstruction for detailed surfaces without a single
// dominant orientation. Centre the kernel on the original texel centres.
vec4 cardinal(float t) {
    float s = 1.0 - t;
    return vec4(-0.5*t*s*s, 1.0 - 2.5*t*t + 1.5*t*t*t,
                 1.0 - 2.5*s*s + 1.5*s*s*s, -0.5*s*t*t);
}

// Minimax polynomial Lanczos-2 approximation in r^2 (max error ~0.004,
// exact zeros at r=1 and r=2). Avoids 16 sqrt() + 32 sin() per edge pixel.
float lanczos(float r2) {
    float u = min(4.0, r2) * 0.25;
    float s = 1.0 - u;
    return (1.0 - 4.0 * u) * s * s * (1.0 + u * (-2.07 + 1.32 * u));
}

void main() {
    ivec2 size = textureSize(source, 0);
    vec2 pos = uv * vec2(size) - 0.5;
    ivec2 start = ivec2(floor(pos)) - 1;
    vec2 f = fract(pos);
    vec3 samples[16];
    float y[16];
    vec4 xw = cardinal(f.x), yw = cardinal(f.y);
    vec3 cubic = vec3(0.0);
    for (int j=0; j<4; ++j) {
        for (int i=0; i<4; ++i) {
            int k = j*4 + i;
            ivec2 p = clamp(start + ivec2(i,j), ivec2(0), size-1);
            samples[k] = texelFetch(source, p, 0).rgb;
            y[k] = dot(samples[k], Y);
            cubic += samples[k] * (xw[i] * yw[j]);
        }
    }

    // Interpolate four local Sobel vectors. Opposing gradients at a thin
    // feature or crossing lower the coherence, protecting text and hair.
    vec2 gradient = vec2(0.0);
    float energy = 0.0;
    for (int j=0; j<2; ++j) {
        for (int i=0; i<2; ++i) {
            int k = 5 + j*4 + i;
            vec2 d = vec2(2.0*(y[k+1]-y[k-1]) + y[k+5]+y[k-3]-y[k+3]-y[k-5],
                          2.0*(y[k+4]-y[k-4]) + y[k+5]+y[k+3]-y[k-3]-y[k-5]) * 0.25;
            vec2 area = 1.0 - abs(vec2(i,j)-f);
            float weight = area.x * area.y;
            gradient += d * weight;
            energy += dot(d,d) * weight;
        }
    }
    float power = dot(gradient, gradient);
    float coherence = power / (energy + 0.00035);
    float edge = smoothstep(0.3, 0.9, coherence) * smoothstep(0.0016, 0.042, power);

    vec3 rgb = cubic;
    if (edge > 0.001) {
        vec2 n = gradient * inversesqrt(power);
        vec2 tangent = vec2(-n.y, n.x);
        vec3 sum = vec3(0.0);
        float norm = 0.0;
        for (int j=0; j<4; ++j) {
            for (int i=0; i<4; ++i) {
                vec2 offset = vec2(i-1,j-1) - f;
                // Narrow across an edge, collect additional evidence along it.
                vec2 q = vec2(dot(offset,n) * 1.19, dot(offset,tangent) * 0.755);
                float w = lanczos(dot(q,q));
                sum += w * samples[j*4+i];
                norm += w;
            }
        }
        rgb = mix(cubic, sum / max(0.01,norm), edge * 0.9);
    }
    // Local anti-ringing bounds. Do not introduce new colours at hard edges.
    vec3 lo = min(min(samples[5],samples[6]),min(samples[9],samples[10]));
    vec3 hi = max(max(samples[5],samples[6]),max(samples[9],samples[10]));
    rgb = clamp(rgb, lo, hi);

    // Zero-fetch contrast-adaptive sharpening (CAS-style) using the already
    // loaded 2x2 neighbourhood, clamped inside local bounds to prevent halos.
    vec3 avg4 = (samples[5] + samples[6] + samples[9] + samples[10]) * 0.25;
    float lumaSpan = dot(hi - lo, Y);
    float sharpWeight = mix(0.18, 0.42, smoothstep(0.03, 0.22, lumaSpan));
    rgb = clamp(rgb + (rgb - avg4) * sharpWeight, lo, hi);

    // Subtle CRT-to-OLED tonal contrast & vibrance lift without crushing darks.
    float lum = dot(rgb, Y);
    float lift = lum * (1.0 - lum) * (lum - 0.35) * 0.28;
    rgb = clamp(rgb + vec3(lift), 0.0, 1.0);
    float sat = max(rgb.r, max(rgb.g, rgb.b)) - min(rgb.r, min(rgb.g, rgb.b));
    float vibrance = 1.0 + 0.10 * (1.0 - sat);
    rgb = clamp(mix(vec3(dot(rgb, Y)), rgb, vibrance), 0.0, 1.0);

    // Subtle 1/255 interleaved gradient dither to eliminate 8-bit dark gradient banding.
    float ign = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    rgb = clamp(rgb + (ign - 0.5) / 255.0, 0.0, 1.0);

    colour = vec4(rgb, 1.0);
}
