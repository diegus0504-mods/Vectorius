#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Test only. Remembers a depth texture that may not allow being copied, like the ones of Iris.

uniform sampler2D DepthSampler;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out float depth;

void main() {
    depth = texelFetch(DepthSampler, ivec2(gl_FragCoord.xy), 0).r;
}
