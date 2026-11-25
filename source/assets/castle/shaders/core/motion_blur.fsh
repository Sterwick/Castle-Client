#version 330

#moj_import <minecraft:dynamictransforms.glsl>

uniform sampler2D InSampler;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec4 color = texture(InSampler, texCoord);
    // RGB stays at full strength; the colour modulator's alpha becomes the
    // translucency blend factor that mixes the previous frame over the world.
    fragColor = vec4(color.rgb, color.a * ColorModulator.a);
}
