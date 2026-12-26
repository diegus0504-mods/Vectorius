#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// The picture between two frames at interpolation factor Farther.z in (0, 1).

uniform sampler2D ColorSampler;
uniform sampler2D PreviousColorSampler;
// rg: previousUv - currentUv, b: depth, a: 1 where only the camera moved
uniform sampler2D MotionSampler;
uniform sampler2D PreviousMotionSampler;
// Half the size. Nearest layer from this frame and farthest background layer from the previous frame.
uniform sampler2D ScatterSampler;
uniform sampler2D PreviousScatterSampler;

layout(std140) uniform VectoriusMiddle {
    // Clip space of one frame -> clip space of the other.
    mat4 CurrentToPrevious;
    mat4 PreviousToCurrent;
    // xy: render size, zw: screen size
    vec4 Sizes;
    // xy: how far this frame was moved, in render pixels, z: NDC depth is 0..1
    vec4 Frame;
    // z: interpolation factor in (0, 1)
    vec4 Farther;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 result;

vec4 motionAt(sampler2D motion, vec2 uv) {
    return texelFetch(motion, clamp(ivec2(floor(uv * Sizes.zw)), ivec2(0), ivec2(Sizes.zw) - 1), 0);
}

bool outside(vec2 uv) {
    return any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)));
}

vec2 prevMotionAt(vec4 prev, vec2 uv) {
    if (prev.a > 0.5) {
        vec4 nowClip = PreviousToCurrent * vec4(uv * 2.0 - 1.0, Frame.z > 0.5 ? prev.z : prev.z * 2.0 - 1.0, 1.0);
        return nowClip.w > 0.0 ? uv - (nowClip.xy / nowClip.w * 0.5 + 0.5) : vec2(9.0);
    }
    return prev.xy;
}

// Fast gamma-2.0 linear light: exact inverse with sqrt() and 1 multiply per texel instead of pow().
vec3 toLight(vec3 c) {
    return c * c;
}

// 12-tap Catmull-Rom directly in linear light (raw texelFetch avoids hardware sRGB pre-filtering).
vec3 sharpLinear(sampler2D picture, vec2 uv) {
    ivec2 last = ivec2(Sizes.zw) - 1;
    vec2 pos = uv * Sizes.zw - 0.5;
    ivec2 base = ivec2(floor(pos));
    vec2 f = pos - vec2(base);
    if (max(f.x, f.y) < 1e-3) {
        return toLight(texelFetch(picture, clamp(base, ivec2(0), last), 0).rgb);
    }
    vec2 w0 = f * (-0.5 + f * (1.0 - 0.5 * f));
    vec2 w1 = 1.0 + f * f * (-2.5 + 1.5 * f);
    vec2 w2 = f * (0.5 + f * (2.0 - 1.5 * f));
    vec2 w3 = f * f * (-0.5 + 0.5 * f);

    int x0 = clamp(base.x - 1, 0, last.x);
    int x1 = clamp(base.x,     0, last.x);
    int x2 = clamp(base.x + 1, 0, last.x);
    int x3 = clamp(base.x + 2, 0, last.x);
    int y0 = clamp(base.y - 1, 0, last.y);
    int y1 = clamp(base.y,     0, last.y);
    int y2 = clamp(base.y + 1, 0, last.y);
    int y3 = clamp(base.y + 2, 0, last.y);

    // 4x4 minus the four outer corners (weight sum is renormalized).
    vec3 r0 = toLight(texelFetch(picture, ivec2(x1, y0), 0).rgb) * w1.x
            + toLight(texelFetch(picture, ivec2(x2, y0), 0).rgb) * w2.x;
    vec3 r1 = toLight(texelFetch(picture, ivec2(x0, y1), 0).rgb) * w0.x
            + toLight(texelFetch(picture, ivec2(x1, y1), 0).rgb) * w1.x
            + toLight(texelFetch(picture, ivec2(x2, y1), 0).rgb) * w2.x
            + toLight(texelFetch(picture, ivec2(x3, y1), 0).rgb) * w3.x;
    vec3 r2 = toLight(texelFetch(picture, ivec2(x0, y2), 0).rgb) * w0.x
            + toLight(texelFetch(picture, ivec2(x1, y2), 0).rgb) * w1.x
            + toLight(texelFetch(picture, ivec2(x2, y2), 0).rgb) * w2.x
            + toLight(texelFetch(picture, ivec2(x3, y2), 0).rgb) * w3.x;
    vec3 r3 = toLight(texelFetch(picture, ivec2(x1, y3), 0).rgb) * w1.x
            + toLight(texelFetch(picture, ivec2(x2, y3), 0).rgb) * w2.x;

    float weightSum = 1.0 - (w0.x + w3.x) * (w0.y + w3.y);
    vec3 sum = (r0 * w0.y + r1 * w1.y + r2 * w2.y + r3 * w3.y) / weightSum;
    return clamp(sum, 0.0, 1.0);
}

void tryCurrent(vec2 cand, float tNow, inout vec4 found) {
    vec2 u1 = texCoord - cand * tNow;
    vec4 h1 = motionAt(MotionSampler, u1);
    vec2 u2 = texCoord - h1.xy * tNow;
    vec4 h2 = motionAt(MotionSampler, u2);
    vec2 u3 = texCoord - h2.xy * tNow;
    if (outside(u3)) {
        return;
    }
    vec4 h3 = motionAt(MotionSampler, u3);
    vec2 miss = abs(h3.xy - h2.xy) * tNow * Sizes.zw;
    if (max(miss.x, miss.y) < 0.75 && h3.z > found.z) {
        found = h3;
    }
}

