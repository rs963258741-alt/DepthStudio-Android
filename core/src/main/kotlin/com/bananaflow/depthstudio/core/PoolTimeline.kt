package com.bananaflow.depthstudio.core

import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// Pool dynamic-apnea timeline (mirrors iOS PoolTimeline.swift).

@Serializable
enum class PoolNodeKind { START, TURN, CHECKPOINT, FINISH }

/** One known (distance, video time) pair. */
@Serializable
data class PoolNode(
    val id: String = UUID.randomUUID().toString(),
    val distance: Double,
    val videoTime: Double? = null,
    val kind: PoolNodeKind,
) {
    val title: String
        get() = when (kind) {
            PoolNodeKind.START -> "出發"
            PoolNodeKind.TURN -> "轉身"
            PoolNodeKind.CHECKPOINT -> "校正點"
            PoolNodeKind.FINISH -> "結束出水"
        }
}

/** The swim being edited: pool length, final distance and the timeline points. */
class PoolSession private constructor(
    val poolLength: Double,
    val finalDistance: Double,
    /** Always sorted by distance; first is the start (0 m) and last is the finish. */
    val nodes: List<PoolNode>,
) {
    val hasAnyTime: Boolean get() = nodes.any { it.videoTime != null }

    fun withPoolLength(length: Double): PoolSession {
        if (length !in POOL_LENGTHS || length == poolLength) return this
        return PoolSession(length, finalDistance, rebuild(nodes, length, finalDistance))
    }

    fun withFinalDistance(distance: Double): PoolSession {
        if (!distance.isFinite()) return this
        val clamped = ((distance * 10).roundedAway() / 10).clamp(MIN_FINAL, MAX_FINAL)
        if (clamped == finalDistance) return this
        return PoolSession(poolLength, clamped, rebuild(nodes, poolLength, clamped))
    }

    fun withTime(time: Double?, id: String): PoolSession {
        val index = nodes.indexOfFirst { it.id == id }
        if (index < 0) return this
        val value = if (time != null && time.isFinite()) max(0.0, (time * 100).roundedAway() / 100) else null
        return PoolSession(poolLength, finalDistance, nodes.toMutableList().also { it[index] = it[index].copy(videoTime = value) })
    }

    fun clearingAllTimes(): PoolSession = PoolSession(poolLength, finalDistance, nodes.map { it.copy(videoTime = null) })

    /** Adds a checkpoint strictly between the start and the finish; null if not allowed. */
    fun addingCheckpoint(distance: Double, videoTime: Double? = null): PoolSession? {
        val rounded = (distance * 10).roundedAway() / 10
        if (rounded <= 0 || rounded >= finalDistance || nodes.any { abs(it.distance - rounded) < 0.05 }) return null
        val next = (nodes + PoolNode(distance = rounded, videoTime = videoTime, kind = PoolNodeKind.CHECKPOINT))
            .sortedBy { it.distance }
        return PoolSession(poolLength, finalDistance, next)
    }

    /** Only checkpoints can be removed. */
    fun removingNode(id: String): PoolSession =
        PoolSession(poolLength, finalDistance, nodes.filterNot { it.id == id && it.kind == PoolNodeKind.CHECKPOINT })

    override fun equals(other: Any?): Boolean =
        other is PoolSession && other.poolLength == poolLength && other.finalDistance == finalDistance && other.nodes == nodes

    override fun hashCode(): Int = nodes.hashCode() * 31 + finalDistance.hashCode()

    companion object {
        val POOL_LENGTHS = listOf(25.0, 50.0)
        const val MIN_FINAL = 1.0
        const val MAX_FINAL = 1000.0

        fun create(poolLength: Double = 50.0, finalDistance: Double = 150.0): PoolSession {
            val length = if (poolLength in POOL_LENGTHS) poolLength else 50.0
            val final = finalDistance.clamp(MIN_FINAL, MAX_FINAL)
            return PoolSession(length, final, rebuild(emptyList(), length, final))
        }

        /** 50 m pool, 0 m at 00:02, turns at 00:50 and 01:40, surfacing at 150 m at 02:30. */
        val demo: PoolSession
            get() {
                var session = create(50.0, 150.0)
                val times = mapOf(0.0 to 2.0, 50.0 to 50.0, 100.0 to 100.0, 150.0 to 150.0)
                for (node in session.nodes) times[node.distance]?.let { session = session.withTime(it, node.id) }
                return session
            }

        private fun rebuild(previous: List<PoolNode>, poolLength: Double, finalDistance: Double): List<PoolNode> {
            fun existing(distance: Double) =
                previous.firstOrNull { abs(it.distance - distance) < 0.05 && it.kind != PoolNodeKind.CHECKPOINT }
            val rebuilt = ArrayList<PoolNode>()
            val start = existing(0.0)
            rebuilt.add(PoolNode(id = start?.id ?: UUID.randomUUID().toString(), distance = 0.0, videoTime = start?.videoTime, kind = PoolNodeKind.START))
            var turn = poolLength
            while (turn < finalDistance - 0.05) {
                val old = existing(turn)
                rebuilt.add(PoolNode(id = old?.id ?: UUID.randomUUID().toString(), distance = turn, videoTime = old?.videoTime, kind = PoolNodeKind.TURN))
                turn += poolLength
            }
            // The finish keeps its time when only the final distance changes.
            val oldFinish = previous.firstOrNull { it.kind == PoolNodeKind.FINISH }
            rebuilt.add(PoolNode(id = oldFinish?.id ?: UUID.randomUUID().toString(), distance = finalDistance, videoTime = oldFinish?.videoTime, kind = PoolNodeKind.FINISH))
            for (checkpoint in previous.filter { it.kind == PoolNodeKind.CHECKPOINT }) {
                if (checkpoint.distance > 0 && checkpoint.distance < finalDistance &&
                    rebuilt.none { abs(it.distance - checkpoint.distance) < 0.05 }
                ) rebuilt.add(checkpoint)
            }
            return rebuilt.sortedBy { it.distance }
        }
    }
}

