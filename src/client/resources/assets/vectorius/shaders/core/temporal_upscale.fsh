#version 330

// Copyright (c) 2026 diegus0504
//
// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.
#extension GL_ARB_separate_shader_objects : require

// Builds a picture of the size of the screen out of many smaller ones. Each frame is drawn a fraction of a
// pixel away from the last one, so together they saw everything.

uniform sampler2D ColorSampler;
uniform sampler2D DepthSampler;
uniform sampler2D VelocitySampler;
uniform sampler2D ReactiveSampler;
// Made by temporal_expected.
uniform sampler2D ExpectedSampler;
// rgb: the picture so far, as light, a: how much was seen of it.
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

// Pictures are mixed as light: the numbers of the screen would make thin things in front of the sky too dark.
// They are compared as those numbers, which are how different two colors look.
vec3 toLight(vec3 c) {
    return mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(0.04045, c));
}

vec3 toScreen(vec3 c) {
    c = max(c, 0.0);
    return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c));
}

vec3 toYCoCg(vec3 c) {
    return vec3(dot(c, vec3(0.25, 0.5, 0.25)), dot(c, vec3(0.5, 0.0, -0.5)), dot(c, vec3(-0.25, 0.5, -0.25)));
}

vec3 fromYCoCg(vec3 c) {
    return vec3(c.x + c.y - c.z, c.x + c.z, c.x - c.y - c.z);
}

// Cubic interpolation in nine reads, a bit sharper than Catmull-Rom: a softer one would blur the picture a bit more every frame.
vec4 history(vec2 uv) {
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
    // The weight is no picture, and overshooting it would break the sum.
    return vec4(max(sum.rgb, 0.0), textureLod(HistorySampler, uv, 0.0).a);
}

void main() {
    vec2 ratio = Sizes.zw / Sizes.xy;
    ivec2 last = ivec2(Sizes.xy) - 1;
    // Where this pixel of the screen fell in the small picture.
    vec2 position = texCoord * Sizes.xy + Frame.xy;
    ivec2 base = clamp(ivec2(floor(position)), ivec2(0), last);

    vec3 sum = vec3(0.0);
    float weights = 0.0;
    vec3 mean = vec3(0.0);
    vec3 square = vec3(0.0);
    vec3 low = vec3(1e9);
    vec3 high = vec3(-1e9);
    vec3 darkest = vec3(1e9);
    vec3 brightest = vec3(0.0);
    vec3 news = vec3(0.0);
    float known = 0.0;
    float drift = 0.0;
    float noise = 0.0;
    float count = 0.0;
    float nearest = -1.0;
    float farthest = 2.0;
    ivec2 front = base;
    float seen = 0.0;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            ivec2 at = clamp(base + ivec2(x, y), ivec2(0), last);
            vec3 shown = texelFetch(ColorSampler, at, 0).rgb;
            vec3 color = toYCoCg(shown);
            vec2 away = vec2(base + ivec2(x, y)) + 0.5 - position;
            // Narrow: what a wider one blurs, the frames that follow cannot bring back.
            float weight = exp(-4.0 * dot(away, away));
            vec3 light = toLight(shown);
            sum += light * weight;
            weights += weight;
            darkest = min(darkest, light);
            brightest = max(brightest, light);
            vec4 unexpected = texelFetch(ExpectedSampler, at, 0);
            if (unexpected.a < NOTHING) {
                news += unexpected.rgb * weight;
                known += weight;
                drift += unexpected.a;
                noise += abs(unexpected.a);
                count += 1.0;
            }
            // How much of this very pixel of the screen the sample says something about.
            vec2 onScreen = away * ratio;
            seen = max(seen, exp(-1.2 * dot(onScreen, onScreen)));
            mean += color;
            square += color * color;
            low = min(low, color);
            high = max(high, color);
            // The edge of what is in front moves with it, not with what is behind.
            float depth = texelFetch(DepthSampler, at, 0).r;
            farthest = min(farthest, depth);
            if (depth > nearest) {
                nearest = depth;
                front = at;
            }
        }
    }
    vec3 current = sum / weights;
    if (nearest - farthest < 0.1 * nearest) {
        front = base;
    }
    vec2 before = texCoord + texelFetch(VelocitySampler, front, 0).rg;
    if (Frame.z > 0.5 || any(lessThan(before, vec2(0.0))) || any(greaterThan(before, vec2(1.0)))) {
        result = vec4(current, seen);
        return;
    }

    vec4 past = history(before);
    vec3 old = toYCoCg(toScreen(past.rgb));
    mean /= 9.0;
    vec3 spread = sqrt(max(square / 9.0 - mean * mean, 0.0)) * 1.5;
    // Detail smaller than a pixel surprises both ways, but a shadow that came or left, always the same way.
    float changed = smoothstep(0.6, 0.95, abs(drift) / (noise + 1e-4)) * smoothstep(1.0, 2.0, abs(drift) / max(count, 1.0) / (0.02 + 0.5 * spread.x));
    float unseen = 1.0 - known / weights;
    float valid = (1.0 - unseen) * (1.0 - changed);
    vec3 slack = 0.2 * valid * (high - low) + 0.004;
    vec3 allowed = clamp(old, max(low, mean - spread) - slack, min(high, mean + spread) + slack);
    float speed = length((before - texCoord) * Sizes.zw);
    // A still picture holds detail that a single small frame does not show, and cutting it would make it flicker.
    float trust = exp(-speed * 0.5) * smoothstep(1.0, 4.0, past.a);
    float reactive = texelFetch(ReactiveSampler, base, 0).r;
    slack = 0.5 * (high - low) + 0.02;
    vec3 wide = clamp(old, low - slack, high + slack);
    vec3 kept = mix(allowed, wide, trust * (1.0 - reactive) * valid);
    float wrong = clamp(length(old - kept) * 6.0, 0.0, 1.0);

    // Corrected a bit beyond what was seen, because moving the picture softens it, but with no halos.
    vec3 light = toLight(max(fromYCoCg(kept), 0.0));
    vec3 better = light + mix(2.3, 1.6, exp(-speed)) * news / max(known, 1e-4);
    better = clamp(better, darkest * 0.9, brightest * 1.1 + 0.001);
    current = mix(current, better, (1.0 - reactive) * (1.0 - wrong) * (1.0 - unseen));

    float amount = past.a * valid * (1.0 - reactive) * (1.0 - 0.8 * wrong);
    float limit = mix(12.0, 3.0, clamp(speed * 0.1, 0.0, 1.0));
    amount = min(amount, limit);
    float share = max(seen, 0.02) / (amount + max(seen, 0.02));
    // Not much is known yet: rather soft than full of holes.
    share = max(share, reactive);
    result = vec4(mix(light, current, share), min(amount + seen, limit));
}