void tryPrevious(vec2 cand, float tBefore, inout vec3 covered) {
    vec2 u1 = texCoord + cand * tBefore;
    vec4 p1 = motionAt(PreviousMotionSampler, u1);
    vec2 v1 = prevMotionAt(p1, u1);
    vec2 u2 = texCoord + v1 * tBefore;
    if (outside(u2)) {
        return;
    }
    vec4 p2 = motionAt(PreviousMotionSampler, u2);
    vec2 v2 = prevMotionAt(p2, u2);
    vec2 miss = abs(v2 - v1) * tBefore * Sizes.zw;
    if (max(miss.x, miss.y) < 0.75 && p2.z < covered.z) {
        covered = vec3(v2, p2.z);
    }
}

void main() {
    float tBefore = Farther.z;
    float tNow = 1.0 - tBefore;
    ivec2 cells = textureSize(ScatterSampler, 0);
    ivec2 cell = ivec2(gl_FragCoord.xy) / 2;

    // Nearest surface from this frame that actually passes through this pixel.
    vec4 found = vec4(0.0, 0.0, -1.0, 0.0);
    vec2 tried = vec2(99.0);

    // Check center cell first so uniform regions populate found immediately and prune neighbors.
    vec4 center = texelFetch(ScatterSampler, clamp(cell, ivec2(0), cells - 1), 0);
    if (center.a > 0.5) {
        tried = center.xy;
        tryCurrent(center.xy, tNow, found);
    }
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            if (x == 0 && y == 0) {
                continue;
            }
            ivec2 at = clamp(cell + ivec2(x, y), ivec2(0), cells - 1);
            vec4 candidate = texelFetch(ScatterSampler, at, 0);
            if (candidate.a > 0.5 && candidate.z > found.z && any(greaterThan(abs(candidate.xy - tried) * Sizes.zw, vec2(0.05)))) {
                tried = candidate.xy;
                tryCurrent(candidate.xy, tNow, found);
            }
        }
    }

    float now = tBefore;
    float before = tNow;
    vec2 motion;
    if (found.z >= 0.0) {
        motion = found.xy;
        vec2 nowUv = texCoord - motion * tNow;
        vec2 beforeUv = texCoord + motion * tBefore;
        if (!outside(beforeUv)) {
            vec4 then = CurrentToPrevious * vec4(nowUv * 2.0 - 1.0, Frame.z > 0.5 ? found.z : found.z * 2.0 - 1.0, 1.0);
            float expected = then.w > 0.0 ? then.z / then.w : 1.0;
            expected = Frame.z > 0.5 ? expected : expected * 0.5 + 0.5;
            vec4 prev = motionAt(PreviousMotionSampler, beforeUv);
            if (prev.z > max(expected, found.z) * 1.1 + 1e-6) {
                vec2 prevMotion = prevMotionAt(prev, beforeUv);
                if (length((prevMotion - motion) * Sizes.zw) > 0.5) {
                    before = 0.0;
                }
            }
        }
    } else {
        // Only read PreviousScatterSampler when nothing in this frame matched (~1% of pixels).
        vec3 covered = vec3(0.0, 0.0, 9.0);
        vec3 fallbackCovered = vec3(0.0, 0.0, 9.0);
        vec2 triedPrev = vec2(99.0);
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                ivec2 at = clamp(cell + ivec2(x, y), ivec2(0), cells - 1);
                vec4 hidden = texelFetch(PreviousScatterSampler, at, 0);
                if (hidden.a > 0.5) {
                    if (hidden.z < fallbackCovered.z) {
                        fallbackCovered = hidden.xyz;
                    }
                    if (hidden.z < covered.z && any(greaterThan(abs(hidden.xy - triedPrev) * Sizes.zw, vec2(0.05)))) {
                        triedPrev = hidden.xy;
                        tryPrevious(hidden.xy, tBefore, covered);
                    }
                }
            }
        }
        if (covered.z < 9.0) {
            motion = covered.xy;
            now = 0.0;
        } else if (fallbackCovered.z < 9.0) {
            motion = fallbackCovered.xy;
            now = 0.0;
        } else {
            motion = motionAt(MotionSampler, texCoord).xy;
        }
    }

    vec2 nowUv = texCoord - motion * tNow;
    vec2 beforeUv = texCoord + motion * tBefore;
    if (outside(beforeUv)) {
        before = 0.0;
        now = 1.0;
    } else if (outside(nowUv)) {
        now = 0.0;
        before = 1.0;
    }

    vec3 linear;
    if (now > 0.0 && before > 0.0) {
        linear = (sharpLinear(ColorSampler, nowUv) * now + sharpLinear(PreviousColorSampler, beforeUv) * before) / (now + before);
    } else if (now > 0.0) {
        linear = sharpLinear(ColorSampler, nowUv);
    } else {
        linear = sharpLinear(PreviousColorSampler, beforeUv);
    }
    result = vec4(sqrt(max(linear, 0.0)), 1.0);
}
