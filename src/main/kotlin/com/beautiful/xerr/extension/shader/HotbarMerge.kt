package com.beautiful.xerr.extension.shader

/** One ABI and draw-coordinate profile per supported resource-pack interval. */
object HotbarMerge {
    enum class Band(val source: String, val first: Int, val last: Int, val baseline: String, val classic: Boolean = false) {
        CLASSIC("v1_21_4", 46, 55, "classic", true),
        ATLAS_6("v1_21_6", 63, 64, "1_21_6"),
        ATLAS_9("v1_21_9", 69, 69, "1_21_9"),
        ATLAS_11("v1_21_9", 75, 75, "1_21_11");

        val overlay = "xerr_extension_hotbar_$first"
    }

    const val MARK = "=== XerrExtension hotbar ==="
    private const val CORE = "assets/minecraft/shaders/core"
    private const val LAYOUT = "xerr_extension:hotbar_layout.glsl"
    private const val RAW_PROJECTION = "gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);"
    private const val XERR_PROJECTION = "gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);"
    private val main = Regex("""^[ \t]*void[ \t]+main\s*\(\s*\)\s*\{""", RegexOption.MULTILINE)

    enum class Stage(val snippet: String, val entrypoint: String) {
        TEXTURED("textured", "xextHotbarTextured"),
        GUI("gui", "xextHotbarDecoration"),
        TEXT("text", "xextHotbarText"),
        CLASSIC_ITEM("classic_item", "xextHotbarClassicItem")
    }

    private val snippets by lazy { Stage.entries.associateWith { resource("${it.snippet}.glsl") } }
    private val textPrograms = listOf("rendertype_text", "rendertype_text_intensity")
    private val classicItems = listOf("entity", "rendertype_item_entity_translucent_cull", "glint")

    fun programs(band: Band, hotbarEnabled: Boolean): Map<String, Stage> = buildMap {
        textPrograms.forEach { put(it, Stage.TEXT) }
        if (!hotbarEnabled) return@buildMap
        put("gui", Stage.GUI)
        put("position_tex_color", Stage.TEXTURED)
        if (band.classic) classicItems.forEach { put(it, Stage.CLASSIC_ITEM) }
    }

    fun baseline(band: Band, name: String, stage: Stage): String? {
        if (stage == Stage.TEXT) return null
        return resource("${name}_${band.baseline}.vsh")
    }

    fun inject(band: Band, stage: Stage, source: String): String? {
        if (source.contains(MARK)) return source
        val mainStart = main.find(source)?.range?.first ?: return null
        val anchor = if (stage == Stage.TEXT) XERR_PROJECTION else RAW_PROJECTION
        val at = source.indexOf(anchor, mainStart)
        if (at < 0 || source.indexOf(anchor, at + anchor.length) >= 0) return null
        val header = buildString {
            append("// $MARK\n")
            appendLine("const bool HOTBAR_CLASSIC = ${band.classic};")
            appendLine("const bool HOTBAR_LAYERED = ${band == Band.ATLAS_6};")
            appendLine("#moj_import <$LAYOUT>")
            appendLine(snippets.getValue(stage).trimEnd())
            appendLine()
        }
        val projection = when (stage) {
            Stage.TEXT -> {
                val xerrGuard = if (source.contains("bool xerrBitmapColorOverride")) "!xerrBitmapColorOverride && " else ""
                "if (${xerrGuard}all(equal(pos, Position))) ${stage.entrypoint}(pos);\n        $anchor"
            }
            else -> "vec3 xextHotbarPos = Position;\n" +
                "    ${stage.entrypoint}(xextHotbarPos);\n" +
                "    gl_Position = ProjMat * ModelViewMat * vec4(xextHotbarPos, 1.0);"
        }
        return source.substring(0, mainStart) + header + source.substring(mainStart, at) + projection +
            source.substring(at + anchor.length)
    }

    private fun resource(name: String): String = checkNotNull(HotbarMerge::class.java.getResourceAsStream("/hotbar/$name")) {
        "Missing bundled hotbar shader: $name"
    }.bufferedReader(Charsets.UTF_8).use { it.readText() }
}
