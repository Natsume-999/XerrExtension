#version 330
#extension GL_ARB_separate_shader_objects : require

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
#include <minecraft:fog.glsl>
#endif

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:oit.glsl>

uniform sampler2D Sampler0;

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
#endif

layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec2 texCoord0;
layout(location = 4) in vec2 texCoord1;
layout(location = 5) in float isAnimated;

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

vec4 calculateFinalColor(vec4 color) {
    #ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
    #endif

    #if !defined(IS_SEE_THROUGH) && !defined(IS_GUI)

    #ifdef OIT_ACCUMULATE
    vec4 fogColor = vec4(FogColor.rgb * color.a, FogColor.a);
    #else
    vec4 fogColor = FogColor;
    #endif

    color = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, fogColor);
    #endif

    return color;
}

// Shared finalization for normal text and the injected avatar branch.
void xerrFinishFragment(vec4 color) {
    #ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
    #else
    fragColor = calculateFinalColor(color);
    #endif
}

layout(location = 6) flat in int xerrScreenMask;
layout(location = 7) flat in float xerrScreenMaskProgress;
layout(location = 8) flat in vec4 xerrScreenMaskData0;
layout(location = 9) flat in vec4 xerrScreenMaskData1;
layout(location = 10) flat in vec4 xerrScreenMaskData2;
layout(location = 11) in vec2 xerrScreenUv;
layout(location = 12) flat in int xerrAvatarKind;
layout(location = 13) flat in ivec2 xerrAvatarSkinOrigin;
layout(location = 14) in vec2 xerrAvatarUV;
layout(location = 15) flat in vec4 xerrAvatarFrame;
layout(location = 16) flat in vec4 xerrAvatarHead;
layout(location = 17) flat in vec4 xerrAvatarRightArm;
layout(location = 18) flat in vec4 xerrAvatarLeftArm;
layout(location = 19) flat in vec4 xerrAvatarLegs;
layout(location = 20) flat in vec4 xerrAvatarCamera;
layout(location = 21) flat in float xerrAvatarLift;

// Pure 64x64 skin portrait, distilled from Rafter's six-box ray/skin-UV model.
// The host inlines this after the matching fragment varyings; no new uniforms.
const float XERR_AVATAR_FAR = 10000.0;

vec2 xerrAvatarSlab(float origin, float direction, float lower, float upper) {
    // Joint rotations can make a ray parallel to a face: never divide 0 by 0.
    if (abs(direction) < 0.0000001) {
        if (origin < lower || origin > upper) return vec2(XERR_AVATAR_FAR, -XERR_AVATAR_FAR);
        return vec2(-XERR_AVATAR_FAR, XERR_AVATAR_FAR);
    }
    float a = (lower - origin) / direction, b = (upper - origin) / direction;
    return vec2(min(a, b), max(a, b));
}

float xerrAvatarHit(vec3 ro, vec3 rd, vec3 center, vec3 halfSize, float after) {
    vec2 x = xerrAvatarSlab(ro.x, rd.x, center.x - halfSize.x, center.x + halfSize.x);
    vec2 y = xerrAvatarSlab(ro.y, rd.y, center.y - halfSize.y, center.y + halfSize.y);
    vec2 z = xerrAvatarSlab(ro.z, rd.z, center.z - halfSize.z, center.z + halfSize.z);
    float entry = max(max(x.x, y.x), z.x);
    float exit = min(min(x.y, y.y), z.y);
    if (exit < max(entry, after)) return XERR_AVATAR_FAR;
    return entry >= after ? entry : exit;
}

// Forward joint rotations. Their transposes move rays back into box space.
mat3 xerrAvatarPitch(vec2 turn) {
    return mat3(1.0, 0.0, 0.0, 0.0, turn.x, turn.y, 0.0, -turn.y, turn.x);
}

mat3 xerrAvatarYaw(vec2 turn) {
    return mat3(turn.x, 0.0, -turn.y, 0.0, 1.0, 0.0, turn.y, 0.0, turn.x);
}

mat3 xerrAvatarRoll(vec2 turn) {
    return mat3(turn.x, turn.y, 0.0, -turn.y, turn.x, 0.0, 0.0, 0.0, 1.0);
}

vec2 xerrAvatarFace(vec3 normal, vec3 q, vec3 size) {
    float w = size.x, h = size.y, d = size.z;
    if (normal.z > 0.5) return vec2(d + q.x * w, d + (1.0 - q.y) * h);
    if (normal.z < -0.5) return vec2(d + w + d + (1.0 - q.x) * w, d + (1.0 - q.y) * h);
    if (normal.x > 0.5) return vec2(d + w + (1.0 - q.z) * d, d + (1.0 - q.y) * h);
    if (normal.x < -0.5) return vec2(q.z * d, d + (1.0 - q.y) * h);
    if (normal.y > 0.5) return vec2(d + q.x * w, (1.0 - q.z) * d);
    return vec2(d + w + q.x * w, q.z * d);
}

