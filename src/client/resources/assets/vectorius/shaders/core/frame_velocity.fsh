#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// The vectors of frame_motion on their own, as the makers of cards want them.

uniform sampler2D MotionSampler;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec2 velocity;

void main() {
    velocity = texelFetch(MotionSampler, ivec2(gl_FragCoord.xy), 0).rg;
}
