#version 330

/*
 * Castle Client: Cinematic Shaders.
 *
 * A single, original post pass written for the 26.2 renderer. It runs after the
 * world has been drawn (and after Eagler 26.2 Optimized, if that is on) and
 * before the hand and GUI passes, so the world is graded while the interface
 * keeps its normal colours.
 *
 * The look is a light film grade rather than a full shaderpack: a mild unsharp
 * mask for crispness, cool shadows and warm highlights, a little extra
 * contrast and saturation, and a depth-aware vignette that leaves the sky
 * alone. Reverse Z means sky/no-geometry pixels have depth 0.
 */

uniform sampler2D SceneSampler;
uniform sampler2D SceneDepthSampler;

in vec2 texCoord;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(std140) uniform CinematicConfig {
    float Strength;
};

out vec4 fragColor;

void main() {
    vec2 uv = texCoord;
    vec3 color = texture(SceneSampler, uv).rgb;

    // Unsharp mask: keeps block edges readable without haloing.
    vec2 texel = 1.0 / InSize;
    vec3 blur = texture(SceneSampler, uv + vec2(texel.x, 0.0)).rgb
              + texture(SceneSampler, uv - vec2(texel.x, 0.0)).rgb
              + texture(SceneSampler, uv + vec2(0.0, texel.y)).rgb
              + texture(SceneSampler, uv - vec2(0.0, texel.y)).rgb;
    blur *= 0.25;
    color = mix(color, color + (color - blur) * 1.15, Strength);

    // Split tone: cool the shadows and warm the highlights.
    float luma = dot(color, vec3(0.2126, 0.7152, 0.0722));
    vec3 shadows = vec3(0.94, 0.98, 1.10);
    vec3 highlights = vec3(1.06, 1.01, 0.94);
    color *= mix(shadows, highlights, smoothstep(0.25, 0.75, luma));

    // Gentle contrast S-curve and saturation lift.
    color = (color - 0.5) * 1.06 + 0.5;
    color = mix(vec3(luma), color, 1.12);

    // Depth-aware vignette: geometry only, so the horizon stays bright.
    float sampledDepth = texture(SceneDepthSampler, uv).r;
    float depth = sampledDepth > 0.0 && sampledDepth <= 1.0 ? sampledDepth : 0.0;
    float geometry = step(0.000001, depth);
    vec2 centered = uv * 2.0 - 1.0;
    float vignette = smoothstep(1.25, 0.35, length(centered));
    color *= mix(1.0, vignette, 0.32 * geometry * Strength);

    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
