#version 330
#extension GL_ARB_separate_shader_objects : require

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
#include <minecraft:fog.glsl>
#include <minecraft:sample_lightmap.glsl>
#endif

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:globals.glsl>

uniform sampler2D Sampler0;

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
layout(location = 3) in ivec2 UV2;
#endif

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
uniform sampler2D Sampler2;
layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
#endif

layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec2 texCoord0;
layout(location = 4) out vec2 texCoord1;
layout(location = 5) out float isAnimated;

// --- 动画 Unicode 解析逻辑 ---
// 验证纹理数据中的特定"魔法"值
bool validateProperty2(vec4 data) {
    return ivec2(round(data.zw * 255.0)) == ivec2(75, 1);
}

// 解码动画纹理的属性（尺寸、帧数、循环时间等）
bool decodeProperties0(in ivec2 coord, out ivec2 dim, out int frame_dim,
                       out int nframes, out float time) {
    vec4 magic = texelFetch(Sampler0, coord, 0);
    // 检查是否为动画纹理的标识符
    if (ivec4(round(magic * 255.0)) != ivec4(149, 213, 75, 1)) {
        return false;
    }

    vec4 dim_in = texelFetch(Sampler0, coord + ivec2(1, 0), 0);
    if (!validateProperty2(dim_in)) {
        return false;
    }

    dim = ivec2(round(dim_in.xy * 255.0));

    vec4 frame_data = texelFetch(Sampler0, coord + ivec2(2, 0), 0);
    if (!validateProperty2(frame_data)) {
        return false;
    }

    frame_dim = int(round(frame_data.x * 255.0));
    nframes = int(round(frame_data.y * 255.0));

    vec4 packed_time = texelFetch(Sampler0, coord + ivec2(3, 0), 0);
    if (!validateProperty2(packed_time)) {
        return false;
    }

    time = packed_time.x * 255.0 + packed_time.y;
    return true;
}

// 检查并解码纹理中编码的动画属性
bool decodeProperties(in vec2 uv, out ivec2 dim, out int frame_dim, out int nframes,
                      out float time, out ivec2 size, out vec2 origin) {
    vec2 texSize = vec2(textureSize(Sampler0, 0));
    size = ivec2(texSize);

    ivec2 coord = ivec2(uv * texSize);
    if (decodeProperties0(coord, dim, frame_dim, nframes, time)) {
        origin = uv;
        return true;
    }

    vec4 uv_offset = texelFetch(Sampler0, coord, 0);
    if (!validateProperty2(uv_offset)) {
        return false;
    }

    ivec2 pointing = coord - ivec2(round(uv_offset.xy * 255.0));
    origin = vec2(pointing) / texSize;

    return decodeProperties0(pointing, dim, frame_dim, nframes, time);
}
// --- 动画 Unicode 解析逻辑结束 ---

layout(location = 6) flat out int xerrScreenMask;
layout(location = 7) flat out float xerrScreenMaskProgress;
layout(location = 8) flat out vec4 xerrScreenMaskData0;
layout(location = 9) flat out vec4 xerrScreenMaskData1;
layout(location = 10) flat out vec4 xerrScreenMaskData2;
layout(location = 11) out vec2 xerrScreenUv;
layout(location = 12) flat out int xerrAvatarKind;
layout(location = 13) flat out ivec2 xerrAvatarSkinOrigin;
layout(location = 14) out vec2 xerrAvatarUV;
layout(location = 15) flat out vec4 xerrAvatarFrame;
layout(location = 16) flat out vec4 xerrAvatarHead;
layout(location = 17) flat out vec4 xerrAvatarRightArm;
layout(location = 18) flat out vec4 xerrAvatarLeftArm;
layout(location = 19) flat out vec4 xerrAvatarLegs;
layout(location = 20) flat out vec4 xerrAvatarCamera;
layout(location = 21) flat out float xerrAvatarLift;

// A small immutable bitmap atlas carries local pixel coordinates, output height and coverage.
// Validate the complete six-pixel envelope so ordinary text/images can never become avatar pixels.
bool xerrAvatarReadRaster(out vec2 corner, out ivec4 data) {
    ivec2 atlasSize = textureSize(Sampler0, 0);
    ivec2 pixel = ivec2(UV0 * vec2(atlasSize));
    if (any(lessThan(pixel, ivec2(0))) || any(greaterThanEqual(pixel, atlasSize))) return false;
    ivec4 mark = ivec4(round(texelFetch(Sampler0, pixel, 0) * 255.0));
    if (mark.r != 88 || mark.g != 76 || mark.b < 1 || mark.b > 4 || mark.a != 255) return false;
    corner = vec2(mark.b == 2 || mark.b == 3 ? 1.0 : 0.0, mark.b >= 3 ? 1.0 : 0.0);
    ivec2 origin = pixel - ivec2(corner * 5.0);
    if (any(lessThan(origin, ivec2(0))) || any(greaterThanEqual(origin + ivec2(5), atlasSize))) return false;
    ivec4 first = ivec4(round(texelFetch(Sampler0, origin + ivec2(1, 1), 0) * 255.0));
    ivec4 second = ivec4(round(texelFetch(Sampler0, origin + ivec2(2, 1), 0) * 255.0));
    data = ivec4(first.rg, first.b + second.r * 256, second.g);
    if (first.a != 255 || second.a != 255 || second.b != 1 || data.x >= 30 || data.y >= 40 ||
        data.z < 1 || data.z > 256 || data.w < 1 || data.w > 8) return false;
    for (int point = 0; point < 4; ++point) {
        ivec2 c = ivec2(point == 1 || point == 2 ? 1 : 0, point >= 2 ? 1 : 0);
        ivec2 p = origin + c * 5;
        ivec2 inward = ivec2(1) - c * 2;
        if (any(notEqual(ivec4(round(texelFetch(Sampler0, p, 0) * 255.0)), ivec4(88, 76, point + 1, 255))) ||
            any(notEqual(ivec4(round(texelFetch(Sampler0, p + inward, 0) * 255.0)), first)) ||
            any(notEqual(ivec4(round(texelFetch(Sampler0, p + ivec2(inward.x * 2, inward.y), 0) * 255.0)), second))) return false;
    }
    return true;
}


