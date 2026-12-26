#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Where something translucent was drawn, one pixel shows two surfaces: the glass or the water, and what
// is behind. Only one vector fits. How much of each is visible depends on the block, the resource pack
// and the shader, so nobody is asked: the one that explains the picture of the last frame better wins.

uniform sampler2D SurfaceSampler;
uniform sampler2D BehindSampler;
uniform sampler2D DepthSampler;
uniform sampler2D OpaqueDepthSampler;
uniform sampler2D ColorSampler;
uniform sampler2D PreviousColorSampler;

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
    // xy: from where something was on the last screen to where the last picture shows it
    vec4 Jitter;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec2 velocity;

// Over a neighbourhood, because single pixels agree by chance.
float errorOf(ivec2 pixel, vec2 candidate) {
    ivec2 last = ivec2(Params.zw) - 1;
    float sum = 0.0;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            ivec2 at = clamp(pixel + ivec2(x, y), ivec2(0), last);
            vec2 before = (vec2(at) + 0.5) / Params.zw + candidate + Jitter.xy;
            vec3 difference = texelFetch(ColorSampler, at, 0).rgb - texture(PreviousColorSampler, before).rgb;
            sum += dot(abs(difference), vec3(1.0));
        }
    }
    return sum;
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    velocity = texelFetch(SurfaceSampler, pixel, 0).rg;
    if (texelFetch(DepthSampler, pixel, 0).r == texelFetch(OpaqueDepthSampler, pixel, 0).r) {
        return;
    }
    vec2 behind = texelFetch(BehindSampler, pixel, 0).rg;
    if (length((behind - velocity) * Params.zw) < 0.25) {
        return;
    }
    if (errorOf(pixel, behind) <= errorOf(pixel, velocity)) {
        velocity = behind;
    }
}
