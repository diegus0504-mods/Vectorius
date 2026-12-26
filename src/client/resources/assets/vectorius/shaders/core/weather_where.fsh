#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Where the shader pack drew rain or snow.

uniform sampler2D MotionSampler;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 coverage;

void main() {
    coverage = vec4(step(4.0, textureLod(MotionSampler, texCoord, 0.0).a));
}