void main() {
            float xerrOpacity = 1.0;
            bool xerrScreenColorOverride = false;
            bool xerrBitmapColorOverride = false;
            vec3 xerrScreenColor = vec3(1.0);
            xerrScreenMask = 0;
            xerrScreenMaskProgress = 0.0;
            xerrScreenMaskData0 = vec4(0.0);
            xerrScreenMaskData1 = vec4(0.0);
            xerrScreenMaskData2 = vec4(0.0);
            xerrScreenUv = vec2(0.0);
            vec3 xerrAvatarBasePosition = Position;
vec2 xerrAvatarRasterCorner = vec2(0.0);
ivec4 xerrAvatarRasterData = ivec4(0);
bool xerrAvatarRaster = ProjMat[3].x == -1.0 && xerrAvatarReadRaster(xerrAvatarRasterCorner, xerrAvatarRasterData);
#ifdef IS_GUI
            vec3 pos = Position;
        vec2 ui = ceil(2.0 / vec2(ProjMat[0][0], -ProjMat[1][1]));
        if (ProjMat[3].x == -1.0) {
            bool xerrBitmapHandled = false;
                        float xerrScreenCenteredX = pos.x - ui.x * 0.5;
            bool xerrScreenTop = xerrScreenCenteredX > 3147776.0 && xerrScreenCenteredX < 3297280.0;
            bool xerrScreenBottom = xerrScreenCenteredX > -3143680.0 && xerrScreenCenteredX < -2994176.0;
            if (xerrScreenTop || xerrScreenBottom) {
                int xerrScreenId = int(floor((xerrScreenCenteredX + (xerrScreenTop ? -3145728.0 : 3145728.0)) / 4096.0 + 0.5));
                bool xerrScreenKnown=false; bool xerrScreenAspect=false;
                int xerrScreenKind=0; int xerrScreenStyle=0; int xerrScreenPattern=0; int xerrScreenDirection=0; int xerrScreenMode=0; int xerrScreenAnimation=0;
                int xerrScreenEase=0; int xerrScreenEnterEffect=0; int xerrScreenExitEffect=0;
                int xerrScreenEnterEase=0; int xerrScreenExitEase=0;
                float xerrScreenFixed=0.0; float xerrScreenRatio=2.39; float xerrScreenProgress=0.0;
                float xerrScreenLayerOpacity=1.0; float xerrScreenAngle=0.0; float xerrScreenWidth=0.0;
                float xerrScreenEnterPart=0.0; float xerrScreenExitStart=1.0; float xerrScreenExitPart=0.0;
                float xerrScreenRotation=0.0; float xerrScreenDistance=80.0; float xerrScreenOvershoot=1.15;
                float xerrScreenSoftness=0.0; float xerrScreenCount=8.0; float xerrScreenColumns=12.0; float xerrScreenRows=7.0;
                float xerrScreenStagger=0.0; float xerrScreenSeed=0.0; float xerrScreenStartAngle=-1.57079633; bool xerrScreenClockwise=true;
                vec2 xerrScreenAnchor=vec2(0.5); vec2 xerrScreenOffset=vec2(0.0); vec2 xerrScreenSize=vec2(0.0);
                vec3 xerrScreenLayerColor=vec3(1.0);
                switch (xerrScreenId) {
                    case 2: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=0.00000000; xerrScreenRatio=2.39000000; xerrScreenProgress=0.00000000; xerrScreenLayerOpacity=0.00000000; xerrScreenAspect=true; break;
case 3: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=36.00000000; xerrScreenRatio=2.39000000; xerrScreenProgress=1.00000000; xerrScreenLayerOpacity=1.00000000; xerrScreenAspect=true; break;
case 4: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=3.27062988; xerrScreenRatio=2.39000000; xerrScreenProgress=0.09085083; xerrScreenLayerOpacity=0.09085083; xerrScreenAspect=true; break;
case 5: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=35.99890137; xerrScreenRatio=2.39000000; xerrScreenProgress=0.99996948; xerrScreenLayerOpacity=0.99996948; xerrScreenAspect=true; break;
case 6: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=6.33691406; xerrScreenRatio=2.39000000; xerrScreenProgress=0.17602539; xerrScreenLayerOpacity=0.17602539; xerrScreenAspect=true; break;
case 7: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=35.99121094; xerrScreenRatio=2.39000000; xerrScreenProgress=0.99975586; xerrScreenLayerOpacity=0.99975586; xerrScreenAspect=true; break;
case 8: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=9.20544434; xerrScreenRatio=2.39000000; xerrScreenProgress=0.25570679; xerrScreenLayerOpacity=0.25570679; xerrScreenAspect=true; break;
case 9: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=35.97033691; xerrScreenRatio=2.39000000; xerrScreenProgress=0.99917603; xerrScreenLayerOpacity=0.99917603; xerrScreenAspect=true; break;
case 10: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=11.88281250; xerrScreenRatio=2.39000000; xerrScreenProgress=0.33007813; xerrScreenLayerOpacity=0.33007813; xerrScreenAspect=true; break;
case 11: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=35.92968750; xerrScreenRatio=2.39000000; xerrScreenProgress=0.99804688; xerrScreenLayerOpacity=0.99804688; xerrScreenAspect=true; break;
case 12: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=14.37561035; xerrScreenRatio=2.39000000; xerrScreenProgress=0.39932251; xerrScreenLayerOpacity=0.39932251; xerrScreenAspect=true; break;
case 13: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=35.86267090; xerrScreenRatio=2.39000000; xerrScreenProgress=0.99618530; xerrScreenLayerOpacity=0.99618530; xerrScreenAspect=true; break;
case 14: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=16.69042969; xerrScreenRatio=2.39000000; xerrScreenProgress=0.46362305; xerrScreenLayerOpacity=0.46362305; xerrScreenAspect=true; break;
case 15: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=35.76269531; xerrScreenRatio=2.39000000; xerrScreenProgress=0.99340820; xerrScreenLayerOpacity=0.99340820; xerrScreenAspect=true; break;
case 16: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=18.83386230; xerrScreenRatio=2.39000000; xerrScreenProgress=0.52316284; xerrScreenLayerOpacity=0.52316284; xerrScreenAspect=true; break;
case 17: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=35.62316895; xerrScreenRatio=2.39000000; xerrScreenProgress=0.98953247; xerrScreenLayerOpacity=0.98953247; xerrScreenAspect=true; break;
case 18: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=20.81250000; xerrScreenRatio=2.39000000; xerrScreenProgress=0.57812500; xerrScreenLayerOpacity=0.57812500; xerrScreenAspect=true; break;
case 19: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=35.43750000; xerrScreenRatio=2.39000000; xerrScreenProgress=0.98437500; xerrScreenLayerOpacity=0.98437500; xerrScreenAspect=true; break;
case 20: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=22.63293457; xerrScreenRatio=2.39000000; xerrScreenProgress=0.62869263; xerrScreenLayerOpacity=0.62869263; xerrScreenAspect=true; break;
case 21: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=35.19909668; xerrScreenRatio=2.39000000; xerrScreenProgress=0.97775269; xerrScreenLayerOpacity=0.97775269; xerrScreenAspect=true; break;
case 22: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=24.30175781; xerrScreenRatio=2.39000000; xerrScreenProgress=0.67504883; xerrScreenLayerOpacity=0.67504883; xerrScreenAspect=true; break;
case 23: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=34.90136719; xerrScreenRatio=2.39000000; xerrScreenProgress=0.96948242; xerrScreenLayerOpacity=0.96948242; xerrScreenAspect=true; break;
case 24: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=25.82556152; xerrScreenRatio=2.39000000; xerrScreenProgress=0.71737671; xerrScreenLayerOpacity=0.71737671; xerrScreenAspect=true; break;
case 25: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=34.53771973; xerrScreenRatio=2.39000000; xerrScreenProgress=0.95938110; xerrScreenLayerOpacity=0.95938110; xerrScreenAspect=true; break;
case 26: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=27.21093750; xerrScreenRatio=2.39000000; xerrScreenProgress=0.75585938; xerrScreenLayerOpacity=0.75585938; xerrScreenAspect=true; break;
case 27: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=34.10156250; xerrScreenRatio=2.39000000; xerrScreenProgress=0.94726563; xerrScreenLayerOpacity=0.94726563; xerrScreenAspect=true; break;
case 28: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=28.46447754; xerrScreenRatio=2.39000000; xerrScreenProgress=0.79067993; xerrScreenLayerOpacity=0.79067993; xerrScreenAspect=true; break;
case 29: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=33.58630371; xerrScreenRatio=2.39000000; xerrScreenProgress=0.93295288; xerrScreenLayerOpacity=0.93295288; xerrScreenAspect=true; break;
case 30: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=29.59277344; xerrScreenRatio=2.39000000; xerrScreenProgress=0.82202148; xerrScreenLayerOpacity=0.82202148; xerrScreenAspect=true; break;
case 31: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=32.98535156; xerrScreenRatio=2.39000000; xerrScreenProgress=0.91625977; xerrScreenLayerOpacity=0.91625977; xerrScreenAspect=true; break;
case 32: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=30.60241699; xerrScreenRatio=2.39000000; xerrScreenProgress=0.85006714; xerrScreenLayerOpacity=0.85006714; xerrScreenAspect=true; break;
case 33: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=32.29211426; xerrScreenRatio=2.39000000; xerrScreenProgress=0.89700317; xerrScreenLayerOpacity=0.89700317; xerrScreenAspect=true; break;
case 34: xerrScreenKnown=true; xerrScreenKind=1; xerrScreenFixed=31.50000000; xerrScreenRatio=2.39000000; xerrScreenProgress=0.87500000; xerrScreenLayerOpacity=0.87500000; xerrScreenAspect=true; break;
                    case 1: xerrScreenKnown=true; xerrScreenKind=3; xerrScreenStyle=1; xerrScreenPattern=2; xerrScreenDirection=0; xerrScreenMode=0; xerrScreenAngle=0.00000000; xerrScreenWidth=160.00000000; xerrScreenEase=2; xerrScreenExitEase=1; xerrScreenEnterPart=0.31034483; xerrScreenExitStart=0.68965517; xerrScreenExitPart=0.31034483; xerrScreenAnchor=vec2(0.50000000,0.50000000); xerrScreenSoftness=0.00800000; xerrScreenCount=8.00000000; xerrScreenColumns=12.00000000; xerrScreenRows=7.00000000; xerrScreenStagger=0.00000000; xerrScreenSeed=0.00000000; xerrScreenStartAngle=-1.57079633; xerrScreenClockwise=true; xerrScreenLayerColor=vec3(0.14117647,0.13725490,0.12549020); xerrScreenLayerOpacity=1.00000000; break;
case 35: xerrScreenKnown=true; xerrScreenKind=3; xerrScreenStyle=1; xerrScreenPattern=0; xerrScreenDirection=0; xerrScreenMode=0; xerrScreenAngle=-0.24932800; xerrScreenWidth=160.00000000; xerrScreenEase=3; xerrScreenExitEase=3; xerrScreenEnterPart=0.40909091; xerrScreenExitStart=0.59090909; xerrScreenExitPart=0.40909091; xerrScreenAnchor=vec2(0.50000000,0.50000000); xerrScreenSoftness=0.00000000; xerrScreenCount=8.00000000; xerrScreenColumns=12.00000000; xerrScreenRows=7.00000000; xerrScreenStagger=0.00000000; xerrScreenSeed=0.00000000; xerrScreenStartAngle=-1.57079633; xerrScreenClockwise=true; xerrScreenLayerColor=vec3(0.96862745,0.78431373,0.24313725); xerrScreenLayerOpacity=1.00000000; break;
case 36: xerrScreenKnown=true; xerrScreenKind=4; xerrScreenAnchor=vec2(0.50000000,0.50000000); xerrScreenOffset=vec2(0.00000000,-0.00000000); xerrScreenSize=vec2(192.00000000,96.67132867); xerrScreenRotation=0.00000000; xerrScreenEnterPart=0.30769231; xerrScreenExitStart=0.76923077; xerrScreenExitPart=0.23076923; xerrScreenEnterEffect=3; xerrScreenExitEffect=1; xerrScreenEnterEase=2; xerrScreenExitEase=1; xerrScreenDistance=80.00000000; xerrScreenOvershoot=1.14000000; xerrScreenLayerColor=vec3(1.00000000,1.00000000,1.00000000); xerrScreenLayerOpacity=1.00000000; break;
                    default: break;
                }
                if (xerrScreenKnown) {
                    // 26.3 parses GLSL as Vulkan/SPIR-V even when its final renderer is OpenGL.
                    #ifdef VULKAN
                    int xerrScreenCorner = gl_VertexIndex % 4;
                    #else
                    int xerrScreenCorner = gl_VertexID % 4;
                    #endif
                    bool xerrScreenRight = xerrScreenCorner >= 2;
                    bool xerrScreenLower = xerrScreenCorner == 1 || xerrScreenCorner == 2;
                    if (xerrScreenKind == 1) {
                        float xerrScreenHeight = xerrScreenAspect ? max(0.0, (ui.y - ui.x / xerrScreenRatio) * 0.5) * xerrScreenProgress : xerrScreenFixed;
                        xerrScreenHeight = clamp(xerrScreenHeight, 0.0, ui.y * 0.5);
                        pos.x = xerrScreenRight ? ui.x : 0.0;
                        pos.y = xerrScreenTop ? (xerrScreenLower ? xerrScreenHeight : 0.0) : (xerrScreenLower ? ui.y : ui.y - xerrScreenHeight);
                        xerrOpacity = xerrScreenLayerOpacity;
                    } else {
                        float xerrP = clamp(round(Color.r * 255.0) / 255.0, 0.0, 1.0);
                        float xerrEased = xerrP;
                        if (xerrScreenEase == 1) xerrEased = xerrP * xerrP * xerrP;
                        else if (xerrScreenEase == 2) xerrEased = 1.0 - pow(1.0 - xerrP, 3.0);
                        else if (xerrScreenEase == 3) xerrEased = xerrP < 0.5 ? 4.0 * xerrP * xerrP * xerrP : 1.0 - pow(-2.0 * xerrP + 2.0, 3.0) * 0.5;
                        xerrScreenColorOverride = true;
                        xerrScreenColor = xerrScreenLayerColor;
                        if (xerrScreenKind == 2) {
                            pos.x = xerrScreenRight ? ui.x : 0.0;
                            pos.y = xerrScreenLower ? ui.y : 0.0;
                            float xerrAlpha = 1.0;
                            if (xerrScreenAnimation == 1) xerrAlpha = xerrEased;
                            else if (xerrScreenAnimation == 2) xerrAlpha = 1.0 - xerrEased;
                            else if (xerrScreenAnimation == 3) xerrAlpha = sin(3.14159265 * xerrEased);
                            else if (xerrScreenAnimation == 4) xerrAlpha = abs(sin(6.28318531 * xerrEased));
                            xerrOpacity = xerrScreenLayerOpacity * xerrAlpha;
                        } else if (xerrScreenKind == 3) {
                            bool xerrHorizontal = xerrScreenDirection < 2;
                            bool xerrReverse = xerrScreenDirection == 1 || xerrScreenDirection == 3;
                            if (xerrScreenStyle == 0 && xerrScreenPattern == 0) {
                                float xerrTotal = xerrHorizontal ? ui.x : ui.y;
                                float xerrCross = xerrHorizontal ? ui.y : ui.x;
                                float xerrSkew = xerrScreenAngle * xerrCross;
                                float xerrCrossCorner = (xerrHorizontal ? (xerrScreenLower ? 1.0 : 0.0) : (xerrScreenRight ? 1.0 : 0.0)) - 0.5;
                                float xerrMargin = abs(xerrSkew) + xerrScreenWidth + 2.0;
                                float xerrCenter = mix(-xerrMargin, xerrTotal + xerrMargin, xerrEased);
                                float xerrA = xerrCenter - xerrScreenWidth * 0.5 + xerrCrossCorner * xerrSkew;
                                float xerrB = xerrCenter + xerrScreenWidth * 0.5 + xerrCrossCorner * xerrSkew;
                                if (xerrReverse) { float xerrOldA=xerrA; xerrA=xerrTotal-xerrB; xerrB=xerrTotal-xerrOldA; }
                                if (xerrHorizontal) {
                                    pos.x = xerrScreenRight ? xerrB : xerrA;
                                    pos.y = xerrScreenLower ? ui.y : 0.0;
                                } else {
                                    pos.x = xerrScreenRight ? ui.x : 0.0;
                                    pos.y = xerrScreenLower ? xerrB : xerrA;
                                }
                            } else {
                                float xerrAmount = xerrEased;
                                if (xerrScreenEnterPart > 0.0 || xerrScreenExitPart > 0.0) {
                                    if (xerrScreenExitPart > 0.0 && xerrP >= xerrScreenExitStart) {
                                        float xerrExitP=clamp((xerrP-xerrScreenExitStart)/xerrScreenExitPart,0.0,1.0);
                                        if (xerrScreenExitEase == 1) xerrExitP=xerrExitP*xerrExitP*xerrExitP;
                                        else if (xerrScreenExitEase == 2) xerrExitP=1.0-pow(1.0-xerrExitP,3.0);
                                        else if (xerrScreenExitEase == 3) xerrExitP=xerrExitP<0.5?4.0*xerrExitP*xerrExitP*xerrExitP:1.0-pow(-2.0*xerrExitP+2.0,3.0)*0.5;
                                        xerrAmount=1.0-xerrExitP;
                                    } else if (xerrScreenEnterPart > 0.0 && xerrP < xerrScreenEnterPart) {
                                        float xerrEnterP=clamp(xerrP/xerrScreenEnterPart,0.0,1.0);
                                        if (xerrScreenEase == 1) xerrEnterP=xerrEnterP*xerrEnterP*xerrEnterP;
                                        else if (xerrScreenEase == 2) xerrEnterP=1.0-pow(1.0-xerrEnterP,3.0);
                                        else if (xerrScreenEase == 3) xerrEnterP=xerrEnterP<0.5?4.0*xerrEnterP*xerrEnterP*xerrEnterP:1.0-pow(-2.0*xerrEnterP+2.0,3.0)*0.5;
                                        xerrAmount=xerrEnterP;
                                    } else xerrAmount=1.0;
                                }
                                pos.x=xerrScreenRight?ui.x:0.0;
                                pos.y=xerrScreenLower?ui.y:0.0;
                                xerrScreenUv=vec2(xerrScreenRight?1.0:0.0,xerrScreenLower?1.0:0.0);
                                xerrScreenMask=xerrScreenPattern+1;
                                xerrScreenMaskProgress=xerrAmount;
                                xerrScreenMaskData0=vec4(xerrScreenAnchor,ui.x/max(ui.y,1.0),xerrScreenSoftness);
                                float xerrMaskDirection=float(xerrScreenDirection+(xerrScreenPattern==4&&xerrScreenMode==1?10:0));
                                float xerrMaskCount=xerrScreenPattern==3?(xerrScreenClockwise?1.0:-1.0):((xerrScreenPattern==6||xerrScreenPattern==7)?xerrScreenColumns:xerrScreenCount);
                                xerrScreenMaskData1=vec4(xerrMaskDirection,xerrMaskCount,xerrScreenRows,float(xerrScreenStyle));
                                xerrScreenMaskData2=vec4(xerrScreenAngle,xerrScreenStagger,xerrScreenSeed,xerrScreenStartAngle);
                            }
                            xerrOpacity = xerrScreenLayerOpacity;
                        } else if (xerrScreenKind == 4) {
                            float xerrEnter = xerrScreenEnterPart <= 0.0 ? 1.0 : clamp(xerrP / xerrScreenEnterPart, 0.0, 1.0);
                            float xerrExit = xerrScreenExitPart <= 0.0 ? 0.0 : clamp((xerrP - xerrScreenExitStart) / xerrScreenExitPart, 0.0, 1.0);
                            if (xerrScreenEnterEase == 1) xerrEnter = xerrEnter * xerrEnter * xerrEnter;
                            else if (xerrScreenEnterEase == 2) xerrEnter = 1.0 - pow(1.0 - xerrEnter, 3.0);
                            else if (xerrScreenEnterEase == 3) xerrEnter = xerrEnter < 0.5 ? 4.0 * xerrEnter * xerrEnter * xerrEnter : 1.0 - pow(-2.0 * xerrEnter + 2.0, 3.0) * 0.5;
                            if (xerrScreenExitEase == 1) xerrExit = xerrExit * xerrExit * xerrExit;
                            else if (xerrScreenExitEase == 2) xerrExit = 1.0 - pow(1.0 - xerrExit, 3.0);
                            else if (xerrScreenExitEase == 3) xerrExit = xerrExit < 0.5 ? 4.0 * xerrExit * xerrExit * xerrExit : 1.0 - pow(-2.0 * xerrExit + 2.0, 3.0) * 0.5;
                            float xerrScale=1.0; float xerrAlpha=1.0; float xerrAngle=xerrScreenRotation;
                            vec2 xerrMove=vec2(0.0);
                            if (xerrScreenEnterEffect != 0 && xerrEnter < 1.0) {
                                xerrAlpha *= xerrEnter;
                                if (xerrScreenEnterEffect == 2) xerrScale *= xerrEnter;
                                else if (xerrScreenEnterEffect == 3) xerrScale *= xerrEnter < 0.7 ? xerrScreenOvershoot * (1.0 - pow(1.0 - xerrEnter / 0.7, 3.0)) : mix(xerrScreenOvershoot, 1.0, (xerrEnter - 0.7) / 0.3);
                                else if (xerrScreenEnterEffect == 4) { xerrScale *= xerrEnter; xerrAngle -= 3.14159265 * (1.0 - xerrEnter); }
                                else if (xerrScreenEnterEffect == 5) xerrMove.x -= xerrScreenDistance * (1.0 - xerrEnter);
                                else if (xerrScreenEnterEffect == 6) xerrMove.x += xerrScreenDistance * (1.0 - xerrEnter);
                                else if (xerrScreenEnterEffect == 7) xerrMove.y -= xerrScreenDistance * (1.0 - xerrEnter);
                                else if (xerrScreenEnterEffect == 8) xerrMove.y += xerrScreenDistance * (1.0 - xerrEnter);
                            }
                            if (xerrScreenExitEffect != 0 && xerrExit > 0.0) {
                                xerrAlpha *= 1.0 - xerrExit;
                                if (xerrScreenExitEffect == 2 || xerrScreenExitEffect == 3) xerrScale *= 1.0 - xerrExit;
                                else if (xerrScreenExitEffect == 4) { xerrScale *= 1.0 - xerrExit; xerrAngle += 3.14159265 * xerrExit; }
                                else if (xerrScreenExitEffect == 5) xerrMove.x -= xerrScreenDistance * xerrExit;
                                else if (xerrScreenExitEffect == 6) xerrMove.x += xerrScreenDistance * xerrExit;
                                else if (xerrScreenExitEffect == 7) xerrMove.y -= xerrScreenDistance * xerrExit;
                                else if (xerrScreenExitEffect == 8) xerrMove.y += xerrScreenDistance * xerrExit;
                            }
                            vec2 xerrLocal=vec2(xerrScreenRight ? 0.5 : -0.5, xerrScreenLower ? 0.5 : -0.5) * xerrScreenSize * xerrScale;
                            float xerrCos=cos(xerrAngle); float xerrSin=sin(xerrAngle);
                            vec2 xerrRotated=vec2(xerrLocal.x*xerrCos-xerrLocal.y*xerrSin, xerrLocal.x*xerrSin+xerrLocal.y*xerrCos);
                            vec2 xerrCenter=ui*xerrScreenAnchor+xerrScreenOffset+xerrMove;
                            pos.xy=xerrCenter+xerrRotated;
                            xerrOpacity=xerrScreenLayerOpacity*xerrAlpha;
                        }
                    }
                }
            }
            if (pos.x <= -524288.0 && pos.x > -1572864.0 && pos.y >= ui.y) {
                int id = int(pos.y) >> 13;
                bool xerrBitmapKnown = false;
bool xerrBitmapRelative = false;
vec2 xerrBitmapGrid = vec2(0.0);
float xerrBitmapScale = 1.0;
float xGui = 0.0;
float yGui = 0.0;
                switch (id) {
                    
                    default: break;
                }
                if (xerrBitmapKnown) {
                    pos.x += 1048576.0;
                    xerrBitmapHandled = true;
pos.y -= float((id << 13) + 4095 + 0);
vec2 xerrBitmapOffset = vec2(0.0);
if (xerrBitmapGrid.x > 0.0) {
    ivec3 xerrBitmapData = ivec3(round(Color.rgb * 255.0));
    int xerrBitmapIndex = xerrBitmapData.r * 256 + xerrBitmapData.g;
    int xerrBitmapColumns = int(ceil(xerrBitmapGrid.x / 256.0));
    int xerrBitmapRows = int(ceil(xerrBitmapGrid.y / 256.0));
    if (xerrBitmapData.b != 255 || xerrBitmapIndex >= xerrBitmapColumns * xerrBitmapRows) xerrOpacity = 0.0;
    #ifdef VULKAN
    int xerrBitmapCorner = gl_VertexIndex % 4;
    #else
    int xerrBitmapCorner = gl_VertexID % 4;
    #endif
    vec2 xerrBitmapOrigin = vec2(float(xerrBitmapIndex % xerrBitmapColumns), float(xerrBitmapIndex / xerrBitmapColumns)) * 256.0;
    vec2 xerrBitmapSize = min(vec2(256.0), xerrBitmapGrid - xerrBitmapOrigin);
    vec2 xerrBitmapEdge = vec2(xerrBitmapCorner >= 2 ? xerrBitmapSize.x : 0.0,
        xerrBitmapCorner == 1 || xerrBitmapCorner == 2 ? xerrBitmapSize.y : 0.0);
    pos.xy -= xerrBitmapEdge;
    xerrBitmapOffset = (xerrBitmapOrigin + xerrBitmapEdge) * xerrBitmapScale;
    xerrBitmapColorOverride = true;
}
if (!xerrBitmapRelative) {
    pos.x -= ui.x * 0.5;
    pos.x += xGui;
    pos.y += yGui;
}
pos.xy += xerrBitmapOffset;
                    
                }
            }
            bool xerrPositionHandled = false;
            if (!xerrBitmapHandled) {
                            
            
            int xerrPositionRawCode = int(floor((pos.x - ui.x * 0.5) / 2048.0 + 0.5));
            int xerrPositionTabWord = -xerrPositionRawCode - 512;
            bool xerrPositionTab = !xerrAvatarRaster && xerrPositionTabWord >= 0 && xerrPositionTabWord < 1984;
            bool xerrPositionTabLight = xerrPositionTab && (xerrPositionTabWord % 2 == 1);
            int xerrPositionCode = xerrPositionRawCode;
            if (xerrPositionTab) {
                int tabId = xerrPositionTabWord / 2;
                xerrPositionCode = tabId >= 0 && tabId < 992 ?
                    (tabId / 2 + 16) * (tabId % 2 == 0 ? -1 : 1) : 0;
            }
            bool xerrPositionDark = pos.y >= -85.0 && pos.y <= -51.0;
            bool xerrPositionLight = pos.y >= -517.0 && pos.y <= -483.0;
            if ((xerrPositionDark || xerrPositionLight || xerrPositionTab || xerrAvatarRaster) && abs(xerrPositionCode) >= 16 && abs(xerrPositionCode) <= 511) {
                vec2 xerrPositionAnchor = vec2(0.0);
                float xerrPositionY = 0.0;
                bool xerrPositionAbsolute = false;
                bool xerrPositionKnown = false;
                switch (xerrPositionCode) {
                    case -16:
                    xerrPositionAbsolute = false;
                    xerrPositionY = 76.0;
                    xerrPositionKnown = true;
                    break;
case 16:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 1.0);
                    xerrPositionY = 76.0;
                    xerrPositionKnown = true;
                    break;
case -17:
                    xerrPositionAbsolute = false;
                    xerrPositionY = 50.0;
                    xerrPositionKnown = true;
                    break;
case 17:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.5);
                    xerrPositionY = 50.0;
                    xerrPositionKnown = true;
                    break;
case -18:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -25.0;
                    xerrPositionKnown = true;
                    break;
case 18:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -25.0;
                    xerrPositionKnown = true;
                    break;
case -19:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -57.0;
                    xerrPositionKnown = true;
                    break;
case 19:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -57.0;
                    xerrPositionKnown = true;
                    break;
case -20:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -26.0;
                    xerrPositionKnown = true;
                    break;
case 20:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -26.0;
                    xerrPositionKnown = true;
                    break;
case -21:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -58.0;
                    xerrPositionKnown = true;
                    break;
case 21:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -58.0;
                    xerrPositionKnown = true;
                    break;
case -22:
                    xerrPositionAbsolute = false;
                    xerrPositionY = 22.0;
                    xerrPositionKnown = true;
                    break;
case 22:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = 22.0;
                    xerrPositionKnown = true;
                    break;
case -23:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -10.0;
                    xerrPositionKnown = true;
                    break;
case 23:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -10.0;
                    xerrPositionKnown = true;
                    break;
case -24:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.15, 0.4);
                    xerrPositionY = 0.0;
                    xerrPositionKnown = true;
                    break;
case 24:
                    xerrPositionAbsolute = false;
                    xerrPositionY = 0.0;
                    xerrPositionKnown = true;
                    break;
case -25:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -21.0;
                    xerrPositionKnown = true;
                    break;
case 25:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.0, 0.0);
                    xerrPositionY = -21.0;
                    xerrPositionKnown = true;
                    break;
case -26:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -62.0;
                    xerrPositionKnown = true;
                    break;
case 26:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.0, 0.0);
                    xerrPositionY = -62.0;
                    xerrPositionKnown = true;
                    break;
