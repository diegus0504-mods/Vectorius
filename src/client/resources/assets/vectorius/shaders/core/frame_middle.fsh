#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// The picture halfway between two frames.

uniform sampler2D ColorSampler;
uniform sampler2D PreviousColorSampler;
// rg: previousUv - currentUv, b: depth, a: 1 where only the camera moved
uniform sampler2D MotionSampler;
uniform sampler2D PreviousMotionSampler;
// Half the size. Where each frame says things are halfway. rg: as above, b: depth, a: 1 where there is something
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
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 result;

vec4 motionAt(sampler2D motion, vec2 uv) {
    return texelFetch(motion, clamp(ivec2(floor(uv * Sizes.zw)), ivec2(0), ivec2(Sizes.zw) - 1), 0);
}

bool outside(vec2 uv) {
    return any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)));
}

// Catmull-Rom in nine reads: plain interpolation would show every second frame softer than the others.
vec3 sharp(sampler2D picture, vec2 uv) {
    vec2 size = Sizes.zw;
    vec2 position = uv * size;
    vec2 center = floor(position - 0.5) + 0.5;
    vec2 f = position - center;
    vec2 w0 = f * (-0.5 + f * (1.0 - 0.5 * f));
    vec2 w1 = 1.0 + f * f * (-2.5 + 1.5 * f);
    vec2 w2 = f * (0.5 + f * (2.0 - 1.5 * f));
    vec2 w3 = f * f * (-0.5 + 0.5 * f);
    vec2 w12 = w1 + w2;
    vec2 p0 = (center - 1.0) / size;
    vec2 p3 = (center + 2.0) / size;
    vec2 p12 = (center + w2 / w12) / size;
    vec3 sum = textureLod(picture, vec2(p0.x, p0.y), 0.0).rgb * w0.x * w0.y;
    sum += textureLod(picture, vec2(p12.x, p0.y), 0.0).rgb * w12.x * w0.y;
    sum += textureLod(picture, vec2(p3.x, p0.y), 0.0).rgb * w3.x * w0.y;
    sum += textureLod(picture, vec2(p0.x, p12.y), 0.0).rgb * w0.x * w12.y;
    sum += textureLod(picture, vec2(p12.x, p12.y), 0.0).rgb * w12.x * w12.y;
    sum += textureLod(picture, vec2(p3.x, p12.y), 0.0).rgb * w3.x * w12.y;
    sum += textureLod(picture, vec2(p0.x, p3.y), 0.0).rgb * w0.x * w3.y;
    sum += textureLod(picture, vec2(p12.x, p3.y), 0.0).rgb * w12.x * w3.y;
    sum += textureLod(picture, vec2(p3.x, p3.y), 0.0).rgb * w3.x * w3.y;
    return clamp(sum, 0.0, 1.0);
}

void main() {
    ivec2 cells = textureSize(ScatterSampler, 0);
    ivec2 cell = ivec2(gl_FragCoord.xy) / 2;

    // What is seen in this frame: the nearest thing that really passes through here.
    vec3 found = vec3(0.0, 0.0, -1.0);
    vec2 tried = vec2(99.0);
    // Something hidden in this frame: the furthest, as it is what a nearer thing is about to cover.
    vec3 covered = vec3(0.0, 0.0, 9.0);
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            ivec2 at = clamp(cell + ivec2(x, y), ivec2(0), cells - 1);
            vec4 candidate = texelFetch(ScatterSampler, at, 0);
            if (candidate.a > 0.5 && candidate.z > found.z && any(greaterThan(abs(candidate.xy - tried) * Sizes.zw, vec2(0.05)))) {
                tried = candidate.xy;
                vec4 here = motionAt(MotionSampler, texCoord - candidate.xy * 0.5);
                here = motionAt(MotionSampler, texCoord - here.xy * 0.5);
                vec4 again = motionAt(MotionSampler, texCoord - here.xy * 0.5);
                vec2 miss = abs(again.xy - here.xy) * 0.5 * Sizes.zw;
                if (max(miss.x, miss.y) < 0.75 && again.z > found.z) {
                    found = again.xyz;
                }
            }
            vec4 hidden = texelFetch(PreviousScatterSampler, at, 0);
            if (hidden.a > 0.5 && hidden.z < covered.z) {
                covered = hidden.xyz;
            }
        }
    }

    float now = 1.0;
    float before = 1.0;
    vec2 motion;
    if (found.z >= 0.0) {
        motion = found.xy;
        // It may have been behind something, or not on the screen.
        vec2 uv = texCoord - motion * 0.5;
        vec4 then = CurrentToPrevious * vec4(uv * 2.0 - 1.0, Frame.z > 0.5 ? found.z : found.z * 2.0 - 1.0, 1.0);
        float expected = then.w > 0.0 ? then.z / then.w : 1.0;
        expected = Frame.z > 0.5 ? expected : expected * 0.5 + 0.5;
        float there = motionAt(PreviousMotionSampler, texCoord + motion * 0.5).z;
        before = there > max(expected, found.z) * 1.1 + 1e-6 ? 0.0 : 1.0;
    } else if (covered.z < 9.0) {
        motion = covered.xy;
        now = 0.0;
    } else {
        motion = motionAt(MotionSampler, texCoord).xy;
    }
    vec2 nowUv = texCoord - motion * 0.5;
    vec2 beforeUv = texCoord + motion * 0.5;
    if (outside(beforeUv)) {
        before = 0.0;
        now = 1.0;
    } else if (outside(nowUv)) {
        now = 0.0;
        before = 1.0;
    }
    vec3 color = vec3(0.0);
    if (now > 0.0) {
        color += sharp(ColorSampler, nowUv) * now;
    }
    if (before > 0.0) {
        color += sharp(PreviousColorSampler, beforeUv) * before;
    }
    result = vec4(color / (now + before), 1.0);
}
