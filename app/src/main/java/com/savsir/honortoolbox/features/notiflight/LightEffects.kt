package com.savsir.honortoolbox.features.notiflight

import androidx.annotation.StringRes
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.features.island.IslandShader

/** The animations around the front camera; [source] is AGSL. The names are stored. */
internal enum class CameraEffect(@StringRes val labelRes: Int, val source: String) {
    /** The same as the island's own light. */
    WAVE(R.string.notif_light_effect_wave, IslandShader.SOURCE),
    ORBIT(R.string.notif_light_effect_orbit, IslandShader.HEAD + EffectShaders.CAMERA_ORBIT + IslandShader.MAIN),
    BREATH(R.string.notif_light_effect_breath, IslandShader.HEAD + EffectShaders.CAMERA_BREATH + IslandShader.MAIN),
    ECHO(R.string.notif_light_effect_echo, IslandShader.HEAD + EffectShaders.CAMERA_ECHO + IslandShader.MAIN),
    SPARKLE(R.string.notif_light_effect_sparkle, IslandShader.HEAD + EffectShaders.CAMERA_SPARKLE + IslandShader.MAIN),
    FIREWORKS(R.string.notif_light_effect_fireworks, IslandShader.HEAD + EffectShaders.CAMERA_FIREWORKS + IslandShader.MAIN);

    companion object {
        fun of(name: String?): CameraEffect = entries.firstOrNull { it.name == name } ?: WAVE
    }
}

/** The animations along the edges of the screen; [source] is AGSL. The names are stored. */
internal enum class EdgeEffect(
    @StringRes val labelRes: Int,
    val source: String,
    /** The shortest time it can be shown for. */
    val minSeconds: Float = NotificationLight.MIN_SECONDS,
) {
    /** Two lights run around the screen. */
    FLOW(R.string.notif_light_effect_flow, EffectShaders.EDGE_HEAD + EffectShaders.EDGE_FLOW + EffectShaders.EDGE_MAIN),
    /** From the middle of the top edge down both sides, until the lights meet at the bottom. */
    CASCADE(
        R.string.notif_light_effect_cascade,
        EffectShaders.EDGE_HEAD + EffectShaders.EDGE_CASCADE + EffectShaders.EDGE_MAIN,
        minSeconds = 1.5f,
    ),
    BREATH(R.string.notif_light_effect_breath, EffectShaders.EDGE_HEAD + EffectShaders.EDGE_BREATH + EffectShaders.EDGE_MAIN),
    ECHO(R.string.notif_light_effect_echo, EffectShaders.EDGE_HEAD + EffectShaders.EDGE_ECHO + EffectShaders.EDGE_MAIN),
    SPARKLE(R.string.notif_light_effect_sparkle, EffectShaders.EDGE_HEAD + EffectShaders.EDGE_SPARKLE + EffectShaders.EDGE_MAIN);

    companion object {
        fun of(name: String?): EdgeEffect = entries.firstOrNull { it.name == name } ?: FLOW
    }
}

/** AGSL, lengths in dp. Every effect returns its colour and, as the last value, how much light there is. */
private object EffectShaders {

    /** A running light with a tail; `t` is how far it is ahead, 0..1 of the way around. */
    private const val RUNNER = """
float runner(float t) {
    return smoothstep(0.0, 0.03, t) * exp(-5.0 * t);
}
"""

    /** `random` gives a fixed number for `x`, 0..1; `star` is a small star with four rays, `q` away from its middle. */
    private const val STARS = """
float random(float x) {
    return fract(sin(x * 12.9898 + 4.1414) * 43758.547);
}

float star(float2 q, float size) {
    float2 s = abs(q) / size;
    return exp(-dot(s, s)) + 0.6 * (exp(-s.x * 4.0 - s.y) + exp(-s.y * 4.0 - s.x));
}
"""

    // Around the camera. The head and the main function are the island light's, see there.

