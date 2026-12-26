#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Test only. Each output pixel checks one screen position against the real previous depth.
// r: bits, 1 = vector right, 2 = right without vector, 4 = right with the vector pushed 2 px off,
//    8 = the vector lands on something nearer, 16 = same for the pushed vector, 32 = matched only the unmasked geometry
// g: speed in pixels, b: 1 for the hand, 2 for moving objects, 3 for new ones, a: 1 when the position can be checked, 2 when Distant Horizons drew it

uniform sampler2D VelocitySampler;
uniform sampler2D DepthSampler;
// Without what Distant Horizons drew around it.
uniform sampler2D LevelDepthSampler;
uniform sampler2D PreviousDepthSampler;
uniform sampler2D FrontSampler;
uniform sampler2D BackSampler;
// Written by moving objects from their own history, 0 elsewhere, -1 for objects without a past.
uniform sampler2D ObjectDepthSampler;

layout(std140) uniform VectoriusFrame {
    // Clip space of this frame -> clip space of the previous frame.
    mat4 CurrentToPreviousClip;
    // Camera relative position -> clip space, for each frame's own camera.
    mat4 CurrentViewProjection;
    mat4 PreviousViewProjection;
    // x: NDC depth is 0..1, y: history is valid, zw: render size in pixels
    vec4 Params;
    // x: how far from the visible depth, relative to it, geometry still counts as visible
    // zw: NDC depth -> one over the distance
    vec4 Tolerance;
    // xy: from where something was on the last screen to where the last picture shows it
    vec4 Jitter;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 result;

const float TOLERANCE = 0.005;

vec4 neighbors(sampler2D depths, vec2 uv) {
    ivec2 last = ivec2(Params.zw) - 1;
    ivec2 base = ivec2(floor(uv * Params.zw - 0.5));
    return vec4(
        texelFetch(depths, clamp(base, ivec2(0), last), 0).r,
        texelFetch(depths, clamp(base + ivec2(1, 0), ivec2(0), last), 0).r,
        texelFetch(depths, clamp(base + ivec2(0, 1), ivec2(0), last), 0).r,
        texelFetch(depths, clamp(base + ivec2(1, 1), ivec2(0), last), 0).r);
}

// One over the distance: far terrain can be behind the far plane, where depth goes below zero. The sky is at zero.
vec4 closeness(vec4 depths) {
    vec4 ndc = Params.x > 0.5 ? depths : depths * 2.0 - 1.0;
    return (ndc * Tolerance.z + Tolerance.w) * vec4(notEqual(depths, vec4(0.0)));
}

// z/w is linear across a surface on screen, so the depth lies between the four texels around it.
// x: right, y: hidden by something nearer, z: verified against geometry alone.
ivec3 check(vec2 uv, float expected, bool object, vec2 projected, vec2 rounding) {
    vec4 depths = neighbors(PreviousDepthSampler, uv + Jitter.xy);
    vec4 close = closeness(depths);
    float low = min(min(close.x, close.y), min(close.z, close.w));
    float high = max(max(close.x, close.y), max(close.z, close.w));
    float here = closeness(vec4(expected)).x;
    bool nearer = low > here * (1.0 + TOLERANCE);
    bool farther = high < here * (1.0 - TOLERANCE);

    // A shader may have discarded the fragment, leaving only background. Require both the
    // projected position (within RG16F rounding) and a close match to a real, unmasked
    // quad depth recorded last frame. Never interpolate across a depth discontinuity.
    if (object && farther && all(lessThanEqual(abs(uv - projected), rounding))) {
        vec4 front = abs(neighbors(FrontSampler, uv + Jitter.xy) - expected);
        vec4 back = abs(neighbors(BackSampler, uv + Jitter.xy) - expected);
        if (any(lessThanEqual(min(front, back), vec4(expected * 1e-4)))) {
            return ivec3(1, 0, 1);
        }
    }
    return ivec3(!nearer && !farther ? 1 : 0, nearer ? 1 : 0, 0);
}

void main() {
    ivec2 pixel = ivec2(texCoord * Params.zw);
    vec2 uv = (vec2(pixel) + 0.5) / Params.zw;
    float depth = texelFetch(DepthSampler, pixel, 0).r;
    vec2 velocity = texelFetch(VelocitySampler, pixel, 0).rg;
    vec2 previousUv = uv + velocity;

    // On the very border one of the texels around it is missing.
    vec2 shown = previousUv + Jitter.xy;
    vec2 edge = 0.499 / Params.zw;

    result = vec4(0.0);
    if (Params.y < 0.5 || depth == 0.0 || any(lessThan(shown, edge)) || any(greaterThan(shown, 1.0 - edge))) {
        return;
    }

    float ndcDepth = Params.x > 0.5 ? depth : depth * 2.0 - 1.0;
    vec4 previous = CurrentToPreviousClip * vec4(uv * 2.0 - 1.0, ndcDepth, 1.0);
    float expected = previous.z / previous.w;
    expected = Params.x > 0.5 ? expected : expected * 0.5 + 0.5;
    vec2 cameraVelocity = previous.xy / previous.w * 0.5 + 0.5 - uv;

    // Exactly zero while the scenery moves: that is how the hand is written.
    vec4 surface = texelFetch(ObjectDepthSampler, pixel, 0);
    float objectDepth = surface.r;
    bool object = objectDepth != 0.0;
    if (object) {
        expected = objectDepth;
    }
    bool hand = !object && velocity == vec2(0.0) && length(cameraVelocity * Params.zw) > 0.01;
    if (hand) {
        expected = depth;
    }

    if (objectDepth <= -0.5) {
        result = vec4(0.0, 0.0, 3.0, 1.0);
        return;
    }

    vec2 rounding = abs(surface.zw - uv) * 0.001 + 1e-6;
    ivec3 followed = check(previousUv, expected, object, surface.zw, rounding);
    ivec3 ignored = check(uv, expected, object, surface.zw, rounding);
    ivec3 pushed = check(previousUv + 2.0 / Params.zw, expected, object, surface.zw, rounding);
    int bits = followed.x + ignored.x * 2 + pushed.x * 4 + followed.y * 8 + pushed.y * 16 + followed.z * 32;
    result = vec4(float(bits), length(velocity * Params.zw), object ? 2.0 : hand ? 1.0 : 0.0,
        depth != texelFetch(LevelDepthSampler, pixel, 0).r ? 2.0 : 1.0);
}
