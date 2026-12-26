#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// The depth of the level at the size of the screen, for whatever still wants it after upscaling.

uniform sampler2D DepthSampler;

layout(location = 0) in vec2 texCoord;

void main() {
    gl_FragDepth = texture(DepthSampler, texCoord).r;
}
