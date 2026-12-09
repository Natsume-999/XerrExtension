package com.beautiful.xerr.extension.hotbar

import com.github.retrooper.packetevents.protocol.component.ComponentTypes
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound
import com.github.retrooper.packetevents.protocol.nbt.NBTNumber
import com.github.retrooper.packetevents.protocol.nbt.NBTString
import com.github.retrooper.packetevents.protocol.nbt.NBTType
import io.github.retrooper.packetevents.util.SpigotConversionUtil
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.yaml.snakeyaml.DumperOptions
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.representer.Representer
import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.util.Locale

/** Immutable allow-list for placing items in the first four inventory hotbar slots. */
class SlotRules private constructor(private val rules: Map<Int, Rule>) {
    val active: Boolean get() = rules.isNotEmpty()

    /** Bukkit uses zero-based slots; the configuration uses slots 1 through 4. */
    fun isRestricted(slot: Int): Boolean = slot in rules

    /** An empty stack always passes. Call on the server thread, like other ItemStack reads. */
    fun allows(slot: Int, item: ItemStack?): Boolean {
        val rule = rules[slot] ?: return true
        if (item == null || item.amount <= 0 || item.type.isAir) return true
        // A broken item conversion is not a reason to prevent inventory interaction.
        return try {
            rule.matches(ItemView(item))
        } catch (_: RuntimeException) {
            true
        } catch (_: LinkageError) {
            true
        }
    }

    private class ItemView(private val item: ItemStack) {
        private val meta by lazy(LazyThreadSafetyMode.NONE) { item.itemMeta }
        val lore by lazy(LazyThreadSafetyMode.NONE) {
            meta?.lore().orEmpty().mapNotNull { line ->
                val visible = stripHover(line)
                if (visible == Component.empty()) null else PLAIN.serialize(visible)
            }.toSet()
        }
        private val customData by lazy(LazyThreadSafetyMode.NONE) {
            SpigotConversionUtil.fromBukkitItemStack(item).getComponent(ComponentTypes.CUSTOM_DATA).orElse(null)
        }

        fun rawValue(path: List<String>, type: Scalar): Any? {
            var compound = customData ?: return null
            for (i in 0 until path.lastIndex) {
                compound = compound.getTagOrNull(path[i]) as? NBTCompound ?: return null
            }
            val tag = compound.getTagOrNull(path.last()) ?: return null
            if (tag.type != type.nbt) return null
            return when (tag) {
                is NBTString -> tag.value
                is NBTNumber -> tag.asNumber
                else -> null
            }
        }

        fun pdcValue(path: List<NamespacedKey>, type: Scalar): Any? {
            var container = meta?.persistentDataContainer ?: return null
            for (i in 0 until path.lastIndex) {
                val key = path[i]
                val containerType = PersistentDataType.TAG_CONTAINER
                if (!container.has(key, containerType)) return null
                container = container.get(key, containerType) ?: return null
            }
            if (!container.has(path.last(), type.pdc)) return null
            return container.get(path.last(), type.pdc)
        }
    }

    private fun interface Rule {
        fun matches(item: ItemView): Boolean
    }

    private enum class Scalar(val nbt: NBTType<*>, val pdc: PersistentDataType<*, *>) {
        STRING(NBTType.STRING, PersistentDataType.STRING),
        BYTE(NBTType.BYTE, PersistentDataType.BYTE),
        SHORT(NBTType.SHORT, PersistentDataType.SHORT),
        INT(NBTType.INT, PersistentDataType.INTEGER),
        LONG(NBTType.LONG, PersistentDataType.LONG),
        FLOAT(NBTType.FLOAT, PersistentDataType.FLOAT),
        DOUBLE(NBTType.DOUBLE, PersistentDataType.DOUBLE);

        fun parse(value: Any?, at: String): Any = when (this) {
            STRING -> value as? String ?: invalid(at, "expected a YAML string; quote ambiguous values")
            BYTE -> integer(value, at).takeIf { it in Byte.MIN_VALUE..Byte.MAX_VALUE }?.toByte()
                ?: invalid(at, "byte out of range")
            SHORT -> integer(value, at).takeIf { it in Short.MIN_VALUE..Short.MAX_VALUE }?.toShort()
                ?: invalid(at, "short out of range")
            INT -> integer(value, at).takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
                ?: invalid(at, "int out of range")
            LONG -> integer(value, at)
            FLOAT -> decimal(value, at).toFloat().takeIf(Float::isFinite) ?: invalid(at, "float out of range")
            DOUBLE -> decimal(value, at)
        }
    }

