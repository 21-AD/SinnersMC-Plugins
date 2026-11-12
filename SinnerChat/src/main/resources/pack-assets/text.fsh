#version 330
#extension GL_ARB_separate_shader_objects : require

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
#include <minecraft:fog.glsl>
#endif

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:projection.glsl>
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

bool isAnimatedGlyphFrameCount(int frameCount) {
    ${ANIMATED_GLYPH_FRAME_COUNTS}
    return false;
}

bool decodeSinnerChatFrame(out int frameCount, out int frameIndex) {
    ivec3 encoded = ivec3(round(vertexColor.rgb * 255.0));
    frameCount = encoded.g;
    frameIndex = encoded.b;
    return encoded.r == 254 && frameIndex < frameCount && isAnimatedGlyphFrameCount(frameCount);
}

bool decodeAnimatedChatColor(out int paletteIndex) {
    ivec3 encoded = ivec3(round(vertexColor.rgb * 255.0));
    paletteIndex = encoded.r;
    return encoded.b == 254 && encoded.g == 1 && paletteIndex <= 253;
}

int animatedChatColorFrameCount(int paletteIndex) {
    ${ANIMATED_COLOR_FRAME_COUNTS}
    return 0;
}

vec3 animatedChatColor(int paletteIndex, int frameIndex) {
    ${ANIMATED_COLOR_CASES}
    return vec3(1.0);
}

${SPATIAL_GIF_SHADER}

bool decodeSpatialChatColor(out int paletteIndex) {
    ivec3 encoded = ivec3(round(vertexColor.rgb * 255.0));
    paletteIndex = encoded.r;
    return encoded.b == 254 && encoded.g == 2 && spatialFrameCount(paletteIndex) > 0;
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
        if (decodeSpatialChatColor(paletteIndex)) {
            color = texColor * spatialGifColor(paletteIndex) * vec4(1.0, 1.0, 1.0, vertexColor.a) * ColorModulator;
        } else if (decodeAnimatedChatColor(paletteIndex)) {
            int paletteFrames = animatedChatColorFrameCount(paletteIndex);
            if (paletteFrames > 0) {
                int activeFrame = int(floor(mod(GameTime * 24000.0 / float(${FRAME_TIME_TICKS}), float(paletteFrames))));
                vec3 tint = animatedChatColor(paletteIndex, activeFrame);
                color = texColor * vec4(tint, vertexColor.a) * ColorModulator;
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