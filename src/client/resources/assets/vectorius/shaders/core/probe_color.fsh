#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Test only. A flat face hides a wrong vector from the depth check, its texture does not.
// r: color error following the vector, g: mean error with the vector 2 px off in each direction,
// b: 0 scenery, 2 object moving at least 2 px on its own, a: 1 when the position can be checked

uniform sampler2D VelocitySampler;
uniform sampler2D ColorSampler;
uniform sampler2D PreviousColorSampler;
uniform sampler2D ObjectDepthSampler;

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

float errorAt(vec3 color, vec2 uv) {
    vec3 difference = abs(texture(PreviousColorSampler, uv + Jitter.xy).rgb - color);
    return dot(difference, vec3(1.0 / 3.0));
}

void main() {
    ivec2 pixel = ivec2(texCoord * Params.zw);
    vec2 step = 1.0 / Params.zw;
    vec2 previousUv = (vec2(pixel) + 0.5) * step + texelFetch(VelocitySampler, pixel, 0).rg;
    vec2 object = texelFetch(ObjectDepthSampler, pixel, 0).rg;
    float objectDepth = object.r;

    result = vec4(0.0);
    if (Params.y < 0.5 || objectDepth <= -0.5 || (objectDepth != 0.0 && object.g < 2.0) || any(lessThan(previousUv, step)) || any(greaterThan(previousUv, 1.0 - step))) {
        return;
    }

    vec2 off = 2.0 * step;
    vec3 color = texelFetch(ColorSampler, pixel, 0).rgb;
    float pushed = errorAt(color, previousUv + vec2(off.x, 0.0)) + errorAt(color, previousUv - vec2(off.x, 0.0))
        + errorAt(color, previousUv + vec2(0.0, off.y)) + errorAt(color, previousUv - vec2(0.0, off.y));
    result = vec4(errorAt(color, previousUv), pushed * 0.25, objectDepth != 0.0 ? 2.0 : 0.0, 1.0);
}
