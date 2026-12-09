package com.beautiful.xerr.extension.pack

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater

/**
 * PNG 瘦身（做法参考 Xerr 的 PackAssetOptimizer）
 *
 * 1. 只保留必要的数据块：IHDR / PLTE / tRNS / IDAT / IEND
 *    （ImageIO 写出来的 PNG 会带一批可选块，客户端一个都用不上）
 * 2. IDAT 解压后用最高等级重新压缩
 *
 * 注意要保留 acTL / fcTL / fdAT —— 那是 APNG（动态图），丢了动画就没了。
 * 尺寸、调色板、透明信息一个都不碰，所以画质完全不变。
 */
object PngOptimizer {

    private val ESSENTIAL = setOf("IHDR", "PLTE", "tRNS", "IDAT", "IEND")

    /** APNG 相关块：遇到就整个放弃优化，免得把动画弄坏 */
    private val ANIMATION = setOf("acTL", "fcTL", "fdAT")

    private val SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )

    /** 小于这个体积没必要折腾 */
    private const val MIN_SIZE = 128

    /** 太大就别做（避免卡服） */
    private const val MAX_SIZE = 4 * 1024 * 1024

    /**
     * 返回优化后的 PNG；任何异常或看不懂的格式都原样返回，绝不丢内容。
     */
    fun optimize(png: ByteArray): ByteArray {
        if (png.size < MIN_SIZE || png.size > MAX_SIZE) return png
        if (!png.copyOfRange(0, 8).contentEquals(SIGNATURE)) return png

        return try {
            val chunks = parse(png) ?: return png
            if (chunks.any { it.type in ANIMATION }) return png

            val out = ByteArrayOutputStream(png.size)
            out.write(SIGNATURE)

            val idat = ByteArrayOutputStream()
            for (c in chunks) {
                when {
                    c.type == "IDAT" -> idat.write(c.data)
                    c.type == "IEND" -> Unit                       // 最后统一写
                    c.type in ESSENTIAL -> writeChunk(out, c.type, c.data)
                    // 其余（gAMA / pHYs / sRGB / tEXt / bKGD ...）一律丢掉
                }
            }

            val raw = idat.toByteArray()
            if (raw.isNotEmpty()) {
                val better = recompress(raw)
                writeChunk(out, "IDAT", better)
            }
            writeChunk(out, "IEND", ByteArray(0))

            val result = out.toByteArray()
            // 只有在真的变小、且结构合法时才采用
            if (result.size < png.size && parse(result) != null) result else png
        } catch (_: Throwable) {
            png
        }
    }

    private class Chunk(val type: String, val data: ByteArray)

    private fun parse(png: ByteArray): List<Chunk>? {
        val list = mutableListOf<Chunk>()
        var p = 8
        while (p + 12 <= png.size) {
            val len = readInt(png, p)
            if (len < 0 || p + 12 + len > png.size) return null
            val type = String(png, p + 4, 4, Charsets.US_ASCII)
            if (!type.all { it.isLetter() }) return null
            list += Chunk(type, png.copyOfRange(p + 8, p + 8 + len))
            p += 12 + len
            if (type == "IEND") break
        }
        return if (list.any { it.type == "IHDR" }) list else null
    }

    /** IDAT 重新压缩：解压 -> 最高等级压回去 */
    private fun recompress(raw: ByteArray): ByteArray {
        val plain = try {
            val inf = Inflater()
            inf.setInput(raw)
            val buf = ByteArrayOutputStream(raw.size * 4)
            val tmp = ByteArray(8192)
            while (!inf.finished()) {
                val n = inf.inflate(tmp)
                if (n == 0) break
                buf.write(tmp, 0, n)
            }
            inf.end()
            buf.toByteArray()
        } catch (_: Throwable) {
            return raw
        }
        if (plain.isEmpty()) return raw

        return try {
            val out = ByteArrayOutputStream(raw.size)
            val def = Deflater(Deflater.BEST_COMPRESSION)
            DeflaterOutputStream(out, def, 8192).use { it.write(plain) }
            def.end()
            val packed = out.toByteArray()
            // 保留原始 zlib 头（ImageIO 用 0x78 0x9C，Deflater 会给 0x78 0xDA），
            // 两者都是合法 zlib，直接比大小
            if (packed.size < raw.size) packed else raw
        } catch (_: Throwable) {
            raw
        }
    }

    private fun writeChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        writeInt(out, data.size)
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        out.write(typeBytes)
        out.write(data)
        val crc = CRC32()
        crc.update(typeBytes)
        crc.update(data)
        writeInt(out, crc.value.toInt())
    }

    private fun readInt(b: ByteArray, p: Int): Int =
        ((b[p].toInt() and 0xFF) shl 24) or
            ((b[p + 1].toInt() and 0xFF) shl 16) or
            ((b[p + 2].toInt() and 0xFF) shl 8) or
            (b[p + 3].toInt() and 0xFF)

    private fun writeInt(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 24) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }
}
