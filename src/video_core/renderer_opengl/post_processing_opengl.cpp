// Copyright 2016 Citra Emulator Project
// Licensed under GPLv2 or any later version
// Refer to the license.txt file included.

#include <algorithm>
#include <fstream>
#include <sstream>
#include <string>
#include <vector>
#include "common/common_paths.h"
#include "common/file_util.h"
#include "common/string_util.h"
#include "video_core/renderer_opengl/post_processing_opengl.h"

#include <boost/iostreams/device/file_descriptor.hpp>
#include <boost/iostreams/stream.hpp>

namespace OpenGL {

constexpr char cinematic_default_shader[] = R"(
uniform float uniform_slot_0;
uniform float uniform_slot_1;
uniform float uniform_slot_2;
uniform float uniform_slot_3;

float3 ACES(float3 color)
{
    const float a = 2.51;
    const float b = 0.03;
    const float c = 2.43;
    const float d = 0.59;
    const float e = 0.14;
    return clamp((color * (a * color + b)) /
                 (color * (c * color + d) + e),
                 0.0, 1.0);
}

void main()
{
    highp vec2 uv = GetCoordinates();
    mediump vec3 color = texture(color_texture, uv).rgb;
    mediump vec3 minimum = color;
    mediump vec3 maximum = color;
    mediump vec3 average = vec3(0.0);

    average += texture(color_texture, uv + GetInvResolution() * vec2(-1.0, -1.0)).rgb;
    average += texture(color_texture, uv + GetInvResolution() * vec2(0.0, -1.0)).rgb;
    average += texture(color_texture, uv + GetInvResolution() * vec2(1.0, -1.0)).rgb;
    average += texture(color_texture, uv + GetInvResolution() * vec2(-1.0, 0.0)).rgb;
    average += color;
    average += texture(color_texture, uv + GetInvResolution() * vec2(1.0, 0.0)).rgb;
    average += texture(color_texture, uv + GetInvResolution() * vec2(-1.0, 1.0)).rgb;
    average += texture(color_texture, uv + GetInvResolution() * vec2(0.0, 1.0)).rgb;
    average += texture(color_texture, uv + GetInvResolution() * vec2(1.0, 1.0)).rgb;
    average *= 0.111111;

    minimum = min(minimum, average);
    maximum = max(maximum, average);
    mediump vec3 nw = texture(color_texture, uv + GetInvResolution() * vec2(-1.0, -1.0)).rgb;
    mediump vec3 n = texture(color_texture, uv + GetInvResolution() * vec2(0.0, -1.0)).rgb;
    mediump vec3 ne = texture(color_texture, uv + GetInvResolution() * vec2(1.0, -1.0)).rgb;
    mediump vec3 w = texture(color_texture, uv + GetInvResolution() * vec2(-1.0, 0.0)).rgb;
    mediump vec3 e = texture(color_texture, uv + GetInvResolution() * vec2(1.0, 0.0)).rgb;
    mediump vec3 sw = texture(color_texture, uv + GetInvResolution() * vec2(-1.0, 1.0)).rgb;
    mediump vec3 s = texture(color_texture, uv + GetInvResolution() * vec2(0.0, 1.0)).rgb;
    mediump vec3 se = texture(color_texture, uv + GetInvResolution() * vec2(1.0, 1.0)).rgb;
    mediump vec3 contrast_min = min(nw, min(n, min(ne, min(w, min(e, min(sw, min(s, se)))))));
    mediump vec3 contrast_max = max(nw, max(n, max(ne, max(w, max(e, max(sw, max(s, se)))))));
    minimum = min(minimum, contrast_min);
    maximum = max(maximum, contrast_max);

    mediump vec3 contrast = maximum - minimum;
    mediump vec3 detail_mask = clamp(contrast / (maximum + 0.0625), 0.0, 1.0);
    float sharpness = clamp(uniform_slot_3, 0.0, 1.0);
    mediump vec3 sharpened =
        clamp(color + (color - average) * detail_mask * sharpness * 1.5, 0.0, 1.0);

    mediump vec3 exposed = sharpened * max(uniform_slot_0, 0.0);
    mediump vec3 aces = ACES(exposed);
    mediump float luminance = dot(aces, vec3(0.2126, 0.7152, 0.0722));
    mediump vec3 saturated =
        mix(vec3(luminance), aces, max(uniform_slot_1, 0.0));

    highp vec2 vignette_uv = abs(uv * 2.0 - 1.0);
    highp float vignette_distance = max(vignette_uv.x, vignette_uv.y);
    mediump float vignette =
        1.0 - clamp(uniform_slot_2, 0.0, 1.0) *
                  smoothstep(0.55, 1.0, vignette_distance);
    saturated *= vignette;

    mediump float bayer = 0.0;
    int bx = int(mod(gl_FragCoord.x, 4.0));
    int by = int(mod(gl_FragCoord.y, 4.0));
    if (by == 0) {
        bayer = bx == 0 ? 0.0 : bx == 1 ? 8.0 : bx == 2 ? 2.0 : 10.0;
    } else if (by == 1) {
        bayer = bx == 0 ? 12.0 : bx == 1 ? 4.0 : bx == 2 ? 14.0 : 6.0;
    } else if (by == 2) {
        bayer = bx == 0 ? 3.0 : bx == 1 ? 11.0 : bx == 2 ? 1.0 : 9.0;
    } else {
        bayer = bx == 0 ? 15.0 : bx == 1 ? 7.0 : bx == 2 ? 13.0 : 5.0;
    }
    float dither = (bayer / 16.0 - 0.5) / 255.0;
    SetOutput(float4(clamp(saturated + dither, 0.0, 1.0), 1.0));
}
)";