case -27:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -40.0;
                    xerrPositionKnown = true;
                    break;
case 27:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.0, 0.0);
                    xerrPositionY = -40.0;
                    xerrPositionKnown = true;
                    break;
case -28:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -67.0;
                    xerrPositionKnown = true;
                    break;
case 28:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.0, 0.0);
                    xerrPositionY = -67.0;
                    xerrPositionKnown = true;
                    break;
case -29:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -1.0;
                    xerrPositionKnown = true;
                    break;
case 29:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -15.0;
                    xerrPositionKnown = true;
                    break;
case -30:
                    xerrPositionAbsolute = false;
                    xerrPositionY = 3.0;
                    xerrPositionKnown = true;
                    break;
case 30:
                    xerrPositionAbsolute = false;
                    xerrPositionY = 16.0;
                    xerrPositionKnown = true;
                    break;
case -31:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -35.0;
                    xerrPositionKnown = true;
                    break;
case 31:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -46.0;
                    xerrPositionKnown = true;
                    break;
case -32:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -65.0;
                    xerrPositionKnown = true;
                    break;
case 32:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -23.0;
                    xerrPositionKnown = true;
                    break;
case -33:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -36.0;
                    xerrPositionKnown = true;
                    break;
case 33:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.5);
                    xerrPositionY = 3.0;
                    xerrPositionKnown = true;
                    break;
