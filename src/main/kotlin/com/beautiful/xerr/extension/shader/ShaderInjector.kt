package com.beautiful.xerr.extension.shader

/**
 * 着色器注入
 *
 * Xerr 的 text.vsh / text.fsh 各自上千行，接管了整个文字渲染管线。
 * 两个包同时提供同名文件时，客户端只会用其中一份 —— CE 官方也明确
 * 「不支持合并着色器（视为不稳定）」。所以只能把它们变**一份超集**：
 *
 *   读 Xerr 的着色器 → 在锚点处插入悬停逻辑 → 输出
 *
 * ── 顶点注入点 ────────────────────────────────────────────────
 *   `gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);`
 *
 * ── 绝对不要写 Color ──────────────────────────────────────────
 *   Xerr 里 `Color` 是 `in vec4`（顶点输入，只读）。
 *   写 `Color = vec4(1.0)` 在真实驱动上直接编译失败：
 *       error C7565: assignment to varying 'Color'
 *   正确做法是复用 Xerr 自己的开关 `xerrBitmapColorOverride`。
 *
 * ── 坐标与尺寸来源 ────────────────────────────────────────────
 *   颜色只携带坐标（见 ColorCodec v4）：R/G 是低段，B 的高/低半字节是页面号。
 *   贴图边长直接读 `textureSize(Sampler0, 0)` —— 每个字形都是独立的 bitmap provider，
 *   纹理就是它自己的画布，因此不需要在颜色里传尺寸。
 *
 * ── 标记边为什么不需要片元注入 ────────────────────────────────
 *   HoverArt 把 2px 标记边和四角签名色都做成 **alpha = 0**，只有 RGB 有意义。
 *   Xerr 片元里本来就有 `if (color.a < 0.1) discard;`，绿框自然消失。
 */
object ShaderInjector {

    private const val MARK_V = "=== XerrExtension hover ==="

    private const val ANCHOR_V = "gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);"

    /** Xerr 用来判断「这次是 GUI」的表达式 */
    private const val GUI_TEST = "ProjMat[3].x == -1.0"

    // ------------------------------------------------------------------ 顶点

    fun injectVertexSource(src: String): String {
        if (src.contains(MARK_V)) return src
        val at = src.indexOf(ANCHOR_V)
        if (at < 0) return src

        val guard = if (src.contains("IS_GUI")) null else GUI_TEST

        val body = StringBuilder()
        body.append("    // ").append(MARK_V).append('\n')
        if (guard != null) body.append("    if (").append(guard).append(") {\n")
        body.append("        ivec3 xeeIcol = ivec3(round(Color.rgb * 255.0));\n")
        // 阴影那一趟 R 最大 63，借此过滤，避免画两遍
        body.append("        if (xeeIcol.r >= 64) {\n")
        body.append("            ivec2 xeeTexSize = ivec2(textureSize(Sampler0, 0));\n")
        body.append("            ivec2 xeeTexel = clamp(ivec2(UV0 * vec2(xeeTexSize)), ivec2(0), xeeTexSize - ivec2(1));\n")
        body.append("            ivec3 xeeMark = ivec3(round(texelFetch(Sampler0, xeeTexel, 0).rgb * 255.0));\n")
        body.append("            vec2 xeeCorner = vec2(-1.0);\n")
        body.append("            if      (xeeMark == ivec3(11, 0, 11)) xeeCorner = vec2(0.0, 0.0);\n")
        body.append("            else if (xeeMark == ivec3(12, 0, 12)) xeeCorner = vec2(1.0, 0.0);\n")
        body.append("            else if (xeeMark == ivec3(13, 0, 13)) xeeCorner = vec2(0.0, 1.0);\n")
        body.append("            else if (xeeMark == ivec3(14, 0, 14)) xeeCorner = vec2(1.0, 1.0);\n")
        body.append("            if (xeeCorner.x >= 0.0) {\n")
        body.append("                vec2 xeeUi = ceil(2.0 / vec2(ProjMat[0][0], -ProjMat[1][1]));\n")
        // 页面号在 B 通道：高半字节给 x，低半字节给 y，各偏移 8
        body.append("                int xeePx = ((xeeIcol.b >> 4) & 15) - 8;\n")
        body.append("                int xeePy = (xeeIcol.b & 15) - 8;\n")
        body.append("                vec2 xeeOrigin = vec2(\n")
        body.append("                    trunc((xeeUi.x - 176.0) / 2.0) + 88.0 + float(xeeIcol.r - 160) + float(xeePx * 192),\n")
        body.append("                    trunc((xeeUi.y - 222.0) / 2.0) + 111.0 + float(xeeIcol.g - 128) + float(xeePy * 256)\n")
        body.append("                );\n")
        // 边长直接取纹理尺寸，不再依赖颜色
        body.append("                float xeeSize = float(max(xeeTexSize.x, xeeTexSize.y));\n")
        body.append("                pos = vec3(floor(xeeOrigin + xeeCorner * vec2(xeeSize)), Position.z);\n")
        body.append("                xerrBitmapColorOverride = true;\n")
        body.append("            }\n")
        body.append("        }\n")
        if (guard != null) body.append("    }\n")

        val lineStart = src.lastIndexOf('\n', at).let { if (it < 0) 0 else it + 1 }
        return src.substring(0, lineStart) + body + src.substring(lineStart)
    }
}
