package com.kinderman.pudinzinho.ui.theme

/** Live artwork composition and squared-radius coordinate distortion, before Gaussian blur. */
internal const val ARTWORK_FLUID_SHADER = """
uniform shader artwork;
uniform float2 artworkSize;
uniform float2 resolution;
uniform float seconds;

float2 turn(float2 p, float angle) {
    float c = cos(angle), s = sin(angle);
    return float2(c * p.x - s * p.y, s * p.x + c * p.y);
}
float2 twist(float2 p, float2 offset, float radius, float angle) {
    float2 delta = p - offset;
    float distance = length(delta);
    if (distance < radius) {
        float ratio = distance / radius;
        p = offset + turn(delta, angle * ratio * ratio);
    }
    return p;
}
half4 cover(float2 p, float2 offset, float angle, float scale) {
    float2 uv = turn(p - offset, angle) / scale + 0.5;
    return artwork.eval(uv * artworkSize);
}
half4 main(float2 fragCoord) {
    float2 p = (fragCoord - resolution * 0.5) / min(resolution.x, resolution.y);
    float t = seconds * 0.10;
    // Distort the composed field in reverse sampling order; no preblurred texture rotation.
    for (int i = 0; i < 5; ++i) {
        float index = float(i);
        float phase = index * 2.39996;
        float2 center = float2(cos(phase + t * 0.31), sin(phase - t * 0.27)) * 0.48;
        float radius = 0.65 + 0.10 * sin(phase + t * 0.23);
        float angle = 1.5 * sin(t * 0.47 + phase);
        p = twist(p, center, radius, angle);
    }
    half4 base = cover(p, float2(sin(t * 0.33), cos(t * 0.29)) * 0.18, t * 0.12, 1.8);
    float2 a = float2(cos(t * 0.41), sin(t * 0.37)) * 0.42;
    float2 b = float2(sin(t * 0.31 + 2.0), cos(t * 0.43 + 2.0)) * 0.48;
    half wa = half((1.0 - smoothstep(0.2, 1.15, length(p - a))) * 0.72);
    half wb = half((1.0 - smoothstep(0.2, 1.05, length(p - b))) * 0.65);
    base = mix(base, cover(p, a, -t * 0.19 + 1.5, 1.25), wa);
    return mix(base, cover(p, b, t * 0.16 + 3.0, 1.4), wb);
}
"""
