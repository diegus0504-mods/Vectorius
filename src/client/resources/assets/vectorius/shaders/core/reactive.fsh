#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// How little the last frame says about this pixel even with the right vector, 0 to 1.
// Rain and snow are too thin and fast to follow, and glass, water or a particle that changes its
// picture mix things one vector cannot tell apart.

uniform sampler2D SurfaceSampler;
uniform sampler2D BehindSampler;
uniform sampler2D DepthSampler;
uniform sampler2D OpaqueDepthSampler;
uniform sampler2D ColorSampler;
uniform sampler2D PreviousColorSampler;
uniform sampler2D WeatherSampler;
uniform sampler2D PreviousWeatherSampler;
uniform sampler2D ChangedSampler;

layout(std140) uniform VectoriusFrame {
    // Clip space of this frame -> clip space of the previous frame.
    mat4 CurrentToPreviousClip;
    // Camera relative position -> clip space, for each frame's own camera.
    mat4 CurrentViewProjection;
    mat4 PreviousViewProjection;
    // x: NDC depth is 0..1, y: history is valid, zw: render size in pixels
    vec4 Params;
    // x: how far from the visible depth, relative to it, geometry still counts as visible
    // y: what is known about rain and snow. 0: how much they show, 1: nothing, so the whole picture is
    // compared with the last frame, 2: only where they are, 3: both the picture and where they are
    vec4 Tolerance;
    // xy: from where something was on the last screen to where the last picture shows it
    vec4 Jitter;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec2 velocity;
layout(location = 1) out vec4 reactive;

// Over a neighbourhood, because single pixels agree by chance.
float errorOf(ivec2 pixel, vec2 candidate) {
    ivec2 last = ivec2(Params.zw) - 1;
    float sum = 0.0;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            ivec2 at = clamp(pixel + ivec2(x, y), ivec2(0), last);
            vec2 before = (vec2(at) + 0.5) / Params.zw + candidate + Jitter.xy;
            vec3 difference = texelFetch(ColorSampler, at, 0).rgb - texture(PreviousColorSampler, before).rgb;
            sum += dot(abs(difference), vec3(1.0));
        }
    }
    return sum;
}

// With glass or water only one vector fits. Keep the one that explains the previous picture better.
vec2 selectVelocity(ivec2 pixel, bool translucent) {
    vec2 surface = texelFetch(SurfaceSampler, pixel, 0).rg;
    if (!translucent) {
        return surface;
    }
    vec2 behind = texelFetch(BehindSampler, pixel, 0).rg;
    if (length((behind - surface) * Params.zw) < 0.25) {
        return surface;
    }
    return errorOf(pixel, behind) <= errorOf(pixel, surface) ? behind : surface;
}

float beyond(vec3 color, vec3 low, vec3 high) {
    vec3 miss = max(max(color - high, low - color), vec3(0.0));
    return max(miss.r, max(miss.g, miss.b));
}

// Colors of one frame that the other one does not have nearby. Asked both ways: a drop that
// appeared and a drop that left are equally wrong to keep.
float unexplained(ivec2 pixel, vec2 before) {
    ivec2 last = ivec2(Params.zw) - 1;
    vec3 low = vec3(1e9);
    vec3 high = vec3(-1e9);
    vec3 previousLow = vec3(1e9);
    vec3 previousHigh = vec3(-1e9);
    for (int y = -1; y <= 1; y++) {
        for (int x = abs(y) - 1; x <= 1 - abs(y); x++) {
            vec3 now = texelFetch(ColorSampler, clamp(pixel + ivec2(x, y), ivec2(0), last), 0).rgb;
            vec3 then = texture(PreviousColorSampler, before + vec2(x, y) / Params.zw).rgb;
            low = min(low, now);
            high = max(high, now);
            previousLow = min(previousLow, then);
            previousHigh = max(previousHigh, then);
        }
    }
    vec3 now = texelFetch(ColorSampler, pixel, 0).rgb;
    vec3 then = texture(PreviousColorSampler, before).rgb;
    return smoothstep(0.02, 0.1, max(beyond(now, previousLow, previousHigh), beyond(then, low, high)));
}

// Any of the four texels around it may have left something in the history.
float weatherBefore(vec2 before) {
    if (textureSize(PreviousWeatherSampler, 0) != ivec2(Params.zw)) {
        return 0.0;
    }
    ivec2 last = ivec2(Params.zw) - 1;
    vec2 position = before * Params.zw - 0.5;
    ivec2 base = ivec2(floor(position));
    vec2 part = position - vec2(base);
    float value = 0.0;
    for (int i = 0; i < 4; i++) {
        ivec2 corner = ivec2(i & 1, i >> 1);
        vec2 weight = mix(1.0 - part, part, vec2(corner));
        if (weight.x * weight.y > 0.05) {
            value = max(value, texelFetch(PreviousWeatherSampler, clamp(base + corner, ivec2(0), last), 0).r);
        }
    }
    return value;
}

void main() {
    reactive = vec4(0.0);
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    bool translucent = texelFetch(DepthSampler, pixel, 0).r != texelFetch(OpaqueDepthSampler, pixel, 0).r;
    velocity = selectVelocity(pixel, translucent);
    vec2 before = texCoord + velocity;
    if (Params.y < 0.5 || any(lessThan(before, vec2(0.0))) || any(greaterThanEqual(before, vec2(1.0)))) {
        return;
    }
    before += Jitter.xy;
    // A drop that was here a frame ago is still in the history.
    bool everywhere = Tolerance.y == 1.0 || Tolerance.y == 3.0;
    float value = Tolerance.y == 1.0 ? 0.0 : max(textureLod(WeatherSampler, texCoord, 0.0).r, weatherBefore(before));
    if (Tolerance.y > 1.5 && value > 0.0) {
        vec3 difference = abs(texelFetch(ColorSampler, pixel, 0).rgb - texture(PreviousColorSampler, before).rgb);
        value = smoothstep(0.01, 0.06, max(difference.r, max(difference.g, difference.b)));
    }
    if (everywhere || textureLod(ChangedSampler, texCoord, 0.0).r > 0.5 || translucent) {
        value = max(value, unexplained(pixel, before));
    }
    // AMD: close to 1 never looks good.
    reactive = vec4(min(value, 0.9));
}
