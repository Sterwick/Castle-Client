#version 330

#ifdef CASTLE_DRAW_ROWS
layout(std140) uniform ChunkSection {
    highp ivec4 CastleDrawRows[128];
};

layout(std140) uniform ChunkSectionGlobals {
    mat4 ModelViewMat;
};
#else
layout(std140) uniform ChunkSection {
    mat4 ModelViewMat;
    float ChunkVisibility;
    ivec2 TextureSize;
    ivec3 ChunkPosition;
};
#endif