sealed class PoolTimelineError(message: String) : Exception(message) {
    object MissingStart : PoolTimelineError("請先標記「0 m 出發」的影片時間。")
    object MissingFinish : PoolTimelineError("請標記「結束出水」的影片時間。")
    data class TimeNotIncreasing(val distance: Double) : PoolTimelineError("${distance.fixed(1)} m 的時間必須晚於前一個節點。")
}

/** The HUD values at one moment of the video. */
data class PoolReading(
    val videoTime: Double,
    val phase: Phase,
    val distance: Double,
    val elapsedSeconds: Double,
    val speed: Double,
    val lap: Int,
    val totalLaps: Int,
) {
    enum class Phase { BEFORE_START, SWIMMING, FINISHED }
}

/** Relative swimming motion measured from the video (only its shape matters). */
data class PoolMotionSignal(val times: List<Double>, val values: List<Double>, val detectionRate: Double) {
    fun value(time: Double): Double? {
        if (times.size != values.size || times.isEmpty()) return null
        val first = times.first()
        val last = times.last()
        if (time < first - 0.25 || time > last + 0.25) return null
        if (time <= first) return values.first()
        if (time >= last) return values.last()
        var low = 0
        var high = times.size - 1
        while (low + 1 < high) {
            val mid = (low + high) / 2
            if (times[mid] <= time) low = mid else high = mid
        }
        val span = times[high] - times[low]
        if (span <= 0) return values[low]
        val fraction = (time - times[low]) / span
        return values[low] + (values[high] - values[low]) * fraction
    }
}

enum class PoolSpeedSource { AI, SIMULATED }

/** Distance and speed over time, computed from the timed points. */
class PoolTimeline(session: PoolSession, motion: PoolMotionSignal? = null) {
    data class Point(val time: Double, val distance: Double)

    data class Segment(val startTime: Double, val endTime: Double, val startDistance: Double, val endDistance: Double) {
        val duration: Double get() = endTime - startTime
        val distance: Double get() = endDistance - startDistance
        val speed: Double get() = distance / duration
    }

    data class ProfileStep(val startTime: Double, val endTime: Double, val startDistance: Double, val speed: Double)

    val points: List<Point>
    val poolLength: Double = session.poolLength
    val finalDistance: Double = session.finalDistance
    val steps: List<ProfileStep>
    val segmentSources: List<PoolSpeedSource>

