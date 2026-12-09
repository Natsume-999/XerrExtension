package com.beautiful.xerr.extension.pack

import com.beautiful.xerr.extension.hotbar.HotbarLayout
import com.beautiful.xerr.extension.hotbar.HotbarPack
import com.beautiful.xerr.extension.hover.HoverArt
import com.beautiful.xerr.extension.hover.ImageRegistry
import com.beautiful.xerr.extension.shader.ShaderInjector
import java.io.File
import java.util.zip.ZipFile

/**
 * 资源包生成器
 *
 * ── 为什么是「吸收 Xerr」而不是「两个包让 CE 合并」────────────────
 * 客户端同一个路径只会用一份文件。我们的悬停图依赖 text.vsh / text.fsh，
 * 而 Xerr 也把这两个文件整个接管了（每个一千多行）。两个包同时下发时
 * 谁赢取决于包顺序，输了的那一方功能就整片消失。
 *
 * CraftEngine 官方文档也写明：
 *     The plugin does not support the merging of shaders, as it is considered unstable.
 * 实测同样如此：CE 把外部包并进来时，同名着色器只会保留一份。
 *
 * 所以这里改成「吸收 + 注入」：
 *   1. 把 Xerr 的整包条目原样拷进来（字体、HUD、头像、屏幕效果全都在）
 *   2. 其中的 text/rendertype_text 着色器，在**它自己的路径上**追加悬停逻辑
 *   3. 写入悬停字体与贴图、快捷栏覆盖层
 *   4. 沿用 Xerr 的资源包元数据，并登记额外的覆盖层
 *
 * 第 2 步刻意保持路径不变（仍是 v260300/assets/... 这种），
 * 因为 overlay 目录必须被 pack.mcmeta 声明才生效 —— 沿用它原本的目录名，
 * 就完全不需要改 mcmeta，也不会出现「文件在包里但永远不被加载」。
 *
 * 最终只有一个包，CE 只合并一个文件，不存在着色器冲突。
 */