// The Dolphin shader header is added here for drop-in compatibility with most
// of Dolphin's "glsl" shaders, which use hlsl types, hence the #define's below
// It's fairly complete, but the features it's missing are:
// The font texture for the ascii shader (Citra doesn't have an overlay font)
// GetTime (not used in any shader provided by Dolphin)
// GetOption* (used in only one shader provided by Dolphin; would require more
// configuration/frontend work)
constexpr char dolphin_shader_header[] = R"(

// hlsl to glsl types
#define float2 vec2
#define float3 vec3
#define float4 vec4
#define uint2 uvec2
#define uint3 uvec3
#define uint4 uvec4
#define int2 ivec2
#define int3 ivec3
#define int4 ivec4

// hlsl to glsl function translation
#define frac fract
#define lerp mix

// Output variable
layout (location = 0) out float4 color;
// Input coordinates
layout (location = 0) in float2 frag_tex_coord;
// Resolution
uniform float4 i_resolution;
uniform float4 o_resolution;
// Layer
uniform int layer;

uniform sampler2D color_texture;
uniform sampler2D color_texture_r;

// Interfacing functions
float4 Sample()
{
    return texture(color_texture, frag_tex_coord);
}

float4 SampleLocation(float2 location)
{
    return texture(color_texture, location);
}

float4 SampleLayer(int layer)
{
    if(layer == 0)
        return texture(color_texture, frag_tex_coord);
    else
        return texture(color_texture_r, frag_tex_coord);
}

#define SampleOffset(offset) textureOffset(color_texture, frag_tex_coord, offset)

float2 GetResolution()
{
    return i_resolution.xy;
}

float2 GetInvResolution()
{
    return i_resolution.zw;
}

float2 GetIResolution()
{
    return i_resolution.xy;
}

float2 GetIInvResolution()
{
    return i_resolution.zw;
}

float2 GetWindowResolution()
{
  return o_resolution.xy;
}

float2 GetInvWindowResolution()
{
  return o_resolution.zw;
}

float2 GetOResolution()
{
    return o_resolution.xy;
}

float2 GetOInvResolution()
{
    return o_resolution.zw;
}

float2 GetCoordinates()
{
    return frag_tex_coord;
}

void SetOutput(float4 color_in)
{
    color = color_in;
}

)";

std::vector<std::string> GetPostProcessingShaderList(bool anaglyph) {
    std::string shader_dir = FileUtil::GetUserPath(FileUtil::UserPath::ShaderDir);
    std::vector<std::string> shader_names;

    if (!FileUtil::IsDirectory(shader_dir)) {
        FileUtil::CreateDir(shader_dir);
    }

    if (anaglyph) {
        shader_dir = shader_dir + "anaglyph";
        if (!FileUtil::IsDirectory(shader_dir)) {
            FileUtil::CreateDir(shader_dir);
        }
    }

    // Would it make more sense to just add a directory list function to FileUtil?
    const auto callback = [&shader_names](u64* num_entries_out, const std::string& directory,
                                          const std::string& virtual_name) -> bool {
        const std::string physical_name = directory + DIR_SEP + virtual_name;
        if (!FileUtil::IsDirectory(physical_name)) {
            // The following is done to avoid coupling this to Qt
            std::size_t dot_pos = virtual_name.rfind(".");
            if (dot_pos != std::string::npos) {
                if (Common::ToLower(virtual_name.substr(dot_pos + 1)) == "glsl") {
                    shader_names.push_back(virtual_name.substr(0, dot_pos));
                }
            }
        }
        return true;
    };

    FileUtil::ForeachDirectoryEntry(nullptr, shader_dir, callback);

    std::sort(shader_names.begin(), shader_names.end());

    return shader_names;
}

std::string GetCinematicPostProcessingShaderCode() {
    // Build the bundled shader once; this function is used only on shader reload,
    // never from the per-frame presentation hot path.
    static const std::string bundled_shader =
        std::string(dolphin_shader_header) + cinematic_default_shader;
    return bundled_shader;
}

std::string GetPostProcessingShaderCode(bool anaglyph, std::string_view shader) {
    std::string shader_dir = FileUtil::GetUserPath(FileUtil::UserPath::ShaderDir);
    std::string shader_path;

    if (anaglyph) {
        shader_dir = shader_dir + "anaglyph";
    }

    // Examining the directory is done because the shader extension might have an odd case
    // This can be eliminated if it is specified that the shader extension must be lowercase
    const auto callback = [&shader, &shader_path](u64* num_entries_out,
                                                  const std::string& directory,
                                                  const std::string& virtual_name) -> bool {
        const std::string physical_name = directory + DIR_SEP + virtual_name;
        if (!FileUtil::IsDirectory(physical_name)) {
            // The following is done to avoid coupling this to Qt
            std::size_t dot_pos = virtual_name.rfind(".");
            if (dot_pos != std::string::npos) {
                if (Common::ToLower(virtual_name.substr(dot_pos + 1)) == "glsl" &&
                    virtual_name.substr(0, dot_pos) == shader) {
                    shader_path = physical_name;
                    return false;
                }
            }
        }
        return true;
    };

    FileUtil::ForeachDirectoryEntry(nullptr, shader_dir, callback);
    if (shader_path.empty()) {
        return "";
    }

    boost::iostreams::stream<boost::iostreams::file_descriptor_source> file;
    FileUtil::OpenFStream<std::ios_base::in>(file, shader_path);
    if (!file.is_open()) {
        return "";
    }

    std::stringstream shader_text;
    shader_text << file.rdbuf();

    return dolphin_shader_header + shader_text.str();
}

} // namespace OpenGL
