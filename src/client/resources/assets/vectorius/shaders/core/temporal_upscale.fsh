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
// They are compared as those numbers, which are how different two colors look. This follows the real curve
// to within about one step of 255, and is much cheaper than its powers.
vec3 toLight(vec3 c) {
    return c * (c * (c * 0.435 + 0.5266) + 0.0384);
}

// The real curve and two steps of Newton: the picture goes back and forth every frame, so this has to be exact.
vec3 toScreen(vec3 light) {
    vec3 c = max(1.055 * pow(max(light, 1e-6), vec3(1.0 / 2.4)) - 0.055, 0.0);
    c = max(c - (toLight(c) - light) / (c * (c * 1.305 + 1.0532) + 0.0384), 0.0);
    return max(c - (toLight(c) - light) / (c * (c * 1.305 + 1.0532) + 0.0384), 0.0);
}

vec3 toYCoCg(vec3 c) {
    return vec3(dot(c, vec3(0.25, 0.5, 0.25)), dot(c, vec3(0.5, 0.0, -0.5)), dot(c, vec3(-0.25, 0.5, -0.25)));
}

vec3 fromYCoCg(vec3 c) {
    return vec3(c.x + c.y - c.z, c.x + c.z, c.x - c.y - c.z);
}

// Cubic interpolation in five reads, a bit sharper than Catmull-Rom: a softer one would blur the picture a bit more every frame.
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
    vec4 middle = textureLod(HistorySampler, vec2(p12.x, p12.y), 0.0);
    vec4 sum = middle * w12.x * w12.y;
    sum += textureLod(HistorySampler, vec2(p12.x, p0.y), 0.0) * w12.x * w0.y;
    sum += textureLod(HistorySampler, vec2(p0.x, p12.y), 0.0) * w0.x * w12.y;
    sum += textureLod(HistorySampler, vec2(p3.x, p12.y), 0.0) * w3.x * w12.y;
    sum += textureLod(HistorySampler, vec2(p12.x, p3.y), 0.0) * w12.x * w3.y;
    // The corners weigh next to nothing.
    sum /= w12.x * w12.y + w12.x * (w0.y + w3.y) + w12.y * (w0.x + w3.x);
    // The weight is no picture, and overshooting it would break the sum.
    return vec4(max(sum.rgb, 0.0), middle.a);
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
    float drift = 0.0;
    float noise = 0.0;
    float count = 0.0;
    // Narrow: what a wider one blurs, the frames that follow cannot bring back.
    vec3 across = float(base.x) + vec3(-0.5, 0.5, 1.5) - position.x;
    vec3 down = float(base.y) + vec3(-0.5, 0.5, 1.5) - position.y;
    across = exp(-4.0 * across * across);
    down = exp(-4.0 * down * down);
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            ivec2 at = clamp(base + ivec2(x, y), ivec2(0), last);
            vec3 shown = texelFetch(ColorSampler, at, 0).rgb;
            vec3 color = toYCoCg(shown);
            float weight = across[x + 1] * down[y + 1];
            vec3 light = toLight(shown);
            sum += light * weight;
            weights += weight;
            darkest = min(darkest, shown);
            brightest = max(brightest, shown);
            float unexpected = texelFetch(ExpectedSampler, at, 0).a;
            if (unexpected < NOTHING) {
                drift += unexpected;
                noise += abs(unexpected);
                count += 1.0;
            }
            mean += color;
            square += color * color;
            low = min(low, color);
            high = max(high, color);
        }
    }
    // The four pixels around: left and right, above and below.
    ivec2 corner = ivec2(floor(position - 0.5));
    ivec2 from = clamp(corner, ivec2(0), last);
    ivec2 to = clamp(corner + 1, ivec2(0), last);
    vec4 depths = vec4(texelFetch(DepthSampler, from, 0).r, texelFetch(DepthSampler, ivec2(to.x, from.y), 0).r,
        texelFetch(DepthSampler, ivec2(from.x, to.y), 0).r, texelFetch(DepthSampler, to, 0).r);
    vec2 motion0 = texelFetch(VelocitySampler, from, 0).rg;
    vec2 motion1 = texelFetch(VelocitySampler, ivec2(to.x, from.y), 0).rg;
    vec2 motion2 = texelFetch(VelocitySampler, ivec2(from.x, to.y), 0).rg;
    vec2 motion3 = texelFetch(VelocitySampler, to, 0).rg;
    // The edge of what is in front moves with it, not with what is behind.
    float nearest = max(max(depths.x, depths.y), max(depths.z, depths.w));
    vec2 motion = depths.x == nearest ? motion0 : depths.y == nearest ? motion1 : depths.z == nearest ? motion2 : motion3;
    // How much of this very pixel of the screen some sample says something about.
    vec2 away = (vec2(base) + 0.5 - position) * ratio;
    float seen = exp(-1.2 * dot(away, away));
    vec3 current = sum / weights;
    vec2 before = texCoord + motion;
    if (Frame.z > 0.5 || any(lessThan(before, vec2(0.0))) || any(greaterThan(before, vec2(1.0)))) {
        result = vec4(current, seen);
        return;
    }

    // What those four say. Next to something that moves another way, the ones of the other side say it about another place.
    vec4 apartX = (vec4(motion0.x, motion1.x, motion2.x, motion3.x) - motion.x) * Sizes.z;
    vec4 apartY = (vec4(motion0.y, motion1.y, motion2.y, motion3.y) - motion.y) * Sizes.w;
    vec4 apart = apartX * apartX + apartY * apartY;
    float others = clamp(max(max(apart.x, apart.y), max(apart.z, apart.w)) * 0.5 - 0.5, 0.0, 1.0);
    vec4 news0 = texelFetch(ExpectedSampler, from, 0);
    vec4 news1 = texelFetch(ExpectedSampler, ivec2(to.x, from.y), 0);
    vec4 news2 = texelFetch(ExpectedSampler, ivec2(from.x, to.y), 0);
    vec4 news3 = texelFetch(ExpectedSampler, to, 0);
    vec2 off = vec2(corner) + 0.5 - position;
    vec2 left = exp(-4.0 * off * off);
    vec2 right = exp(-4.0 * (off + 1.0) * (off + 1.0));
    vec4 weight = vec4(left.x, right.x, left.x, right.x) * vec4(left.y, left.y, right.y, right.y);
    float total = dot(weight, vec4(1.0));
    weight *= vec4(lessThan(apart, vec4(1.0))) * vec4(lessThan(vec4(news0.a, news1.a, news2.a, news3.a), vec4(NOTHING)));
    float known = dot(weight, vec4(1.0));
    vec3 news = news0.rgb * weight.x + news1.rgb * weight.y + news2.rgb * weight.z + news3.rgb * weight.w;

    vec4 past = history(before);
    vec3 old = toYCoCg(toScreen(past.rgb));
    mean /= 9.0;
    vec3 spread = sqrt(max(square / 9.0 - mean * mean, 0.0)) * 1.5;
    // Detail smaller than a pixel surprises both ways, but a shadow that came or left, always the same way.
    float together = abs(drift) / (noise + 1e-4);
    float strength = abs(drift) / max(count, 1.0);
    float changed = (1.0 - others) * smoothstep(0.75, 0.95, together) * smoothstep(1.0, 2.0, strength / (0.02 + 0.22 * spread.x));
    if (changed > 0.0) {
        // An edge that falls in another place between two pixels looks like that too, but not a bit further away.
        float around = 0.0;
        float size = 0.0;
        float found = 0.0;
        for (int i = 0; i < 9; i++) {
            float unexpected = texelFetch(ExpectedSampler, clamp(base + 2 * (ivec2(i % 3, i / 3) - 1), ivec2(0), last), 0).a;
            if (i != 4 && unexpected < NOTHING) {
                around += unexpected;
                size += abs(unexpected);
                found += 1.0;
            }
        }
        around *= sign(drift);
        changed *= smoothstep(0.0, 0.4, around / (size + 1e-4)) * smoothstep(0.15, 0.3, around / (max(found, 1.0) * strength));
    }
    float unseen = 1.0 - known / total;
    float valid = (1.0 - unseen) * (1.0 - changed);
    vec3 slack = 0.2 * valid * (high - low) + 0.004;
    vec3 allowed = clamp(old, max(low, mean - spread) - slack, min(high, mean + spread) + slack);
    float speed = length((before - texCoord) * Sizes.zw);
    // A still picture holds detail that a single small frame does not show, and cutting it would make it flicker.
    float trust = exp(-speed * 0.5) * smoothstep(3.0, 8.0, past.a);
    float reactive = texelFetch(ReactiveSampler, base, 0).r;
    slack = 0.5 * (high - low) + 0.02;
    vec3 wide = clamp(old, low - slack, high + slack);
    vec3 kept = mix(allowed, wide, trust * (1.0 - reactive) * valid);
    float wrong = clamp(length(old - kept) * 6.0, 0.0, 1.0);

    // Corrected a bit beyond what was seen, because moving the picture softens it, but with no halos.
    vec3 light = toLight(max(fromYCoCg(kept), 0.0));
    vec3 better = light + mix(1.7, 1.1, exp(-speed)) * news / max(known, 1e-4);
    better = clamp(better, toLight(darkest) * 0.9, toLight(brightest) * 1.1 + 0.001);
    // The correction is for the very middle of the pixel. The closer the sizes are, the better what was seen around it
    // already says what there is in the whole of it.
    float exact = mix(0.7, min(ratio.x - 0.6, 1.0), exp(-speed));
    current = mix(current, better, exact * (1.0 - reactive) * (1.0 - wrong) * (1.0 - unseen));

    float amount = past.a * valid * (1.0 - reactive) * (1.0 - 0.8 * wrong);
    float limit = mix(28.0, 3.0, clamp(speed * 0.25, 0.0, 1.0));
    // Light that changes little by little: what was seen long ago would hold it back.
    float changing = smoothstep(0.7, 1.0, together) * smoothstep(1.0, 2.0, strength / (0.002 + 0.2 * spread.x));
    limit = min(limit, mix(28.0, 5.0, changing));
    amount = min(amount, limit);
    float share = max(seen, 0.02) / (amount + max(seen, 0.02));
    // Not much is known yet: rather soft than full of holes.
    share = max(share, reactive);
    vec3 mixed = mix(light, current, share);
    // Rounded here, because some cards cut what does not fit in the half floats of the history instead. Being fed
    // back every frame, that made the whole picture darker.
    mixed = uintBitsToFloat((floatBitsToUint(mixed) + 4096u) & 0xFFFFE000u);
    // At the edge of what moves, the next frame may find there what is behind.
    result = vec4(mixed, min(min(amount + seen, limit), mix(limit, 0.5, others)));
}
