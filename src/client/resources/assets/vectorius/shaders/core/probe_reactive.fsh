#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Test only. r: error of the color the vector leads to, g: the reactive mask, b: the mask from the
// picture alone, a: 0 not checked, 1 checked, 2 rain or snow now or a frame ago.

uniform sampler2D VelocitySampler;
uniform sampler2D ColorSampler;
uniform sampler2D PreviousColorSampler;
uniform sampler2D ReactiveSampler;
uniform sampler2D PictureSampler;
uniform sampler2D WeatherSampler;
uniform sampler2D PreviousWeatherSampler;

layout(std140) uniform VectoriusFrame {
    // Clip space of this frame -> clip space of the previous frame.
    mat4 CurrentToPreviousClip;
    // Camera relative position -> clip space, for each frame's own camera.
    mat4 CurrentViewProjection;
    mat4 PreviousViewProjection;
    // x: NDC depth is 0..1, y: history is valid, zw: render size in pixels
    vec4 Params;
    // x: how far from the visible depth, relative to it, geometry still counts as visible
    // y: 1 to compare the whole picture with the last frame, not only where something is known to change
    vec4 Tolerance;
    // xy: from where something was on the last screen to where the last picture shows it
    vec4 Jitter;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 result;

void main() {
    ivec2 pixel = ivec2(texCoord * Params.zw);
    vec2 uv = (vec2(pixel) + 0.5) / Params.zw;
    vec2 before = uv + texelFetch(VelocitySampler, pixel, 0).rg;
    result = vec4(0.0);
    if (Params.y < 0.5 || any(lessThan(before, vec2(0.0))) || any(greaterThanEqual(before, vec2(1.0)))) {
        return;
    }
    before += Jitter.xy;
    vec3 difference = abs(texelFetch(ColorSampler, pixel, 0).rgb - texture(PreviousColorSampler, before).rgb);
    float weather = max(texelFetch(WeatherSampler, min(pixel, textureSize(WeatherSampler, 0) - 1), 0).r, texture(PreviousWeatherSampler, before).r);
    result = vec4(max(difference.r, max(difference.g, difference.b)), texelFetch(ReactiveSampler, pixel, 0).r,
        texelFetch(PictureSampler, pixel, 0).r, weather > 0.0 ? 2.0 : 1.0);
}
