package com.bananaflow.depthstudio.ui

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bananaflow.depthstudio.core.ExportHelp
import com.bananaflow.depthstudio.core.ExportJob
import com.bananaflow.depthstudio.core.ExportJobPhase
import com.bananaflow.depthstudio.core.ExportJobText
import com.bananaflow.depthstudio.core.ExportSaveResult
import com.bananaflow.depthstudio.core.KeyValueStore
import com.bananaflow.depthstudio.core.PixelSize
import com.bananaflow.depthstudio.export.ExportStage
import com.bananaflow.depthstudio.export.HudFrameDrawer
import com.bananaflow.depthstudio.export.HudVideoExporter
import com.bananaflow.depthstudio.export.RenderedVideo
import com.bananaflow.depthstudio.export.VideoInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

private val Orange = Color(1f, 0.62f, 0.2f)

/**
 * One screen's export (1.8.2, mirrors iOS `ExportJobManager` without the iOS background task):
 * 準備 → 輸出中 X% → 檢查 MP4 → 儲存至相簿, 取消輸出 at any stage before the MP4 is done,
 * and 重試儲存 when the checked MP4 could not be saved.
 */
@Stable
class ExportJobController(private val context: Context, private val store: KeyValueStore, private val scope: CoroutineScope) {
    var job by mutableStateOf<ExportJob?>(null)
        private set
    var savedUri by mutableStateOf<Uri?>(null)
        private set
    private var running: Job? = null
    private var rendered: RenderedVideo? = null

    val isBusy: Boolean get() = job?.phase?.isRunning == true

    init {
        // Unfinished or unsaved files of an earlier launch.
        File(context.cacheDir, "exports").listFiles()?.forEach { it.delete() }
    }

    private fun update(change: (ExportJob) -> ExportJob) {
        job?.let { job = change(it) }
    }

    private fun secondsSince(start: Long) = (System.currentTimeMillis() - start) / 1000.0

    /** [before] runs at once (free the player's decoder); [after] when the MP4 is done or the export ended. */
    fun start(info: VideoInfo, size: PixelSize, specText: String, drawer: HudFrameDrawer, before: () -> Unit, after: () -> Unit) {
        if (isBusy) return
        rendered?.file?.delete()
        rendered = null
        savedUri = null
        val startedAt = System.currentTimeMillis()
        job = ExportJob(ExportJobPhase.Preparing, specText, startedAt)
        before()
        running = scope.launch {
            var restored = false
            fun restore() {
                if (!restored) {
                    restored = true
                    after()
                }
            }
            try {
                val video = HudVideoExporter(context).render(info, size, drawer, store, onStage = { stage ->
                    when (stage) {
                        ExportStage.ENCODING -> update { it.copy(phase = ExportJobPhase.Encoding(0.0), encodingStartedAtMillis = System.currentTimeMillis()) }
                        ExportStage.VALIDATING -> update { it.copy(phase = ExportJobPhase.Validating) }
                    }
                }) { progress ->
                    update { if (it.phase is ExportJobPhase.Encoding) it.copy(phase = ExportJobPhase.Encoding(progress.coerceIn(0.0, 1.0))) else it }
                }
                rendered = video
                update { it.copy(fileName = video.fileName, formatSummary = video.summary, checkedAfter = secondsSince(startedAt)) }
                restore()
                save(video, startedAt)
            } catch (e: CancellationException) {
                update { it.copy(phase = ExportJobPhase.Cancelled(ExportJob.CANCELLED), cancelRequested = false) }
            } catch (e: Throwable) {
                update { it.copy(phase = ExportJobPhase.Failed("影片輸出失敗：${e.message ?: e.javaClass.simpleName}")) }
            } finally {
                restore()
            }
        }
    }

    private suspend fun save(video: RenderedVideo, startedAt: Long) {
        update { it.copy(phase = ExportJobPhase.Saving) }
        try {
            val uri = HudVideoExporter(context).save(video, store)
            rendered = null
            savedUri = uri
            update { it.copy(phase = ExportJobPhase.Finished(ExportSaveResult.Saved), savedAfter = secondsSince(startedAt)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            update { it.copy(phase = ExportJobPhase.Finished(ExportSaveResult.Failed(e.message ?: e.javaClass.simpleName))) }
        }
    }

    fun cancel() {
        val current = job ?: return
        if (!current.phase.isExporting || current.cancelRequested) return
        job = current.copy(cancelRequested = true)
        running?.cancel()
    }

    fun retrySave() {
        val video = rendered ?: return
        val current = job ?: return
        if (!current.canRetrySave) return
        running = scope.launch { save(video, current.startedAtMillis) }
    }
}

/** The 06 section's state under the export button (both modes). */
@Composable
fun ExportJobStatus(controller: ExportJobController) {
    val job = controller.job
    if (job == null) {
        HelpText(ExportHelp.DEFAULT_INFO)
        return
    }
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (job.phase.isRunning) {
            LinearProgressIndicator(progress = { ExportJobText.barValue(job).toFloat() }, color = DepthStudioColors.Cyan, modifier = Modifier.fillMaxWidth())
        }
        Text(ExportJobText.stageText(job), color = DepthStudioColors.Muted, fontSize = 11.sp)
        if (job.phase.isRunning) {
            Text("本次輸出請留在 App 內，並保持螢幕開啟。", color = Orange, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        if (job.phase.isExporting) {
            SmallButton(if (job.cancelRequested) "正在停止輸出…" else "取消輸出", { controller.cancel() },
                enabled = !job.cancelRequested, color = Color(0xFFFF6B6B))
        }
        ExportJobText.resultText(job)?.let { (text, problem) ->
            Text(text, color = if (problem) Orange else DepthStudioColors.Muted, fontSize = 12.sp)
        }
        controller.savedUri?.let { uri ->
            Row(Modifier.clickable { shareVideo(context, uri) }, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Share, null, tint = DepthStudioColors.Cyan, modifier = Modifier.padding(end = 6.dp))
                Text("分享／另存輸出影片", color = DepthStudioColors.Cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (job.canRetrySave) SmallButton("重試儲存", { controller.retrySave() })
    }
}
