#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// How far the sky of each tile of the screen is from where it was expected: the sums of a least squares fit, in small pixels.
// Three texels in a row: (xx, xy, yy, samples), (xt, yt, tt, 0), (x, y, t, 0), of the gradient and the difference.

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

layout(location = 0) out vec4 sums;

const vec2 TILES = vec2(64.0, 36.0);

void main() {
    ivec2 at = ivec2(gl_FragCoord.xy);
    vec2 tile = vec2(at.x / 3, at.y);
    int part = at.x % 3;
    vec2 x = vec2(1.5 * Small.x, 0.0);
    vec2 y = vec2(0.0, 1.5 * Small.y);
    sums = vec4(0.0);
    for (int i = 0; i < 36; i++) {
        vec2 uv = (tile + (vec2(i % 6, i / 6) + 0.5) / 6.0) / TILES;
        vec2 old = before(uv, DirectionToOldClip, OldDrift.xyz);
        if (any(lessThan(old, 3.0 * Small.xy)) || any(greaterThan(old, 1.0 - 3.0 * Small.xy))) {
            continue;
        }
        vec2 now0 = textureLod(SmallSampler, uv - x, 0.0).xy;
        vec2 now1 = textureLod(SmallSampler, uv + x, 0.0).xy;
        vec2 now2 = textureLod(SmallSampler, uv - y, 0.0).xy;
        vec2 now3 = textureLod(SmallSampler, uv + y, 0.0).xy;
        vec2 old0 = textureLod(OldSampler, old - x, 0.0).xy;
        vec2 old1 = textureLod(OldSampler, old + x, 0.0).xy;
        vec2 old2 = textureLod(OldSampler, old - y, 0.0).xy;
        vec2 old3 = textureLod(OldSampler, old + y, 0.0).xy;
        // Not where the gradient would see the edge of the terrain.
        if (min(min(min(now0.y, now1.y), min(now2.y, now3.y)), min(min(old0.y, old1.y), min(old2.y, old3.y))) < 0.999) {
            continue;
        }
        vec2 slope = vec2(now1.x - now0.x + old1.x - old0.x, now3.x - now2.x + old3.x - old2.x) / 6.0;
        float change = 0.25 * (now0.x + now1.x + now2.x + now3.x - old0.x - old1.x - old2.x - old3.x);
        sums += part == 0 ? vec4(slope.x * slope.x, slope.x * slope.y, slope.y * slope.y, 1.0)
            : part == 1 ? vec4(slope.x * change, slope.y * change, change * change, 0.0) : vec4(slope, change, 0.0);
    }
}
