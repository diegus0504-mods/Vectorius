#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// The cloud mesh of the game, whose faces come packed in a buffer instead of as vertices. Has to put them
// exactly where core/clouds.vsh does. PreviousViewProjection includes what the wind did since the last frame.

layout(std140) uniform VectoriusFrame {
    // Clip space of this frame -> clip space of the previous frame.
    mat4 CurrentToPreviousClip;
    // Camera relative position -> clip space, for each frame's own camera.
    mat4 CurrentViewProjection;
    mat4 PreviousViewProjection;
    // x: NDC depth is 0..1, y: history is valid, zw: render size in pixels
    vec4 Params;
    // x: how far from the visible depth, relative to it, geometry still counts as visible
    // y: 1 to compare the whole picture with the last frame, not only where something is known to change
    vec4 Tolerance;
};

layout(std140) uniform CloudInfo {
    vec4 CloudColor;
    vec3 CloudOffset;
    vec3 CellSize;
};

uniform isamplerBuffer CloudFaces;

layout(location = 0) out vec4 previousClip;

const int INSIDE_FACE = 1 << 4;

vec3 corner(int index) {
    return vec3((0xF03CC3 >> index) & 1, (0x6666F0 >> index) & 1, (0xC3F066 >> index) & 1);
}

void main() {
    int face = (gl_VertexIndex / 4) * 3;
    int vertex = gl_VertexIndex % 4;
    int flags = texelFetch(CloudFaces, face + 2).r;
    int cellX = (texelFetch(CloudFaces, face).r << 1) | ((flags >> 7) & 1);
    int cellZ = (texelFetch(CloudFaces, face + 1).r << 1) | ((flags >> 6) & 1);
    vec3 unit = corner((flags & 7) * 4 + ((flags & INSIDE_FACE) != 0 ? 3 - vertex : vertex));
    vec4 position = vec4((unit + vec3(cellX, 0, cellZ)) * CellSize + CloudOffset, 1.0);
    gl_Position = CurrentViewProjection * position;
    previousClip = PreviousViewProjection * position;
}
