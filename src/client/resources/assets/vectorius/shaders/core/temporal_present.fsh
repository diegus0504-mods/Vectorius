#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// The finished picture of temporal_upscale as the screen wants to be told, with the same curve.

uniform sampler2D ColorSampler;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

vec3 toLight(vec3 c) {
    return c * (c * (c * 0.435 + 0.5266) + 0.0384);
}

// The real curve and two steps of Newton: the picture goes back and forth every frame, so this has to be exact.
vec3 toScreen(vec3 light) {
    vec3 c = max(1.055 * pow(max(light, 1e-6), vec3(1.0 / 2.4)) - 0.055, 0.0);
    c = max(c - (toLight(c) - light) / (c * (c * 1.305 + 1.0532) + 0.0384), 0.0);
    return max(c - (toLight(c) - light) / (c * (c * 1.305 + 1.0532) + 0.0384), 0.0);
}

void main() {
    fragColor = vec4(toScreen(texelFetch(ColorSampler, ivec2(gl_FragCoord.xy), 0).rgb), 1.0);
}