class PackBuilder @JvmOverloads constructor(
    private val outputDir: File,
    private val registry: ImageRegistry,
    private val options: Options,
    private val debug: (String) -> Unit,
    private val hotbar: HotbarLayout? = null
) {

    data class Options(
        val output: String = "resource_pack.zip",
        val compression: Boolean = true
    )

    data class Result(
        val file: File,
        val entries: Int,
        val bytes: Long,
        val millis: Long,
        /** 内容是否真的变了（没变就不用惊动 CE 重载） */
        val changed: Boolean,
        /** 注入成功的悬停着色器个数 */
        val injected: Int,
        /** 写进包里的悬停贴图个数 */
        val hovers: Int
    )

    companion object {
        /** 默认字体 id（image.yml 未填 font 时使用 minecraft:default_extension） */
        const val FONT_ID = "default_extension"

        /** 需要注入的着色器文件名 */
        private val VERTEX = listOf("text.vsh", "rendertype_text.vsh")
    }

    private val writer = PackWriter(outputDir, debug)

    /**
     * @param xerrPack Xerr 生成的资源包；为 null 或读不出来时返回 null，
     *                 此时**保留上一次生成的包**（绝不能把 Xerr 的内容弄丢）
     */
    fun build(xerrPack: File?): Result? {
        if (xerrPack == null || !xerrPack.isFile) {
            debug("找不到 Xerr 资源包（$xerrPack），本次跳过重建")
            return null
        }

        val t0 = System.currentTimeMillis()
        val entries = LinkedHashMap<String, ByteArray>()
        var mcmeta: ByteArray? = null
        var injected = 0
        var scanned = 0

        val read = try {
            ZipFile(xerrPack).use { zf ->
                val metaEntry = checkNotNull(zf.getEntry("pack.mcmeta")) { "缺少 pack.mcmeta" }
                val versions = PackVersions(zf.getInputStream(metaEntry).use { it.readBytes() })
                mcmeta = versions.metadata
                zf.entries().asSequence().filter { !it.isDirectory && it.name != "pack.mcmeta" && versions.includes(it.name) }.forEach { e ->
                    val bytes = zf.getInputStream(e).use { it.readBytes() }
                    val name = e.name
                    scanned++

                    if (matches(name, VERTEX)) {
                        val original = bytes.toString(Charsets.UTF_8)
                        val hover = ShaderInjector.injectVertexSource(original)
                        if (hover != original) {
                            injected++
                            entries[name] = hover.toByteArray(Charsets.UTF_8)
                            return@forEach
                        }
                    }
                    entries[name] = bytes
                }
            }
            true
        } catch (t: Throwable) {
            debug("读取 Xerr 资源包失败: ${t.javaClass.simpleName}: ${t.message}（沿用上一次的包）")
            false
        }
        if (!read) return null

        if (injected == 0) {
            // Xerr 的着色器一个都没注入成功，这时候发出去的包比不上原来那份
            debug("警告：Xerr 资源包里没有可注入的 text 着色器，沿用上一次的包")
            return null
        }
        if (mcmeta == null) {
            debug("警告：Xerr 资源包里没有 pack.mcmeta，沿用上一次的包")
            return null
        }

        val hovers = addHover(entries)

        val hotbarResult = hotbar?.let { layout ->
            runCatching { HotbarPack.apply(entries, mcmeta!!, layout, debug) }
                .onFailure { debug("快捷栏资源生成失败 · ${it.message}") }.getOrNull()
        }
        if (hotbarResult != null) {
            mcmeta = hotbarResult.metadata
            debug("快捷栏着色器 ${hotbarResult.shaders} 个")
        }

        val written = try {
            writer.write(
                entries = entries,
                packMcmeta = mcmeta!!,
                compression = options.compression,
                output = options.output
            )
        } catch (t: Throwable) {
            debug("写出资源包失败: ${t.javaClass.simpleName}: ${t.message}")
            return null
        }

        return Result(
            file = written.file,
            entries = written.entries,
            bytes = written.bytes,
            millis = if (written.changed) System.currentTimeMillis() - t0 else written.millis,
            changed = written.changed,
            injected = injected,
            hovers = hovers
        ).also {
            debug(
                "吸收 Xerr $scanned 个条目 · 悬停着色器 $injected 个 · " +
                    "悬停贴图 $hovers 张"
            )
        }
    }

    // ------------------------------------------------------------------ 字体

    /** 写入扩展字体与贴图，返回张数 */
    private fun addHover(entries: MutableMap<String, ByteArray>): Int {
        // image.yml 允许每个定义指定字体；按字体分组生成 provider，避免互相覆盖
        val providers = LinkedHashMap<String, StringBuilder>()
        var count = 0

        registry.entries.values.forEach { e ->
            val png = HoverArt.render(e.file) ?: run {
                debug("跳过无法读取的贴图: ${e.id}")
                return@forEach
            }
            val fontKey = fontKeyOf(e.font)
            entries["assets/minecraft/textures/font/$fontKey/${e.id}.png"] = png
            val builder = providers.getOrPut(fontKey) { StringBuilder() }
            if (builder.isNotEmpty()) builder.append(',')
            builder.append(providerJson(e.id, e.glyph, fontKey))
            count++
        }

        providers.forEach { (fontKey, builder) ->
            entries["assets/minecraft/font/$fontKey.json"] = """{"providers":[$builder]}""".toByteArray()
        }
        return count
    }

    /** minecraft:gui -> gui；其他命名空间保留 namespace/path 结构 */
    private fun fontKeyOf(font: String): String {
        val trimmed = font.trim()
        val namespace = trimmed.substringBefore(':', "minecraft")
        val path = trimmed.substringAfter(':', trimmed)
        return if (namespace == "minecraft") path else "$namespace/$path".replace(':', '/')
    }

    private fun providerJson(id: String, glyph: String, fontKey: String): String {
        val cp = glyph.codePointAt(0)
        val escaped = if (cp in 0x20..0x7E) glyph else String.format("\\u%04X", cp)
        return """{"type":"bitmap","file":"minecraft:font/$fontKey/$id.png","ascent":0,"height":0,"chars":["$escaped"]}"""
    }

    // ------------------------------------------------------------------ 注入

    private fun matches(name: String, bases: List<String>): Boolean =
        bases.any { name.endsWith("/shaders/core/$it") }
}