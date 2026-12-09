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
 * ── 顶点注入点（实测 Xerr 2.3.0 九个版本）───────────────────────
 *   `gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);`
 *
 *   每个文件只出现一次，而且是「普通文字」那条路（头像走的是
 *   `vec4(expanded, ...)` / `vec4(origin + point, ...)`，不会被误改）。
 *   26.2 / 26.3 里它位于 `#ifdef IS_GUI` 内 —— 那两套的 world / see-through
 *   变体里根本没有这行，于是原样保留、完全不注入，世界文字零风险。
 *   1.21.x ~ 26.1 只有一个文件、锚点无条件，所以额外加 `ProjMat[3].x == -1.0`
 *   把注入限定在 GUI（这也是 Xerr 自己判断 GUI 的方式）。
 *
 * ── 绝对不要写 Color ──────────────────────────────────────────
 *   Xerr 里 `Color` 是 `in vec4`（顶点输入，只读）。
 *   写 `Color = vec4(1.0)` 在真实驱动上直接编译失败：
 *       error C7565: assignment to varying 'Color'
 *   实测（GT1030 / 560.94 / GL 3.3）当前写法 22 个阶段里有 7 个编不过，
 *   11 个程序只有 4 个能链接 —— 客户端会整片丢弃着色器，Xerr 文字全废。
 *
 *   正确做法是复用 Xerr 自己的开关 `xerrBitmapColorOverride`：
 *   它在 main 开头无条件声明，锚点之后立刻生效
 *       if (xerrBitmapColorOverride) vertexColor.rgb = vec3(1.0);
 *   写它等于把染色去掉，且 alpha 仍是原来的 1.0，不碰任何只读变量。
 *
 * ── 标记边为什么不需要片元注入 ────────────────────────────────
 *   HoverArt 把 2px 标记边和四角签名色都做成 **alpha = 0**，只有 RGB 有意义。
 *   Xerr 片元里本来就有 `if (color.a < 0.1) discard;`，绿框自然消失，
 *   也就不需要「按颜色全局 discard」那种既会漏删（颜色被乘过）又会误删
 *   （Xerr 自己的图恰好同色）的写法。片元阶段因此一个字节都不改。
 */
object ShaderInjector {

    private const val MARK_V = "=== XerrExtension hover ==="

    private const val ANCHOR_V = "gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);"

    /** Xerr 用来判断「这次是 GUI」的表达式 */
    private const val GUI_TEST = "ProjMat[3].x == -1.0"

    // ------------------------------------------------------------------ 顶点

    /**
     * 把触发字形的四边形搬到格子位置。
     *
     * 触发字形的颜色编码（见 ColorCodec）：
     *   R = 160 + x   G = 128 + y   B = 贴图边长
     *
     * 阴影那一趟颜色是原色 / 4（红通道最大 63），所以用 `r >= 64` 排掉它：
     * 带 `height:0` 的字形在普通文字位置是退化四边形，本来也看不见。
     */
    fun injectVertexSource(src: String): String {
        if (src.contains(MARK_V)) return src
        val at = src.indexOf(ANCHOR_V)
        if (at < 0) return src

        // 锚点不在 #ifdef IS_GUI 里时（1.21.x ~ 26.1），自己补 GUI 判断，
        // 免得同一个字形在世界文字里按 GUI 投影去算坐标。
        val guard = if (src.contains("IS_GUI")) null else GUI_TEST

        val body = StringBuilder()
        body.append("    // ").append(MARK_V).append('\n')
        if (guard != null) body.append("    if (").append(guard).append(") {\n")
        body.append("        ivec3 xeeIcol = ivec3(round(Color.rgb * 255.0));\n")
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
        body.append("                vec2 xeeOrigin = vec2(\n")
        body.append("                    trunc((xeeUi.x - 176.0) / 2.0) + 88.0 + float(xeeIcol.r) - 160.0,\n")
        body.append("                    trunc((xeeUi.y - 222.0) / 2.0) + 111.0 + float(xeeIcol.g) - 128.0\n")
        body.append("                );\n")
        body.append("                float xeeSize = float(xeeIcol.b);\n")
        body.append("                pos = vec3(floor(xeeOrigin + xeeCorner * vec2(xeeSize)), Position.z);\n")
        // 复用 Xerr 自己的去染色开关，绝不写只读的 Color
        body.append("                xerrBitmapColorOverride = true;\n")
        body.append("            }\n")
        body.append("        }\n")
        if (guard != null) body.append("    }\n")

        val lineStart = src.lastIndexOf('\n', at).let { if (it < 0) 0 else it + 1 }
        return src.substring(0, lineStart) + body + src.substring(lineStart)
    }
}