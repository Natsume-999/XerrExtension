package com.beautiful.xerr.extension.pack

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonParser

/** Keep the downstream pack within Minecraft 1.21.4–1.21.11, including legacy metadata. */
internal class PackVersions(metadata: ByteArray) {
    val metadata: ByteArray
    private val removed = mutableSetOf<String>()

    init {
        val root = JsonParser.parseString(metadata.decodeToString()).asJsonObject
        root.getAsJsonObject("pack").apply {
            addProperty("pack_format", FIRST)
            add("supported_formats", pair(FIRST, LAST))
            add("min_format", pair(FIRST, 0))
            add("max_format", pair(LAST, 0))
        }
        val overlays = root.getAsJsonObject("overlays")?.getAsJsonArray("entries")
        if (overlays != null) {
            for (i in overlays.size() - 1 downTo 0) {
                val entry = overlays[i].asJsonObject
                val legacy = entry.get("formats")?.takeIf { it.isJsonArray }?.asJsonArray
                val min = major(entry.get("min_format")) ?: major(legacy?.get(0)) ?: FIRST
                val max = major(entry.get("max_format")) ?: major(legacy?.get(1)) ?: LAST
                if (max < FIRST || min > LAST) {
                    removed.add(entry.get("directory").asString)
                    overlays.remove(i)
                } else {
                    val lower = min.coerceAtLeast(FIRST)
                    val upper = max.coerceAtMost(LAST)
                    entry.add("formats", pair(lower, upper))
                    if (entry.get("min_format") == null || lower != min) entry.add("min_format", pair(lower, 0))
                    if (entry.get("max_format") == null || upper == LAST) entry.add("max_format", pair(upper, 0))
                }
            }
        }
        this.metadata = root.toString().encodeToByteArray()
    }

    fun includes(path: String): Boolean = path.substringBefore('/') !in removed

    private fun major(value: JsonElement?): Int? = value?.let {
        if (it.isJsonArray) it.asJsonArray.firstOrNull()?.asInt else it.asInt
    }

    private companion object {
        const val FIRST = 46
        const val LAST = 75
        fun pair(first: Int, second: Int) = JsonArray().also { it.add(first); it.add(second) }
    }
}
