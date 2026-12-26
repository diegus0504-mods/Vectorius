#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Test only. The same numbers object_expected_depth writes for everything else that moves.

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
layout(location = 0) out vec4 expected;

// One over the distance; zero is the sky.
float closeness(ivec2 at) {
    float depth = texelFetch(DepthSampler, clamp(at, ivec2(0), ivec2(Params.zw) - 1), 0).r;
    return depth == 0.0 ? 0.0 : Tolerance.z * (Params.x > 0.5 ? depth : depth * 2.0 - 1.0) + Tolerance.w;
}

bool sticksOut(ivec2 pixel, ivec2 side, float ndcDepth) {
    float limit = (Tolerance.z * ndcDepth + Tolerance.w) * 0.995;
    return closeness(pixel + side) < limit && closeness(pixel - side) < limit;
}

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
    // Behind the far plane of the last frame, which turned with the camera: it was cut away.
    if (previous.w / (Tolerance.z * here.z + Tolerance.w) * -LodParams.z / LodParams.y > 0.999) {
        expected = vec4(-1.0, 0.0, 0.0, 0.0);
        return;
    }
    // Thinner than a pixel, with only farther things around: the last frame may not have shown it at all, and nobody can tell.
    if (sticksOut(pixel, ivec2(0, 1), here.z) || sticksOut(pixel, ivec2(1, 0), here.z)) {
        expected = vec4(-1.0, 0.0, 0.0, 0.0);
        return;
    }
    float ndcDepth = previous.z / previous.w;
    vec2 own = previous.xy / previous.w - still.xy / still.w;
    expected = vec4(Params.x > 0.5 ? ndcDepth : ndcDepth * 0.5 + 0.5, length(own * 0.5 * Params.zw), previous.xy / previous.w * 0.5 + 0.5);
}
