#version 330
#extension GL_ARB_separate_shader_objects : require

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
#include <minecraft:fog.glsl>
#endif

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:oit.glsl>

uniform sampler2D Sampler0;

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
#endif

layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec2 texCoord0;

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

bool decodeSinnerChatFrame(out int frameCount, out int frameIndex) {
    float scale = max(max(vertexColor.r, vertexColor.g), vertexColor.b);
    if (scale < 0.0001) {
        return false;
    }

    vec3 encoded = vertexColor.rgb / scale;
    int marker = int(round(encoded.r * 254.0));
    frameCount = int(round(encoded.g * 254.0));
    frameIndex = int(round(encoded.b * 254.0));
    return marker == 254 && frameCount >= 2 && frameCount <= 254 && frameIndex < frameCount;
}

bool decodeAnimatedChatColor(out int paletteIndex) {
    float scale = max(max(vertexColor.r, vertexColor.g), vertexColor.b);
    if (scale < 0.0001) {
        return false;
    }

    vec3 encoded = vertexColor.rgb / scale;
    int marker = int(round(encoded.b * 254.0));
    paletteIndex = int(round(encoded.r * 254.0));
    return marker == 254 && encoded.g < 0.001 && paletteIndex >= 0 && paletteIndex <= 253;
}

int animatedChatColorFrameCount(int paletteIndex) {
    ${ANIMATED_COLOR_FRAME_COUNTS}
    return 0;
}

vec3 animatedChatColor(int paletteIndex, int frameIndex) {
    ${ANIMATED_COLOR_CASES}
    return vec3(1.0);
}

vec4 applySinnerChatFog(vec4 color) {
    #ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
    #endif

    #if !defined(IS_SEE_THROUGH) && !defined(IS_GUI)
        #ifdef OIT_ACCUMULATE
        vec4 fogColor = vec4(FogColor.rgb * color.a, FogColor.a);
        #else
        vec4 fogColor = FogColor;
        #endif
        color = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance,
            FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, fogColor);
    #endif

    return color;
}

void main() {
    #ifdef IS_GRAYSCALE
    vec4 texColor = texture(Sampler0, texCoord0).rrrr;
    #else
    vec4 texColor = texture(Sampler0, texCoord0);
    #endif

    vec4 color;
    int frameCount;
    int frameIndex;
    if (decodeSinnerChatFrame(frameCount, frameIndex)) {
        float frameDuration = float(frameCount * ${FRAME_TIME_TICKS});
        int activeFrame = int(floor(mod(GameTime * 24000.0, frameDuration) / float(${FRAME_TIME_TICKS})));
        if (frameIndex != activeFrame) {
            discard;
        }
        color = texColor * ColorModulator;
    } else {
        int paletteIndex;
        if (decodeAnimatedChatColor(paletteIndex)) {
            int paletteFrames = animatedChatColorFrameCount(paletteIndex);
            if (paletteFrames > 0) {
                int activeFrame = int(floor(mod(GameTime * 24000.0 / float(${FRAME_TIME_TICKS}), float(paletteFrames))));
                vec3 tint = animatedChatColor(paletteIndex, activeFrame);
                color = vec4(tint, texColor.a * vertexColor.a) * ColorModulator;
            } else {
                color = texColor * vertexColor * ColorModulator;
            }
        } else {
            color = texColor * vertexColor * ColorModulator;
        }
    }

    if (color.a < 0.1) {
        discard;
    }

    #ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
    #else
    fragColor = applySinnerChatFog(color);
    #endif
}