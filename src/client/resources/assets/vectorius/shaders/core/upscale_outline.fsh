#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// The outline of glowing mobs goes over the finished picture, back where it was before this frame was moved.

uniform sampler2D OutlineSampler;

layout(std140) uniform VectoriusOutline {
    // xy: size of the outline, zw: how far this frame was moved, in its pixels
    vec4 Frame;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    vec2 position = texCoord * Frame.xy + Frame.zw - 0.5;
    ivec2 base = ivec2(floor(position));
    vec2 f = position - vec2(base);
    vec4 sum = vec4(0.0);
    for (int i = 0; i < 4; i++) {
        ivec2 corner = ivec2(i & 1, i >> 1);
        vec4 color = texelFetch(OutlineSampler, clamp(base + corner, ivec2(0), ivec2(Frame.xy) - 1), 0);
        vec2 side = mix(1.0 - f, f, vec2(corner));
        // What is transparent has no color to mix in.
        sum += vec4(color.rgb * color.a, color.a) * side.x * side.y;
    }
    fragColor = vec4(sum.rgb / max(sum.a, 1e-4), sum.a);
}
