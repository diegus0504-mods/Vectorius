#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Velocity of everything that does not move by itself, rebuilt from depth, plus the waving of the shader pack.
// Output: previousUv - currentUv.

uniform sampler2D DepthSampler;
// Depth right before and right after the hand; the same texture twice when the hand is not in there.
uniform sampler2D BeforeHandSampler;
uniform sampler2D AfterHandSampler;
// xy: how far away on screen the pack had it a frame ago, z: distance of what was drawn there,
// w: how much further away it was, relative to that. More than four is rain on top.
uniform sampler2D TranslucentMotionSampler;
uniform sampler2D OpaqueMotionSampler;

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
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec2 velocity;

// Where this was on the screen of the last frame's camera right before the pack moved it.
vec3 waving(float ndcDepth) {
    float distance = 1.0 / (Tolerance.z * ndcDepth + Tolerance.w);
    vec4 moved = textureLod(TranslucentMotionSampler, texCoord, 0.0);
    // Something else may have been drawn in front since.
    if (abs(moved.z - distance) > distance * 0.005) {
        moved = textureLod(OpaqueMotionSampler, texCoord, 0.0);
    }
    vec3 here = vec3(texCoord * 2.0 - 1.0, ndcDepth);
    if (abs(moved.z - distance) > distance * 0.005) {
        return here;
    }
    float before = distance * (moved.w > 4.0 ? 1.0 : 1.0 + moved.w);
    return vec3(here.xy + moved.xy * 2.0, moved.w == 0.0 ? ndcDepth : (1.0 / before - Tolerance.w) / Tolerance.z);
}

void main() {
    velocity = vec2(0.0);
    if (Params.y < 0.5) {
        return;
    }

    ivec2 pixel = ivec2(gl_FragCoord.xy);
    // The hand travels with the camera, so on screen it stays where it was.
    if (texelFetch(BeforeHandSampler, pixel, 0).r != texelFetch(AfterHandSampler, pixel, 0).r) {
        return;
    }

    float depth = texelFetch(DepthSampler, pixel, 0).r;
    float ndcDepth = Params.x > 0.5 ? depth : depth * 2.0 - 1.0;
    vec4 previous = CurrentToPreviousClip * vec4(waving(ndcDepth), 1.0);

    // Behind the previous camera: there is no previous pixel to point at.
    if (previous.w > 0.0) {
        velocity = previous.xy / previous.w * 0.5 + 0.5 - texCoord;
    }
}