case -34:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.5);
                    xerrPositionY = -21.0;
                    xerrPositionKnown = true;
                    break;
case 34:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -103.0;
                    xerrPositionKnown = true;
                    break;
case -35:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -122.0;
                    xerrPositionKnown = true;
                    break;
case 35:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -141.0;
                    xerrPositionKnown = true;
                    break;
case -36:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -160.0;
                    xerrPositionKnown = true;
                    break;
case 36:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -179.0;
                    xerrPositionKnown = true;
                    break;
case -37:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -198.0;
                    xerrPositionKnown = true;
                    break;
case 37:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -217.0;
                    xerrPositionKnown = true;
                    break;
case -38:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -127.0;
                    xerrPositionKnown = true;
                    break;
case 38:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -146.0;
                    xerrPositionKnown = true;
                    break;
case -39:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -165.0;
                    xerrPositionKnown = true;
                    break;
case 39:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -184.0;
                    xerrPositionKnown = true;
                    break;
case -40:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -203.0;
                    xerrPositionKnown = true;
                    break;
case 40:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -222.0;
                    xerrPositionKnown = true;
                    break;
case -41:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -241.0;
                    xerrPositionKnown = true;
                    break;
case 41:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -84.0;
                    xerrPositionKnown = true;
                    break;
case -42:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -84.0;
                    xerrPositionKnown = true;
                    break;
