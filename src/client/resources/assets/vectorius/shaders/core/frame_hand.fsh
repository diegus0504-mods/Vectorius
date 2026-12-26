#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Makes the hand one pixel wider: the pixels around it have some of its color, so they have to go with it.

uniform sampler2D MotionSampler;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 result;

void main() {
    ivec2 last = textureSize(MotionSampler, 0) - 1;
    ivec2 base = ivec2(gl_FragCoord.xy);
    result = texelFetch(MotionSampler, base, 0);
    for (int i = 0; i < 9 && result.z < 1.0; i++) {
        vec4 near = texelFetch(MotionSampler, clamp(base + ivec2(i % 3, i / 3) - 1, ivec2(0), last), 0);
        if (near.z >= 1.0) {
            result = near;
        }
    }
}
