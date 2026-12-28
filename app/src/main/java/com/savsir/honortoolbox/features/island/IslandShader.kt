package com.savsir.honortoolbox.features.island

/**
 * The light around the island, in AGSL (Android 13+). Lengths are in dp, measured from the island's
 * edge: a soft aura whose reach sways around the island, and two rings that run outwards from it.
 * Inside the island nothing is drawn.
 */
internal object IslandShader {
    /**
     * What every effect around the island or the camera has in common. Between [HEAD] and [MAIN]
     * belongs `float4 effect(float2 p, float d, float a)`, which returns the colour and, as the last
     * value, how much light there is; `p` is measured from the middle, `d` from the edge, `a` is the angle.
     */
    const val HEAD = """
uniform float2 uCenter;    // px
uniform float2 uHalf;      // dp, half the island's size
uniform float  uRadius;    // dp
uniform float  uDp;        // px per dp
uniform float  uTime;      // s
uniform float  uGlow;      // 0 = dark, 1 = full aura
uniform float  uRingA;     // 0..1, way of the first ring
uniform float  uRingB;     // 0..1, way of the second ring
uniform float  uReach;     // dp the light extends to
uniform float  uStrength;
uniform float3 uColors[4];

const float TAU = 6.2831853;

float edge(float2 p) {
    float2 q = abs(p) - uHalf + uRadius;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - uRadius;
}

// Four colours on a closed circle; [t] may be any number.
float3 paint(float t) {
    float3 sum = float3(0.0);
    float total = 0.0;
    for (int i = 0; i < 4; i++) {
        float off = abs(fract(t - float(i) * 0.25 + 0.5) - 0.5) * 4.0;
        float w = max(0.0, 1.0 - off * 0.75);
        w *= w;
        sum += uColors[i] * w;
        total += w;
    }
    return sum / max(total, 0.001);
}

"""

    private const val WAVE = """
float ring(float d, float way, float sway) {
    float at = way * uReach * (1.05 + 0.16 * sway);
    float width = 2.0 + 0.13 * uReach * way;
    float x = (d - at) / width;
    float fade = (1.0 - way) * smoothstep(0.0, 0.08, way);
    return exp(-x * x) * fade;
}

float4 effect(float2 p, float d, float a) {
    // Whole multiples of the angle, so that nothing breaks where the circle closes.
    float sway = 0.50 * sin(3.0 * a + uTime * 2.3)
               + 0.32 * sin(5.0 * a - uTime * 1.7 + 1.3)
               + 0.18 * sin(2.0 * a + uTime * 3.1 + 4.0);

    float o = max(d, 0.0);
    float span = uReach * (0.30 + 0.13 * sway);
    float aura = exp(-o / span) * 0.85 + exp(-o / 2.2) * 0.55;
    float rings = ring(d, uRingA, sway) * 1.15 + ring(d, uRingB, -sway) * 0.70;
    float light = aura * uGlow + rings;

    float3 color = paint(a / TAU + uTime * 0.16 - o / uReach * 0.22 + 0.04 * sway);
    float core = exp(-o / 1.6) * uGlow;
    color = mix(color, float3(1.0), clamp(0.45 * core + 0.18 * rings, 0.0, 0.6));
    return float4(color, light);
}
"""

    const val MAIN = """
half4 main(float2 xy) {
    float2 p = (xy - uCenter) / uDp;
    float d = edge(p);
    float limit = uReach * 1.5;
    if (d < -1.0 || d > limit) return half4(0.0);

    float2 n = p / (uHalf + 20.0);
    float4 e = effect(p, d, atan(n.y, n.x));
    float alpha = 1.0 - exp(-1.35 * e.w * uStrength);
    alpha *= smoothstep(limit, uReach * 0.75, d) * smoothstep(-0.6, 0.4, d);
    // A little grain keeps the wide, faint part free of steps.
    float grain = fract(sin(dot(xy, float2(12.9898, 78.233))) * 43758.547) - 0.5;
    alpha = clamp(alpha + grain / 170.0 * step(0.004, alpha), 0.0, 1.0);
    return half4(half3(e.rgb * alpha), half(alpha));
}
"""

    /** The light of the island. */
    const val SOURCE = HEAD + WAVE + MAIN
}
