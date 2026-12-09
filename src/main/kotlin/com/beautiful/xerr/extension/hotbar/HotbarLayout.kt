package com.beautiful.xerr.extension.hotbar

import org.bukkit.configuration.ConfigurationSection

/**
 * 读取 config.yml 的 minecraft-hotbar 段。
 *
 *   minecraft-hotbar:
 *     enable: true
 *     align: bottom-right        # 锚点
 *     anchor: {x: -112, y: -42}  # 相对锚点偏移
 *     layout:                    # 按键编号 -> 面板内坐标；未填写的槽位不显示
 *       1: {x: 5, y: 13}
 *     hand: [5, 6, 7, 8, 9]      # 不可手持槽位
 */
class HotbarLayout private constructor(
    val enabled: Boolean,
    val blockedSlots: Set<Int>,
    val positions: List<Position>,
    val visibleSlots: Set<Int>,
    private val anchor: Anchor,
    private val offset: Position,
    val hideXerrFrame: Boolean,
    val hideVanillaStatus: Boolean
) {
    data class Position(val x: Int, val y: Int) {
        operator fun plus(other: Position) = Position(x + other.x, y + other.y)
        operator fun minus(other: Position) = Position(x - other.x, y - other.y)
        fun glsl() = "vec2($x.0, $y.0)"
    }

    private enum class Anchor(val x: String, val y: String) {
        TOP_LEFT("0.0", "0.0"), TOP_CENTER("0.5", "0.0"), TOP_RIGHT("1.0", "0.0"),
        CENTER_LEFT("0.0", "0.5"), CENTER("0.5", "0.5"), CENTER_RIGHT("1.0", "0.5"),
        BOTTOM_LEFT("0.0", "1.0"), BOTTOM_CENTER("0.5", "1.0"), BOTTOM_RIGHT("1.0", "1.0")
    }

    private val visiblePositions = visibleSlots.map(positions::get)
    private val panelEdge = Position(visiblePositions.minOf { it.x } - 5, visiblePositions.minOf { it.y } - 13)
    val panelSize = Position(visiblePositions.maxOf { it.x } + 21, visiblePositions.maxOf { it.y } + 21) - panelEdge
    fun panelPosition(slot: Int): Position = positions[slot] - panelEdge

    fun declarations(): String = buildString {
        appendLine("const bool HOTBAR_ENABLED = $enabled;")
        appendLine("const bool HOTBAR_HIDE_STATUS = $hideVanillaStatus;")
        appendLine("const vec2 HOTBAR_ANCHOR = vec2(${anchor.x}, ${anchor.y});")
        appendLine("const vec2 HOTBAR_PANEL_OFFSET = ${(offset + panelEdge).glsl()};")
        appendLine("const vec2 HOTBAR_PANEL_SIZE = ${panelSize.glsl()};")
        appendLine("const vec2 HOTBAR_POSITIONS[9] = vec2[9](${positions.indices.joinToString { panelPosition(it).glsl() }});")
        appendLine("const bool HOTBAR_VISIBLE[9] = bool[9](${positions.indices.joinToString { (it in visibleSlots).toString() }});")
    }

    companion object {
        private val defaultVisible = setOf(0, 1, 2, 3)
        private val defaultBlocked = setOf(4, 5, 6, 7, 8)

        fun read(config: ConfigurationSection, warning: (String) -> Unit): HotbarLayout {
            val enabled = config.getBoolean("minecraft-hotbar.enable", true)
            val layout = config.getConfigurationSection("minecraft-hotbar.layout")

            // layout 里写了哪几个键就显示哪几个槽位；一个都没写时回退到 1-4
            val declared = layout?.getKeys(false)
                ?.mapNotNull { it.trim().toIntOrNull()?.takeIf { n -> n in 1..9 } }
                ?.toSortedSet()
                .orEmpty()
            val visible = if (declared.isEmpty()) {
                if (layout != null) warning("minecraft-hotbar.layout 为空，使用第 1～4 格。")
                defaultVisible.also { slots -> slots.toCollection(linkedSetOf()) }
            } else {
                declared.mapTo(linkedSetOf()) { it - 1 }
            }

            val hand = readSlots(config, "minecraft-hotbar.hand", defaultBlocked, warning)
            val locked = if (enabled) {
                if (hand.size >= 9) {
                    warning("minecraft-hotbar.hand 至少要留一个可选格位，已使用第 5～9 格。")
                    defaultBlocked
                } else hand
            } else emptySet()

            val anchorName = config.getString("minecraft-hotbar.align", "bottom-right")!!
            val anchor = Anchor.entries.find { it.name.equals(anchorName.replace('-', '_'), true) } ?: run {
                warning("未知的快捷栏锚点 $anchorName，已使用 bottom-right。")
                Anchor.BOTTOM_RIGHT
            }

            val positions = List(9) { index ->
                val key = (index + 1).toString()
                val node = layout?.getConfigurationSection(key)
                if (node == null) {
                    // 未声明的槽位给一个安全坐标，实际不会被显示
                    Position(5 + 26 * index, 13)
                } else {
                    Position(
                        node.getInt("x", 5 + 26 * index).coerceIn(-512, 512),
                        node.getInt("y", 13).coerceIn(-512, 512)
                    )
                }
            }

            return HotbarLayout(
                enabled, locked, positions, visible, anchor,
                Position(
                    config.getInt("minecraft-hotbar.anchor.x", -112).coerceIn(-4096, 4096),
                    config.getInt("minecraft-hotbar.anchor.y", -42).coerceIn(-4096, 4096)
                ),
                config.getBoolean("minecraft-hotbar.hide-xerr-frame", false),
                config.getBoolean("minecraft-hotbar.hide-vanilla-status", false)
            )
        }

        private fun readSlots(
            config: ConfigurationSection,
            path: String,
            default: Set<Int>,
            warning: (String) -> Unit
        ): Set<Int> {
            if (!config.contains(path)) return default
            val values = config.getList(path)
            val parsed = values?.map { it.toString().toIntOrNull()?.takeIf { slot -> slot in 1..9 } }
            if (parsed == null || parsed.any { it == null }) {
                warning("$path 需要填写由 1 到 9 组成的列表，已使用默认值。")
                return default
            }
            return parsed.filterNotNull().mapTo(linkedSetOf()) { it - 1 }
        }
    }
}