    init {
        val timed = session.nodes.filter { it.videoTime != null }.sortedBy { it.distance }
        val first = timed.firstOrNull()
        if (first == null || first.kind != PoolNodeKind.START) throw PoolTimelineError.MissingStart
        val last = timed.last()
        if (last.kind != PoolNodeKind.FINISH) throw PoolTimelineError.MissingFinish
        val pts = arrayListOf(Point(first.videoTime!!, first.distance))
        for (node in timed.drop(1)) {
            val time = node.videoTime!!
            if (time <= pts.last().time) throw PoolTimelineError.TimeNotIncreasing(node.distance)
            pts.add(Point(time, node.distance))
        }
        val allSteps = ArrayList<ProfileStep>()
        val sources = ArrayList<PoolSpeedSource>()
        for ((index, pair) in pts.zipWithNext().withIndex()) {
            val segment = Segment(pair.first.time, pair.second.time, pair.first.distance, pair.second.distance)
            val (profile, source) = profile(segment, index, motion)
            allSteps.addAll(profile)
            sources.add(source)
        }
        points = pts
        steps = allSteps
        segmentSources = sources
    }

    val startTime: Double get() = points.first().time
    val finishTime: Double get() = points.last().time
    val totalTime: Double get() = finishTime - startTime
    val averageSpeed: Double get() = if (totalTime > 0) finalDistance / totalTime else 0.0
    val totalLaps: Int get() = max(1, ceil(finalDistance / poolLength - 1e-9).toInt())

    val segments: List<Segment>
        get() = points.zipWithNext { a, b -> Segment(a.time, b.time, a.distance, b.distance) }

    val maximumSpeed: Double get() = steps.maxOfOrNull { it.speed } ?: 0.0
    val aiSegmentCount: Int get() = segmentSources.count { it == PoolSpeedSource.AI }

    fun reading(videoTime: Double): PoolReading {
        val t = if (videoTime.isFinite()) videoTime else 0.0
        if (t < startTime) return PoolReading(t, PoolReading.Phase.BEFORE_START, 0.0, 0.0, 0.0, 1, totalLaps)
        if (t >= finishTime) {
            return PoolReading(t, PoolReading.Phase.FINISHED, finalDistance, totalTime, 0.0, totalLaps, totalLaps)
        }
        val current = step(t)
        val distance = current.startDistance + current.speed * (t - current.startTime)
        return PoolReading(t, PoolReading.Phase.SWIMMING, distance, t - startTime, current.speed, lap(distance), totalLaps)
    }

    fun distance(videoTime: Double): Double = reading(videoTime).distance

    fun lap(distance: Double): Int {
        if (distance >= finalDistance) return totalLaps
        return min(totalLaps, max(1, floor(distance / poolLength + 1e-9).toInt() + 1))
    }

    /** (time, distance) at every step boundary, for drawing. */
    val distanceSeries: List<Point>
        get() = steps.map { Point(it.startTime, it.startDistance) } + Point(finishTime, finalDistance)

    /** (time, speed) at the middle of every step, for drawing. */
    val speedSeries: List<Pair<Double, Double>>
        get() = steps.map { (it.startTime + it.endTime) / 2 to it.speed }

