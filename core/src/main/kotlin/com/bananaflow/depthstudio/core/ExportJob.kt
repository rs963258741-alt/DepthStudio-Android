package com.bananaflow.depthstudio.core

import kotlin.math.floor

/**
 * One export's state (1.8.2, mirrors iOS `ExportJob`/`ExportJobStatusView`): stage and
 * progress, cancel, the result and timings, and 重試儲存 when the checked MP4 could not be
 * saved. Times are milliseconds since the epoch.
 */
sealed class ExportSaveResult {
    object Saved : ExportSaveResult()
    data class Failed(val message: String) : ExportSaveResult()
}

sealed class ExportJobPhase {
    object Preparing : ExportJobPhase()
    data class Encoding(val progress: Double) : ExportJobPhase()
    object Validating : ExportJobPhase()
    object Saving : ExportJobPhase()
    data class Finished(val result: ExportSaveResult) : ExportJobPhase()
    data class Failed(val message: String) : ExportJobPhase()
    data class Cancelled(val message: String) : ExportJobPhase()

    /** Preparing, encoding or checking: the MP4 is not done yet (can be cancelled). */
    val isExporting: Boolean get() = this is Preparing || this is Encoding || this is Validating
    val isRunning: Boolean get() = isExporting || this is Saving
}

data class ExportJob(
    val phase: ExportJobPhase,
    /** 「9:16・1080 × 1920（1080P，依來源畫質）」, fixed when the export started. */
    val specText: String,
    val startedAtMillis: Long,
    val encodingStartedAtMillis: Long? = null,
    val fileName: String? = null,
    /** 「1080×1920」 of the checked MP4. */
    val formatSummary: String? = null,
    /** Seconds from the tap to the checked MP4 / to the saved video. */
    val checkedAfter: Double? = null,
    val savedAfter: Double? = null,
    val cancelRequested: Boolean = false,
) {
    /** A checked MP4 that is not in the album yet: 重試儲存. */
    val canRetrySave: Boolean get() = (phase as? ExportJobPhase.Finished)?.result is ExportSaveResult.Failed

    companion object {
        const val CANCELLED = "已取消輸出，沒有產生影片。可以重新輸出。"
    }
}

object ExportJobText {
    fun barValue(job: ExportJob): Double = when (val phase = job.phase) {
        is ExportJobPhase.Encoding -> phase.progress
        ExportJobPhase.Validating, ExportJobPhase.Saving -> 1.0
        else -> 0.0
    }

    /** The short state (like iOS's subtitle). */
    fun subtitle(phase: ExportJobPhase): String = when (phase) {
        ExportJobPhase.Preparing -> "正在準備影片…"
        is ExportJobPhase.Encoding -> "輸出中 ${floor(phase.progress * 100).toInt()}%"
        ExportJobPhase.Validating -> "正在檢查 MP4…"
        ExportJobPhase.Saving -> "正在儲存至相簿…"
        is ExportJobPhase.Finished -> if (phase.result == ExportSaveResult.Saved) "已儲存至相簿" else "影片已完成"
        is ExportJobPhase.Failed -> "輸出失敗"
        is ExportJobPhase.Cancelled -> "已取消"
    }

    /** The stage line under the bar: 準備中 / 進度與剩餘時間 / 檢查 / 儲存 / 完成 / 中斷. */
    fun stageText(job: ExportJob, nowMillis: Long = System.currentTimeMillis()): String = when (val phase = job.phase) {
        ExportJobPhase.Preparing -> "正在準備影片…"
        is ExportJobPhase.Encoding ->
            ExportProgressClock(job.encodingStartedAtMillis ?: job.startedAtMillis).label(minOf(phase.progress, 0.99), nowMillis)
        ExportJobPhase.Validating -> "正在檢查 MP4…"
        ExportJobPhase.Saving -> "正在儲存至相簿…"
        is ExportJobPhase.Finished -> "影片已完成，可分享或另存。"
        is ExportJobPhase.Failed -> "輸出中斷，請重新輸出。"
        is ExportJobPhase.Cancelled -> phase.message
    }

    /** The result (and whether it is a problem, shown in orange). */
    fun resultText(job: ExportJob): Pair<String, Boolean>? {
        val name = job.fileName ?: ""
        val spec = job.formatSummary?.let { job.specText.replace("依來源畫質）", "依來源畫質，$it）") } ?: job.specText
        val checked = "MP4 已完成：$name（$spec），已通過影片軌、尺寸、音訊檢查。"
        var times = ""
        job.checkedAfter?.let { checkedAfter ->
            times = "耗時：MP4 完成 ${StudioFormat.duration(checkedAfter)}"
            job.savedAfter?.let { times += "，存入相簿 ${StudioFormat.duration(it)}" }
            times += "。"
        }
        return when (val phase = job.phase) {
            is ExportJobPhase.Finished -> when (val result = phase.result) {
                ExportSaveResult.Saved ->
                    "已儲存至相簿：新的影片（$name，Movies/DepthStudio），原始影片沒有被修改。\n$checked$times" to false
                is ExportSaveResult.Failed ->
                    "影片沒有存入相簿（${result.message}）。已保留通過檢查的 MP4，可按「重試儲存」。\n$checked$times" to true
            }
            is ExportJobPhase.Failed -> phase.message to true
            else -> null
        }
    }
}
