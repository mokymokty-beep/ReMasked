uniform float uniform_slot_0;
uniform float uniform_slot_1;
uniform float uniform_slot_2;
uniform float uniform_slot_3;

mediump float3 ACES(mediump float3 color) {
    const mediump float a = 2.51;
    const mediump float b = 0.03;
    const mediump float c = 2.43;
    const mediump float d = 0.59;
    const mediump float e = 0.14;
    return clamp((color * (a * color + b)) /
                 (color * (c * color + d) + e),
                 0.0, 1.0);
}

void main() {
    highp vec2 uv = GetCoordinates();
    mediump vec3 color = texture(color_texture, uv).rgb;

    mediump vec3 rgbM = color;
    mediump vec3 rgbNW = texture(color_texture, uv + GetInvResolution() * vec2(-1.0, -1.0)).rgb;
    mediump vec3 rgbN = texture(color_texture, uv + GetInvResolution() * vec2(0.0, -1.0)).rgb;
    mediump vec3 rgbNE = texture(color_texture, uv + GetInvResolution() * vec2(1.0, -1.0)).rgb;
    mediump vec3 rgbW = texture(color_texture, uv + GetInvResolution() * vec2(-1.0, 0.0)).rgb;
    mediump vec3 rgbE = texture(color_texture, uv + GetInvResolution() * vec2(1.0, 0.0)).rgb;
    mediump vec3 rgbSW = texture(color_texture, uv + GetInvResolution() * vec2(-1.0, 1.0)).rgb;
    mediump vec3 rgbS = texture(color_texture, uv + GetInvResolution() * vec2(0.0, 1.0)).rgb;
    mediump vec3 rgbSE = texture(color_texture, uv + GetInvResolution() * vec2(1.0, 1.0)).rgb;

    mediump vec3 minimum = min(rgbM, min(rgbN, min(rgbE, min(rgbS, rgbW))));
    minimum = min(minimum, min(rgbNW, min(rgbNE, min(rgbSW, rgbSE))));
    mediump vec3 maximum = max(rgbM, max(rgbN, max(rgbE, max(rgbS, rgbW))));
    maximum = max(maximum, max(rgbNW, max(rgbNE, max(rgbSW, rgbSE))));

    mediump vec3 average =
        (rgbNW + rgbN + rgbNE + rgbW + rgbM + rgbE + rgbSW + rgbS + rgbSE) * 0.111111;
    mediump vec3 contrast = (maximum - minimum);
    mediump vec3 detail_mask = clamp(contrast / (maximum + 0.0625), 0.0, 1.0);
    float sharpness = clamp(uniform_slot_3, 0.0, 1.0);
    rgbM = clamp(rgbM + (rgbM - average) * detail_mask * sharpness * 1.5, 0.0, 1.0);

    mediump vec3 exposed = rgbM * max(uniform_slot_0, 0.0);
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

    int pixel_x = int(mod(gl_FragCoord.x, 4.0));
    int pixel_y = int(mod(gl_FragCoord.y, 4.0));
    mediump float bayer_value =
        pixel_y == 0 ? (pixel_x == 0 ? 0.0 : pixel_x == 1 ? 8.0 :
                        pixel_x == 2 ? 2.0 : 10.0) :
        pixel_y == 1 ? (pixel_x == 0 ? 12.0 : pixel_x == 1 ? 4.0 :
                        pixel_x == 2 ? 14.0 : 6.0) :
        pixel_y == 2 ? (pixel_x == 0 ? 3.0 : pixel_x == 1 ? 11.0 :
                        pixel_x == 2 ? 1.0 : 9.0) :
                       (pixel_x == 0 ? 15.0 : pixel_x == 1 ? 7.0 :
                        pixel_x == 2 ? 13.0 : 5.0);
    mediump float dither = (bayer_value / 16.0 - 0.5) / 255.0;
    SetOutput(float4(clamp(saturated + dither, 0.0, 1.0), 1.0));
}