float xerrAvatarSole(vec3 up, float x, vec2 turn) {
    vec3 center = vec3(x, 12.0 - 6.0 * turn.x, -6.0 * turn.y);
    // Project the expanded leg box onto camera-up, including its outer layer.
    float radius = 2.25 * abs(up.x) + 6.25 * abs(up.y * turn.x + up.z * turn.y) +
        2.25 * abs(-up.y * turn.y + up.z * turn.x);
    return dot(center, up) - radius;
}

vec4 xerrAvatarRender(vec2 uv) {
    bool slim = xerrAvatarKind == 2;
    float armX = slim ? 5.5 : 6.0;
    mat3 torso = xerrAvatarPitch(xerrAvatarFrame.zw);
    mat3 head = xerrAvatarYaw(xerrAvatarHead.xy) * xerrAvatarPitch(xerrAvatarHead.zw);
    mat3 rightArm = torso * xerrAvatarRoll(xerrAvatarRightArm.zw) * xerrAvatarPitch(xerrAvatarRightArm.xy);
    mat3 leftArm = torso * xerrAvatarRoll(xerrAvatarLeftArm.zw) * xerrAvatarPitch(xerrAvatarLeftArm.xy);
    mat3 rightLeg = xerrAvatarPitch(xerrAvatarLegs.xy);
    mat3 leftLeg = xerrAvatarPitch(xerrAvatarLegs.zw);
    // Lower the leaning upper body while the leg/sole pivots stay planted.
    vec3 hip = vec3(0.0, 12.0 - 4.0 * abs(xerrAvatarFrame.w), 0.0);
    vec3 neck = hip + torso * vec3(0.0, 12.0, 0.0);

    // Orthographic camera: yaw about world-up, positive pitch looks down.
    float cy = xerrAvatarCamera.x, sy = xerrAvatarCamera.y;
    float cp = xerrAvatarCamera.z, sp = xerrAvatarCamera.w;
    vec3 right = vec3(cy, 0.0, -sy);
    vec3 up = vec3(-sy * sp, cp, -cy * sp);
    vec3 eye = vec3(sy * cp, sp, cy * cp);
    // Fixed 40-unit frame, not an animated bounding-box fit. Pin the projected
    // lowest sole to v=.9, including walking, crouching and changes of view.
    float sole = min(xerrAvatarSole(up, -2.0, xerrAvatarLegs.xy),
        xerrAvatarSole(up, 2.0, xerrAvatarLegs.zw));
    float lift = xerrAvatarLift;
    if (lift > 0.0) {
        // Keep even a tilted outer head inside the fixed frame; do not rescale the character.
        vec3 headUp = transpose(head) * up;
        float headTop = dot(neck + head * vec3(0.0, 4.0, 0.0), up) + 4.5 * dot(abs(headUp), vec3(1.0));
        lift = min(lift, max(0.0, 36.0 + sole - headTop - 0.25));
    }
    vec3 rd = -eye;
    vec3 ro = eye * 80.0 + right * ((uv.x - 0.5) * 40.0 * xerrAvatarFrame.x) +
        up * (36.0 - uv.y * 40.0 + sole - lift);

    vec4 accumulated = vec4(0.0);
    float after = 0.0;
    // At most two crossings of each of the twelve boxes. Transparent shells
    // must not exhaust a four-layer budget before reaching the actual skin.
    for (int surface = 0; surface < 24; ++surface) {
        float nearest = XERR_AVATAR_FAR;
        vec3 hitNormal = vec3(0.0);
        ivec2 skinPixel = ivec2(0);
        for (int part = 0; part < 6; ++part) {
            vec3 center, size, pivot;
            vec2 base, outerOffset;
            mat3 rotation;
            if (part == 0) {
                center = vec3(0.0, 4.0, 0.0); size = vec3(8.0);
                base = vec2(0.0); outerOffset = vec2(32.0, 0.0);
                pivot = neck; rotation = head;
            } else if (part == 1) {
                center = vec3(0.0, 6.0, 0.0); size = vec3(8.0, 12.0, 4.0);
                base = vec2(16.0, 16.0); outerOffset = vec2(0.0, 16.0);
                pivot = hip; rotation = torso;
            } else if (part == 2) {
                center = vec3(0.0, -4.0, 0.0); size = vec3(slim ? 3.0 : 4.0, 12.0, 4.0);
                base = vec2(40.0, 16.0); outerOffset = vec2(0.0, 16.0);
                pivot = hip + torso * vec3(-armX, 10.0, 0.0); rotation = rightArm;
            } else if (part == 3) {
                center = vec3(0.0, -4.0, 0.0); size = vec3(slim ? 3.0 : 4.0, 12.0, 4.0);
                base = vec2(32.0, 48.0); outerOffset = vec2(16.0, 0.0);
                pivot = hip + torso * vec3(armX, 10.0, 0.0); rotation = leftArm;
            } else if (part == 4) {
                center = vec3(0.0, -6.0, 0.0); size = vec3(4.0, 12.0, 4.0);
                base = vec2(0.0, 16.0); outerOffset = vec2(0.0, 16.0);
                pivot = vec3(-2.0, 12.0, 0.0); rotation = rightLeg;
            } else {
                center = vec3(0.0, -6.0, 0.0); size = vec3(4.0, 12.0, 4.0);
                base = vec2(16.0, 48.0); outerOffset = vec2(-16.0, 0.0);
                pivot = vec3(2.0, 12.0, 0.0); rotation = leftLeg;
            }
            vec3 localOrigin = transpose(rotation) * (ro - pivot);
            vec3 localDirection = transpose(rotation) * rd;
            for (int shell = 0; shell < 2; ++shell) {
                float inflate = shell == 0 ? 0.0 : (part == 0 ? 0.5 : 0.25);
                vec3 halfSize = size * 0.5 + vec3(inflate);
                float t = xerrAvatarHit(localOrigin, localDirection, center, halfSize, after);
                if (t >= nearest) continue;
                vec3 relative = (localOrigin + localDirection * t - center) / halfSize;
                vec3 magnitude = abs(relative);
                vec3 normal;
                if (magnitude.x > magnitude.y && magnitude.x > magnitude.z) normal = vec3(sign(relative.x), 0.0, 0.0);
                else if (magnitude.y > magnitude.z) normal = vec3(0.0, sign(relative.y), 0.0);
                else normal = vec3(0.0, 0.0, sign(relative.z));
                // Inset avoids bleeding into an adjacent unfolded skin face.
                vec3 q = clamp(relative * 0.5 + vec3(0.5), vec3(0.00001), vec3(0.99999));
                skinPixel = ivec2(base + (shell == 1 ? outerOffset : vec2(0.0)) +
                    floor(xerrAvatarFace(normal, q, size)));
                hitNormal = rotation * normal;
                nearest = t;
            }
        }
        if (nearest >= XERR_AVATAR_FAR) break;
        vec4 skin = texelFetch(Sampler0, xerrAvatarSkinOrigin + skinPixel, 0);
        float light = 0.78 + 0.22 * max(0.0, dot(hitNormal, normalize(vec3(-0.4, 0.8, 0.6))));
        float weight = (1.0 - accumulated.a) * skin.a;
        accumulated.rgb += skin.rgb * light * weight;
        accumulated.a += weight;
        if (accumulated.a >= 0.99999) break;
        after = nearest + 0.001;
    }
    // The text blend pipeline expects straight, not premultiplied, alpha.
    if (accumulated.a > 0.0) accumulated.rgb /= accumulated.a;
    return accumulated;
}