    const val CAMERA_ORBIT = """
// As the runner along the edges, but with a round head: here it is seen from close up.
float comet(float t) {
    return smoothstep(0.0, 0.16, t) * exp(-4.5 * t) * 1.5;
}

float4 effect(float2 p, float d, float a) {
    float o = max(d, 0.0);
    float way = uTime * 0.6 - a / TAU;
    float run = comet(fract(way)) + comet(fract(way + 0.5));
    float span = uReach * (0.05 + 0.15 * run);
    float aura = exp(-o / span) * 0.8 + exp(-o / 1.8) * 0.7;
    float light = aura * (0.2 + 1.7 * run) * uGlow;
    float3 color = paint(a / TAU + uTime * 0.14 - o / uReach * 0.15);
    color = mix(color, float3(1.0), clamp(0.6 * run * exp(-o / 2.5), 0.0, 0.6));
    return float4(color, light);
}
"""

    const val CAMERA_BREATH = """
float4 effect(float2 p, float d, float a) {
    float o = max(d, 0.0);
    float breath = 0.5 - 0.5 * cos(TAU * (uTime / 1.5 + 0.15));
    float span = uReach * (0.08 + 0.30 * breath);
    float aura = exp(-o / span) * 0.95 + exp(-o / 2.2) * 0.5;
    float light = aura * (0.15 + 0.95 * breath) * uGlow;
    float3 color = paint(a / TAU + uTime * 0.05);
    color = mix(color, float3(1.0), 0.35 * breath * exp(-o / 2.0));
    return float4(color, light);
}
"""

    const val CAMERA_ECHO = """
float4 effect(float2 p, float d, float a) {
    float o = max(d, 0.0);
    float lines = 0.0;
    for (int i = 0; i < 3; i++) {
        float t = uTime / 1.8 - float(i) / 3.0;
        float way = fract(t);
        float x = (o - way * uReach * 1.1) / (1.1 + 1.5 * way);
        lines += exp(-x * x) * (1.0 - way) * smoothstep(0.0, 0.06, way) * step(0.0, t);
    }
    float light = (lines * 1.5 + exp(-o / 1.6) * 0.6) * uGlow;
    float3 color = paint(a / TAU + uTime * 0.1 - o / uReach * 0.4);
    color = mix(color, float3(1.0), clamp(0.2 * lines, 0.0, 0.4));
    return float4(color, light);
}
"""

    const val CAMERA_SPARKLE = STARS + """
float4 effect(float2 p, float d, float a) {
    float o = max(d, 0.0);
    float stars = 0.0;
    for (int i = 0; i < 18; i++) {
        // Each star goes out and lights up again at another place
        float id = float(i);
        float t = uTime * 1.1 + random(id);
        float seed = id * 7.3 + floor(t) * 3.7;
        float at = random(seed) * TAU;
        float2 place = float2(cos(at), sin(at)) * (uHalf + 3.0 + uReach * 0.62 * random(seed + 1.9));
        float blink = sin(fract(t) * 3.1415927);
        stars += star(p - place, 1.4 + 1.8 * random(seed + 5.1)) * blink * blink;
    }
    float light = (stars * 1.5 + exp(-o / (uReach * 0.12)) * 0.4) * uGlow;
    float3 color = paint(a / TAU + uTime * 0.1);
    color = mix(color, float3(1.0), clamp(0.5 * stars, 0.0, 0.7));
    return float4(color, light);
}
"""

