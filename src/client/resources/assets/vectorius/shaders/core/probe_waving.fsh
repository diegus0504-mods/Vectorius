#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Test only. Terrain leaves the texel of the atlas it shows in the marks. The same spot of the same blade of grass has the same one in every frame.
// r: bits, 1 = vector right, 2 = right without the waving, 4 = right with the vector pushed 2 px off,
//    8 = hidden before, 16 = what shows of it is less than two pixels wide, so the last frame may have missed it
// g: speed of the waving in pixels, a: 1 when the position can be checked, 2 when it is translucent

uniform sampler2D VelocitySampler;
uniform sampler2D DepthSampler;
uniform sampler2D TranslucentMotionSampler;
uniform sampler2D OpaqueMotionSampler;
uniform sampler2D TranslucentMarksSampler;
uniform sampler2D OpaqueMarksSampler;
uniform sampler2D PreviousTranslucentMotionSampler;
uniform sampler2D PreviousOpaqueMotionSampler;
uniform sampler2D PreviousTranslucentMarksSampler;
uniform sampler2D PreviousOpaqueMarksSampler;
// The change of the marks, xy: per pixel to the right, zw: per pixel up.
uniform sampler2D TranslucentSlopesSampler;
uniform sampler2D OpaqueSlopesSampler;
uniform sampler2D PreviousTranslucentSlopesSampler;
uniform sampler2D PreviousOpaqueSlopesSampler;

layout(std140) uniform VectoriusFrame {
    // Clip space of this frame -> clip space of the previous frame.
    mat4 CurrentToPreviousClip;
    // Camera relative position -> clip space, for each frame's own camera.
    mat4 CurrentViewProjection;
    mat4 PreviousViewProjection;
    // x: NDC depth is 0..1, y: history is valid, zw: render size in pixels
    vec4 Params;
    // zw: NDC depth -> one over the distance
    vec4 Tolerance;
    // xy: from where something was on the last screen to where the last picture shows it
    vec4 Jitter;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 result;

// x: found where it should be, y: no, and something nearer was there
bvec2 check(bool translucent, vec2 uv, vec2 here, vec4 slope, float distance) {
    vec2 position = (uv + Jitter.xy) * Params.zw;
    ivec2 base = ivec2(floor(position));
    ivec2 last = ivec2(Params.zw) - 1;
    vec2 pixelSize = abs(slope.xy) + abs(slope.zw);
    // Half a pixel to each side.
    vec2 allowed = pixelSize * 0.5 + 0.01;
    bool found = false;
    bool hidden = false;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            ivec2 at = clamp(base + ivec2(x, y), ivec2(0), last);
            vec4 mark = translucent ? texelFetch(PreviousTranslucentMarksSampler, at, 0) : texelFetch(PreviousOpaqueMarksSampler, at, 0);
            float opaque = texelFetch(PreviousOpaqueMotionSampler, at, 0).z;
            float water = texelFetch(PreviousTranslucentMotionSampler, at, 0).z;
            float own = translucent ? water : opaque;
            vec2 offset = vec2(at) + 0.5 - position;
            vec4 slopeThen = translucent ? texelFetch(PreviousTranslucentSlopesSampler, at, 0) : texelFetch(PreviousOpaqueSlopesSampler, at, 0);
            vec2 miss = abs(mark.xy - here - slope.xy * offset.x - slope.zw * offset.y);
            bool same = mark.z > 0.0 && all(lessThanEqual(miss, allowed)) && abs(own - distance) < distance * 0.02;
            found = found || same;
            float front = min(opaque > 0.0 ? opaque : 1e9, water > 0.0 ? water : 1e9);
            // The surface itself, further along, does not hide anything. Plants are two crossed planes, and leaves
            // that touch have two faces in the same place, with the same picture but mirrored: those do.
            bool itself = front == own && length(slopeThen - slope) < length(slope) * 0.5 && all(lessThanEqual(abs(mark.xy - here), pixelSize * 6.0 + 0.1));
            hidden = hidden || !itself && front < distance * 1.0005;
        }
    }
    return bvec2(found, hidden && !found);
}

