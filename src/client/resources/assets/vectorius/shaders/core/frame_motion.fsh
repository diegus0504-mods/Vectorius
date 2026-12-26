#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Everything the picture between two frames needs to know about this one, at the size of the screen.
// rg: previousUv - currentUv, b: depth, a: 1 where only the camera moved

uniform sampler2D DepthSampler;
uniform sampler2D VelocitySampler;

layout(std140) uniform VectoriusMiddle {
    // Clip space of one frame -> clip space of the other.
    mat4 CurrentToPrevious;
    mat4 PreviousToCurrent;
    // xy: render size, zw: screen size
    vec4 Sizes;
    // xy: how far this frame was moved, in render pixels, z: NDC depth is 0..1, w: how many pixels around an edge go with it
    vec4 Frame;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 result;

void main() {
    ivec2 last = ivec2(Sizes.xy) - 1;
    ivec2 base = clamp(ivec2(floor(texCoord * Sizes.xy + Frame.xy)), ivec2(0), last);
    float depth;
    ivec2 front = base;
    if (Frame.w < 0.5) {
        depth = texelFetch(DepthSampler, base, 0).r;
    } else {
        depth = -1.0;
        // The pixels around an edge have some of its color, so they have to go with it.
        int around = int(Frame.w);
        for (int y = -around; y <= around; y++) {
            for (int x = -around; x <= around; x++) {
                ivec2 at = clamp(base + ivec2(x, y), ivec2(0), last);
                float here = texelFetch(DepthSampler, at, 0).r;
                if (here > depth || here == depth && x == 0 && y == 0) {
                    depth = here;
                    front = at;
                }
            }
        }
    }
    vec2 velocity = texelFetch(VelocitySampler, front, 0).rg;
    vec2 uv = (vec2(front) + 0.5 - Frame.xy) / Sizes.xy;
    float ndcDepth = Frame.z > 0.5 ? depth : depth * 2.0 - 1.0;
    vec4 before = CurrentToPrevious * vec4(uv * 2.0 - 1.0, ndcDepth, 1.0);
    vec2 still = before.xy / before.w * 0.5 + 0.5 - uv;
    bool camera = before.w > 0.0 && all(lessThan(abs(still - velocity) * Sizes.zw, vec2(0.25)));
    if (camera && any(notEqual(Sizes.xy, Sizes.zw))) {
        // Recompute at the exact screen pixel center to avoid render-resolution quantization when upscaling.
        vec4 exact = CurrentToPrevious * vec4(texCoord * 2.0 - 1.0, ndcDepth, 1.0);
        if (exact.w > 0.0) {
            velocity = exact.xy / exact.w * 0.5 + 0.5 - texCoord;
        }
    }
    result = vec4(velocity, depth, camera ? 1.0 : 0.0);
}
