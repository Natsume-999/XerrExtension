package com.beautiful.xerr.extension.hover

import com.beautiful.xerr.extension.pack.PackBuilder
import org.bukkit.configuration.file.YamlConfiguration
import java.io.File

/**
 * image.yml 定义：把 plugins/XerrExtension/assets/ 下的 PNG 部署为字体字形。
 *
 *   images:
 *     item_browser:
 *       x: 140
 *       y: 18
 *       font: minecraft:gui
 *       file: assets/item_browser.png
 *
 * 字形按定义名的哈希稳定分配（U+E000..U+E5FF），因此新增或删除别的定义
 * 不会让已有引用指向另一张贴图。
 */
class ImageRegistry(private val dataFolder: File) {

    data class Entry(
        val id: String,
        val file: File,
        val x: Int,
        val y: Int,
        val font: String,
        val size: Int,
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

        val glyphOwner = HashMap<Int, String>()
        section.getKeys(false).sorted().forEach { id ->
            val node = section.getConfigurationSection(id) ?: return@forEach
            val declared = node.getString("file")?.trim().orEmpty()
            if (declared.isEmpty()) {
                warning("image.yml 的 $id 没有填写 file")
                return@forEach
            }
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
            val index = stableIndex(id, glyphOwner)
            if (index < 0) {
                warning("image.yml 的 $id 无法分配字形（冲突过多），已跳过")
                return@forEach
            }
            glyphOwner[index] = id
            entries[id] = Entry(
                id = id,
                file = file,
                x = node.getInt("x", 0),
                y = node.getInt("y", 0),
                font = node.getString("font")?.trim().orEmpty().ifBlank { "minecraft:${PackBuilder.FONT_ID}" },
                size = size,
                glyph = glyphOf(index)
            )
        }
        return this
    }

    fun get(id: String): Entry? = entries[id]

    /** 同名始终得到同一序号；冲突时线性探测，避免两张图共用一个字形 */
    private fun stableIndex(id: String, used: Map<Int, String>): Int {
        var slot = Math.floorMod(id.hashCode(), CAPACITY)
        repeat(CAPACITY) {
            val owner = used[slot]
            if (owner == null || owner == id) return slot
            slot = (slot + 1) % CAPACITY
        }
        return -1
    }

    private fun glyphOf(index: Int): String = String(Character.toChars(0xE000 + index))

    private companion object {
        /** 贴图根目录，plugins/XerrExtension/assets */
        const val ASSETS = "assets"

        /** 私用区 U+E000..U+E5FF，共 1536 个可用字形 */
        const val CAPACITY = 0x600
    }
}
