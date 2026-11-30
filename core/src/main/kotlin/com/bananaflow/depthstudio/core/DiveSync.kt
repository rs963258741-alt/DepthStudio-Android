package com.bananaflow.depthstudio.core

import kotlin.math.abs

// Smart Sync core (mirrors iOS DiveSync.swift):
//
//     data time (watch log) = video time − delay
//
// `delay` > 0 shows the dive data later, < 0 earlier. The preview and the export both use
// `DiveSyncState.timelineSync`, so they always show the same moment of the log.

/** 同步模式. */
enum class DiveSyncMode(val title: String, val englishTitle: String, val audience: String) {
    SMART(
        "智慧同步", "Smart Sync",
        "適合一般使用者，擁有完整下潛至上升過程的影片，只需設定抵達最大深度的時間，即可快速完成影片與潛水數據同步。",
    ),
    ADVANCED(
        "進階同步", "Advanced Sync",
        "適合擁有完整下潛至上升影片，並希望更精確呈現潛水數據的使用者，可透過多個時間點驗證同步結果。",
    ),
    MANUAL(
        "手動同步", "Manual Sync",
        "適合不完整的潛水影片，例如下潛途中開始錄影、出水前停止錄影，或需要手動微調影片與潛水數據的使用者。",
    ),
}

/** Which moment of the log stands for "reached the maximum depth". */
enum class MaximumDepthEvent(val title: String) {
    FIRST_ARRIVAL("首次抵達最大深度"),
    ASCENT_START("開始上升（最大深度停留結束）"),
}

/** Moments of a dive log, read from the samples as recorded. */
class DiveLogLandmarks private constructor(
    val maximumDepth: Double,
    val firstMaximumTime: Double,
    val lastMaximumTime: Double,
    val descentStartTime: Double?,
    val surfaceTime: Double?,
    val firstSampleTime: Double,
    val lastSampleTime: Double,
) {
    val holdDuration: Double get() = lastMaximumTime - firstMaximumTime

    fun maximumTime(event: MaximumDepthEvent): Double =
        if (event == MaximumDepthEvent.FIRST_ARRIVAL) firstMaximumTime else lastMaximumTime

    companion object {
        const val DEPTH_TOLERANCE = 0.05
        const val SURFACE_DEPTH = 0.5

        fun of(unsorted: List<DiveSample>): DiveLogLandmarks? {
            val samples = unsorted.filter { it.elapsedSeconds.isFinite() && it.depthMeters.isFinite() }
                .sortedBy { it.elapsedSeconds }
            if (samples.size < 2) return null
            val maximum = samples.maxOf { it.depthMeters }
            if (maximum <= SURFACE_DEPTH) return null
            val atMaximum = { s: DiveSample -> s.depthMeters >= maximum - DEPTH_TOLERANCE }
            val firstIndex = samples.indexOfFirst(atMaximum)
            if (firstIndex < 0) return null
            var lastIndex = firstIndex
            while (lastIndex + 1 < samples.size && atMaximum(samples[lastIndex + 1])) lastIndex += 1
            val firstDeep = samples.indexOfFirst { it.depthMeters > SURFACE_DEPTH }
            val descent = if (firstDeep > 0) samples[firstDeep - 1].elapsedSeconds else null
            val surface = samples.drop(lastIndex + 1).firstOrNull { it.depthMeters <= SURFACE_DEPTH }?.elapsedSeconds
            return DiveLogLandmarks(
                maximumDepth = maximum,
                firstMaximumTime = samples[firstIndex].elapsedSeconds,
                lastMaximumTime = samples[lastIndex].elapsedSeconds,
                descentStartTime = descent,
                surfaceTime = surface,
                firstSampleTime = samples.first().elapsedSeconds,
                lastSampleTime = samples.last().elapsedSeconds,
            )
        }
    }
}

/** Video times the user marks for syncing. */
enum class SyncPoint(val title: String) {
    DESCENT_START("開始下潛時間"),
    MAXIMUM("抵達最大深度時間"),
    SURFACE("回到水面時間"),
    POINT("影片時間點"),
}

/** Result of checking one extra time point against the applied offset (進階同步). */
data class SyncCheck(
    val anchor: SyncPoint,
    val watchTime: Double?,
    val videoTime: Double?,
    val difference: Double?,
    val error: Double?,
    val level: Level,
) {
    enum class Level(val text: String) {
        GOOD("同步良好"),
        ADJUST("建議微調"),
        RECHECK("建議重新確認定位時間，或影片是否經過剪輯、變速"),
        NOT_SET("未設定（選填）"),
        NO_DATA("手錶資料不足，無法驗證"),
    }

    companion object {
        fun level(error: Double): Level {
            val size = abs(error)
            if (size <= 1.0 + 1e-9) return Level.GOOD
            if (size <= 3.0 + 1e-9) return Level.ADJUST
            return Level.RECHECK
        }
    }
}

