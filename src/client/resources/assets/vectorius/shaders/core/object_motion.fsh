#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// The hand, for the picture between two frames. It is always in front of everything.

uniform sampler2D DepthSampler;

layout(std140) uniform VectoriusFrame {
    // Clip space of this frame -> clip space of the previous frame.
    mat4 CurrentToPreviousClip;
    // Camera relative position -> clip space, for each frame's own camera.
    mat4 CurrentViewProjection;
    mat4 PreviousViewProjection;
    // x: NDC depth is 0..1, y: history is valid, zw: render size in pixels
    vec4 Params;
    // x: how far from the visible depth, relative to it, geometry still counts as visible
    vec4 Tolerance;
};

layout(location = 0) in vec4 previousClip;
layout(location = 0) out vec4 motion;

bool visible() {
    float depth = texelFetch(DepthSampler, ivec2(gl_FragCoord.xy), 0).r;
    float margin = depth * Tolerance.x + fwidth(gl_FragCoord.z);
    float miss = abs(gl_FragCoord.z - depth);
    gl_FragDepth = 1.0 - miss / max(margin, 1e-12);
    return miss <= margin;
}

void main() {
    if (previousClip.w <= 0.0 || !visible()) {
        discard;
    }
    motion = vec4(previousClip.xy / previousClip.w * 0.5 + 0.5 - gl_FragCoord.xy / Params.zw, 1.0, 0.0);
}
