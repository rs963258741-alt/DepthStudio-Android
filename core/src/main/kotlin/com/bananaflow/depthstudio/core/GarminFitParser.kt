package com.bananaflow.depthstudio.core

import com.garmin.fit.Decode
import com.garmin.fit.FitListener
import com.garmin.fit.RecordMesg
import java.io.ByteArrayInputStream
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Decodes Garmin FIT dive logs with Garmin's FIT SDK and normalizes them into the same
 * [DiveRecord] model used by UDDF (mirrors iOS `GarminFITParser`).
 */
class GarminFitParser {
    fun parse(data: ByteArray): DiveRecord {
        val decode = Decode()
        if (!runCatching { decode.isFileFit(ByteArrayInputStream(data)) }.getOrDefault(false)) {
            throw DiveLogException("檔案標頭不是有效的 Garmin FIT 格式。")
        }
        if (!runCatching { Decode().checkFileIntegrity(ByteArrayInputStream(data)) }.getOrDefault(false)) {
            throw DiveLogException("FIT 檔案完整性檢查失敗（標頭或 CRC 不符），請重新匯出。")
        }
        val listener = FitListener()
        val ok = runCatching { Decode().read(ByteArrayInputStream(data), listener) }.getOrDefault(false)
        if (!ok) throw DiveLogException("Garmin FIT 解碼器無法讀取檔案，請確認這是完整的單筆潛水紀錄。")
        val messages = listener.fitMessages

        val timed = messages.recordMesgs.mapNotNull { record ->
            val stamp = record.timestamp ?: return@mapNotNull null
            val depth = record.depth?.toDouble() ?: return@mapNotNull null
            val timestamp = stamp.date.time / 1000.0
            if (!timestamp.isFinite() || !depth.isFinite() || depth < 0 || depth > 2_000) return@mapNotNull null
            // Mirror the website importer: prefer an explicitly named water-temperature
            // developer field, then fall back to FIT Record.temperature.
            val temperature = waterTemperature(record) ?: nativeTemperature(record)
            Timed(timestamp, depth, temperature)
        }.sortedBy { it.timestamp }

        if (timed.size < 2) {
            throw DiveLogException("FIT 檔沒有至少兩筆帶時間戳的有效深度資料。請確認匯出的是單筆潛水紀錄。")
        }

        // When timestamps repeat, keep the last valid record so interpolation never sees a
        // zero-duration interval.
        val normalized = ArrayList<Timed>()
        for (point in timed) {
            val previous = normalized.lastOrNull()
            if (previous != null && abs(previous.timestamp - point.timestamp) < 0.0001) {
                normalized[normalized.size - 1] = point
            } else {
                normalized.add(point)
            }
        }
        if (normalized.size < 2) throw DiveLogException("FIT 深度資料的時間戳重複，無法建立有效時間軸。")

        val origin = normalized[0].timestamp
        val samples = normalized.mapIndexed { index, point ->
            DiveSample(index, point.timestamp - origin, point.depth, point.temperature)
        }

        val computedMaximum = samples.maxOf { it.depthMeters }
        val computedAverage = DiveSessionSplitter.averageDepth(samples)
        // A Garmin session file has one dive summary per dive (plus one for the session). Use
        // the deepest summary, and only when it agrees with the samples.
        val summaries = messages.diveSummaryMesgs.mapNotNull { item ->
            val maximum = validDepth(item.maxDepth?.toDouble(), allowZero = false) ?: return@mapNotNull null
            maximum to validDepth(item.avgDepth?.toDouble(), allowZero = true)
        }
        val deepest = summaries.maxByOrNull { it.first }
        val summaryMatches = deepest != null && abs(deepest.first - computedMaximum) <= SUMMARY_TOLERANCE
        val declaredMaximum = if (summaryMatches) deepest?.first else null
        val declaredAverage = if (summaryMatches && summaries.size == 1) deepest?.second else null

        val fileId = messages.fileIdMesgs.firstOrNull()
        val productName = fileId?.productName?.trim()
        val modelName = if (!productName.isNullOrEmpty()) productName else "Garmin"
        val serialNumber = fileId?.serialNumber?.toString()

        val start = Instant.ofEpochMilli((origin * 1000).toLong()).truncatedTo(ChronoUnit.MILLIS)
        val duration = maxOf(0.0, samples.last().elapsedSeconds - samples.first().elapsedSeconds)
        return DiveRecord(
            manufacturer = "Garmin",
            computerModel = modelName,
            serialNumber = serialNumber,
            dateTime = isoMillis(start),
            durationSeconds = duration,
            maximumDepthMeters = declaredMaximum ?: computedMaximum,
            averageDepthMeters = declaredAverage ?: computedAverage,
            samples = samples,
        )
    }

    private data class Timed(val timestamp: Double, val depth: Double, val temperature: Double?)

    companion object {
        /** How far a dive summary's maximum may differ from the deepest sample and still be used. */
        const val SUMMARY_TOLERANCE = 1.0

        private val waterTemp = Regex("water.*temp|temp.*water", RegexOption.IGNORE_CASE)

        private fun waterTemperature(record: RecordMesg): Double? {
            for (field in record.developerFields) {
                val name = runCatching { field.name }.getOrNull() ?: continue
                if (!waterTemp.containsMatchIn(name)) continue
                // The Java SDK applies the field's scale and offset; its units are applied here once.
                val value = runCatching { field.getDoubleValue(0) }.getOrNull() ?: continue
                val units = runCatching { field.units }.getOrNull()
                WaterTemperature.celsius(value, units)?.let { return it }
            }
            return null
        }

        private fun nativeTemperature(record: RecordMesg): Double? {
            // FIT Record.temperature: whole degrees Celsius.
            val value = record.temperature?.toDouble() ?: return null
            return WaterTemperature.celsius(value, "C")
        }

        private fun validDepth(value: Double?, allowZero: Boolean): Double? {
            if (value == null || !value.isFinite() || value > 2_000) return null
            return if (if (allowZero) value >= 0 else value > 0) value else null
        }

        /** ISO 8601 with milliseconds and a Z suffix, like iOS ISO8601DateFormatter. */
        fun isoMillis(instant: Instant): String =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
                .withZone(java.time.ZoneOffset.UTC)
                .format(instant)
    }
}
