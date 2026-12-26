#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// The merged depth again, with a far plane that everything fits in front of.

uniform sampler2D DepthSampler;

layout(std140) uniform VectoriusFrame {
    // Clip space of this frame -> clip space of the previous frame.
    mat4 CurrentToPreviousClip;
    // Camera relative position -> clip space, for each frame's own camera.
    mat4 CurrentViewProjection;
    mat4 PreviousViewProjection;
    // x: NDC depth is 0..1, y: history is valid, zw: render size in pixels
    vec4 Params;
    // zw: NDC depth -> one over the distance
    vec4 Tolerance;
};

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
layout(location = 0) out float result;

void main() {
    float depth = texelFetch(DepthSampler, ivec2(gl_FragCoord.xy), 0).r;
    float ndcDepth = Params.x > 0.5 ? depth : depth * 2.0 - 1.0;
    result = depth == 0.0 ? 0.0 : clamp((Tolerance.z * ndcDepth + Tolerance.w) * LodParams.y + LodParams.z, 0.0, 1.0);
}
