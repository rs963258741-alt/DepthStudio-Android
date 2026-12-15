package com.bananaflow.depthstudio.core

data class DiveReading(
    val elapsedSeconds: Double,
    val depthMeters: Double,
    val temperatureCelsius: Double?,
    /** Positive means descending (depth increasing); negative means ascending. */
    val verticalSpeedMetersPerSecond: Double?,
)

/**
 * Reads the dive at any time of the log (mirrors iOS `DiveDataInterpolator`, 1.8).
 *
 * Speed: each sample has a signed vertical speed — the source's own value when it gives one,
 * otherwise derived from the slopes to its two neighbours, weighted for uneven spacing (exact
 * for a parabola, so a smooth turn reads 0). Between two samples the signed speed is
 * interpolated linearly in time; across a gap of more than [MAXIMUM_GAP] seconds nothing is
 * invented (the plain depth change over the gap).
 */
class DiveDataInterpolator(samples: List<DiveSample>) {
    val samples: List<DiveSample>
    /** Signed vertical speed at each sample (m/s, positive = descending). */
    val sampleSpeeds: List<Double>

    init {
        require(samples.isNotEmpty()) { "empty samples" }
        require(samples.all { it.elapsedSeconds.isFinite() && it.depthMeters.isFinite() && it.depthMeters >= 0 }) { "invalid samples" }
        this.samples = normalized(samples)
        this.sampleSpeeds = speeds(this.samples)
    }

    /** Linear interpolation between recorded samples. Returns null outside the recorded interval. */
    fun reading(seconds: Double): DiveReading? {
        if (!seconds.isFinite()) return null
        val first = samples.first()
        val last = samples.last()
        if (seconds < first.elapsedSeconds || seconds > last.elapsedSeconds) return null
        if (samples.size == 1 || seconds == last.elapsedSeconds) {
            return DiveReading(seconds, last.depthMeters, last.temperatureCelsius,
                if (samples.size == 1) null else sampleSpeeds[samples.size - 1])
        }
        var low = 0
        var high = samples.size - 1
        while (low + 1 < high) {
            val mid = (low + high) / 2
            if (samples[mid].elapsedSeconds <= seconds) low = mid else high = mid
        }
        val a = samples[low]
        val b = samples[low + 1]
        val interval = b.elapsedSeconds - a.elapsedSeconds
        val fraction = if (interval > 0) (seconds - a.elapsedSeconds) / interval else 0.0
        val depth = a.depthMeters + (b.depthMeters - a.depthMeters) * fraction
        val ta = a.temperatureCelsius
        val tb = b.temperatureCelsius
        val temp = if (ta != null && tb != null) ta + (tb - ta) * fraction else ta ?: tb
        val speed = if (interval > MAXIMUM_GAP) {
            (b.depthMeters - a.depthMeters) / interval
        } else {
            val va = sampleSpeeds[low]
            val vb = sampleSpeeds[low + 1]
            va + (vb - va) * fraction
        }
        return DiveReading(seconds, depth, temp, speed)
    }

    companion object {
        /** A longer gap between two samples is a gap in the log (no speed is interpolated over it). */
        const val MAXIMUM_GAP = 10.0

        fun orNull(samples: List<DiveSample>): DiveDataInterpolator? =
            runCatching { DiveDataInterpolator(samples) }.getOrNull()

        /** Sorted by time; of samples with the same time the last one is kept. */
        fun normalized(samples: List<DiveSample>): List<DiveSample> {
            val sorted = samples.withIndex().sortedWith(compareBy({ it.value.elapsedSeconds }, { it.index })).map { it.value }
            val result = ArrayList<DiveSample>(sorted.size)
            for (sample in sorted) {
                val last = result.lastOrNull()
                if (last != null && kotlin.math.abs(last.elapsedSeconds - sample.elapsedSeconds) < 1e-9) {
                    result[result.size - 1] = sample
                } else {
                    result.add(sample)
                }
            }
            return result
        }

        private fun speeds(samples: List<DiveSample>): List<Double> {
            val count = samples.size
            return samples.indices.map { index ->
                val given = samples[index].verticalSpeedMetersPerSecond
                if (given != null && given.isFinite()) return@map given
                if (count < 2) return@map 0.0
                val here = samples[index]
                val t = here.elapsedSeconds
                val hasBefore = index > 0 && t - samples[index - 1].elapsedSeconds <= MAXIMUM_GAP
                val hasAfter = index + 1 < count && samples[index + 1].elapsedSeconds - t <= MAXIMUM_GAP
                when {
                    hasBefore && hasAfter -> {
                        val a = samples[index - 1]
                        val b = samples[index + 1]
                        val h1 = here.elapsedSeconds - a.elapsedSeconds
                        val h2 = b.elapsedSeconds - here.elapsedSeconds
                        val s1 = (here.depthMeters - a.depthMeters) / h1
                        val s2 = (b.depthMeters - here.depthMeters) / h2
                        (h2 * s1 + h1 * s2) / (h1 + h2)
                    }
                    hasBefore -> {
                        val a = samples[index - 1]
                        (here.depthMeters - a.depthMeters) / (here.elapsedSeconds - a.elapsedSeconds)
                    }
                    hasAfter -> {
                        val b = samples[index + 1]
                        (b.depthMeters - here.depthMeters) / (b.elapsedSeconds - here.elapsedSeconds)
                    }
                    else -> 0.0
                }
            }
        }
    }
}

/**
 * The HUD's 深度變化速度 text (1.8): the speed without its sign, in m/s, cut — not rounded —
 * to one decimal, so 1.12…1.19 read 1.1 and exactly 1.20 reads 1.2 (the tiny allowance makes
 * 0.69999… read 0.7). Only the live text is cut; summaries and curves use the full value.
 */
object HUDSpeedFormat {
    fun tenths(speed: Double?): Double {
        if (speed == null || !speed.isFinite()) return 0.0
        return kotlin.math.floor(kotlin.math.abs(speed) * 10 + 1e-6) / 10
    }

    fun text(speed: Double?): String = tenths(speed).fixed(1) + " m/s"
}

/** Maps video time to watch-log time (mirrors iOS `TimelineSync`, offset form). */
data class TimelineSync(val offsetSeconds: Double) {
    fun watchTime(videoSeconds: Double): Double = videoSeconds + offsetSeconds
}
