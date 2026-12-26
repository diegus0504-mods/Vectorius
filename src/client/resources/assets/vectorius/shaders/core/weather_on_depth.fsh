#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// As in weather_opacity, with the level depth already in the depth attachment.

uniform sampler2D WeatherSampler;

layout(location = 0) in vec2 texCoord;
layout(location = 1) in float opacity;
layout(location = 0) out vec4 coverage;

void main() {
    float alpha = texture(WeatherSampler, texCoord).a * opacity;
    if (alpha < 0.1) {
        discard;
    }
    coverage = vec4(sqrt(alpha));
}
