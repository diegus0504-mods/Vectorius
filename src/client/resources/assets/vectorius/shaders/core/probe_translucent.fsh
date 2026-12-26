#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Test only, where something translucent was drawn and the two vectors differ.
// Color error following r: the translucent surface, g: what is behind, b: the chosen vector.
// a: 0 not checked, 1 translucent but both vectors agree, 2 the surface was chosen, 3 what is behind.

uniform sampler2D SurfaceSampler;
uniform sampler2D BehindSampler;
uniform sampler2D VelocitySampler;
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
layout(location = 0) out vec4 result;

float errorOf(vec3 color, vec2 uv) {
    return dot(abs(texture(PreviousColorSampler, uv + Jitter.xy).rgb - color), vec3(1.0 / 3.0));
}

void main() {
    ivec2 pixel = ivec2(texCoord * Params.zw);
    vec2 uv = (vec2(pixel) + 0.5) / Params.zw;
    result = vec4(0.0);
    if (Params.y < 0.5 || texelFetch(DepthSampler, pixel, 0).r == texelFetch(OpaqueDepthSampler, pixel, 0).r) {
        return;
    }
    vec2 surface = texelFetch(SurfaceSampler, pixel, 0).rg;
    vec2 behind = texelFetch(BehindSampler, pixel, 0).rg;
    vec2 chosen = texelFetch(VelocitySampler, pixel, 0).rg;
    if (length((surface - behind) * Params.zw) < 0.25) {
        result.a = 1.0;
        return;
    }
    vec3 color = texelFetch(ColorSampler, pixel, 0).rgb;
    result = vec4(errorOf(color, uv + surface), errorOf(color, uv + behind), errorOf(color, uv + chosen), chosen == surface ? 2.0 : 3.0);
}
