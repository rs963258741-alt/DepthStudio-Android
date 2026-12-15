package com.bananaflow.depthstudio.core

// Early Turn (1.8.1, mirrors iOS EarlyTurn.swift). The declared depth (宣告深度) is the dive's
// target; the gauge shows 「宣告 X m」 and, from the moment the diver reaches the Early Turn
// depth until the end of the dive, a yellow 「Early Turn X m」. These belong to the dive being
// edited (02), not to the HUD's look. The summary, curve and average speeds always use the
// real maximum depth.

/** A depth typed into a field: empty, a finite depth above 0, or not usable. */
sealed class DepthEntry {
    object Empty : DepthEntry()
    data class Depth(val depth: Double) : DepthEntry()
    object Invalid : DepthEntry()

    val value: Double? get() = (this as? Depth)?.depth

    companion object {
        fun of(text: String): DepthEntry {
            val trimmed = text.trim().fullwidthToHalfwidth().replace(",", ".").replace("m", "", ignoreCase = true).trim()
            if (trimmed.isEmpty()) return Empty
            val value = trimmed.toDoubleOrNull()
            if (value == null || !value.isFinite() || value <= 0) return Invalid
            return Depth(value)
        }
    }
}

/** The watch-log dive's two fields, kept as typed (29.9 m is not 30 m). */
data class WatchTurnInputs(val declaredText: String = "", val earlyTurnText: String = "") {
    val declared: DepthEntry get() = DepthEntry.of(declaredText)
    val earlyTurn: DepthEntry get() = DepthEntry.of(earlyTurnText)
}

/** What the gauge shows for the declared depth and the Early Turn, for one dive (log times). */
data class EarlyTurnPlan(
    val declaredDepth: Double? = null,
    val turnDepth: Double? = null,
    /** Log time from which the mark shows (to the end of the dive). */
    val turnLogTime: Double? = null,
    val messages: List<String> = emptyList(),
) {
    /** Whether the yellow mark shows for a reading (null outside the dive: hidden). */
    fun showsTurn(reading: DiveReading?): Boolean {
        val start = turnLogTime ?: return false
        if (reading == null || turnDepth == null) return false
        return reading.elapsedSeconds >= start - 1e-6
    }

    companion object {
        val NONE = EarlyTurnPlan()
    }
}

object EarlyTurnRules {
    /** 「20 m」, 「29.9 m」, 「29.95 m」 (as typed, up to two decimals). */
    fun depthText(depth: Double): String {
        val rounded = (depth * 100).roundedAway() / 100
        if (rounded == rounded.roundedAway()) return "${rounded.toLong()} m"
        return rounded.fixed(2).trimEnd('0') + " m"
    }

    /** The watch log: the declared depth as typed; the Early Turn from the first moment the descent reaches it. */
    fun watchPlan(inputs: WatchTurnInputs, samples: List<DiveSample>): EarlyTurnPlan {
        var declaredDepth: Double? = null
        var turnDepth: Double? = null
        var turnTime: Double? = null
        val messages = ArrayList<String>()
        when (val declared = inputs.declared) {
            is DepthEntry.Depth -> declaredDepth = declared.depth
            DepthEntry.Invalid -> messages.add("宣告深度須為大於 0 的數字（公尺），請修正。")
            DepthEntry.Empty -> Unit
        }
        when (val early = inputs.earlyTurn) {
            DepthEntry.Invalid -> messages.add("Early Turn 深度須為大於 0 的數字（公尺），請修正；目前不顯示黃色標記。")
            DepthEntry.Empty -> Unit
            is DepthEntry.Depth -> {
                val turn = early.depth
                val time = firstReach(turn, samples)
                if (declaredDepth != null && turn >= declaredDepth) {
                    messages.add("Early Turn 深度應小於宣告深度 ${depthText(declaredDepth)}；目前不顯示黃色標記。")
                } else if (time != null) {
                    turnDepth = turn
                    turnTime = time
                    val deepest = samples.maxOfOrNull { it.depthMeters } ?: 0.0
                    if (deepest > turn + 0.3) {
                        messages.add("錶檔在 ${depthText(turn)} 之後繼續下潛到 ${depthText((deepest * 10).roundedAway() / 10)}，請核對 Early Turn 深度（仍依錶檔播放）。")
                    }
                } else {
                    messages.add("本潛次未達設定深度（Early Turn ${depthText(turn)}），不顯示黃色標記。")
                }
            }
        }
        return EarlyTurnPlan(declaredDepth, turnDepth, turnTime, messages)
    }

    /** The manual nodes: when the real maximum depth is less than the declared depth, the mark is at the real maximum from the deepest node. */
    fun manualPlan(declared: DepthEntry, profile: ManualDiveProfile?): EarlyTurnPlan {
        val declaredDepth = when (declared) {
            DepthEntry.Invalid -> return EarlyTurnPlan(messages = listOf("宣告深度須為大於 0 的數字（公尺），請修正。"))
            DepthEntry.Empty -> return EarlyTurnPlan.NONE
            is DepthEntry.Depth -> declared.depth
        }
        if (profile == null) return EarlyTurnPlan(declaredDepth = declaredDepth)
        return if (profile.maximumDepth < declaredDepth) {
            EarlyTurnPlan(
                declaredDepth, profile.maximumDepth, profile.bottomTime - profile.startTime,
                listOf("實際最大深度 ${depthText(profile.maximumDepth)} 小於宣告深度 ${depthText(declaredDepth)}：在最深節點顯示 Early Turn。"),
            )
        } else {
            EarlyTurnPlan(declaredDepth, messages = listOf("實際最大深度已達宣告深度，不顯示 Early Turn。"))
        }
    }

    /** The first log time the descent reaches [depth] (interpolated); null if the dive never gets there. */
    fun firstReach(depth: Double, unsorted: List<DiveSample>): Double? {
        if (unsorted.isEmpty()) return null
        val samples = DiveDataInterpolator.normalized(unsorted)
        val deepest = samples.indices.maxByOrNull { samples[it].depthMeters } ?: return null
        if (samples[deepest].depthMeters < depth - 1e-9) return null
        for (index in 0..deepest) {
            if (samples[index].depthMeters < depth - 1e-9) continue
            if (index == 0) return samples[0].elapsedSeconds
            val a = samples[index - 1]
            val b = samples[index]
            val span = b.depthMeters - a.depthMeters
            if (span <= 0) return b.elapsedSeconds
            val fraction = ((depth - a.depthMeters) / span).coerceIn(0.0, 1.0)
            return a.elapsedSeconds + (b.elapsedSeconds - a.elapsedSeconds) * fraction
        }
        return null
    }
}
