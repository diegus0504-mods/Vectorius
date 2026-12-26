#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// The depth of the level, with the terrain of Distant Horizons where the level has none.
// It can be behind the far plane of the level, and then it is less than nothing.

uniform sampler2D DepthSampler;
uniform sampler2D LodSampler;

layout(std140) uniform VectoriusLods {
    // NDC xy and the depth in the texture of Distant Horizons -> clip space of the level.
    mat4 LodToClip;
    // Clip space of the level -> position relative to the camera.
    mat4 ClipToPosition;
    // x: NDC depth is 0..1, yz: one over the distance -> depth for the upscaler, w: how many layers of clouds
    vec4 LodParams;
    // x: height above the camera, yz: how far it slid since the last frame
    vec4 Layers[3];
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out float merged;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    merged = texelFetch(DepthSampler, pixel, 0).r;
    float lod = texelFetch(LodSampler, pixel, 0).r;
    if (merged != 0.0 || lod == 0.0) {
        return;
    }
    vec4 clip = LodToClip * vec4(texCoord * 2.0 - 1.0, lod, 1.0);
    float ndcDepth = clip.z / clip.w;
    merged = LodParams.x > 0.5 ? ndcDepth : ndcDepth * 0.5 + 0.5;
    // Exactly zero is the sky.
    if (merged == 0.0) {
        merged = -1e-12;
    }
}
