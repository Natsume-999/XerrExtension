package com.beautiful.xerr.extension.hover

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO

/**
 * 悬停贴图加工：把 hover 目录里的任意 PNG 统一成「正方形画布 + 2px 标记边」。
 *
 *   可见区域 = PNG 原图（原图若已经带标记边，先剥掉，避免二次加边）
 *   画布边长 = max(可见宽, 可见高) + 4      <- 这个值就是颜色里的 B 通道
 *   标记边   = 2px，RGB(118,215,118)
 *   四角签名 = 2x2，RGB (11,0,11)/(12,0,12)/(13,0,13)/(14,0,14)
 *
 * ── 为什么标记边和签名色都是「全透明」的 ──────────────────────────
 * 它们的 RGB 只是给顶点着色器读的「暗号」，玩家一点都不该看见：
 *
 *   · 顶点着色器靠签名色判断这个顶点是图的哪个角（顶点顺序变了也不会歪）
 *   · 客户端渲染时 alpha = 0，Xerr 片元着色器里现成的
 *     `if (color.a < 0.1) discard;` 就把它整块丢掉，绿框永远不会出现
 *
 * 早先的做法是「可见的绿边 + 片元里按颜色 discard」，有两个坑：
 *   1. 片元拿到的颜色已经被 vertexColor / ColorModulator 乘过，
 *      透明度一旦不是 255 就漏删，绿框随机残留
 *   2. 按颜色全局 discard 会误删 Xerr 自己的贴图里恰好同色的像素
 * 把 alpha 直接做成 0 之后，一个片元注入都不用写，两个坑同时消失。
 */
object HoverArt {

    /** 标记边宽度 */
    const val RING = 2

    /** 标记边 RGB（alpha 恒为 0） */
    const val RING_RGB: Int = 0x76D776

    /** 四角签名 RGB（alpha 恒为 0）：左上 / 右上 / 左下 / 右下 */
    val SIGNATURE_RGB: IntArray = intArrayOf(0x0B000B, 0x0C000C, 0x0D000D, 0x0E000E)

    /** 写进贴图用的 ARGB：RGB 保留，alpha = 0 */
    private val RING_ARGB: Int = RING_RGB
    private val SIGNATURE_ARGB: IntArray = SIGNATURE_RGB.copyOf()

    /** 原图是否已经带标记边（我们自己生成的贴图再喂回来时）。只看 RGB，不看 alpha */
    fun hasRing(img: BufferedImage): Boolean {
        if (img.width < 6 || img.height < 6) return false
        if (SIGNATURE_RGB.contains(img.getRGB(0, 0) and 0x00FFFFFF)) return true
        val mx = img.width / 2
        return (img.getRGB(mx, 0) and 0x00FFFFFF) == RING_RGB &&
            (img.getRGB(mx, 1) and 0x00FFFFFF) == RING_RGB
    }

    /** 去掉标记边后的可见区域 */
    fun visible(img: BufferedImage): BufferedImage =
        if (hasRing(img)) img.getSubimage(RING, RING, img.width - RING * 2, img.height - RING * 2) else img

    /** 画布边长（= 可见边长 + 4），读不到图返回 null */
    fun paddedSide(file: File): Int? = try {
        val img = ImageIO.read(file) ?: return null
        val v = visible(img)
        maxOf(v.width, v.height) + RING * 2
    } catch (_: Exception) {
        null
    }

    /**
     * 生成最终贴图：
     *  - 正方形画布，边长 = max(w,h) + 4
     *  - 原图居中
     *  - 外圈 2px 标记边、四角 2x2 签名色，RGB 是暗号，alpha = 0（玩家看不见）
     */
    fun render(file: File): ByteArray? = try {
        val img = ImageIO.read(file) ?: return null
        val v = visible(img)
        val side = maxOf(v.width, v.height) + RING * 2
        val canvas = BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB)

        // 必须逐像素写：Graphics2D 用 alpha=0 的 SrcOver 画，等于什么都没画
        for (y in 0 until side) for (x in 0 until side) canvas.setRGB(x, y, RING_ARGB)

        val corners = arrayOf(
            intArrayOf(0, 0),
            intArrayOf(side - RING, 0),
            intArrayOf(0, side - RING),
            intArrayOf(side - RING, side - RING)
        )
        for (i in 0..3) {
            val cx = corners[i][0]
            val cy = corners[i][1]
            for (dx in 0 until RING) for (dy in 0 until RING) canvas.setRGB(cx + dx, cy + dy, SIGNATURE_ARGB[i])
        }

        val g = canvas.createGraphics()
        g.drawImage(v, (side - v.width) / 2, (side - v.height) / 2, null)
        g.dispose()

        ByteArrayOutputStream().also { ImageIO.write(canvas, "png", it) }.toByteArray()
    } catch (_: Exception) {
        null
    }
}