#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Clouds that a shader pack paints on the sky. Output: previousUv - currentUv.

uniform sampler2D DepthSampler;
uniform sampler2D SmallSampler;
uniform sampler2D OldSampler;

layout(std140) uniform VectoriusSky {
    // Clip space of this frame, moved like it was, -> direction from the camera.
    mat4 ClipToDirection;
    // Direction from the camera -> clip space of the frame before, moved by the same.
    mat4 DirectionToPreviousClip;
    // Direction from the camera -> clip space of an older frame, moved like that one was.
    mat4 DirectionToOldClip;
    // xyz: how far the camera moved under the clouds since the frame before, over how high they are
    vec4 Drift;
    // xyz: the same since the older frame
    vec4 OldDrift;
    // xy: one over the size of the small pictures
    vec4 Small;
};

// Where the clouds seen here were on another screen, if they are a flat sheet.
vec2 before(vec2 uv, mat4 toClip, vec3 drift) {
    vec4 far = ClipToDirection * vec4(uv * 2.0 - 1.0, 0.0, 1.0);
    vec3 direction = normalize(far.xyz);
    vec4 previous = toClip * vec4(direction + max(direction.y, 0.0) * drift, 0.0);
    return previous.w > 0.0 ? previous.xy / previous.w * 0.5 + 0.5 : vec2(-1.0);
}

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec2 velocity;

float difference(vec2 old) {
    float sum = 0.0;
    for (int i = 0; i < 9; i++) {
        vec2 offset = vec2(i % 3 - 1, i / 3 - 1) * Small.xy;
        sum += abs(textureLod(SmallSampler, texCoord + offset, 0.0).x - textureLod(OldSampler, old + offset, 0.0).x);
    }
    return sum / 9.0;
}

void main() {
    if (texelFetch(DepthSampler, ivec2(gl_FragCoord.xy), 0).r != 0.0) {
        discard;
    }
    vec2 cloud = before(texCoord, DirectionToPreviousClip, Drift.xyz);
    if (cloud.x < 0.0) {
        discard;
    }
    // The sun, the moon and the stars do not come closer when the camera moves.
    if (difference(before(texCoord, DirectionToOldClip, vec3(0.0))) * 1.5 + 0.004 < difference(before(texCoord, DirectionToOldClip, OldDrift.xyz))) {
        cloud = before(texCoord, DirectionToPreviousClip, vec3(0.0));
    }
    velocity = cloud - texCoord;
}
