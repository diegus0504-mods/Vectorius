#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Output: previousUv - currentUv.

uniform sampler2D DepthSampler;
uniform sampler2D LevelDepthSampler;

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
layout(location = 0) out vec2 velocity;

// The clouds of Distant Horizons are taller than any block, and a layer moves as a whole.
void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = texelFetch(DepthSampler, pixel, 0).r;
    if (Params.y < 0.5 || depth == texelFetch(LevelDepthSampler, pixel, 0).r) {
        discard;
    }
    vec4 here = vec4(texCoord * 2.0 - 1.0, Params.x > 0.5 ? depth : depth * 2.0 - 1.0, 1.0);
    vec4 position = ClipToPosition * here;
    float height = position.y / position.w;
    vec2 slid = vec2(0.0);
    bool cloud = false;
    for (int i = 0; i < int(LodParams.w); i++) {
        if (height > Layers[i].x - 4.0 && height < Layers[i].x + 36.0) {
            slid = Layers[i].yz;
            cloud = true;
        }
    }
    if (!cloud) {
        discard;
    }
    vec4 still = CurrentToPreviousClip * here;
    // Everything in there is already divided by the distance.
    vec4 previous = still - PreviousViewProjection * vec4(slid.x, 0.0, slid.y, 0.0) * (Tolerance.z * here.z + Tolerance.w);
    if (previous.w <= 0.0) {
        discard;
    }
    velocity = previous.xy / previous.w * 0.5 + 0.5 - texCoord;
}
