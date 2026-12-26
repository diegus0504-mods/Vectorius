#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Test only. x: the depth this surface should have had in the previous frame,
// y: how many pixels it moved on its own, on top of the camera, zw: previous UV.

uniform sampler2D DepthSampler;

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

layout(location = 0) in vec4 previousClip;
layout(location = 0) out vec4 expected;

// Only where this surface is what the level shows. Comparing by hand and not with a plain depth test
// also respects cutout textures without reading them: a transparent texel left other depth behind.
// Shader packs need a wider margin: they pull some mobs towards the camera. It also nudges the whole
// image by up to a pixel, hence the slope. If several surfaces fit in it, the depth buffer of this pass keeps the best match.
bool visible() {
    float depth = texelFetch(DepthSampler, ivec2(gl_FragCoord.xy), 0).r;
    float margin = depth * Tolerance.x + fwidth(gl_FragCoord.z);
    float miss = abs(gl_FragCoord.z - depth);
    gl_FragDepth = 1.0 - miss / max(margin, 1e-12);
    return miss <= margin;
}

void main() {
    if (previousClip.w <= 0.0 || !visible()) {
        discard;
    }
    float ndcDepth = previousClip.z / previousClip.w;
    vec2 uv = gl_FragCoord.xy / Params.zw;
    float z = Params.x > 0.5 ? gl_FragCoord.z : gl_FragCoord.z * 2.0 - 1.0;
    vec4 still = CurrentToPreviousClip * vec4(uv * 2.0 - 1.0, z, 1.0);
    vec2 own = previousClip.xy / previousClip.w - still.xy / still.w;
    expected = vec4(Params.x > 0.5 ? ndcDepth : ndcDepth * 0.5 + 0.5, length(own * 0.5 * Params.zw),
        previousClip.xy / previousClip.w * 0.5 + 0.5);
}
