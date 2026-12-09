package com.beautiful.xerr.extension.hover

import com.beautiful.xerr.extension.pack.PackBuilder
import org.bukkit.configuration.file.YamlConfiguration
import java.io.File

/**
 * image.yml 定义：把 plugins/XerrExtension/assets/ 下的任意 PNG 部署为字体字形，
 * 并按 x / y 指示的位置、font 指定的字体显示。
 *
 *   images:
 *     item_browser:
 *       x: 140
 *       y: 18
 *       font: minecraft:gui
 *       file: assets/item_browser.png
 *
 * 位置与字体都是显式配置，不再从贴图文件名或目录推断。
 */
class ImageRegistry(private val dataFolder: File) {

    data class Entry(
        val id: String,
        val file: File,
        /** x / y 相对 GUI 中心，单位 GUI 像素 */
        val x: Int,
        val y: Int,
        /** 目标字体，如 minecraft:gui */
        val font: String,
        /** 画布边长（含 2px 标记边），写进颜色 B 通道 */
        val size: Int,
        /** 部署用的字形 */
        val glyph: String
    )

    val entries: LinkedHashMap<String, Entry> = LinkedHashMap()

    fun reload(warning: (String) -> Unit = {}): ImageRegistry {
        entries.clear()
        val configFile = File(dataFolder, "image.yml")
        if (!configFile.isFile) return this
        val config = runCatching { YamlConfiguration.loadConfiguration(configFile) }.getOrNull() ?: run {
            warning("无法读取 image.yml")
            return this
        }
        val section = config.getConfigurationSection("images") ?: return this
        var index = 0
        section.getKeys(false).sorted().forEach { id ->
            val node = section.getConfigurationSection(id) ?: return@forEach
            val declared = node.getString("file")?.trim().orEmpty()
            if (declared.isEmpty()) {
                warning("image.yml 的 $id 没有填写 file")
                return@forEach
            }
            // 允许写 assets/x.png 或 x.png 两种形式
            val relative = declared.removePrefix("assets/").trimStart('/')
            val file = File(File(dataFolder, ASSETS), relative)
            if (!file.isFile) {
                warning("image.yml 的 $id 指向不存在的贴图 $declared")
                return@forEach
            }
            val size = HoverArt.paddedSide(file) ?: run {
                warning("image.yml 的 $id 贴图无法解析 $declared")
                return@forEach
            }
            val font = node.getString("font")?.trim().orEmpty().ifBlank { "minecraft:${PackBuilder.FONT_ID}" }
            entries[id] = Entry(
                id = id,
                file = file,
                x = node.getInt("x", 0),
                y = node.getInt("y", 0),
                font = font,
                size = size,
                glyph = glyphOf(index++)
            )
        }
        return this
    }

    fun get(id: String): Entry? = entries[id]

    private fun glyphOf(index: Int): String =
        String(Character.toChars(0xE000 + index % 0x1900))

    private companion object {
        /** 贴图根目录，plugins/XerrExtension/assets */
        const val ASSETS = "assets"
    }
}
