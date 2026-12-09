#version 150

// Can't moj_import in things used during startup, when resource packs don't exist.
// This is a copy of dynamicimports.glsl
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
    mat4 TextureMat;
    float LineWidth;
};

in vec4 vertexColor;
in vec4 xerrTabQuad;

out vec4 fragColor;

bool xerrHideTabBackground() {
    vec2 cornerDx = dFdx(xerrTabQuad.zw);
    vec2 cornerDy = dFdy(xerrTabQuad.zw);
    vec2 positionDx = dFdx(xerrTabQuad.xy);
    vec2 positionDy = dFdy(xerrTabQuad.xy);
    float determinant = cornerDx.x * cornerDy.y - cornerDx.y * cornerDy.x;
    if (determinant == 0.0) return false;
    vec2 axisU = (positionDx * cornerDy.y - positionDy * cornerDx.y) / determinant;
    vec2 axisV = (positionDy * cornerDx.x - positionDx * cornerDy.x) / determinant;
    float height = abs(axisU.y) + abs(axisV.y);
    float center = xerrTabQuad.x + (0.5 - xerrTabQuad.z) * axisU.x + (0.5 - xerrTabQuad.w) * axisV.x;
    ivec4 color = ivec4(round(vertexColor * 255.0));
    bool frame = all(equal(color, ivec4(0, 0, 0, 128))) && abs(center) <= 0.75 && height >= 9.99 &&
        abs((height - 1.0) / 9.0 - round((height - 1.0) / 9.0)) < 0.001;
    bool row = all(equal(color, ivec4(255, 255, 255, 32))) && abs(height - 8.0) < 0.01;
    return frame || row;
}

void main() {
    if (xerrHideTabBackground()) discard;
    vec4 color = vertexColor;
    if (color.a == 0.0) {
        discard;
    }
    fragColor = color * ColorModulator;
}
