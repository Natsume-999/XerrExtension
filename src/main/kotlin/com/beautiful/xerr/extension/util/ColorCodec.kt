package com.beautiful.xerr.extension.util

/**
 * 悬停图位置编码 v3（写成物品 lore 里那个触发字的颜色）
 *
 *  R = 160 + x      x = 贴图左上角相对 GUI 中心的水平偏移（GUI 像素，向右为正）
 *  G = 128 + y      y = 垂直偏移（向下为正）
 *  B = size         贴图边长（含 2px 标记边）
 *
 *  R 一定 >= 64：文字阴影的颜色是原色 / 4，红通道最大只有 63，
 *  着色器用这个条件把阴影那一趟顶点扔掉，避免悬停图被画两遍。
 *
 *  因此可用范围是 x ∈ [-96, 95]、y ∈ [-128, 127]，越界会被夹住（并打日志）。
 */
object ColorCodec {

    data class Slot(val x: Int, val y: Int, val size: Int)

    const val X_MIN = 64 - 160
    const val X_MAX = 255 - 160
    const val Y_MIN = -128
    const val Y_MAX = 127

    fun encode(x: Int, y: Int, size: Int): String {
        val r = (160 + x).coerceIn(64, 255)
        val g = (128 + y).coerceIn(0, 255)
        val b = size.coerceIn(1, 255)
        return String.format("#%02X%02X%02X", r, g, b)
    }

    /** 超出可编码范围时返回原因，用于日志；正常返回 null */
    fun overflow(x: Int, y: Int, size: Int): String? = when {
        x !in X_MIN..X_MAX -> "x=$x 超出可编码范围 $X_MIN..$X_MAX"
        y !in Y_MIN..Y_MAX -> "y=$y 超出可编码范围 $Y_MIN..$Y_MAX"
        size !in 1..255 -> "贴图边长 $size 超出 1..255"
        else -> null
    }

    fun decode(hex: String): Slot? {
        val s = hex.removePrefix("#")
        if (s.length != 6) return null
        return try {
            Slot(s.substring(0, 2).toInt(16) - 160, s.substring(2, 4).toInt(16) - 128, s.substring(4, 6).toInt(16))
        } catch (_: NumberFormatException) {
            null
        }
    }
}
