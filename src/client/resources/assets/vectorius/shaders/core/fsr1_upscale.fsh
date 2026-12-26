#version 330
#extension GL_ARB_separate_shader_objects : require

// The upscaling of FidelityFX Super Resolution 1.0 (EASU): follows the direction of the edges around each pixel.
//
// Copyright (c) 2021 Advanced Micro Devices, Inc. All rights reserved.
// Licensed under the MIT license, see licenses/FSR1.txt in this mod. Written again for plain GLSL.

uniform sampler2D ColorSampler;

layout(std140) uniform VectoriusUpscale {
    // xy: render size, zw: screen size
    vec4 Sizes;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

vec3 at(ivec2 pixel) {
    return texelFetch(ColorSampler, clamp(pixel, ivec2(0), ivec2(Sizes.xy) - 1), 0).rgb;
}

float luma(vec3 c) {
    return c.b * 0.5 + c.r * 0.5 + c.g;
}

void tap(inout vec3 color, inout float weight, vec2 offset, vec2 direction, vec2 scale, float lobe, float clip, vec3 c) {
    vec2 v = vec2(dot(offset, direction), dot(offset, vec2(-direction.y, direction.x))) * scale;
    float d2 = min(dot(v, v), clip);
    // Close to a Lanczos kernel of two lobes.
    float base = 0.4 * d2 - 1.0;
    float window = lobe * d2 - 1.0;
    base = 25.0 / 16.0 * base * base - (25.0 / 16.0 - 1.0);
    float w = base * window * window;
    color += c * w;
    weight += w;
}

// a is above c, b and d at its sides and e below.
void edge(inout vec2 direction, inout float amount, float w, float a, float b, float c, float d, float e) {
    float x = d - b;
    float y = e - a;
    direction += vec2(x, y) * w;
    float flatX = max(abs(d - c), abs(c - b));
    float flatY = max(abs(e - c), abs(c - a));
    float alongX = flatX > 0.0 ? clamp(abs(x) / flatX, 0.0, 1.0) : 0.0;
    float alongY = flatY > 0.0 ? clamp(abs(y) / flatY, 0.0, 1.0) : 0.0;
    amount += (alongX * alongX + alongY * alongY) * w;
}

void main() {
    vec2 position = texCoord * Sizes.xy - 0.5;
    vec2 corner = floor(position);
    vec2 p = position - corner;
    ivec2 o = ivec2(corner);
    //   b c
    // e f g h
    // i j k l
    //   n o
    vec3 b = at(o + ivec2(0, -1));
    vec3 c = at(o + ivec2(1, -1));
    vec3 e = at(o + ivec2(-1, 0));
    vec3 f = at(o);
    vec3 g = at(o + ivec2(1, 0));
    vec3 h = at(o + ivec2(2, 0));
    vec3 i = at(o + ivec2(-1, 1));
    vec3 j = at(o + ivec2(0, 1));
    vec3 k = at(o + ivec2(1, 1));
    vec3 l = at(o + ivec2(2, 1));
    vec3 n = at(o + ivec2(0, 2));
    vec3 q = at(o + ivec2(1, 2));
    float fL = luma(f);
    float gL = luma(g);
    float jL = luma(j);
    float kL = luma(k);

    vec2 direction = vec2(0.0);
    float amount = 0.0;
    edge(direction, amount, (1.0 - p.x) * (1.0 - p.y), luma(b), luma(e), fL, gL, jL);
    edge(direction, amount, p.x * (1.0 - p.y), luma(c), fL, gL, luma(h), kL);
    edge(direction, amount, (1.0 - p.x) * p.y, fL, luma(i), jL, kL, luma(n));
    edge(direction, amount, p.x * p.y, gL, jL, kL, luma(l), luma(q));

    float size = dot(direction, direction);
    direction = size < 1.0 / 32768.0 ? vec2(1.0, 0.0) : direction / sqrt(size);
    amount *= 0.5;
    amount *= amount;
    // Longer along diagonals, and narrower across edges.
    float stretch = dot(direction, direction) / max(abs(direction.x), abs(direction.y));
    vec2 scale = vec2(1.0 + (stretch - 1.0) * amount, 1.0 - 0.5 * amount);
    float lobe = 0.5 + (0.25 - 0.04 - 0.5) * amount;
    float clip = 1.0 / lobe;

    vec3 color = vec3(0.0);
    float weight = 0.0;
    tap(color, weight, vec2(0.0, -1.0) - p, direction, scale, lobe, clip, b);
    tap(color, weight, vec2(1.0, -1.0) - p, direction, scale, lobe, clip, c);
    tap(color, weight, vec2(-1.0, 1.0) - p, direction, scale, lobe, clip, i);
    tap(color, weight, vec2(0.0, 1.0) - p, direction, scale, lobe, clip, j);
    tap(color, weight, -p, direction, scale, lobe, clip, f);
    tap(color, weight, vec2(-1.0, 0.0) - p, direction, scale, lobe, clip, e);
    tap(color, weight, vec2(1.0, 1.0) - p, direction, scale, lobe, clip, k);
    tap(color, weight, vec2(2.0, 1.0) - p, direction, scale, lobe, clip, l);
    tap(color, weight, vec2(2.0, 0.0) - p, direction, scale, lobe, clip, h);
    tap(color, weight, vec2(1.0, 0.0) - p, direction, scale, lobe, clip, g);
    tap(color, weight, vec2(1.0, 2.0) - p, direction, scale, lobe, clip, q);
    tap(color, weight, vec2(0.0, 2.0) - p, direction, scale, lobe, clip, n);
    // Never beyond the four closest, which would leave rings around edges.
    vec3 low = min(min(f, g), min(j, k));
    vec3 high = max(max(f, g), max(j, k));
    fragColor = vec4(clamp(color / weight, low, high), 1.0);
}
