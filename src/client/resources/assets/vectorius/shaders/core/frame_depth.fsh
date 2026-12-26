#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// The depth of frame_motion on its own, as the makers of cards want it.

uniform sampler2D MotionSampler;

layout(std140) uniform VectoriusMiddle {
    mat4 CurrentToPrevious;
    mat4 PreviousToCurrent;
    vec4 Sizes;
    vec4 Frame;
    // xy: what turns the depth of the level into one that reaches the terrain behind it
    vec4 Farther;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out float depth;

void main() {
    depth = texelFetch(MotionSampler, ivec2(gl_FragCoord.xy), 0).b;
    // Exactly zero is the sky.
    if (depth != 0.0) {
        depth = clamp(depth * Farther.x + Farther.y, 0.0, 1.0);
    }
}
