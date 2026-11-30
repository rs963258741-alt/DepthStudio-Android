package com.bananaflow.depthstudio.core

data class DiveReading(
    val elapsedSeconds: Double,
    val depthMeters: Double,
    val temperatureCelsius: Double?,
    /** Positive means descending (depth increasing); negative means ascending. */
    val verticalSpeedMetersPerSecond: Double?,
)

/** Linear interpolation of a dive log (mirrors iOS `DiveDataInterpolator`). */
class DiveDataInterpolator(samples: List<DiveSample>) {
    val samples: List<DiveSample>

    init {
        require(samples.isNotEmpty()) { "empty samples" }
        val sorted = samples.sortedBy { it.elapsedSeconds }
        require(sorted.all { it.elapsedSeconds.isFinite() && it.depthMeters.isFinite() && it.depthMeters >= 0 }) { "invalid samples" }
        require(sorted.zipWithNext().all { (a, b) -> a.elapsedSeconds < b.elapsedSeconds }) { "invalid samples" }
        this.samples = sorted
    }

    /** Linear interpolation between recorded samples. Returns null outside the recorded interval. */
    fun reading(seconds: Double): DiveReading? {
        if (!seconds.isFinite()) return null
        val first = samples.first()
        val last = samples.last()
        if (seconds < first.elapsedSeconds || seconds > last.elapsedSeconds) return null
        if (seconds == last.elapsedSeconds) {
            return DiveReading(seconds, last.depthMeters, last.temperatureCelsius, speed(samples.size - 2))
        }
        var low = 0
        var high = samples.size - 1
        while (low + 1 < high) {
            val mid = (low + high) / 2
            if (samples[mid].elapsedSeconds <= seconds) low = mid else high = mid
        }
        val a = samples[low]
        val b = samples[minOf(low + 1, samples.size - 1)]
        val fraction = (seconds - a.elapsedSeconds) / (b.elapsedSeconds - a.elapsedSeconds)
        val depth = a.depthMeters + (b.depthMeters - a.depthMeters) * fraction
        val ta = a.temperatureCelsius
        val tb = b.temperatureCelsius
        val temp = if (ta != null && tb != null) ta + (tb - ta) * fraction else ta ?: tb
        val verticalSpeed = (b.depthMeters - a.depthMeters) / (b.elapsedSeconds - a.elapsedSeconds)
        return DiveReading(seconds, depth, temp, verticalSpeed)
    }

    private fun speed(index: Int): Double? {
        if (samples.size < 2 || index < 0 || index + 1 >= samples.size) return null
        val a = samples[index]
        val b = samples[index + 1]
        return (b.depthMeters - a.depthMeters) / (b.elapsedSeconds - a.elapsedSeconds)
    }

    companion object {
        fun orNull(samples: List<DiveSample>): DiveDataInterpolator? =
            runCatching { DiveDataInterpolator(samples) }.getOrNull()
    }
}

/** Maps video time to watch-log time (mirrors iOS `TimelineSync`, offset form). */
data class TimelineSync(val offsetSeconds: Double) {
    fun watchTime(videoSeconds: Double): Double = videoSeconds + offsetSeconds
}
