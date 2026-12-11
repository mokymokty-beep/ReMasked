// Copyright 2022-2024 Citra Emulator Project / Azahar Emulator Project
// Licensed under GPLv2 or any later version
// Refer to the license.txt file included.

#version 450 core
#extension GL_ARB_separate_shader_objects : enable

layout (location = 0) in vec2 frag_tex_coord;
layout (location = 0) out vec4 color;

layout (push_constant, std140) uniform DrawInfo {
    mat4 modelview_matrix;
    vec4 i_resolution;
    vec4 o_resolution;
    int screen_id_l;
    int screen_id_r;
    int layer;
    int reverse_interlaced;
    float opacity;
};

layout (set = 0, binding = 0) uniform sampler2D screen_textures[3];

vec4 GetScreen(int screen_id, vec2 tex_coord) {
#ifdef ARRAY_DYNAMIC_INDEX
    return textureLod(screen_textures[screen_id], tex_coord, 0.0);
#else
    // Vulkan path uses a constant-index fallback when dynamic array indexing is unavailable.
    switch (screen_id) {
    case 0:
        return textureLod(screen_textures[0], tex_coord, 0.0);
    case 1:
        return textureLod(screen_textures[1], tex_coord, 0.0);
    case 2:
    default:
        return textureLod(screen_textures[2], tex_coord, 0.0);
    }
#endif
}

float Luminance(vec3 rgb) {
    return dot(rgb, vec3(0.2126, 0.7152, 0.0722));
}

vec3 ColorGrade(vec3 rgb) {
    float luminance = Luminance(rgb);
    float minimum_channel = min(rgb.r, min(rgb.g, rgb.b));
    float maximum_channel = max(rgb.r, max(rgb.g, rgb.b));
    float saturation = (maximum_channel - minimum_channel) / max(maximum_channel, 1e-4);

    float warm_color = smoothstep(0.025, 0.11, rgb.r - rgb.g) *
                       (1.0 - smoothstep(0.03, 0.14, rgb.g - rgb.b));
    float vibrance = 0.14 * (1.0 - saturation) *
                     (1.0 - smoothstep(0.68, 0.92, luminance)) *
                     (1.0 - 0.65 * warm_color);

    vec3 chroma = rgb - vec3(luminance);
    float positive_chroma = max(max(chroma.r, chroma.g), max(chroma.b, 0.0));
    float negative_chroma = max(max(-chroma.r, -chroma.g), max(-chroma.b, 0.0));
    float graded_luminance =
        clamp(luminance + 0.12 * luminance * (1.0 - luminance) * (2.0 * luminance - 1.0),
              0.0, 1.0);
    float gamut_headroom =
        min((1.0 - graded_luminance) / max(positive_chroma, 1e-4),
            graded_luminance / max(negative_chroma, 1e-4));
    float saturation_scale = min(1.0 + vibrance, gamut_headroom);
    vec3 vibrant = vec3(graded_luminance) + chroma * saturation_scale;
    float shadow_weight = 1.0 - smoothstep(0.08, 0.50, graded_luminance);
    float highlight_weight = smoothstep(0.50, 0.92, graded_luminance);
    float tone_split = 0.16 * (highlight_weight - shadow_weight) *
                       min(graded_luminance, 1.0 - graded_luminance) *
                       smoothstep(0.02, 0.18, saturation);
    vec3 split_tone = vec3(0.0722, 0.0, -0.2126);
    return clamp(vibrant + split_tone * tone_split, 0.0, 1.0);
}

void main() {
    vec4 source = GetScreen(screen_id_l, frag_tex_coord);
    color = vec4(ColorGrade(source.rgb), source.a) * opacity;
}
