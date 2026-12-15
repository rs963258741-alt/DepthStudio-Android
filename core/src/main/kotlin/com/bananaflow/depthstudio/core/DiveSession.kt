package com.bananaflow.depthstudio.core

import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.max
import kotlin.math.min

/**
 * Splits a dive log that holds a whole session (several dives with surface time between
 * them) into single dives (mirrors iOS `DiveSessionSplitter`, 1.7).
 */
object DiveSessionSplitter {
    const val START_DEPTH = 1.2
    const val SURFACE_DEPTH = 0.6
    const val MINIMUM_MAXIMUM_DEPTH = 2.0
    const val MINIMUM_DURATION = 5.0

    data class Dive(
        /** 1-based number of the dive in the session. */
        val number: Int,
        val record: DiveRecord,
        /** Start of the dive within the original log (seconds). */
        val startOffset: Double,
    ) {
        val maximumDepth: Double get() = record.maximumDepthMeters ?: 0.0
        val duration: Double get() = record.durationSeconds ?: 0.0
    }

    /** The single dives of [record], or an empty list when it holds at most one dive. */
    fun dives(record: DiveRecord): List<Dive> {
        val samples = record.samples.sortedBy { it.elapsedSeconds }
        if (samples.size < 3) return emptyList()

        val ranges = ArrayList<IntRange>()
        var start: Int? = null
        for ((index, sample) in samples.withIndex()) {
            val first = start
            if (first == null && sample.depthMeters >= START_DEPTH) {
                var begin = index
                while (begin > 0 && samples[begin - 1].depthMeters >= SURFACE_DEPTH) begin -= 1
                start = begin
            } else if (first != null && sample.depthMeters < SURFACE_DEPTH) {
                ranges.add(first..index - 1)
                start = null
            }
        }
        start?.let { ranges.add(it..samples.size - 1) }

        val dives = ArrayList<IntRange>()
        for (range in ranges) {
            val maximum = range.maxOf { samples[it].depthMeters }
            val lower = max(0, range.first - 1)
            val upper = min(samples.size - 1, range.last + 1)
            val duration = samples[upper].elapsedSeconds - samples[lower].elapsedSeconds
            if (maximum < MINIMUM_MAXIMUM_DEPTH || duration < MINIMUM_DURATION) continue
            dives.add(lower..upper)
        }
        if (dives.size < 2) return emptyList()

        return dives.mapIndexed { offset, range ->
            val part = range.map { samples[it] }
            val origin = part[0].elapsedSeconds
            val rebased = part.mapIndexed { index, s ->
                DiveSample(index, s.elapsedSeconds - origin, s.depthMeters, s.temperatureCelsius, s.verticalSpeedMetersPerSecond)
            }
            val diveRecord = DiveRecord(
                manufacturer = record.manufacturer,
                computerModel = record.computerModel,
                serialNumber = record.serialNumber,
                dateTime = shiftedDate(record.dateTime, origin - samples[0].elapsedSeconds),
                durationSeconds = rebased.lastOrNull()?.elapsedSeconds ?: 0.0,
                maximumDepthMeters = rebased.maxOfOrNull { it.depthMeters } ?: 0.0,
                averageDepthMeters = averageDepth(rebased),
                samples = rebased,
            )
            Dive(offset + 1, diveRecord, origin - samples[0].elapsedSeconds)
        }
    }

    /** The dive shown first: the deepest one. */
    fun defaultIndex(dives: List<Dive>): Int =
        dives.indices.maxByOrNull { dives[it].maximumDepth } ?: 0

    /** 「第 3 潛・最大 23.4 m・01:12」 */
    fun title(dive: Dive): String {
        val seconds = max(0, dive.duration.roundedAway().toInt())
        return "第 ${dive.number} 潛・最大 ${dive.maximumDepth.fixed(1)} m・${(seconds / 60).twoDigits()}:${(seconds % 60).twoDigits()}"
    }

    /** Time-weighted average depth. */
    fun averageDepth(samples: List<DiveSample>): Double {
        if (samples.size < 2) return samples.firstOrNull()?.depthMeters ?: 0.0
        var area = 0.0
        var elapsed = 0.0
        for (i in 1 until samples.size) {
            val a = samples[i - 1]
            val b = samples[i]
            val interval = b.elapsedSeconds - a.elapsedSeconds
            if (interval <= 0) continue
            area += (a.depthMeters + b.depthMeters) / 2 * interval
            elapsed += interval
        }
        return if (elapsed > 0) area / elapsed else samples.sumOf { it.depthMeters } / samples.size
    }

    private fun shiftedDate(text: String?, seconds: Double): String? {
        if (text == null) return null
        val instant = runCatching { OffsetDateTime.parse(text).toInstant() }.getOrNull()
            ?: runCatching { Instant.parse(text) }.getOrNull()
            ?: return text
        return GarminFitParser.isoMillis(instant.plusMillis((seconds * 1000).roundedAway().toLong()))
    }
}
