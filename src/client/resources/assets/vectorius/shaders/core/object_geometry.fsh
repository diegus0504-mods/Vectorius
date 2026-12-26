#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Test only. Keep the nearest quad even where the level discarded its fragment.
uniform sampler2D FrontSampler;

layout(location = 0) in vec4 previousClip;
layout(location = 0) out float depth;

void main() {
    // Zero on the first pass. On the second, peel away the nearest surface.
    float front = texelFetch(FrontSampler, ivec2(gl_FragCoord.xy), 0).r;
    if (front > 0.0 && gl_FragCoord.z >= front) {
        discard;
    }
    depth = gl_FragCoord.z;
}