    const val CAMERA_FIREWORKS = STARS + """
float4 effect(float2 p, float d, float a) {
    float o = max(d, 0.0);
    float t = uTime / 1.5;
    float burst = floor(t);
    float way = fract(t);
    float left = 1.0 - way;
    float spread = 1.0 - left * left * left;
    float sparks = 0.0;
    for (int i = 0; i < 20; i++) {
        float id = float(i);
        float seed = id * 5.7 + burst * 11.3;
        float at = (id + 0.8 * random(seed)) / 20.0 * TAU;
        float2 dir = float2(cos(at), sin(at));
        float2 q = p - dir * (uHalf + spread * uReach * (0.55 + 0.6 * random(seed + 2.3)));
        // A tail towards where the spark came from
        float along = dot(q, dir);
        float across = dot(q, float2(-dir.y, dir.x));
        float size = 0.8 + 1.2 * left;
        float l = along / (along < 0.0 ? size + 9.0 * left : size);
        float w = across / size;
        sparks += exp(-l * l - w * w);
    }
    sparks *= left * smoothstep(0.0, 0.04, way);
    float flash = exp(-o / (uReach * 0.22)) * exp(-5.0 * way);
    float light = (sparks * 2.0 + flash + exp(-o / 1.8) * 0.35) * uGlow;
    float3 color = paint(a / TAU + burst * 0.25);
    color = mix(color, float3(1.0), clamp(0.45 * sparks + 0.3 * flash, 0.0, 0.6));
    return float4(color, light);
}
"""

    // Along the edges: `p` is measured from the middle of the screen, `o` from its edge, `a` is the angle.