case 42:
                    xerrPositionAbsolute = false;
                    xerrPositionY = -108.0;
                    xerrPositionKnown = true;
                    break;
case -43:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(0.5, 0.0);
                    xerrPositionY = -108.0;
                    xerrPositionKnown = true;
                    break;
case 43:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -1.0;
                    xerrPositionKnown = true;
                    break;
case -44:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -15.0;
                    xerrPositionKnown = true;
                    break;
case 44:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -123.0;
                    xerrPositionKnown = true;
                    break;
case -45:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -137.0;
                    xerrPositionKnown = true;
                    break;
case 45:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -122.0;
                    xerrPositionKnown = true;
                    break;
case -46:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -136.0;
                    xerrPositionKnown = true;
                    break;
case 46:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -121.0;
                    xerrPositionKnown = true;
                    break;
case -47:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -135.0;
                    xerrPositionKnown = true;
                    break;
case 47:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -120.0;
                    xerrPositionKnown = true;
                    break;
case -48:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -134.0;
                    xerrPositionKnown = true;
                    break;
case 48:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -119.0;
                    xerrPositionKnown = true;
                    break;
case -49:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -133.0;
                    xerrPositionKnown = true;
                    break;
case 49:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -118.0;
                    xerrPositionKnown = true;
                    break;
case -50:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -132.0;
                    xerrPositionKnown = true;
                    break;
case 50:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -117.0;
                    xerrPositionKnown = true;
                    break;
case -51:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -131.0;
                    xerrPositionKnown = true;
                    break;
case 51:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -116.0;
                    xerrPositionKnown = true;
                    break;
case -52:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -130.0;
                    xerrPositionKnown = true;
                    break;
case 52:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -115.0;
                    xerrPositionKnown = true;
                    break;
case -53:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -129.0;
                    xerrPositionKnown = true;
                    break;
case 53:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -114.0;
                    xerrPositionKnown = true;
                    break;
case -54:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -128.0;
                    xerrPositionKnown = true;
                    break;
case 54:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -113.0;
                    xerrPositionKnown = true;
                    break;
case -55:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -127.0;
                    xerrPositionKnown = true;
                    break;
case 55:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -112.0;
                    xerrPositionKnown = true;
                    break;
case -56:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -126.0;
                    xerrPositionKnown = true;
                    break;
case 56:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -111.0;
                    xerrPositionKnown = true;
                    break;
case -57:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -125.0;
                    xerrPositionKnown = true;
                    break;
case 57:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -110.0;
                    xerrPositionKnown = true;
                    break;
case -58:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -124.0;
                    xerrPositionKnown = true;
                    break;
case 58:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -109.0;
                    xerrPositionKnown = true;
                    break;
case -59:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -108.0;
                    xerrPositionKnown = true;
                    break;
case 59:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -107.0;
                    xerrPositionKnown = true;
                    break;
case -60:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -106.0;
                    xerrPositionKnown = true;
                    break;
case 60:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -105.0;
                    xerrPositionKnown = true;
                    break;
case -61:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -104.0;
                    xerrPositionKnown = true;
                    break;
case 61:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -103.0;
                    xerrPositionKnown = true;
                    break;
case -62:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -102.0;
                    xerrPositionKnown = true;
                    break;
case 62:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -101.0;
                    xerrPositionKnown = true;
                    break;
case -63:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -100.0;
                    xerrPositionKnown = true;
                    break;
case 63:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -99.0;
                    xerrPositionKnown = true;
                    break;
case -64:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -98.0;
                    xerrPositionKnown = true;
                    break;
case 64:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -97.0;
                    xerrPositionKnown = true;
                    break;
case -65:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -96.0;
                    xerrPositionKnown = true;
                    break;
case 65:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -95.0;
                    xerrPositionKnown = true;
                    break;
case -66:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -94.0;
                    xerrPositionKnown = true;
                    break;
case 66:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -93.0;
                    xerrPositionKnown = true;
                    break;
case -67:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -92.0;
                    xerrPositionKnown = true;
                    break;
case 67:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -91.0;
                    xerrPositionKnown = true;
                    break;
case -68:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -90.0;
                    xerrPositionKnown = true;
                    break;
