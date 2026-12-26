#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Hue is direction, brightness is distance. Grey means "did not move".
// White is where the last frame is not to be trusted.

uniform sampler2D VelocitySampler;
uniform sampler2D ReactiveSampler;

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
layout(location = 0) out vec4 fragColor;

void main() {
    vec2 pixels = texture(VelocitySampler, texCoord).rg * Params.zw;
    float magnitude = length(pixels);
    float hue = atan(pixels.y, pixels.x) / 6.28318530718 + 0.5;
    vec3 color = clamp(abs(fract(hue + vec3(0.0, 2.0, 1.0) / 3.0) * 6.0 - 3.0) - 1.0, 0.0, 1.0);
    color = mix(vec3(0.5), color, clamp(magnitude / 24.0, 0.0, 1.0));
    fragColor = vec4(mix(color, vec3(1.0), texture(ReactiveSampler, texCoord).r), 0.8);
}
