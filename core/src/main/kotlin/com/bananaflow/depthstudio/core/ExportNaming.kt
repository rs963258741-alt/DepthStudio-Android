package com.bananaflow.depthstudio.core

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Names of exported videos (mirrors iOS `ExportNaming`). Exports are always new files:
 *
 *     DJI_20261128.mp4 → DJI_20261128_DepthStudio.mp4, then _DepthStudio_02.mp4, _03 …
 *
 * The numbering continues across launches, and a name that already exists is skipped.
 */
object ExportNaming {
    const val SUFFIX = "_DepthStudio"
    const val COUNTER_KEY = "depthstudio.export-name-counters.v1"

    private val forbidden = Regex("[/\\\\:?%*|\"<>\\p{Cntrl}\\n\\r]")

    /** The source's name without its extension, safe as a file name ("DepthStudio" if unknown). */
    fun baseName(original: String?): String {
        val name = original ?: ""
        val dot = name.lastIndexOf('.')
        val raw = if (dot > 0) name.substring(0, dot) else name
        val cleaned = raw.split(forbidden).joinToString("_").trim()
        val base = if (cleaned.isEmpty()) "DepthStudio" else cleaned.take(80)
        // Re-exporting an export does not stack the suffix.
        val index = base.lastIndexOf(SUFFIX)
        if (index >= 0) {
            val tail = base.substring(index + SUFFIX.length)
            if (tail.isEmpty() || (tail.startsWith("_") && tail.drop(1).all { it.isDigit() })) {
                val stripped = base.substring(0, index)
                return if (stripped.isEmpty()) "DepthStudio" else stripped
            }
        }
        return base
    }

    fun fileName(base: String, index: Int): String =
        if (index <= 1) "$base$SUFFIX.mp4" else "$base${SUFFIX}_${index.twoDigits()}.mp4"

    /**
     * The next export file name for a source video: after the last number used for this name,
     * not an existing name, and never the source itself.
     */
    fun nextFileName(original: String?, store: KeyValueStore, exists: (String) -> Boolean): String {
        val base = baseName(original)
        var index = (counters(store)[base] ?: 0) + 1
        var candidate = fileName(base, index)
        while (exists(candidate) || candidate == original) {
            index += 1
            candidate = fileName(base, index)
        }
        return candidate
    }

    /** Remembers the number of a finished export. */
    fun recordExport(fileName: String, original: String?, store: KeyValueStore) {
        val base = baseName(original)
        val name = fileName.removeSuffix(".mp4")
        val prefix = base + SUFFIX
        if (!name.startsWith(prefix)) return
        val tail = name.substring(prefix.length)
        val index = if (tail.isEmpty()) 1 else tail.drop(1).toIntOrNull() ?: 0
        if (index <= 0) return
        val map = counters(store).toMutableMap()
        map[base] = maxOf(map[base] ?: 0, index)
        store.putString(COUNTER_KEY, Json.encodeToString(map))
    }

    private fun counters(store: KeyValueStore): Map<String, Int> =
        store.getString(COUNTER_KEY)?.let { runCatching { Json.decodeFromString<Map<String, Int>>(it) }.getOrNull() } ?: emptyMap()
}