    companion object {
        private const val MAX_BYTES = 64 * 1024
        private const val MAX_GROUP_DEPTH = 6
        private const val MAX_GROUP_WIDTH = 16
        private const val MAX_RULES = 128
        private const val MAX_NBT_DEPTH = 8
        private const val MAX_KEY_LENGTH = 128
        private const val MAX_TEXT_LENGTH = 1024
        private val PLAIN = PlainTextComponentSerializer.plainText()
        private val HOVER_FONT = Key.key("minecraft", "default_extension")
        private val DISABLED = SlotRules(emptyMap())

        @JvmStatic
        fun disabled(): SlotRules = DISABLED

        /** Loading does not mutate any existing snapshot. Invalid YAML or rules throw an exception. */
        @JvmStatic
        fun load(file: File): SlotRules {
            val input = file.inputStream().use { it.readNBytes(MAX_BYTES + 1) }
            require(input.size <= MAX_BYTES) { "${file.name}: maximum size is $MAX_BYTES bytes" }
            val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(input)).toString()
            val options = LoaderOptions().apply {
                isAllowDuplicateKeys = false
                maxAliasesForCollections = 0
                nestingDepthLimit = 24
                codePointLimit = MAX_BYTES
            }
            val dumper = DumperOptions()
            val yaml = Yaml(SafeConstructor(options), Representer(dumper), dumper, options)
            val root = mapping(yaml.load<Any?>(text), "root")
            keys(root, "root", "enabled", "slots")
            val enabled = root["enabled"] as? Boolean ?: invalid("enabled", "expected true or false")
            val slots = mapping(root["slots"], "slots")
            val result = mutableMapOf<Int, Rule>()
            var count = 0
            for ((key, value) in slots) {
                val slot = when (key) {
                    is Int -> key.takeIf { it in 1..4 }
                    is String -> key.takeIf { it.length == 1 && it[0] in '1'..'4' }?.toInt()
                    else -> null
                } ?: invalid("slots", "expected slot number 1 through 4, got $key")
                val at = "slots.$slot"
                if (slot - 1 in result) invalid(at, "duplicate slot")
                result[slot - 1] = parseRule(value, at, 1) {
                    if (++count > MAX_RULES) invalid(at, "too many rules (maximum $MAX_RULES)")
                }
            }
            return if (!enabled || result.isEmpty()) DISABLED else SlotRules(result.toMap())
        }

        private fun parseRule(value: Any?, at: String, depth: Int, countRule: () -> Unit): Rule {
            if (depth > MAX_GROUP_DEPTH) invalid(at, "rules are nested too deeply (maximum $MAX_GROUP_DEPTH)")
            countRule()
            val rule = mapping(value, at)
            if (rule.size != 1) invalid(at, "expected exactly one of lore, nbt, any, or all")
            val (kind, body) = rule.entries.single()
            return when (kind) {
                "lore" -> {
                    val line = text(body, "$at.lore", MAX_TEXT_LENGTH)
                    if (line.any { it == '\r' || it == '\n' }) invalid("$at.lore", "expected one exact line")
                    Rule { line in it.lore }
                }
                "nbt" -> parseNbt(body, "$at.nbt")
                "any", "all" -> {
                    val path = "$at.$kind"
                    val members = body as? List<*> ?: invalid(path, "expected a list of rules")
                    if (members.size !in 1..MAX_GROUP_WIDTH) invalid(path, "expected 1 to $MAX_GROUP_WIDTH rules")
                    val children = members.mapIndexed { i, child -> parseRule(child, "$path[$i]", depth + 1, countRule) }
                    if (kind == "any") Rule { view -> children.any { it.matches(view) } }
                    else Rule { view -> children.all { it.matches(view) } }
                }
                else -> invalid(at, "unknown rule '$kind'")
            }
        }

        private fun parseNbt(value: Any?, at: String): Rule {
            val rule = mapping(value, at)
            keys(rule, at, "path", "type", "value", "source")
            val parts = rule["path"] as? List<*> ?: invalid("$at.path", "expected a list of compound keys")
            if (parts.size !in 1..MAX_NBT_DEPTH) invalid("$at.path", "expected 1 to $MAX_NBT_DEPTH compound keys")
            val path = parts.mapIndexed { i, part -> text(part, "$at.path[$i]", MAX_KEY_LENGTH) }
            val name = text(rule["type"], "$at.type", 16)
            val type = Scalar.entries.find { it.name.lowercase(Locale.ROOT) == name }
                ?: invalid("$at.type", "expected string, byte, short, int, long, float, or double")
            val expected = type.parse(rule["value"], "$at.value")
            if (expected is String && expected.length > MAX_TEXT_LENGTH) invalid("$at.value", "string is too long")
            return when (val source = if ("source" in rule) rule["source"] else "custom_data") {
                "custom_data" -> Rule { it.rawValue(path, type) == expected }
                "pdc" -> {
                    val namespaced = path.mapIndexed { i, part ->
                        (if (':' in part) NamespacedKey.fromString(part) else null)
                            ?: invalid("$at.path[$i]", "PDC key must be an explicit namespace:key")
                    }
                    Rule { it.pdcValue(namespaced, type) == expected }
                }
                else -> invalid("$at.source", "expected custom_data or pdc, got $source")
            }
        }

        private fun mapping(value: Any?, at: String): Map<*, *> = value as? Map<*, *> ?: invalid(at, "expected a map")

        private fun keys(mapping: Map<*, *>, at: String, vararg allowed: String) {
            for (key in mapping.keys) if (key !in allowed) invalid(at, "unknown field '$key'")
        }

        private fun text(value: Any?, at: String, max: Int): String = (value as? String)
            ?.takeIf { it.isNotEmpty() && it.length <= max && '\u0000' !in it }
            ?: invalid(at, "expected a non-empty string (up to $max characters)")

        private fun integer(value: Any?, at: String): Long = when (value) {
            is Int -> value.toLong()
            is Long -> value
            is BigInteger -> {
                if (value.bitLength() > 63) invalid(at, "signed 64-bit integer out of range")
                value.toLong()
            }
            else -> invalid(at, "expected a YAML integer")
        }

        private fun decimal(value: Any?, at: String): Double = (value as? Number)?.toDouble()
            ?.takeIf(Double::isFinite) ?: invalid(at, "expected a finite YAML number")

        private fun invalid(at: String, problem: String): Nothing = throw IllegalArgumentException("$at: $problem")

        private fun stripHover(component: Component): Component {
            val stripped = if (component is TextComponent && component.font() == HOVER_FONT) {
                // Only remove the private-use characters XerrExtension assigns to hover art.
                component.content(component.content().filterNot { it in '\uE000'..'\uF8FF' })
            } else component
            return if (component.children().isEmpty()) stripped else stripped.children(component.children().map(::stripHover))
        }
    }
}