    const val EDGE_HEAD = """
uniform float2 uSize;      // px
uniform float  uDp;        // px per dp
uniform float4 uRadii;     // dp: top left, top right, bottom right, bottom left
uniform float4 uPowers;    // how these corners bend, 2 = circle
uniform float  uReach;     // dp
uniform float  uTime;      // s
uniform float  uLight;     // 0 = dark
uniform float3 uColors[4];

const float TAU = 6.2831853;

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

    const val EDGE_FLOW = RUNNER + """
float4 effect(float2 p, float o, float a) {
    float way = uTime * 0.36 - a / TAU;
    float run = runner(fract(way)) + runner(fract(way + 0.5));
    float sway = 0.6 * sin(3.0 * a + uTime * 2.1) + 0.4 * sin(5.0 * a - uTime * 1.6 + 1.3);
    float span = uReach * (0.24 + 0.05 * sway + 0.16 * run);
    float aura = exp(-o / span) * 0.8 + exp(-o / 1.8) * 0.7;
    float light = aura * (0.45 + 1.3 * run);
    float3 color = paint(a / TAU + uTime * 0.14 - o / uReach * 0.15);
    color = mix(color, float3(1.0), clamp(0.5 * run * exp(-o / 2.0), 0.0, 0.6));
    return float4(color, light);
}
"""

    const val EDGE_CASCADE = """
float4 effect(float2 p, float o, float a) {
    // 0 in the middle of the top edge, 1 in the middle of the bottom one
    float down = 1.0 - abs(2.0 * fract(a / TAU + 0.25) - 1.0);
    float t = fract(uTime / 1.7);
    float behind = t * (0.6 + 0.4 * t) * 1.4 - down;
    float run = smoothstep(0.0, 0.05, behind) * exp(-3.2 * max(behind, 0.0)) * (1.0 - smoothstep(0.78, 1.0, t));
    float span = uReach * (0.10 + 0.32 * run);
    float aura = exp(-o / span) * 0.8 + exp(-o / 1.8) * 0.7;
    float light = aura * (0.12 + 1.6 * run);
    float3 color = paint(down * 0.5 + uTime * 0.12 - o / uReach * 0.15);
    color = mix(color, float3(1.0), clamp(0.5 * run * exp(-o / 2.0), 0.0, 0.6));
    return float4(color, light);
}
"""

    const val EDGE_BREATH = """
float4 effect(float2 p, float o, float a) {
    float breath = 0.5 - 0.5 * cos(TAU * (uTime / 1.7 + 0.15));
    float span = uReach * (0.10 + 0.32 * breath);
    float aura = exp(-o / span) * 0.9 + exp(-o / 2.0) * 0.5;
    float light = aura * (0.15 + 0.95 * breath);
    float3 color = paint(a / TAU + uTime * 0.05);
    color = mix(color, float3(1.0), 0.3 * breath * exp(-o / 2.0));
    return float4(color, light);
}
"""

    const val EDGE_ECHO = """
float4 effect(float2 p, float o, float a) {
    float lines = 0.0;
    for (int i = 0; i < 3; i++) {
        float t = uTime / 2.0 - float(i) / 3.0;
        float way = fract(t);
        float x = (o - way * uReach * 1.15) / (0.9 + 1.2 * way);
        lines += exp(-x * x) * (1.0 - way) * smoothstep(0.0, 0.06, way) * step(0.0, t);
    }
    float light = lines * 1.4 + exp(-o / 1.8) * 0.8;
    float3 color = paint(a / TAU + uTime * 0.1 - o / uReach * 0.4);
    color = mix(color, float3(1.0), clamp(0.2 * lines, 0.0, 0.4));
    return float4(color, light);
}
"""

    const val EDGE_SPARKLE = STARS + """
// One star in each square of a grid, now and then at another place in it.
float layer(float2 p, float shift) {
    float2 g = (p + shift) / 15.0;
    float2 cell = floor(g);
    float id = mod(cell.x * 17.0 + cell.y * 59.0 + shift, 997.0);
    float t = uTime * 0.9 + random(id);
    float seed = id + mod(floor(t), 32.0) * 31.7;
    float2 q = fract(g) - 0.5;
    float2 off = (float2(random(seed + 1.1), random(seed + 2.7)) - 0.5) * 0.4;
    float blink = sin(fract(t) * 3.1415927);
    // Nothing may be cut off where the square ends
    float rim = 1.0 - smoothstep(0.38, 0.5, max(abs(q.x), abs(q.y)));
    return star((q - off) * 15.0, 1.2 + 1.3 * random(seed + 4.9)) * blink * blink * rim * step(0.35, random(seed + 6.3));
}

float4 effect(float2 p, float o, float a) {
    float stars = (layer(p, 0.0) + layer(p, 7.5)) * exp(-o / (uReach * 0.55));
    float light = stars * 2.0 + exp(-o / (uReach * 0.14)) * 0.55;
    float3 color = paint(a / TAU + uTime * 0.1);
    color = mix(color, float3(1.0), clamp(0.5 * stars, 0.0, 0.7));
    return float4(color, light);
}
"""

    const val EDGE_MAIN = """
half4 main(float2 xy) {
    float2 middle = uSize / uDp * 0.5;
    float2 p = xy / uDp - middle;
    float r = p.x < 0.0 ? (p.y < 0.0 ? uRadii.x : uRadii.w) : (p.y < 0.0 ? uRadii.y : uRadii.z);
    float bend = p.x < 0.0 ? (p.y < 0.0 ? uPowers.x : uPowers.w) : (p.y < 0.0 ? uPowers.y : uPowers.z);
    float2 q = abs(p) - middle + r;
    float inside = -max(q.x, q.y) + r;
    if (q.x > 0.0 && q.y > 0.0) {
        inside = r - r * pow(pow(q.x / r, bend) + pow(q.y / r, bend), 1.0 / bend);
    }
    float limit = uReach * 1.5;
    if (inside > limit) return half4(0.0);

    float o = max(inside, 0.0);
    float2 n = p / middle;
    float4 e = effect(p, o, atan(n.y, n.x));
    float alpha = (1.0 - exp(-1.35 * e.w * uLight)) * smoothstep(limit, uReach * 0.7, o);
    // A little grain keeps the wide, faint part free of steps.
    float grain = fract(sin(dot(xy, float2(12.9898, 78.233))) * 43758.547) - 0.5;
    alpha = clamp(alpha + grain / 170.0 * step(0.004, alpha), 0.0, 1.0);
    return half4(half3(e.rgb * alpha), half(alpha));
}
"""
}
