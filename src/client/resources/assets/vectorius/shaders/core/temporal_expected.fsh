#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// What each pixel just drawn says that the picture so far did not: the light it has minus the one that was
// expected in that very spot. Blending the pixels themselves would blur the picture; this only corrects it.
// rgb: that, a: the same as brightness on the screen, or NOTHING if this could not be seen a frame ago.

uniform sampler2D ColorSampler;
uniform sampler2D DepthSampler;
uniform sampler2D PreviousDepthSampler;
uniform sampler2D VelocitySampler;
uniform sampler2D HistorySampler;

layout(std140) uniform VectoriusUpscale {
    // xy: render size, zw: screen size
    vec4 Sizes;
    // xy: how far this frame was moved, in render pixels, z: 1 to start over
    vec4 Frame;
    // xy: how far the last one was
    vec4 Before;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 result;

const float NOTHING = 10.0;

vec3 toLight(vec3 c) {
    return mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(0.04045, c));
}

vec3 toScreen(vec3 c) {
    c = max(c, 0.0);
    return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c));
}

// Cubic interpolation in nine reads, a bit sharper than Catmull-Rom: a softer one would blur the picture a bit more every frame.
vec3 history(vec2 uv) {
    vec2 size = Sizes.zw;
    vec2 position = uv * size;
    vec2 center = floor(position - 0.5) + 0.5;
    vec2 f = position - center;
    vec2 w0 = -0.6 * f * (1.0 - f) * (1.0 - f);
    vec2 w1 = 1.0 + f * f * (-2.4 + 1.4 * f);
    vec2 w3 = -0.6 * f * f * (1.0 - f);
    vec2 w2 = 1.0 - w0 - w1 - w3;
    vec2 w12 = w1 + w2;
    vec2 p0 = (center - 1.0) / size;
    vec2 p3 = (center + 2.0) / size;
    vec2 p12 = (center + w2 / w12) / size;
    vec4 sum = textureLod(HistorySampler, vec2(p0.x, p0.y), 0.0) * w0.x * w0.y;
    sum += textureLod(HistorySampler, vec2(p12.x, p0.y), 0.0) * w12.x * w0.y;
    sum += textureLod(HistorySampler, vec2(p3.x, p0.y), 0.0) * w3.x * w0.y;
    sum += textureLod(HistorySampler, vec2(p0.x, p12.y), 0.0) * w0.x * w12.y;
    sum += textureLod(HistorySampler, vec2(p12.x, p12.y), 0.0) * w12.x * w12.y;
    sum += textureLod(HistorySampler, vec2(p3.x, p12.y), 0.0) * w3.x * w12.y;
    sum += textureLod(HistorySampler, vec2(p0.x, p3.y), 0.0) * w0.x * w3.y;
    sum += textureLod(HistorySampler, vec2(p12.x, p3.y), 0.0) * w12.x * w3.y;
    sum += textureLod(HistorySampler, vec2(p3.x, p3.y), 0.0) * w3.x * w3.y;
    return max(sum.rgb, 0.0);
}

// Whether something in front was hiding it.
bool hidden(vec2 before, float depth) {
    ivec2 last = ivec2(Sizes.xy) - 1;
    ivec2 corner = ivec2(floor(before * Sizes.xy + Before.xy - 0.5));
    float farthest = 2.0;
    for (int i = 0; i < 4; i++) {
        farthest = min(farthest, texelFetch(PreviousDepthSampler, clamp(corner + ivec2(i & 1, i >> 1), ivec2(0), last), 0).r);
    }
    return farthest > depth * 1.05 + 1e-5;
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec2 before = (vec2(pixel) + 0.5 - Frame.xy) / Sizes.xy + texelFetch(VelocitySampler, pixel, 0).rg;
    result = vec4(0.0, 0.0, 0.0, NOTHING);
    if (Frame.z > 0.5 || any(lessThan(before, vec2(0.0))) || any(greaterThan(before, vec2(1.0)))
        || hidden(before, texelFetch(DepthSampler, pixel, 0).r)) {
        return;
    }
    vec3 shown = texelFetch(ColorSampler, pixel, 0).rgb;
    vec3 expected = history(before);
    result = vec4(toLight(shown) - expected, dot(shown - toScreen(expected), vec3(0.25, 0.5, 0.25)));
}
