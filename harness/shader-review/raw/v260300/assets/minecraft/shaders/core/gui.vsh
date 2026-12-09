#version 330
#extension GL_ARB_separate_shader_objects : require

// Can't moj_import in things used during startup, when resource packs don't exist.
// This is a copy of dynamicimports.glsl and projection.glsl
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(std140) uniform Projection {
    mat4 ProjMat;
};

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;

layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec4 xerrTabQuad;

void main() {
    int xerrTabCorner = gl_VertexIndex % 4;
    vec2 xerrTabCornerUv = vec2(xerrTabCorner >= 2 ? 1.0 : 0.0,
        xerrTabCorner == 1 || xerrTabCorner == 2 ? 1.0 : 0.0);
    xerrTabQuad = vec4(Position.x - round(2.0 / ProjMat[0][0]) * 0.5, Position.y, xerrTabCornerUv);
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    vertexColor = Color;
}
