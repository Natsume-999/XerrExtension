package com.beautiful.xerr.extension.util

/**
 * 悬停图位置编码 v4（写成触发字形的颜色）
 *
 *  R = 160 + xLow      xLow ∈ [-96, 95]
 *  G = 128 + yLow      yLow ∈ [-128, 127]
 *  B = 高半字节 xPage、低半字节 yPage（各存 page + 8，取值 0..15）
 *
 *  x = xLow + (xPage) * 192
 *  y = yLow + (yPage) * 256
 *  → x ∈ [-1632, 1439]，y ∈ [-2176, 1919]
 *
 * R 仍然保持 >= 64：文字阴影的颜色是原色 / 4，红通道最大只有 63，
 * 着色器用这个条件把阴影那一趟顶点扔掉，避免悬停图被画两遍。
 *
 * **贴图边长不再编码**：顶点着色器直接读 `textureSize(Sampler0, 0)`，
 * 也就是该字形对应 PNG 的画布尺寸（已含 2px 标记边）。
 * v3 把 B 全给了尺寸，导致 x 只能到 95；v4 把 B 让给坐标高位后范围扩大约 20 倍。
 */
object ColorCodec {

    data class Slot(val x: Int, val y: Int, val size: Int)

    /** 低段宽度：R 通道可表示 192 个值 */
    private const val X_STEP = 192
    private const val Y_STEP = 256

    /** page 的偏移量：半字节 0..15 → page -8..7 */
    private const val PAGE_BIAS = 8
    private const val PAGE_MIN = -8
    private const val PAGE_MAX = 7

    const val X_MIN = -96 + PAGE_MIN * X_STEP
    const val X_MAX = 95 + PAGE_MAX * X_STEP
    const val Y_MIN = -128 + PAGE_MIN * Y_STEP
    const val Y_MAX = 127 + PAGE_MAX * Y_STEP

    fun encode(x: Int, y: Int): String {
        val px = (x + 96).floorDiv(X_STEP)
        val py = (y + 128).floorDiv(Y_STEP)
        val xLow = x - px * X_STEP
        val yLow = y - py * Y_STEP
        val r = (160 + xLow).coerceIn(64, 255)
        val g = (128 + yLow).coerceIn(0, 255)
        val b = ((px + PAGE_BIAS).coerceIn(0, 15) shl 4) or (py + PAGE_BIAS).coerceIn(0, 15)
        return String.format("#%02X%02X%02X", r, g, b)
    }

    /** 超出可编码范围时返回原因，用于日志；正常返回 null */
    fun overflow(x: Int, y: Int): String? = when {
        x !in X_MIN..X_MAX -> "x=$x 超出可编码范围 $X_MIN..$X_MAX"
        y !in Y_MIN..Y_MAX -> "y=$y 超出可编码范围 $Y_MIN..$Y_MAX"
        else -> null
    }

    /**
     * @param size 贴图边长，仅用于回填；着色器不依赖它
     */
    fun decode(hex: String, size: Int = 0): Slot? {
        val s = hex.removePrefix("#")
        if (s.length != 6) return null
        return try {
            val r = s.substring(0, 2).toInt(16)
            val g = s.substring(2, 4).toInt(16)
            val b = s.substring(4, 6).toInt(16)
            val px = ((b shr 4) and 0x0F) - PAGE_BIAS
            val py = (b and 0x0F) - PAGE_BIAS
            Slot(r - 160 + px * X_STEP, g - 128 + py * Y_STEP, size)
        } catch (_: NumberFormatException) {
            null
        }
    }
}
