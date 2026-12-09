#version 150

in vec3 Position;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vertexColor;
out vec4 xerrTabQuad;

void main() {
    int xerrTabCorner = gl_VertexID % 4;
    vec2 xerrTabCornerUv = vec2(xerrTabCorner >= 2 ? 1.0 : 0.0,
        xerrTabCorner == 1 || xerrTabCorner == 2 ? 1.0 : 0.0);
    xerrTabQuad = vec4(Position.x - round(2.0 / ProjMat[0][0]) * 0.5, Position.y, xerrTabCornerUv);
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    vertexColor = Color;
}
