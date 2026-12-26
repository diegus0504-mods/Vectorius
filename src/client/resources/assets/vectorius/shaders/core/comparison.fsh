#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// The right half of the screen as it was drawn, back where it was before this frame was moved, with a line in the middle.

uniform sampler2D ColorSampler;

layout(std140) uniform VectoriusComparison {
    // xy: how far this frame was moved, z: one pixel of the screen
    vec4 Frame;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    if (abs(texCoord.x - 0.5) < Frame.z) {
        fragColor = vec4(1.0);
        return;
    }
    fragColor = vec4(texture(ColorSampler, texCoord + Frame.xy).rgb, texCoord.x > 0.5 ? 1.0 : 0.0);
}
