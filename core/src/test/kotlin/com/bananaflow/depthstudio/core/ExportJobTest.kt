package com.bananaflow.depthstudio.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportJobTest {
    private val spec = "9:16・1080 × 1920（1080P，依來源畫質）"

    @Test
    fun stagesAndCancel() {
        val job = ExportJob(ExportJobPhase.Preparing, spec, 0)
        assertTrue(job.phase.isExporting)
        assertEquals("正在準備影片…", ExportJobText.stageText(job, 0))
        assertEquals("輸出中 42%", ExportJobText.subtitle(ExportJobPhase.Encoding(0.429)))
        assertTrue(ExportJobPhase.Saving.isRunning)
        assertFalse(ExportJobPhase.Saving.isExporting)
        val cancelled = job.copy(phase = ExportJobPhase.Cancelled(ExportJob.CANCELLED))
        assertEquals("已取消輸出，沒有產生影片。可以重新輸出。", ExportJobText.stageText(cancelled))
        assertNull(ExportJobText.resultText(cancelled))
    }

    @Test
    fun resultsAndTimings() {
        val done = ExportJob(ExportJobPhase.Finished(ExportSaveResult.Saved), spec, 0, fileName = "dive_v1.mp4",
            formatSummary = "1080×1920", checkedAfter = 95.4, savedAfter = 97.0)
        val (text, problem) = ExportJobText.resultText(done)!!
        assertFalse(problem)
        assertTrue(text.contains("（9:16・1080 × 1920（1080P，依來源畫質，1080×1920）），"))
        assertTrue(text.endsWith("耗時：MP4 完成 1 分 35 秒，存入相簿 1 分 37 秒。"))
        assertEquals("影片已完成，可分享或另存。", ExportJobText.stageText(done))
        val unsaved = done.copy(phase = ExportJobPhase.Finished(ExportSaveResult.Failed("磁碟已滿")), savedAfter = null)
        assertTrue(unsaved.canRetrySave)
        assertTrue(ExportJobText.resultText(unsaved)!!.second)
        assertFalse(done.canRetrySave)
        val failed = done.copy(phase = ExportJobPhase.Failed("影片輸出失敗：x"))
        assertEquals("輸出中斷，請重新輸出。", ExportJobText.stageText(failed))
    }
}
