#version 330
#extension GL_ARB_separate_shader_objects : require

// The sharpening of FidelityFX Super Resolution 1.0 (RCAS): as much as each pixel can take without clipping.
//
// Copyright (c) 2021 Advanced Micro Devices, Inc. All rights reserved.
// Licensed under the MIT license, see licenses/FSR1.txt in this mod. Written again for plain GLSL.

uniform sampler2D ColorSampler;

layout(std140) uniform VectoriusSharpen {
    // x: 1 for the most
    vec4 Sharpen;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

vec3 at(ivec2 pixel) {
    return texelFetch(ColorSampler, clamp(pixel, ivec2(0), textureSize(ColorSampler, 0) - 1), 0).rgb;
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec3 b = at(pixel + ivec2(0, -1));
    vec3 d = at(pixel + ivec2(-1, 0));
    vec3 e = at(pixel);
    vec3 f = at(pixel + ivec2(1, 0));
    vec3 h = at(pixel + ivec2(0, 1));
    vec3 low = min(min(b, d), min(f, h));
    vec3 high = max(max(b, d), max(f, h));
    vec3 toBlack = min(low, e) / max(4.0 * high, 1e-5);
    vec3 toWhite = (1.0 - max(high, e)) / min(4.0 * low - 4.0, -1e-5);
    vec3 lobes = max(-toBlack, toWhite);
    float lobe = max(-(0.25 - 1.0 / 16.0), min(max(lobes.r, max(lobes.g, lobes.b)), 0.0)) * Sharpen.x;
    fragColor = vec4((lobe * (b + d + f + h) + e) / (4.0 * lobe + 1.0), 1.0);
}