bool goesOn(bool translucent, ivec2 pixel, ivec2 offset, vec2 here, vec4 slope) {
    ivec2 at = clamp(pixel + offset, ivec2(0), ivec2(Params.zw) - 1);
    vec4 mark = translucent ? texelFetch(TranslucentMarksSampler, at, 0) : texelFetch(OpaqueMarksSampler, at, 0);
    vec2 expected = here + slope.xy * float(offset.x) + slope.zw * float(offset.y);
    return mark.z > 0.0 && all(lessThanEqual(abs(mark.xy - expected), (abs(slope.xy) + abs(slope.zw)) * 0.5 + 0.01));
}

// Only a piece that holds a square of two by two pixels is sure to have had one of its points drawn before.
bool thin(bool translucent, ivec2 pixel, vec2 here, vec4 slope) {
    for (int i = 0; i < 4; i++) {
        ivec2 side = ivec2(i & 1, i >> 1) * 2 - 1;
        if (goesOn(translucent, pixel, ivec2(side.x, 0), here, slope) && goesOn(translucent, pixel, ivec2(0, side.y), here, slope)
            && goesOn(translucent, pixel, side, here, slope)) {
            return false;
        }
    }
    return true;
}

void main() {
    result = vec4(0.0);
    ivec2 pixel = ivec2(texCoord * Params.zw);
    vec2 uv = (vec2(pixel) + 0.5) / Params.zw;
    float depth = texelFetch(DepthSampler, pixel, 0).r;
    float ndcDepth = Params.x > 0.5 ? depth : depth * 2.0 - 1.0;
    float distance = 1.0 / (Tolerance.z * ndcDepth + Tolerance.w);
    vec4 motion = texelFetch(TranslucentMotionSampler, pixel, 0);
    vec4 mark = texelFetch(TranslucentMarksSampler, pixel, 0);
    bool translucent = abs(motion.z - distance) <= distance * 0.005;
    if (!translucent) {
        motion = texelFetch(OpaqueMotionSampler, pixel, 0);
        mark = texelFetch(OpaqueMarksSampler, pixel, 0);
    }
    if (Params.y < 0.5 || mark.z <= 0.0 || abs(motion.z - distance) > distance * 0.005) {
        return;
    }
    vec4 slope = translucent ? texelFetch(TranslucentSlopesSampler, pixel, 0) : texelFetch(OpaqueSlopesSampler, pixel, 0);
    float moved = distance * (motion.w > 4.0 ? 1.0 : 1.0 + motion.w);
    vec4 exact = CurrentToPreviousClip * vec4((uv + motion.xy) * 2.0 - 1.0, (1.0 / moved - Tolerance.w) / Tolerance.z, 1.0);
    vec4 still = CurrentToPreviousClip * vec4(uv * 2.0 - 1.0, ndcDepth, 1.0);
    vec2 before = uv + texelFetch(VelocitySampler, pixel, 0).rg;
    vec2 margin = 2.0 / Params.zw;
    if (any(lessThan(before, margin)) || any(greaterThan(before, 1.0 - margin))) {
        return;
    }
    // One over w is what shrinks with distance here: the input was already divided.
    float then = exact.w * moved;
    bvec2 followed = check(translucent, before, mark.xy, slope, then);
    bvec2 ignored = check(translucent, still.xy / still.w * 0.5 + 0.5, mark.xy, slope, then);
    bvec2 pushed = check(translucent, before + 2.0 / Params.zw, mark.xy, slope, then);
    bool fine = !followed.x && !followed.y && thin(translucent, pixel, mark.xy, slope);
    int bits = (followed.x ? 1 : 0) + (ignored.x ? 2 : 0) + (pushed.x ? 4 : 0) + (followed.y ? 8 : 0) + (fine ? 16 : 0);
    result = vec4(float(bits), length(motion.xy * Params.zw), 0.0, translucent ? 2.0 : 1.0);
}
