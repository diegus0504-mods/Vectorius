#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// One point for every four pixels of a frame, where it is halfway to the other one.

uniform sampler2D MotionSampler;

layout(std140) uniform VectoriusMiddle {
    // Clip space of one frame -> clip space of the other.
    mat4 CurrentToPrevious;
    mat4 PreviousToCurrent;
    // xy: render size, zw: screen size
    vec4 Sizes;
    // xy: how far this frame was moved, in render pixels, z: NDC depth is 0..1
    vec4 Frame;
    // z: interpolation factor in (0, 1)
    vec4 Farther;
};

layout(location = 0) flat out vec4 moved;

void main() {
    ivec2 size = ivec2(Sizes.zw);
    int row = (size.x + 1) / 2;
    ivec2 cell = ivec2(gl_VertexIndex % row, gl_VertexIndex / row) * 2;
    ivec2 at = cell;
    vec4 motion = vec4(0.0, 0.0, -1.0, 0.0);
    for (int i = 0; i < 4; i++) {
        ivec2 next = min(cell + ivec2(i & 1, i >> 1), size - 1);
        vec4 here = texelFetch(MotionSampler, next, 0);
        if (here.z > motion.z) {
            motion = here;
            at = next;
        }
    }
    vec2 uv = (vec2(at) + 0.5) / Sizes.zw;
    float tNow = 1.0 - Farther.z;
    vec2 middle = uv + motion.xy * tNow;
    moved = vec4(motion.xyz, 1.0);
    gl_Position = vec4(middle * 2.0 - 1.0, Frame.z > 0.5 ? motion.z : motion.z * 2.0 - 1.0, 1.0);
    gl_PointSize = 1.0;
}