    private fun step(time: Double): ProfileStep {
        var low = 0
        var high = steps.size - 1
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (steps[mid].startTime <= time) low = mid else high = mid - 1
        }
        return steps[low]
    }

    companion object {
        const val STEP_DURATION = 0.1

        private fun profile(segment: Segment, index: Int, motion: PoolMotionSignal?): Pair<List<ProfileStep>, PoolSpeedSource> {
            val count = max(1, ceil(segment.duration / STEP_DURATION - 1e-9).toInt())
            val dt = segment.duration / count
            val mids = (0 until count).map { segment.startTime + (it + 0.5) * dt }
            val average = segment.speed

            var source = PoolSpeedSource.SIMULATED
            val ai = aiWeights(mids, motion)
            var weights: List<Double> = if (ai != null) {
                source = PoolSpeedSource.AI
                if (standardDeviation(ai) < 0.03) {
                    val wiggle = simulatedWeights(mids, average, index)
                    ai.zip(wiggle) { a, b -> a * b }
                } else ai
            } else simulatedWeights(mids, average, index)
            var mean = weights.sum() / weights.size
            if (!(mean > 0) || !mean.isFinite()) {
                weights = List(count) { 1.0 }
                mean = 1.0
            }
            val result = ArrayList<ProfileStep>(count)
            var distance = segment.startDistance
            for (k in 0 until count) {
                val speed = average * weights[k] / mean
                val start = segment.startTime + k * dt
                val end = if (k == count - 1) segment.endTime else start + dt
                result.add(ProfileStep(start, end, distance, speed))
                distance += speed * dt
            }
            return result to source
        }

        private fun aiWeights(times: List<Double>, motion: PoolMotionSignal?): List<Double>? {
            if (motion == null || times.isEmpty()) return null
            val values = ArrayList<Double>(times.size)
            for (time in times) {
                val value = motion.value(time) ?: return null
                if (!value.isFinite() || value < 0) return null
                values.add(value)
            }
            val mean = values.sum() / values.size
            if (mean <= 1e-6) return null
            return values.map { (it / mean).clamp(0.5, 1.6) }
        }

        /** Smooth fluctuation (about ±0.22 m/s), deterministic so the preview and the export match. */
        private fun simulatedWeights(times: List<Double>, average: Double, index: Int): List<Double> {
            val safeAverage = max(average, 0.01)
            val amplitude = minOf(0.22, max(0.05, average * 0.12), safeAverage * 0.5)
            val phase1 = index * 1.7 + 0.4
            val phase2 = index * 0.9 + 1.3
            return times.map { t ->
                val wave = 0.6 * sin(2 * PI * t / 1.4 + phase1) + 0.4 * sin(2 * PI * t / 3.3 + phase2)
                max(0.05, 1 + amplitude * wave / safeAverage)
            }
        }

        private fun standardDeviation(values: List<Double>): Double {
            if (values.size <= 1) return 0.0
            val mean = values.sum() / values.size
            return sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size)
        }
    }
}

object PoolFormat {
    fun clock(seconds: Double): String {
        val value = max(0, floor(seconds).toInt())
        return "${(value / 60).twoDigits()}:${(value % 60).twoDigits()}"
    }

    /** mm:ss.s, used for marking points precisely. */
    fun preciseClock(seconds: Double): String {
        val tenths = max(0, (seconds * 10).roundedAway().toInt())
        return "${(tenths / 600).twoDigits()}:${((tenths / 10) % 60).twoDigits()}.${tenths % 10}"
    }

    fun distance(metres: Double): String = metres.fixed(1)
    fun speed(metresPerSecond: Double): String = metresPerSecond.fixed(2)
    fun lap(reading: PoolReading): String = "${reading.lap.twoDigits()} / ${reading.totalLaps.twoDigits()}"

    const val DURATION_TOLERANCE = 0.05

    /** Parses a typed time into seconds: "150", "12.5", "2:30", "02:30.5" or "1:02:30". */
    fun parseTime(text: String, videoDuration: Double? = null): Double? {
        var normalized = text.fullwidthToHalfwidth().trim()
        for (colon in listOf("：", "︰", "∶", "分", "′", "'")) normalized = normalized.replace(colon, ":")
        for (decimal in listOf("，", ",", "。")) normalized = normalized.replace(decimal, ".")
        for (suffix in listOf("秒", "″", "\"", " ")) normalized = normalized.replace(suffix, "")
        if (normalized.endsWith(":")) normalized += "0"
        val parts = normalized.split(":")
        if (parts.size !in 1..3) return null
        var total = 0.0
        for (part in parts) {
            if (part.isEmpty() || !part.all { it.isDigit() || it == '.' }) return null
            val value = part.toDoubleOrNull() ?: return null
            if (value < 0 || !value.isFinite()) return null
            total = total * 60 + value
        }
        if (parts.size == 3 && videoDuration != null && videoDuration > 0 && total > videoDuration + DURATION_TOLERANCE &&
            parts[2].all { it.isDigit() }
        ) {
            val minutes = parts[0].toIntOrNull()
            val seconds = parts[1].toIntOrNull()
            val fraction = ("0." + parts[2]).toDoubleOrNull()
            if (minutes != null && seconds != null && fraction != null) {
                val alternative = minutes * 60.0 + seconds + fraction
                if (alternative <= videoDuration + DURATION_TOLERANCE) return alternative
            }
        }
        return total
    }
}
