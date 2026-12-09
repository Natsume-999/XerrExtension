package com.beautiful.xerr.extension.hover

import com.beautiful.xerr.extension.util.ColorCodec
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextReplacementConfig
import net.kyori.adventure.text.format.TextColor
import java.util.regex.Pattern

/**
 * 文本悬停引用。
 *
 * 引用写法：`<<item_hover:定义名>>`，定义名来自 image.yml。
 * 替换结果是 image.yml 里 x / y / font 指定的字形，因此贴图位置和字体完全由配置决定。
 */
class ItemHoverText {

    private data class Reference(val glyph: String, val color: String, val font: Key)

    @Volatile private var replacementConfig: TextReplacementConfig? = null
    @Volatile private var enabled = false

    fun reload(images: ImageRegistry, enabled: Boolean, warning: (String) -> Unit = {}) {
        this.enabled = enabled && images.entries.isNotEmpty()
        val snapshot = images.entries
        // 越界只在重载时提示一次，避免每条消息重复打日志
        snapshot.values.forEach { entry ->
            ColorCodec.overflow(entry.x, entry.y)?.let {
                warning("image.yml 的 ${entry.id} 坐标越界：$it")
            }
        }
        replacementConfig = if (!this.enabled) null else TextReplacementConfig.builder()
            .match(REFERENCE_PATTERN)
            .replacement { match, _ ->
                val entry = snapshot[match.group(1)]
                if (entry == null) {
                    Component.text(match.group())
                } else {
                    Component.text(entry.glyph)
                        .font(parseFont(entry.font, entry.id, warning))
                        .color(TextColor.fromHexString(ColorCodec.encode(entry.x, entry.y)) ?: TextColor.color(0xFFFFFF))
                        .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)
                }
            }
            .build()
    }

    fun replace(component: Component): Component {
        if (!enabled) return component
        val config = replacementConfig ?: return component
        return component.replaceText(config)
    }

    fun hasReferences(): Boolean = enabled && replacementConfig != null

    private fun parseFont(value: String, id: String, warning: (String) -> Unit): Key = try {
        Key.key(value)
    } catch (_: Throwable) {
        warning("image.yml 的 $id 字体 $value 无效，已使用 minecraft:default")
        Key.key("minecraft", "default")
    }

    private companion object {
        val REFERENCE_PATTERN: Pattern = Pattern.compile("<<item_hover:([^<>]{1,128})>>")
    }
}