case 68:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -89.0;
                    xerrPositionKnown = true;
                    break;
case -69:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -88.0;
                    xerrPositionKnown = true;
                    break;
case 69:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -87.0;
                    xerrPositionKnown = true;
                    break;
case -70:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -86.0;
                    xerrPositionKnown = true;
                    break;
case 70:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -85.0;
                    xerrPositionKnown = true;
                    break;
case -71:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -84.0;
                    xerrPositionKnown = true;
                    break;
case 71:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -83.0;
                    xerrPositionKnown = true;
                    break;
case -72:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -82.0;
                    xerrPositionKnown = true;
                    break;
case 72:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -81.0;
                    xerrPositionKnown = true;
                    break;
case -73:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -80.0;
                    xerrPositionKnown = true;
                    break;
case 73:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -79.0;
                    xerrPositionKnown = true;
                    break;
case -74:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -78.0;
                    xerrPositionKnown = true;
                    break;
case 74:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -77.0;
                    xerrPositionKnown = true;
                    break;
case -75:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -76.0;
                    xerrPositionKnown = true;
                    break;
case 75:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -75.0;
                    xerrPositionKnown = true;
                    break;
case -76:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -74.0;
                    xerrPositionKnown = true;
                    break;
case 76:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -73.0;
                    xerrPositionKnown = true;
                    break;
case -77:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -72.0;
                    xerrPositionKnown = true;
                    break;
case 77:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -71.0;
                    xerrPositionKnown = true;
                    break;
case -78:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -70.0;
                    xerrPositionKnown = true;
                    break;
case 78:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -69.0;
                    xerrPositionKnown = true;
                    break;
case -79:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -68.0;
                    xerrPositionKnown = true;
                    break;
case 79:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -67.0;
                    xerrPositionKnown = true;
                    break;
case -80:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -66.0;
                    xerrPositionKnown = true;
                    break;
case 80:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -65.0;
                    xerrPositionKnown = true;
                    break;
case -81:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -64.0;
                    xerrPositionKnown = true;
                    break;
case 81:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -63.0;
                    xerrPositionKnown = true;
                    break;
case -82:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -62.0;
                    xerrPositionKnown = true;
                    break;
case 82:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -61.0;
                    xerrPositionKnown = true;
                    break;
case -83:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -60.0;
                    xerrPositionKnown = true;
                    break;
case 83:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -59.0;
                    xerrPositionKnown = true;
                    break;
case -84:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -58.0;
                    xerrPositionKnown = true;
                    break;
case 84:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -57.0;
                    xerrPositionKnown = true;
                    break;
case -85:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -56.0;
                    xerrPositionKnown = true;
                    break;
case 85:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -55.0;
                    xerrPositionKnown = true;
                    break;
case -86:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -54.0;
                    xerrPositionKnown = true;
                    break;
case 86:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -53.0;
                    xerrPositionKnown = true;
                    break;
case -87:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -52.0;
                    xerrPositionKnown = true;
                    break;
case 87:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -51.0;
                    xerrPositionKnown = true;
                    break;
case -88:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -50.0;
                    xerrPositionKnown = true;
                    break;
case 88:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -49.0;
                    xerrPositionKnown = true;
                    break;
case -89:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -48.0;
                    xerrPositionKnown = true;
                    break;
case 89:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -47.0;
                    xerrPositionKnown = true;
                    break;
case -90:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -46.0;
                    xerrPositionKnown = true;
                    break;
case 90:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -45.0;
                    xerrPositionKnown = true;
                    break;
case -91:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -44.0;
                    xerrPositionKnown = true;
                    break;
case 91:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -43.0;
                    xerrPositionKnown = true;
                    break;
case -92:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -42.0;
                    xerrPositionKnown = true;
                    break;
case 92:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -41.0;
                    xerrPositionKnown = true;
                    break;
case -93:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -40.0;
                    xerrPositionKnown = true;
                    break;
case 93:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -39.0;
                    xerrPositionKnown = true;
                    break;
case -94:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -38.0;
                    xerrPositionKnown = true;
                    break;
case 94:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -37.0;
                    xerrPositionKnown = true;
                    break;
case -95:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -36.0;
                    xerrPositionKnown = true;
                    break;
case 95:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -35.0;
                    xerrPositionKnown = true;
                    break;
case -96:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -34.0;
                    xerrPositionKnown = true;
                    break;
case 96:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -33.0;
                    xerrPositionKnown = true;
                    break;
case -97:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -32.0;
                    xerrPositionKnown = true;
                    break;
case 97:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -31.0;
                    xerrPositionKnown = true;
                    break;
case -98:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -30.0;
                    xerrPositionKnown = true;
                    break;
case 98:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -29.0;
                    xerrPositionKnown = true;
                    break;
case -99:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -28.0;
                    xerrPositionKnown = true;
                    break;
case 99:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -27.0;
                    xerrPositionKnown = true;
                    break;
case -100:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -26.0;
                    xerrPositionKnown = true;
                    break;
case 100:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -25.0;
                    xerrPositionKnown = true;
                    break;
case -101:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -24.0;
                    xerrPositionKnown = true;
                    break;
case 101:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -23.0;
                    xerrPositionKnown = true;
                    break;
case -102:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -22.0;
                    xerrPositionKnown = true;
                    break;
case 102:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -21.0;
                    xerrPositionKnown = true;
                    break;
case -103:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -20.0;
                    xerrPositionKnown = true;
                    break;
case 103:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -19.0;
                    xerrPositionKnown = true;
                    break;
case -104:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -18.0;
                    xerrPositionKnown = true;
                    break;
case 104:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -17.0;
                    xerrPositionKnown = true;
                    break;
