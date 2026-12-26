#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Marks where something new, or with a new picture, is or could be: its transparent parts count too,
// because they may not have been transparent a frame ago.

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
    // y: 1 to compare the whole picture with the last frame, not only where something is known to change
    vec4 Tolerance;
};

layout(location = 0) in vec4 previousClip;
layout(location = 0) out vec4 changed;

void main() {
    float depth = texelFetch(DepthSampler, ivec2(gl_FragCoord.xy), 0).r;
    if (gl_FragCoord.z < depth * (1.0 - Tolerance.x) - fwidth(gl_FragCoord.z)) {
        discard;
    }
    changed = vec4(1.0);
}
