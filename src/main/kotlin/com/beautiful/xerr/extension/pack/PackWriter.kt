package com.beautiful.xerr.extension.pack

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 资源包写入
 *
 * 关键：**绝不原地覆盖正在被别人读的文件**。
 *
 * 之前的做法是“写 .tmp 再 move 覆盖”，在 Windows 上 move 是删除+改名两步，
 * 中间存在文件不存在的窗口，CraftEngine 的工作线程正好在窗口里
 * Files.getLastModifiedTime()，于是报：
 *     NoSuchFileException: plugins\Lanuch\generated\resource_pack.zip
 *
 * 现在用 ATOMIC_MOVE（内核层 MoveFileEx(REPLACE_EXISTING)，没有中间态）。
 */
class PackWriter(private val outputDir: File, private val debug: (String) -> Unit) {

    data class Result(val file: File, val entries: Int, val bytes: Long, val millis: Long, val changed: Boolean)

    /**
     * @param packMcmeta 已经渲染好的 pack.mcmeta 内容（吸收 Xerr 时直接沿用它的）
     */
    fun write(
        entries: MutableMap<String, ByteArray>,
        packMcmeta: ByteArray,
        compression: Boolean,
        output: String
    ): Result {
        val t0 = System.currentTimeMillis()
        entries["pack.mcmeta"] = packMcmeta
        val (file, changed) = flush(entries, output, compression)
        return Result(file, entries.size, file.length(), System.currentTimeMillis() - t0, changed)
    }

    /** @return 文件 + 内容是否真的变了（没变就不重写、也不触发 CE 重载） */
    private fun flush(entries: Map<String, ByteArray>, output: String, compress: Boolean): Pair<File, Boolean> {
        outputDir.mkdirs()
        val target = File(outputDir, output)
        val bytes = archive(entries, compress)

        if (target.isFile && target.length() == bytes.size.toLong() && target.readBytes().contentEquals(bytes)) {
            return target to false
        }

        val tmp = File(outputDir, "$output.tmp")
        tmp.writeBytes(bytes)

        var moved = false
        for (attempt in 0..5) {
            moved = try {
                java.nio.file.Files.move(
                    tmp.toPath(), target.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE
                )
                true
            } catch (_: Exception) {
                Thread.sleep(50L * (attempt + 1))
                false
            }
            if (moved) break
        }

        if (!moved) {
            moved = try {
                java.nio.file.Files.move(
                    tmp.toPath(), target.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
                )
                true
            } catch (_: Exception) {
                false
            }
        }

        if (!moved) {
            tmp.delete()
            throw IllegalStateException("无法替换 $output（文件被占用？）")
        }
        return target to true
    }

    private fun archive(entries: Map<String, ByteArray>, compress: Boolean): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { out ->
            out.setLevel(if (compress) LEVEL_BEST else LEVEL_NONE)
            entries.forEach { (name, raw) ->
                // PNG 瘦身（只对自己的图做，Xerr 的已经是它优化过的）
                val data = if (name.startsWith("assets/minecraft/textures/font/") && name.endsWith(".png", true)) {
                    PngOptimizer.optimize(raw)
                } else raw
                val e = ZipEntry(name)
                // 固定时间戳：内容一样时打出来的字节就一样，
                // 这样 flush() 才能靠逐字节比较判断「其实没变」，不去惊动 CE。
                e.setTimeLocal(FIXED_TIME)
                if (!compress) {
                    e.method = ZipEntry.STORED
                    e.size = data.size.toLong()
                    e.compressedSize = data.size.toLong()
                    e.crc = CRC32().also { c -> c.update(data) }.value
                }
                out.putNextEntry(e)
                out.write(data)
                out.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    private companion object {
        const val LEVEL_BEST = 9
        const val LEVEL_NONE = 0

        /** ZIP 条目固定时间（本地时间，避开时区换算） */
        val FIXED_TIME: java.time.LocalDateTime = java.time.LocalDateTime.of(2020, 1, 1, 0, 0, 0)
    }
}