case -105:
                    xerrPositionAbsolute = true;
                    xerrPositionAnchor = vec2(1.0, 0.0);
                    xerrPositionY = -16.0;
                    xerrPositionKnown = true;
                    break;
                    default: break;
                }
                if (xerrPositionKnown) {
                    bool xerrPositionUsesLight = xerrPositionTab ? xerrPositionTabLight : xerrPositionLight;
                    float xerrPositionShift = xerrAvatarRaster ? 0.0 : xerrPositionUsesLight ? -512.0 : -80.0;
                    pos.x -= float(xerrPositionRawCode) * 2048.0;
                    if (xerrPositionAbsolute) {
                        pos.x += ui.x * (xerrPositionAnchor.x - 0.5);
                        // FontMetaEntity already converts the logical top edge to the native TTF baseline.
                        // Keeping the legacy 12px BossBar correction here would lift anchored text above bitmaps.
                        pos.y += ui.y * xerrPositionAnchor.y - xerrPositionShift - xerrPositionY;
                    } else {
                        pos.y += -xerrPositionShift - xerrPositionY;
                    }
                    if (!xerrAvatarRaster) {
                        ivec3 xerrPositionMarker = xerrPositionUsesLight ? ivec3(255) : ivec3(0);
                        if (all(equal(ivec3(round(Color.rgb * 255.0)), xerrPositionMarker))) xerrOpacity = 0.0;
                        else pos.xy -= vec2(1.0);
                    }
                    
                    xerrPositionHandled = true;
                }
            }
            }
            if (!xerrBitmapHandled && !xerrPositionHandled && pos.x >= 524288.0 && pos.x < 1572864.0 && pos.y >= ui.y) {
                int id = int(pos.y) >> 13;
                bool xerrBitmapKnown = false;
bool xerrBitmapRelative = false;
vec2 xerrBitmapGrid = vec2(0.0);
float xerrBitmapScale = 1.0;
float xGui = 0.0;
float yGui = 0.0;
                switch (id) {
                    case 1:
    xerrBitmapKnown = true;
    xGui = ui.x * 0.5;
    yGui = ui.y * 1.0;
    xerrOpacity = 1.0;
    break;
case 2:
    xerrBitmapKnown = true;
    xGui = ui.x * 0.5;
    yGui = ui.y * 0.5;
    xerrOpacity = 1.0;
    break;
case 3:
    xerrBitmapKnown = true;
    xGui = ui.x * 0.5;
    yGui = ui.y * 0.0;
    xerrOpacity = 1.0;
    break;
case 4:
    xerrBitmapKnown = true;
    xGui = ui.x * 0.15;
    yGui = ui.y * 0.4;
    xerrOpacity = 1.0;
    break;
case 5:
    xerrBitmapKnown = true;
    xGui = ui.x * 0.0;
    yGui = ui.y * 0.0;
    xerrOpacity = 1.0;
    break;
case 6:
    xerrBitmapKnown = true;
    xGui = ui.x * 0.5;
    yGui = ui.y * 0.5;
    xerrOpacity = 0.12549019607843137;
    break;
case 7:
    xerrBitmapKnown = true;
    xGui = ui.x * 0.5;
    yGui = ui.y * 0.5;
    xerrOpacity = 0.25098039215686274;
    break;
case 8:
    xerrBitmapKnown = true;
    xGui = ui.x * 0.5;
    yGui = ui.y * 0.5;
    xerrOpacity = 0.3764705882352941;
    break;
case 9:
    xerrBitmapKnown = true;
    xGui = ui.x * 0.5;
    yGui = ui.y * 0.5;
    xerrOpacity = 0.5019607843137255;
    break;
case 10:
    xerrBitmapKnown = true;
    xGui = ui.x * 0.5;
    yGui = ui.y * 0.5;
    xerrOpacity = 0.6235294117647059;
    break;
case 11:
    xerrBitmapKnown = true;
    xGui = ui.x * 0.5;
    yGui = ui.y * 0.5;
    xerrOpacity = 0.7490196078431373;
    break;
case 12:
    xerrBitmapKnown = true;
    xGui = ui.x * 0.5;
    yGui = ui.y * 0.5;
    xerrOpacity = 0.8745098039215686;
    break;
case 13:
    xerrBitmapKnown = true;
    xGui = ui.x * 1.0;
    yGui = ui.y * 0.0;
    xerrOpacity = 1.0;
    break;

                    default: break;
                }
                if (xerrBitmapKnown) {
                    pos.x -= 1048576.0;
                    xerrBitmapHandled = true;
pos.y -= float((id << 13) + 4095 + 0);
vec2 xerrBitmapOffset = vec2(0.0);
if (xerrBitmapGrid.x > 0.0) {
    ivec3 xerrBitmapData = ivec3(round(Color.rgb * 255.0));
    int xerrBitmapIndex = xerrBitmapData.r * 256 + xerrBitmapData.g;
    int xerrBitmapColumns = int(ceil(xerrBitmapGrid.x / 256.0));
    int xerrBitmapRows = int(ceil(xerrBitmapGrid.y / 256.0));
    if (xerrBitmapData.b != 255 || xerrBitmapIndex >= xerrBitmapColumns * xerrBitmapRows) xerrOpacity = 0.0;
    #ifdef VULKAN
    int xerrBitmapCorner = gl_VertexIndex % 4;
    #else
    int xerrBitmapCorner = gl_VertexID % 4;
    #endif
    vec2 xerrBitmapOrigin = vec2(float(xerrBitmapIndex % xerrBitmapColumns), float(xerrBitmapIndex / xerrBitmapColumns)) * 256.0;
    vec2 xerrBitmapSize = min(vec2(256.0), xerrBitmapGrid - xerrBitmapOrigin);
    vec2 xerrBitmapEdge = vec2(xerrBitmapCorner >= 2 ? xerrBitmapSize.x : 0.0,
        xerrBitmapCorner == 1 || xerrBitmapCorner == 2 ? xerrBitmapSize.y : 0.0);
    pos.xy -= xerrBitmapEdge;
    xerrBitmapOffset = (xerrBitmapOrigin + xerrBitmapEdge) * xerrBitmapScale;
    xerrBitmapColorOverride = true;
}
if (!xerrBitmapRelative) {
    pos.x -= ui.x * 0.5;
    pos.x += xGui;
    pos.y += yGui;
}
pos.xy += xerrBitmapOffset;
                    
                }
            }
        }
        xerrAvatarBasePosition = pos;
        gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);
#else
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
#endif

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    vertexColor = Color * sample_lightmap(Sampler2, UV2);
    if (xerrScreenColorOverride) vertexColor.rgb = xerrScreenColor;
    if (xerrBitmapColorOverride) vertexColor.rgb = vec3(1.0);
    vertexColor.a *= xerrOpacity;
#else
    vertexColor = Color;
    if (xerrScreenColorOverride) vertexColor.rgb = xerrScreenColor;
    if (xerrBitmapColorOverride) vertexColor.rgb = vec3(1.0);
    vertexColor.a *= xerrOpacity;
#endif
    // 4. 动画逻辑
    isAnimated = 0.0;
    vec2 uv = UV0;

    ivec2 dim;
    int frame_dim;
    int nframes;
    float loop_time;
    ivec2 size;
    vec2 origin;

    if (decodeProperties(UV0, dim, frame_dim, nframes, loop_time, size, origin)) {
        isAnimated = 1.0;
        // 使用 Globals 统一块中的 GameTime，并进行动画帧计算
        float time = fract(GameTime * 1200.0 / loop_time);
        int frame = int(time * nframes);
        int uframes = (dim.x - 2) / frame_dim;
        int u = frame % uframes;
        int v = frame / uframes;
        // 重新计算纹理坐标以匹配当前帧
        uv = vec2((uv.x - origin.x) / float(dim.x) * float(frame_dim) + origin.x, (uv.y - origin.y) / float(dim.y) * float(frame_dim) + origin.y);
        uv += (vec2(u, v) * vec2(frame_dim) + 1.0) / vec2(size);
    }

    texCoord0 = UV0;
    texCoord1 = uv;
