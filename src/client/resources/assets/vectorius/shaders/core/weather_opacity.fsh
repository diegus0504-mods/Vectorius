#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// How much of each pixel is rain or snow. They leave no depth behind.

uniform sampler2D DepthSampler;
uniform sampler2D WeatherSampler;

layout(std140) uniform VectoriusFrame {
    // Clip space of this frame -> clip space of the previous frame.
    mat4 CurrentToPreviousClip;
    // Camera relative position -> clip space, for each frame's own camera.
    mat4 CurrentViewProjection;
    mat4 PreviousViewProjection;
    // x: NDC depth is 0..1, y: history is valid, zw: render size in pixels
    vec4 Params;
    // x: how far from the visible depth, relative to it, geometry still counts as visible
    vec4 Tolerance;
};

layout(location = 0) in vec2 texCoord;
layout(location = 1) in float opacity;
layout(location = 0) out vec4 coverage;

void main() {
    float alpha = texture(WeatherSampler, texCoord).a * opacity;
    if (alpha < 0.1 || gl_FragCoord.z < texelFetch(DepthSampler, ivec2(gl_FragCoord.xy), 0).r) {
        discard;
    }
    // Even a faint streak is a color the history does not have, so it weighs more than its opacity.
    coverage = vec4(sqrt(alpha));
}
