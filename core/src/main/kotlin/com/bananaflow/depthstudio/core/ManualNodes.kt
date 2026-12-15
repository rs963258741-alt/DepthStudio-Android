package com.bananaflow.depthstudio.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Where the depth mode's HUD gets its dive (1.8, mirrors iOS `DepthDataSource`). */
enum class DepthDataSource(val title: String) {
    WATCH("手錶數據"),
    MANUAL("手動節點（無需手錶）");

    companion object {
        /** Shown every time before entering the manual nodes. */
        const val MANUAL_REMINDER = "手動節點模式無須匯入手錶數據。HUD 的深度與速率僅依你輸入的最大深度和三個時間節點推算，可能與實際潛水情況有誤差。"
    }
}

/**
 * 深度模式「手動節點（無需手錶）」(1.8, mirrors iOS `DepthManualNodes`): without a watch log,
 * the HUD's depth and speed are worked out from the real maximum depth D and three video
 * times — 開始下潛 t₀, 抵達最大深度 t₁, 回到水面 t₂. It is an estimate (the summary says 「推算」).
 */
data class DepthManualNodes(
    val maximumDepth: Double? = null,
    val startTime: Double? = null,
    val bottomTime: Double? = null,
    val surfaceTime: Double? = null,
    /** 1.8.1 宣告深度 (optional, as typed). It never replaces the real maximum depth. */
    val declaredText: String = "",
) {
    enum class Field(val title: String) {
        MAXIMUM_DEPTH("實際最大深度"),
        START("開始下潛"),
        BOTTOM("抵達最大深度"),
        SURFACE("回到水面"),
    }

    data class Problem(val field: Field, val message: String)

    fun time(field: Field): Double? = when (field) {
        Field.START -> startTime
        Field.BOTTOM -> bottomTime
        Field.SURFACE -> surfaceTime
        Field.MAXIMUM_DEPTH -> null
    }

    fun withTime(value: Double?, field: Field): DepthManualNodes = when (field) {
        Field.START -> copy(startTime = value)
        Field.BOTTOM -> copy(bottomTime = value)
        Field.SURFACE -> copy(surfaceTime = value)
        Field.MAXIMUM_DEPTH -> this
    }

    /** What is missing or wrong: D a finite number above 0, and 0 ≤ t₀ < t₁ < t₂ ≤ the video's length. */
    fun problems(videoDuration: Double?): List<Problem> {
        val result = ArrayList<Problem>()
        val depth = maximumDepth
        if (depth != null) {
            if (!(depth.isFinite() && depth > 0)) result.add(Problem(Field.MAXIMUM_DEPTH, "最大深度須為大於 0 的數字。"))
        } else {
            result.add(Problem(Field.MAXIMUM_DEPTH, "請輸入實際最大深度（公尺）。"))
        }
        val duration = videoDuration?.takeIf { it.isFinite() && it > 0 }
        for (field in listOf(Field.START, Field.BOTTOM, Field.SURFACE)) {
            val value = time(field)
            if (value == null) {
                result.add(Problem(field, "請標記或輸入「${field.title}」的時間。"))
                continue
            }
            if (!value.isFinite() || value < 0) {
                result.add(Problem(field, "「${field.title}」的時間不可小於 0。"))
            } else if (duration != null && value > duration + 1e-6) {
                result.add(Problem(field, "「${field.title}」超過影片長度 ${PoolFormat.clock(duration)}。"))
            }
        }
        val t0 = startTime
        val t1 = bottomTime
        val t2 = surfaceTime
        if (t0 != null && t1 != null && t0.isFinite() && t1.isFinite() && !(t0 < t1)) {
            result.add(Problem(Field.BOTTOM, "「抵達最大深度」必須晚於「開始下潛」。"))
        }
        if (t1 != null && t2 != null && t1.isFinite() && t2.isFinite() && !(t1 < t2)) {
            result.add(Problem(Field.SURFACE, "「回到水面」必須晚於「抵達最大深度」。"))
        }
        return result
    }

    /** The worked-out dive, or null while anything is missing or wrong. */
    fun profile(videoDuration: Double?): ManualDiveProfile? {
        if (problems(videoDuration).isNotEmpty()) return null
        return ManualDiveProfile(maximumDepth ?: return null, startTime ?: return null, bottomTime ?: return null, surfaceTime ?: return null)
    }

    companion object {
        fun depthString(depth: Double): String = if (depth == depth.roundedAway()) "${depth.toLong()}" else depth.fixed(1)

        fun secondsString(seconds: Double): String {
            val rounded = (seconds * 10).roundedAway() / 10
            return if (rounded == rounded.roundedAway()) "${rounded.toLong()}" else rounded.fixed(1)
        }
    }
}