/** The sync settings of the current video and dive log, shared by the three modes. */
data class DiveSyncState(
    val mode: DiveSyncMode = DiveSyncMode.SMART,
    val maximumEvent: MaximumDepthEvent = MaximumDepthEvent.FIRST_ARRIVAL,
    val videoDescentStart: Double? = null,
    val videoMaximum: Double? = null,
    val videoSurface: Double? = null,
    val pointVideoTime: Double? = null,
    val pointWatchTime: Double? = null,
    /** The applied offset in seconds: data time = video time − delay. */
    val delay: Double = 0.0,
) {
    val timelineSync: TimelineSync get() = timelineSync(delay)

    fun watchTime(videoTime: Double): Double = videoTime - delay
    fun videoTime(watchTime: Double): Double = watchTime + delay

    fun videoTime(anchor: SyncPoint): Double? = when (anchor) {
        SyncPoint.DESCENT_START -> videoDescentStart
        SyncPoint.MAXIMUM -> videoMaximum
        SyncPoint.SURFACE -> videoSurface
        SyncPoint.POINT -> pointVideoTime
    }

    /** Offset that puts the log's maximum-depth event at the marked video time. */
    fun computedDelay(landmarks: DiveLogLandmarks?): Double? {
        val maximum = videoMaximum ?: return null
        landmarks ?: return null
        return rounded(maximum - landmarks.maximumTime(maximumEvent))
    }

    /** In 智慧／進階同步: the calculation when it differs from the applied offset. */
    fun pendingCalculation(landmarks: DiveLogLandmarks?): Double? {
        val computed = computedDelay(landmarks) ?: return null
        return if (abs(computed - delay) > 0.004) computed else null
    }

    /** 剩餘同步誤差 between the video's maximum and the log's. */
    fun residual(landmarks: DiveLogLandmarks?): Double? = computedDelay(landmarks)?.let { rounded(it - delay) }

    /** Checks a video time for an anchor. Returns a message when it is not allowed. */
    fun problem(time: Double, anchor: SyncPoint, videoDuration: Double?): String? {
        if (!time.isFinite() || time < 0) return "時間格式不正確。"
        if (videoDuration != null && videoDuration > 0 && time > videoDuration + 0.05) {
            return "時間 ${clock(time)} 超過影片長度 ${clock(videoDuration)}。"
        }
        when (anchor) {
            SyncPoint.DESCENT_START -> {
                videoMaximum?.let { if (time >= it) return "開始下潛時間必須早於抵達最大深度時間（${clock(it)}）。" }
                videoSurface?.let { if (time >= it) return "開始下潛時間必須早於回到水面時間。" }
            }
            SyncPoint.MAXIMUM -> {
                videoDescentStart?.let { if (time <= it) return "抵達最大深度時間必須晚於開始下潛時間（${clock(it)}）。" }
                videoSurface?.let { if (time >= it) return "抵達最大深度時間必須早於回到水面時間（${clock(it)}）。" }
            }
            SyncPoint.SURFACE -> {
                videoMaximum?.let { if (time <= it) return "回到水面時間必須晚於抵達最大深度時間（${clock(it)}）。" }
                videoDescentStart?.let { if (time <= it) return "回到水面時間必須晚於開始下潛時間。" }
            }
            SyncPoint.POINT -> Unit
        }
        return null
    }

    /** Sets (or clears) an anchor. Setting the maximum in 智慧／進階同步 applies the offset. */
    fun set(anchor: SyncPoint, time: Double?, landmarks: DiveLogLandmarks?): DiveSyncState {
        val value = time?.let { rounded(maxOf(0.0, it)) }
        return when (anchor) {
            SyncPoint.DESCENT_START -> copy(videoDescentStart = value)
            SyncPoint.MAXIMUM -> {
                var next = copy(videoMaximum = value)
                if (mode != DiveSyncMode.MANUAL) {
                    val computed = next.computedDelay(landmarks)
                    if (computed != null) next = next.copy(delay = computed)
                    else if (value == null) next = next.copy(delay = 0.0)
                }
                next
            }
            SyncPoint.SURFACE -> copy(videoSurface = value)
            SyncPoint.POINT -> copy(pointVideoTime = value)
        }
    }

    fun withPointWatchTime(time: Double?): DiveSyncState = copy(pointWatchTime = time?.let { rounded(maxOf(0.0, it)) })

    fun withMaximumEvent(event: MaximumDepthEvent, landmarks: DiveLogLandmarks?): DiveSyncState {
        var next = copy(maximumEvent = event)
        if (mode != DiveSyncMode.MANUAL) next.computedDelay(landmarks)?.let { next = next.copy(delay = it) }
        return next
    }

    /** Switching modes keeps every time and the applied offset. */
    fun select(mode: DiveSyncMode): DiveSyncState = copy(mode = mode)

    fun withDelay(value: Double): DiveSyncState {
        if (!value.isFinite()) return this
        return copy(delay = rounded(value.clamp(-INPUT_LIMIT, INPUT_LIMIT)))
    }

    fun nudge(step: Double): DiveSyncState = withDelay(delay + step)

    /** Applies the maximum-depth calculation (自動對齊最大深度點, 套用計算結果). */
    fun applyCalculation(landmarks: DiveLogLandmarks?): DiveSyncState? =
        computedDelay(landmarks)?.let { copy(delay = it) }

    /** 任意時間點定位. */
    fun applyPoint(): DiveSyncState? {
        val video = pointVideoTime ?: return null
        val watch = pointWatchTime ?: return null
        return withDelay(video - watch)
    }

    /** 重設同步: clears the times and the offset; keeps the mode. */
    fun reset(): DiveSyncState = DiveSyncState(mode = mode)

    /** The maximum (the reference) and the optional descent and surface checks. */
    fun checks(landmarks: DiveLogLandmarks?): List<SyncCheck> {
        fun check(anchor: SyncPoint, watch: Double?, video: Double?): SyncCheck {
            if (video == null) return SyncCheck(anchor, watch, null, null, null, SyncCheck.Level.NOT_SET)
            if (watch == null) return SyncCheck(anchor, null, video, null, null, SyncCheck.Level.NO_DATA)
            val difference = rounded(video - watch)
            val error = rounded(difference - delay)
            return SyncCheck(anchor, watch, video, difference, error, SyncCheck.level(error))
        }
        return listOf(
            check(SyncPoint.DESCENT_START, landmarks?.descentStartTime, videoDescentStart),
            check(SyncPoint.MAXIMUM, landmarks?.maximumTime(maximumEvent), videoMaximum),
            check(SyncPoint.SURFACE, landmarks?.surfaceTime, videoSurface),
        )
    }

    companion object {
        /** Slider range of 手動同步 (typed values may go beyond it, up to [INPUT_LIMIT]). */
        const val SLIDER_LIMIT = 120.0
        const val INPUT_LIMIT = 3600.0

        fun timelineSync(delay: Double): TimelineSync =
            TimelineSync(if (delay.isFinite()) -delay else 0.0)

        fun rounded(value: Double): Double = (value * 100).roundedAway() / 100

        /** mm:ss.s (negative times get a leading −). */
        fun clock(seconds: Double): String {
            val sign = if (seconds < -0.049) "−" else ""
            return sign + PoolFormat.preciseClock(abs(seconds))
        }

        /** "+7.3 秒" / "−2.0 秒". */
        fun signedSeconds(value: Double): String {
            val r = (value * 10).roundedAway() / 10
            if (abs(r) < 0.05) return "0.0 秒"
            return (if (r > 0) "+" else "−") + abs(r).fixed(1) + " 秒"
        }

        /** Plain-language meaning of the offset. */
        fun describe(delay: Double): String {
            val r = (delay * 10).roundedAway() / 10
            if (abs(r) < 0.05) return "數據與影片同時開始（未偏移）"
            return if (r > 0) "數據延後 ${r.fixed(1)} 秒顯示" else "數據提前 ${(-r).fixed(1)} 秒顯示"
        }

        /** Parses a typed offset: "+7.3", "-12", "7.3秒", "－2". */
        fun parseDelay(text: String): Double? {
            var cleaned = text.fullwidthToHalfwidth()
            for (remove in listOf("秒", "s", "S", " ")) cleaned = cleaned.replace(remove, "")
            cleaned = cleaned.replace("−", "-").replace(",", ".")
            if (cleaned.startsWith("+")) cleaned = cleaned.substring(1)
            val value = cleaned.toDoubleOrNull() ?: return null
            if (!value.isFinite() || abs(value) > INPUT_LIMIT) return null
            return value
        }
    }
}