void main() {
if (xerrAvatarKind < 0) discard;
if (xerrAvatarKind > 0) {
    vec4 xerrAvatarColor = xerrAvatarKind == 3 ? vertexColor : xerrAvatarRender(xerrAvatarUV);
    xerrAvatarColor.a *= xerrAvatarFrame.y;
    xerrAvatarColor *= ColorModulator;
    if (xerrAvatarColor.a <= 0.0) discard;
    xerrFinishFragment(xerrAvatarColor);
    return;
}
    vec2 uv = isAnimated > 0.5 ? texCoord1 : texCoord0;
    #ifdef IS_GRAYSCALE
    vec4 texColor = texture(Sampler0, uv).rrrr;
    #else
    vec4 texColor = texture(Sampler0, uv);
    #endif

    vec4 color = texColor * vertexColor * ColorModulator;

    if (xerrScreenMask > 0) {
        vec2 xerrUv=clamp(xerrScreenUv,vec2(0.0),vec2(1.0));
        vec2 xerrOrigin=xerrScreenMaskData0.xy;
        float xerrAspect=max(xerrScreenMaskData0.z,0.0001);
        float xerrSoft=max(xerrScreenMaskData0.w,0.0);
        int xerrDirection=int(round(xerrScreenMaskData1.x));
        float xerrAmount=clamp(xerrScreenMaskProgress,0.0,1.0);
        float xerrMetric=0.0; float xerrThreshold=xerrAmount;
        if (xerrScreenMask == 1) {
            bool xerrHorizontal=xerrDirection<2; bool xerrReverse=xerrDirection==1||xerrDirection==3;
            float xerrSlope=xerrScreenMaskData2.x;
            float xerrValue; float xerrMargin;
            if (xerrHorizontal) { xerrValue=xerrUv.x-xerrSlope*(xerrUv.y-0.5)/xerrAspect; xerrMargin=abs(xerrSlope)/(2.0*xerrAspect); }
            else { xerrValue=xerrUv.y-xerrSlope*(xerrUv.x-0.5)*xerrAspect; xerrMargin=abs(xerrSlope)*xerrAspect*0.5; }
            xerrMetric=clamp((xerrValue+xerrMargin)/(1.0+2.0*xerrMargin),0.0,1.0);
            if (xerrReverse) xerrMetric=1.0-xerrMetric;
        } else if (xerrScreenMask == 2) {
            vec2 xerrDelta=xerrUv-xerrOrigin; xerrDelta.x*=xerrAspect;
            vec2 xerrFar=vec2(max(xerrOrigin.x,1.0-xerrOrigin.x)*xerrAspect,max(xerrOrigin.y,1.0-xerrOrigin.y));
            xerrMetric=length(xerrDelta)/max(length(xerrFar),0.0001);
        } else if (xerrScreenMask == 3) {
            vec2 xerrDelta=abs(xerrUv-xerrOrigin); xerrDelta.x*=xerrAspect;
            vec2 xerrFar=vec2(max(xerrOrigin.x,1.0-xerrOrigin.x)*xerrAspect,max(xerrOrigin.y,1.0-xerrOrigin.y));
            xerrMetric=(xerrDelta.x+xerrDelta.y)/max(xerrFar.x+xerrFar.y,0.0001);
        } else if (xerrScreenMask == 4) {
            vec2 xerrDelta=xerrUv-xerrOrigin; xerrDelta.x*=xerrAspect;
            float xerrAngle=atan(xerrDelta.y,xerrDelta.x); float xerrStart=xerrScreenMaskData2.w;
            float xerrClockwise=xerrScreenMaskData1.y;
            float xerrArc=xerrClockwise>=0.0?mod(xerrAngle-xerrStart+6.28318531,6.28318531):mod(xerrStart-xerrAngle+6.28318531,6.28318531);
            xerrMetric=xerrArc/6.28318531;
        } else if (xerrScreenMask == 5) {
            bool xerrEdges=xerrDirection>=10; int xerrAxis=xerrDirection-(xerrEdges?10:0);
            float xerrDistance=abs((xerrAxis<2?xerrUv.x:xerrUv.y)-0.5)*2.0;
            xerrMetric=xerrEdges?1.0-xerrDistance:xerrDistance;
        } else if (xerrScreenMask == 6 || xerrScreenMask == 9) {
            int xerrAxis=xerrDirection; bool xerrHorizontal=xerrAxis<2; bool xerrReverse=xerrAxis==1||xerrAxis==3;
            float xerrAlong=xerrHorizontal?xerrUv.x:xerrUv.y; float xerrCross=xerrHorizontal?xerrUv.y:xerrUv.x;
            if (xerrReverse) xerrAlong=1.0-xerrAlong;
            float xerrCount=max(1.0,xerrScreenMaskData1.y); float xerrIndex=floor(min(xerrCross,0.999999)*xerrCount);
            float xerrStagger=max(0.0,xerrScreenMaskData2.y);
            float xerrDelay=xerrScreenMask==9?fract(sin((xerrIndex+xerrScreenMaskData2.z)*12.9898)*43758.5453)*xerrStagger:xerrIndex*xerrStagger;
            xerrThreshold=clamp(xerrAmount*(1.0+xerrStagger*max(0.0,xerrCount-1.0))-xerrDelay,0.0,1.0);
            xerrMetric=xerrAlong;
        } else if (xerrScreenMask == 7 || xerrScreenMask == 8) {
            vec2 xerrGrid=vec2(max(1.0,xerrScreenMaskData1.y),max(1.0,xerrScreenMaskData1.z));
            if (xerrScreenMask==8) xerrGrid*=8.0;
            vec2 xerrCell=floor(xerrUv*xerrGrid)+vec2(xerrScreenMaskData2.z);
            xerrMetric=fract(sin(dot(xerrCell,vec2(12.9898,78.233)))*43758.5453);
        }
        float xerrCoverage;
        if (xerrAmount>=0.999999) xerrCoverage=1.0;
        else if (xerrAmount<=0.000001) xerrCoverage=0.0;
        else xerrCoverage=xerrSoft>0.0?1.0-smoothstep(xerrThreshold-xerrSoft,xerrThreshold+xerrSoft,xerrMetric):(xerrMetric<=xerrThreshold?1.0:0.0);
        if (int(round(xerrScreenMaskData1.w))==2) xerrCoverage=1.0-xerrCoverage;
        color.a*=clamp(xerrCoverage,0.0,1.0);
        if (color.a<=0.001) discard;
    }

    if (color.a < 0.1) {
        discard;
    }

    xerrFinishFragment(color);
}
