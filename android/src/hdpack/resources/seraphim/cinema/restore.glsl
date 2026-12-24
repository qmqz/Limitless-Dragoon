#version 330 core
uniform sampler2D source;
out vec4 colour;
const vec3 Y = vec3(0.299, 0.587, 0.114);

float luma(ivec2 p) {
    return dot(texelFetch(source, p, 0).rgb, Y);
}

// Test only real 8x8 MDEC boundaries. Estimate the step that remains
// after subtracting the local slope, fading out at real edges and detail.
// Equal and opposite corrections on both sides preserve the mean.
float seam(ivec2 p, ivec2 axis, int position, int lengthPx) {
    int boundary = (position + 4) & ~7;
    int offset = position - boundary;
    if (boundary <= 0 || boundary >= lengthPx || offset < -2 || offset > 1) return 0.0;
    ivec2 b = p - axis * offset;
    float l1 = luma(b - 2 * axis), l0 = luma(b - axis);
    float r0 = luma(b), r1 = luma(b + axis);
    float stepY = r0 - l0;
    float variation = abs(l0 - l1) + abs(r1 - r0);
    float smoothArea = 1.0 - smoothstep(5.0 / 255.0, 27.0 / 255.0, variation);
    float weakStep = 1.0 - smoothstep(10.0 / 255.0, 30.0 / 255.0, abs(stepY));
    float residual = stepY - 0.5 * ((l0 - l1) + (r1 - r0));
    float correction = sign(stepY) * clamp(sign(stepY) * residual, 0.0, abs(stepY));
    float rolloff = (offset == -1 || offset == 0) ? 0.365 : 0.125;
    return (offset >= 0 ? -rolloff : rolloff) * correction * smoothArea * weakStep;
}

void main() {
    ivec2 p = ivec2(gl_FragCoord.xy);
    ivec2 dims = textureSize(source, 0);
    vec3 rgb = texelFetch(source, p, 0).rgb;
    float y = dot(Y, rgb);

    // The decoder repeats each Cb/Cr pair over a 2x2 square. Read those
    // squares at their centres and reconstruct full-rate colour differences.
    // Luma similarity suppresses colour bleeding across a high-contrast line.
    vec2 c = gl_FragCoord.xy * 0.5 - 0.5;
    vec2 part = fract(c);
    vec3 chroma = vec3(0.0);
    float sum = 0.0;
    for (int j=0; j<2; ++j) {
        for (int i=0; i<2; ++i) {
            vec2 at = vec2(i, j);
            vec2 delta = 1.0 - abs(part - at);
            vec2 uv = (floor(c) + at + 0.5) * 2.0 / vec2(dims);
            vec3 sampleRGB = textureLod(source, uv, 0.0).rgb;
            float guide = dot(Y, sampleRGB);
            float d = (guide - y) * 6.0;
            float w = delta.x * delta.y / (1.0 + d * d);
            chroma += (sampleRGB - guide) * w;
            sum += w;
        }
    }
    // Retain saturated contours when converting back from colour differences.
    vec3 recovered = chroma / sum;
    float clipped = 1.0 - smoothstep(0.0, 0.045, min(min(rgb.r, rgb.g), rgb.b));
    clipped = max(clipped, smoothstep(0.955, 1.0, max(max(rgb.r, rgb.g), rgb.b)));
    recovered = mix(recovered, rgb - y, 0.65 * clipped);
    y += seam(p, ivec2(1,0), p.x, dims.x) + seam(p, ivec2(0,1), p.y, dims.y);

    // Gentle edge-preserving 4-tap bilateral luma denoise to suppress MDEC
    // mosquito noise and flat-region DCT ringing before upscaling.
    float yn = luma(clamp(p + ivec2(0, -1), ivec2(0), dims - 1));
    float ys = luma(clamp(p + ivec2(0,  1), ivec2(0), dims - 1));
    float yw = luma(clamp(p + ivec2(-1, 0), ivec2(0), dims - 1));
    float ye = luma(clamp(p + ivec2( 1, 0), ivec2(0), dims - 1));
    const float invSigma2 = 1.0 / (0.028 * 0.028);
    float dn = yn - y, ds = ys - y, dw = yw - y, de = ye - y;
    float wn = exp(-dn * dn * invSigma2);
    float ws = exp(-ds * ds * invSigma2);
    float ww = exp(-dw * dw * invSigma2);
    float we = exp(-de * de * invSigma2);
    float ySmooth = (y * 2.0 + yn * wn + ys * ws + yw * ww + ye * we) / (2.0 + wn + ws + ww + we);
    y = mix(y, ySmooth, 0.55);

    colour = vec4(clamp(y + recovered, 0.0, 1.0), 1.0);
}