/**
 * The depth and speed of a manual-node dive at any video time (mirrors iOS
 * `ManualDiveProfile`). Each part (down t₀→t₁, up t₁→t₂) uses its progress u (0…1) with
 * F(u) = u − 0.10·sin(2πu)/(2π); the speed is (D / part's seconds)·(1 − 0.10·cos(2πu)); 0 at
 * the turn; no reading outside t₀…t₂.
 */
data class ManualDiveProfile(val maximumDepth: Double, val startTime: Double, val bottomTime: Double, val surfaceTime: Double) {
    val descentSeconds: Double get() = bottomTime - startTime
    val ascentSeconds: Double get() = surfaceTime - bottomTime

    fun depth(videoTime: Double): Double? {
        if (!videoTime.isFinite() || videoTime < startTime || videoTime > surfaceTime) return null
        if (videoTime <= bottomTime) return maximumDepth * progress((videoTime - startTime) / descentSeconds)
        return maximumDepth * (1 - progress((videoTime - bottomTime) / ascentSeconds))
    }

    fun speed(videoTime: Double): Double? {
        if (!videoTime.isFinite() || videoTime < startTime || videoTime > surfaceTime) return null
        if (abs(videoTime - bottomTime) < 1e-9) return 0.0
        if (videoTime < bottomTime) return maximumDepth / descentSeconds * speedFactor((videoTime - startTime) / descentSeconds)
        return -maximumDepth / ascentSeconds * speedFactor((videoTime - bottomTime) / ascentSeconds)
    }

    /** The dive as a log: samples every [STEP] s from t₀ (log time 0) to t₂, plus the exact turn and surface times. */
    val record: DiveRecord by lazy {
        val times = ArrayList<Double>()
        var t = startTime
        var i = 0
        while (t < surfaceTime) {
            times.add(t)
            i += 1
            t = startTime + i * STEP
        }
        times.add(bottomTime)
        times.add(surfaceTime)
        val unique = times.map { (it * 1e6).roundedAway() / 1e6 }.toSortedSet().toList()
        val samples = unique.mapIndexed { index, time ->
            DiveSample(index, time - startTime, max(0.0, depth(time) ?: 0.0), null, speed(time) ?: 0.0)
        }
        DiveRecord(null, "手動節點（推算）", null, null, surfaceTime - startTime, maximumDepth,
            DiveSessionSplitter.averageDepth(samples), samples)
    }

    /** Log time = video time − t₀. */
    val sync: TimelineSync get() = TimelineSync(-startTime)

    val averageSpeeds: DiveAverageSpeeds get() = DiveAverageSpeeds.of(maximumDepth, startTime, bottomTime, surfaceTime)

    companion object {
        const val WOBBLE = 0.10
        const val STEP = 0.1

        fun progress(u: Double): Double {
            val x = min(1.0, max(0.0, u))
            return x - WOBBLE * sin(2 * PI * x) / (2 * PI)
        }

        fun speedFactor(u: Double): Double = 1 - WOBBLE * cos(2 * PI * min(1.0, max(0.0, u)))
    }
}

/**
 * 下潛、上升、整體平均速率 (1.8): descent D/(t₁ − t₀), ascent D/(t₂ − t₁), overall 2D/(t₂ − t₀);
 * a part without trustworthy times shows 「—」.
 */
data class DiveAverageSpeeds(val descent: Double?, val ascent: Double?, val overall: Double?) {
    companion object {
        fun of(depth: Double?, start: Double?, bottom: Double?, surface: Double?): DiveAverageSpeeds {
            fun rate(distance: Double?, from: Double?, to: Double?): Double? {
                if (distance == null || from == null || to == null || !distance.isFinite() || distance <= 0 || to <= from) return null
                return distance / (to - from)
            }
            return DiveAverageSpeeds(rate(depth, start, bottom), rate(depth, bottom, surface), rate(depth?.let { 2 * it }, start, surface))
        }

        /** From a watch log: start of the descent, first arrival at the maximum and return to the surface. */
        fun of(landmarks: DiveLogLandmarks?): DiveAverageSpeeds =
            of(landmarks?.maximumDepth, landmarks?.descentStartTime, landmarks?.firstMaximumTime, landmarks?.surfaceTime)

        /** "1.5 m/s" (rounded half up to one decimal at the end) or "—". */
        fun text(speed: Double?): String {
            if (speed == null || !speed.isFinite()) return "—"
            return ((speed * 10).roundedAway() / 10).fixed(1) + " m/s"
        }
    }
}