// Main-tail snippet: ordinary text retains its previously computed gl_Position.
{
    xerrAvatarKind = 0;
    xerrAvatarLift = 0.0;
    xerrAvatarSkinOrigin = ivec2(0);
    xerrAvatarUV = vec2(0.0);
    // Frame: portrait aspect, opacity, torso pitch cosine/sine.
    xerrAvatarFrame = vec4(0.75, 1.0, 1.0, 0.0);
    xerrAvatarHead = vec4(1.0, 0.0, 1.0, 0.0);
    xerrAvatarRightArm = vec4(1.0, 0.0, 1.0, 0.0);
    xerrAvatarLeftArm = vec4(1.0, 0.0, 1.0, 0.0);
    xerrAvatarLegs = vec4(1.0, 0.0, 1.0, 0.0);
    xerrAvatarCamera = vec4(1.0, 0.0, 1.0, 0.0);

    if (ProjMat[3].x == -1.0 && !xerrAvatarRaster) {
        ivec2 atlasSize = textureSize(Sampler0, 0);
        vec2 facePixel = UV0 * 64.0;
        vec2 faceCorner = step(vec2(12.0), facePixel);
        // Only the four UV corners of the native 64x64 skin face (8..16).
        bool nativeSkin = all(equal(atlasSize, ivec2(64))) &&
            all(lessThanEqual(abs(facePixel - (vec2(8.0) + faceCorner * 8.0)), vec2(0.001)));
        bool shape = nativeSkin;
        vec2 corner = nativeSkin ? faceCorner : vec2(0.0);
        vec2 carrierSize = nativeSkin ? vec2(8.0) : vec2(9.0);
        ivec2 skinOrigin = ivec2(0);

        if (!nativeSkin) {
            ivec2 pixel = ivec2(UV0 * vec2(atlasSize));
            if (all(greaterThanEqual(pixel, ivec2(0))) && all(lessThan(pixel, atlasSize))) {
                ivec4 mark = ivec4(round(texelFetch(Sampler0, pixel, 0) * 255.0));
                if (mark.r == 88 && mark.g == 65 && mark.b >= 1 && mark.b <= 4 && mark.a == 255) {
                    corner = vec2(mark.b == 2 || mark.b == 3 ? 1.0 : 0.0, mark.b >= 3 ? 1.0 : 0.0);
                    skinOrigin = pixel - ivec2(corner * 67.0) + ivec2(2);
                    // Check the whole 68x68 envelope before any further fetch.
                    bool metadata = all(greaterThanEqual(skinOrigin, ivec2(2))) &&
                        all(lessThanEqual(skinOrigin + ivec2(66), atlasSize));
                    if (metadata) {
                        // All four vertices must agree: TL=1, TR=2, BR=3, BL=4.
                        for (int point = 0; point < 4; ++point) {
                            ivec2 c = ivec2(point == 1 || point == 2 ? 1 : 0, point >= 2 ? 1 : 0);
                            ivec2 p = skinOrigin - ivec2(2) + c * 67;
                            ivec2 inward = ivec2(1) - c * 2;
                            metadata = metadata && all(equal(
                                ivec4(round(texelFetch(Sampler0, p, 0) * 255.0)), ivec4(88, 65, point + 1, 255)));
                            metadata = metadata && all(equal(
                                ivec4(round(texelFetch(Sampler0, p + inward, 0) * 255.0)), ivec4(88, 1, 0, 255)));
                        }
                    }
                    shape = metadata;
                }
            }
        }

        if (shape) {
            float phaseUnits = fract(Position.x - corner.x * carrierSize.x) * 512.0;
            int phase = int(round(phaseUnits)) % 512;
            // Reject off-grid fractional text positions as well as even phases.
            bool taggedPhase = (phase & 1) != 0 && abs(phaseUnits - float(phase)) < 0.125;
            ivec4 rgba = ivec4(round(Color * 255.0));
            uint rgb = (uint(rgba.r) << 16u) | (uint(rgba.g) << 8u) | uint(rgba.b);
            if (taggedPhase && rgba.a == 255 && rgb == 0x584156u) {
                // Suppress the original face/carrier. Only its shadow draws a portrait.
                xerrAvatarKind = -1;
            } else if (taggedPhase && rgba.a >= 1 && rgba.a <= 128) {
                uint word = (uint(rgba.a - 1) << 24u) | rgb;
                int plan = int(word & 4095u);
                int pose = int((word >> 12u) & 7u);
                if (plan > 0 && pose <= 7) {
                    vec2 xerrAvatarSize = vec2(0.0);
                    vec2 xerrAvatarAnchor = vec2(0.5, 0.0);
                    bool xerrAvatarAnchored = false;
                    float xerrAvatarY = 0.0;
                    vec2 xerrAvatarView = vec2(0.0);
                    float xerrAvatarSpeed = 1.0;
                    bool xerrAvatarKnown = false;
                    switch (plan) {
                        case 1:
                xerrAvatarKnown = true;
                xerrAvatarSize = vec2(72.0, 96.0);
                xerrAvatarAnchored = true;
                xerrAvatarAnchor = vec2(0.15, 0.4);
                xerrAvatarY = 0.0;
                xerrAvatarView = vec2(-0.3490658503988659, 0.08726646259971647);
                xerrAvatarSpeed = 1.0;
                break;
case 2:
                xerrAvatarKnown = true;
                xerrAvatarSize = vec2(72.0, 96.0);
                xerrAvatarAnchored = false;
                xerrAvatarAnchor = vec2(0.0, 0.0);
                xerrAvatarY = 0.0;
                xerrAvatarView = vec2(-0.3490658503988659, 0.08726646259971647);
                xerrAvatarSpeed = 1.0;
                break;
                        default: break;
                    }
                    if (xerrAvatarKnown && xerrAvatarSize.x > 0.0 &&
                        xerrAvatarSize.y > 0.0 && xerrAvatarSize.y <= 256.0) {
                        float intensity = float((word >> 15u) & 15u) / 15.0;
                        // Idle/wave are explicit modes, not evidence of displacement.
                        float motionIntensity = pose == 1 || pose == 6 ? 1.0 : intensity;
                        float amplitude = clamp(motionIntensity * max(xerrAvatarSpeed, 0.0), 0.0, 1.5);
                        // Integer, fixed cycle counts also meet continuously at the day wrap.
                        // Speed/intensity change amplitudes, never these time phases.
                        float idlePhase = fract(GameTime * 300.0) * 6.28318530718;
                        float headPhase = fract(GameTime * 150.0) * 6.28318530718;
                        float gaitPhase = fract(GameTime * 1800.0) * 6.28318530718;
                        float wavePhase = fract(GameTime * 2400.0) * 6.28318530718;
                        float headYaw = radians((float((word >> 19u) & 63u) - 32.0) * 2.0);
                        float headPitch = radians((float((word >> 25u) & 31u) - 16.0) * 2.5);
                        float rightPitch = 0.0, leftPitch = 0.0;
                        float rightRoll = 0.0, leftRoll = 0.0;
                        float rightLeg = 0.0, leftLeg = 0.0;
                        float torsoPitch = 0.0;

                        if (pose == 1 || pose == 6) {
                            headYaw += radians(2.0) * sin(headPhase) * amplitude;
                            headPitch += radians(0.6) * sin(idlePhase) * amplitude;
                            float splay = radians(2.0 + 1.4 * sin(idlePhase)) * amplitude;
                            rightRoll = -splay;
                            leftRoll = splay;
                            rightPitch = radians(1.0) * sin(idlePhase) * amplitude;
                            leftPitch = -rightPitch;
                        }
                        if (pose == 2 || pose == 3 || pose == 5) {
                            float stride = radians(pose == 3 ? 45.0 : (pose == 5 ? 18.0 : 28.0)) *
                                sin(gaitPhase) * amplitude;
                            rightLeg = stride;
                            leftLeg = -stride;
                            rightPitch = -stride * 0.85;
                            leftPitch = stride * 0.85;
                            rightRoll = -radians(2.0) * amplitude;
                            leftRoll = radians(2.0) * amplitude;
                            if (pose == 3) torsoPitch = radians(8.0) * intensity;
                        }
                        if (pose == 4 || pose == 5) {
                            // Crouching is a stance, even with zero movement intensity.
                            torsoPitch = radians(28.0);
                            rightPitch += radians(12.0);
                            leftPitch += radians(12.0);
                        }
                        if (pose == 6) {
                            float raised = min(amplitude, 1.0);
                            rightPitch = radians(-155.0) * raised;
                            rightRoll = radians(12.0 + 10.0 * sin(wavePhase)) * raised;
                        }

                        if (pose == 7) {
                            int pitchBits = int((word >> 25u) & 31u);
                            bool crouching = (pitchBits & 1) != 0;
                            headPitch = radians((float(pitchBits / 2) - 8.0) * 5.0);
                            float lift = float((word >> 15u) & 15u);
                            // Keep the existing quad and layout position. Only the figure rises inside its frame.
                            xerrAvatarLift = lift == 0.0 ? -0.35 : (lift - 1.0) / 14.0 * 2.0;
                            torsoPitch = radians(crouching ? 28.0 : (lift == 0.0 ? 8.0 : 0.0));
                            rightPitch = radians(-12.0);
                            leftPitch = radians(-12.0);
                            rightRoll = -radians(4.0);
                            leftRoll = radians(4.0);
                            rightLeg = radians(8.0);
                            leftLeg = radians(-8.0);
                        }

                        xerrAvatarKind = ((word >> 30u) & 1u) == 0u ? 1 : 2;
                        xerrAvatarSkinOrigin = skinOrigin;
                        xerrAvatarUV = corner;
                        xerrAvatarFrame = vec4(xerrAvatarSize.x / xerrAvatarSize.y,
                            float(phase / 2) / 255.0, cos(torsoPitch), sin(torsoPitch));
                        xerrAvatarHead = vec4(cos(headYaw), sin(headYaw), cos(headPitch), sin(headPitch));
                        xerrAvatarRightArm = vec4(cos(rightPitch), sin(rightPitch), cos(rightRoll), sin(rightRoll));
                        xerrAvatarLeftArm = vec4(cos(leftPitch), sin(leftPitch), cos(leftRoll), sin(leftRoll));
                        xerrAvatarLegs = vec4(cos(rightLeg), sin(rightLeg), cos(leftLeg), sin(leftLeg));
                        xerrAvatarCamera = vec4(cos(xerrAvatarView.x), sin(xerrAvatarView.x),
                            cos(xerrAvatarView.y), sin(xerrAvatarView.y));

                        // Undo both the shadow's 1px offset and the opacity fraction.
                        vec2 origin = Position.xy - corner * carrierSize - vec2(1.0 + float(phase) / 512.0, 1.0);
                        float baselineY = origin.y + 8.0;
                        float topY = baselineY - xerrAvatarY;
                        if (xerrAvatarAnchored) {
                            vec2 ui = ceil(2.0 / vec2(ProjMat[0][0], -ProjMat[1][1]));
                            origin.x += ui.x * (xerrAvatarAnchor.x - 0.5);
                            topY += ui.y * xerrAvatarAnchor.y;
                        }
                        vec3 expanded = vec3(vec2(origin.x, topY) + corner * xerrAvatarSize, Position.z);
                        gl_Position = ProjMat * ModelViewMat * vec4(expanded, 1.0);
                    }
                }
            }
        }
    }
    if (xerrAvatarRaster) {
        // Bitmap height=1/ascent=0 makes every colored carrier a zero-advance pixel pair.
        // Positioning has already removed its shared local/anchor offset; do not move the layout frame.
        xerrAvatarKind = 3;
        float height = float(xerrAvatarRasterData.z);
        vec2 size = vec2(ceil(height * 0.75), height);
        vec2 origin = xerrAvatarBasePosition.xy - xerrAvatarRasterCorner;
        vec2 point = (vec2(xerrAvatarRasterData.xy) + xerrAvatarRasterCorner) * size / vec2(30.0, 40.0);
        gl_Position = ProjMat * ModelViewMat * vec4(origin + point, xerrAvatarBasePosition.z, 1.0);
        xerrAvatarFrame.y = float(xerrAvatarRasterData.w) / 8.0;
        vertexColor = Color;
    }
}

}
