package com.beautiful.xerr.extension.hotbar

import com.beautiful.xerr.extension.shader.HotbarMerge
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** Adds a hotbar overlay only when all of its required programs can be patched. */
object HotbarPack {
    private const val CORE = "assets/minecraft/shaders/core"
    private const val HUD = "assets/minecraft/textures/gui/sprites/hud"
    private const val XERR_FRAME = "assets/xerr_ui/textures/img/panel/hotbar_frame.png"
    private const val INCLUDE = "assets/xerr_extension/shaders/include/hotbar_layout.glsl"
    private val digits = listOf("010110010010111", "110001010100111", "110001010001110", "101101111001001",
        "111100110001110", "011100110101010", "111001010010010", "010101010101010", "010101011001110")

    data class Result(val metadata: ByteArray, val shaders: Int)

    fun apply(entries: MutableMap<String, ByteArray>, metadata: ByteArray, layout: HotbarLayout, debug: (String) -> Unit): Result {
        if (!layout.enabled && !layout.hideVanillaStatus) return Result(metadata, 0)
        val root = JsonParser.parseString(metadata.decodeToString()).asJsonObject
        val overlays = root.getAsJsonObject("overlays")?.getAsJsonArray("entries") ?: return Result(metadata, 0)
        val available = overlays.map { it.asJsonObject.get("directory").asString }.toSet()
        val additions = LinkedHashMap<String, ByteArray>()
        val backdrop by lazy { panel(layout) }
        val selectedFrame by lazy { selection() }
        if (layout.hideVanillaStatus) hideStatus(entries)
        var shaderCount = 0
        for (band in HotbarMerge.Band.entries) {
            if (band.source !in available) {
                debug("快捷栏缺少 Xerr 着色器覆盖层 ${band.source}")
                continue
            }
            val programs = HotbarMerge.programs(band, layout.enabled)
            val shaders = LinkedHashMap<String, ByteArray>()
            for ((name, stage) in programs) {
                val file = "$CORE/$name.vsh"
                val original = (entries["${band.source}/$file"] ?: entries[file])?.decodeToString()
                    ?: HotbarMerge.baseline(band, name, stage)
                val patched = original?.let { HotbarMerge.inject(band, stage, it) }
                if (patched == null) {
                    debug("快捷栏 ${band.overlay} 缺少 $name.vsh 或投影锚点不匹配")
                } else {
                    shaders["${band.overlay}/$file"] = patched.encodeToByteArray()
                }
            }
            if (shaders.size != programs.size) continue
            shaderCount += shaders.size
            additions.putAll(shaders)
            if (layout.enabled) {
                additions["${band.overlay}/$HUD/hotbar.png"] = backdrop
                additions["${band.overlay}/$HUD/hotbar_selection.png"] = selectedFrame
                if (layout.hideXerrFrame) {
                    (entries["${band.source}/$XERR_FRAME"] ?: entries[XERR_FRAME])?.let { frame ->
                        additions["${band.overlay}/$XERR_FRAME"] = hideFrame(frame)
                    }
                }
            }
            overlays.add(JsonObject().apply {
                addProperty("directory", band.overlay)
                add("formats", numberPair(band.first, band.last))
                add("min_format", numberPair(band.first, 0))
                add("max_format", numberPair(band.last, 0))
            })
        }
        if (shaderCount == 0) return Result(metadata, 0)
        val helpers = checkNotNull(javaClass.getResourceAsStream("/hotbar/layout.glsl"))
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        additions[INCLUDE] = (layout.declarations() + "\n" + helpers).encodeToByteArray()
        entries.putAll(additions)
        return Result(root.toString().encodeToByteArray(), shaderCount)
    }

    private fun hideStatus(entries: MutableMap<String, ByteArray>) {
        val stars = listOf("full", "half")
        val blink = listOf("", "_blinking")
        val heart = buildList {
            for (effect in listOf("", "absorbing_", "frozen_", "poisoned_", "withered_")) {
                for (mode in listOf("", "hardcore_")) for (size in stars) for (flash in blink) {
                    add("heart/$effect$mode$size$flash")
                }
            }
            for (variant in listOf("", "_hardcore")) for (flash in blink) add("heart/container$variant$flash")
            for (variant in listOf("container", "full", "half")) add("heart/vehicle_$variant")
        }
        val status = buildList {
            addAll(heart)
            for (size in listOf("empty", "full", "half")) {
                add("armor_$size")
                add("food_$size")
                add("food_${size}_hunger")
            }
        }
        val transparentStatus = image(9, 9) {}
        val transparentExperience = image(182, 5) {}
        for (sprite in status) entries["$HUD/$sprite.png"] = transparentStatus
        for (part in listOf("background", "progress")) entries["$HUD/experience_bar_$part.png"] = transparentExperience
    }

    private fun numberPair(a: Int, b: Int) = JsonArray().apply { add(a); add(b) }

    private fun panel(layout: HotbarLayout): ByteArray = image(layout.panelSize.x, layout.panelSize.y) { image ->
        val graphics = image.createGraphics()
        try {
            for (slot in layout.visibleSlots.sorted()) {
                val (x, y) = layout.panelPosition(slot)
                graphics.color = Color(16, 25, 35, 235)
                graphics.fillRoundRect(x - 4, y - 4, 24, 24, 4, 4)
                graphics.color = Color(63, 93, 109)
                graphics.drawRoundRect(x - 4, y - 4, 23, 23, 4, 4)
                graphics.color = Color(18, 38, 47, 240)
                graphics.fillRoundRect(x + 3, y - 12, 10, 8, 3, 3)
                graphics.color = Color(183, 237, 231)
                digits[slot].forEachIndexed { pixel, on ->
                    if (on == '1') graphics.fillRect(x + 6 + pixel % 3, y - 11 + pixel / 3, 1, 1)
                }
            }
        } finally {
            graphics.dispose()
        }
    }

    private fun selection(): ByteArray = image(24, 24) { image ->
        val graphics = image.createGraphics()
        try {
            graphics.color = Color(31, 84, 87, 235)
            graphics.drawRoundRect(0, 0, 23, 23, 4, 4)
            graphics.color = Color(96, 245, 231)
            graphics.drawRoundRect(1, 1, 21, 21, 4, 4)
        } finally {
            graphics.dispose()
        }
    }

    private fun hideFrame(bytes: ByteArray): ByteArray {
        val source = ImageIO.read(bytes.inputStream()) ?: return bytes
        // A sub-discard alpha preserves the bitmap font's measured width without drawing its frame.
        return image(source.width, source.height) { frame ->
            for (y in 0 until source.height) for (x in 0 until source.width) {
                val pixel = source.getRGB(x, y)
                if (pixel ushr 24 != 0) frame.setRGB(x, y, 0x01000000 or (pixel and 0xFFFFFF))
            }
        }
    }

    private inline fun image(width: Int, height: Int, draw: (BufferedImage) -> Unit): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        draw(image)
        return ByteArrayOutputStream().also { check(ImageIO.write(image, "png", it)) }.toByteArray()
    }
}
