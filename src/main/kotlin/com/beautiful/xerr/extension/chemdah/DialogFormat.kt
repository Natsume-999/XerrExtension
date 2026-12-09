package com.beautiful.xerr.extension.chemdah

import org.bukkit.configuration.file.FileConfiguration

/** All dialogue presentation strings, read from chemdah.yml instead of being hardcoded. */
internal class DialogFormat(config: FileConfiguration) {
    private val section = config.getConfigurationSection("format")

    private fun text(key: String, fallback: String): String =
        section?.getString(key)?.takeIf { it.isNotEmpty() } ?: fallback

    private fun color(key: String, fallback: String): String {
        val raw = section?.getString(key)?.trim()?.lowercase() ?: return fallback
        return if (raw in COLORS) raw else fallback
    }

    private fun flag(key: String, fallback: Boolean): Boolean =
        section?.getBoolean(key) ?: fallback

    private fun number(key: String, fallback: Int, range: IntRange): Int =
        (section?.getInt(key) ?: fallback).coerceIn(range)

    val titleEnabled = flag("title-enabled", true)
    val titleTemplate = text("title-template", "[{title}]")
    val titleColor = color("title-color", "dark_gray")
    val titleEmpty = text("title-empty", "对话")
    val bodyTemplate = text("body-template", "{text}")
    val bodyColor = color("body-color", "white")
    val blankLineAfterTitle = flag("blank-line-after-title", false)
    val blankLineBeforeReplies = flag("blank-line-before-replies", false)

    val replyTemplate = text("reply-template", "• {index}. {reply}")
    val replyTemplateSelected = text("reply-template-selected", "▶ {index}. {reply}")
    val replyColor = color("reply-color", "gray")
    val replyColorSelected = color("reply-color-selected", "yellow")
    val indexStart = number("index-start", 1, -99..999)

    val pageHint = text("page-hint", "滚轮查看更多")
    val pageHintColor = color("page-hint-color", "dark_gray")
    val talkingHint = text("talking-hint", "…")
    val talkingHintColor = color("talking-hint-color", "dark_gray")

    fun title(value: String): String = apply(titleTemplate, "title" to value.ifBlank { titleEmpty })

    fun body(value: String): String = apply(bodyTemplate, "text" to value)

    fun reply(index: Int, reply: String, selected: Boolean): String = apply(
        if (selected) replyTemplateSelected else replyTemplate,
        "index" to (index + indexStart).toString(),
        "reply" to reply
    )

    private fun apply(template: String, vararg values: Pair<String, String>): String {
        var result = template
        values.forEach { (key, value) -> result = result.replace("{$key}", value) }
        return result
    }

    private companion object {
        val COLORS = setOf(
            "black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple",
            "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple",
            "yellow", "white"
        )
    }
}