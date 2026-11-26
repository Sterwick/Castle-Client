#version 330

#moj_import <minecraft:globals.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

uniform sampler2D InSampler;

in vec2 texCoord;

out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

void main() {
    vec4 src = texture(InSampler, texCoord);
    vec3 color = src.rgb * ColorModulator.x;

    // Saturation around perceptual luminance.
    float luma = dot(color, LUMA);
    color = mix(vec3(luma), color, ColorModulator.y);

    // Contrast around mid-grey.
    color = (color - 0.5) * ColorModulator.z + 0.5;

    // Small unsharp mask; ModelOffset.x carries the strength.
    if (ModelOffset.x > 0.0) {
        vec2 texel = 1.0 / ScreenSize;
        vec3 around = texture(InSampler, texCoord + vec2(texel.x, 0.0)).rgb
            + texture(InSampler, texCoord - vec2(texel.x, 0.0)).rgb
            + texture(InSampler, texCoord + vec2(0.0, texel.y)).rgb
            + texture(InSampler, texCoord - vec2(0.0, texel.y)).rgb;
        color += (color - around * 0.25) * ModelOffset.x;
    }

    // Vignette from the centre of the screen.
    float distanceFromCentre = distance(texCoord, vec2(0.5));
    float vignette = smoothstep(0.35, 0.82, distanceFromCentre);
    color *= 1.0 - ColorModulator.w * vignette;

    fragColor = vec4(clamp(color, 0.0, 1.0), src.a);
}
