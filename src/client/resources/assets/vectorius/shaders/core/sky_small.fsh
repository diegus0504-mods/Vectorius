#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// The brightness of the sky, four times smaller: packs hide few samples behind patterns that change or stay in place.
// x: brightness, y: 1 where there is nothing but sky

uniform sampler2D DepthSampler;
uniform sampler2D ColorSampler;

layout(location = 0) out vec2 small;

void main() {
    ivec2 last = textureSize(ColorSampler, 0) - 1;
    float sum = 0.0;
    float sky = 1.0;
    for (int i = 0; i < 16; i++) {
        ivec2 at = min(ivec2(gl_FragCoord.xy) * 4 + ivec2(i % 4, i / 4), last);
        sum += dot(texelFetch(ColorSampler, at, 0).rgb, vec3(0.25, 0.5, 0.25));
        sky = texelFetch(DepthSampler, at, 0).r == 0.0 ? sky : 0.0;
    }
    small = vec2(sum / 16.0, sky);
}
