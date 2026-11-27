#version 330

vec4 sample_lightmap(sampler2D lightMap, ivec2 uv) {
    // Castle Client: pack world programs stash the face and block id in the high
    // bits of UV2. Vanilla never uses them, so mask back to the 0..240 lightmap.
    ivec2 lightmapUv = ivec2(uv.x & 255, uv.y & 255);
    return texture(lightMap, clamp((vec2(lightmapUv) / 256.0) + 0.5 / 16.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0)));
}
