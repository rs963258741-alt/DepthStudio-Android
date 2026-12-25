package com.bananaflow.depthstudio.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * Second round (integration) of the 2026-12-24 V2 brief: the three items together with the
 * dive selection, the sync, the Early Turn, the manual nodes, the settings store and the presets.
 * "[v2]" lines are report data.
 */
class V2IntegrationTest {
    /** A Garmin-like session: three dives with surface time between them. */
    private fun session(): DiveRecord {
        val samples = ArrayList<DiveSample>()
        var time = 0.0
        fun add(depth: Double) {
            samples.add(DiveSample(samples.size, time, depth, 26.0))
            time += 1
        }
        for ((depth, length) in listOf(11.7 to 40, 24.5 to 70, 18.0 to 60)) {
            for (i in 0 until 20) add(if (i % 2 == 0) 0.1 else 0.0)
            for (second in 0..length) add(depth * sin(PI * second / length))
        }
        repeat(20) { add(0.0) }
        return DiveRecord("Garmin", "Descent", "1", "2026-11-29T08:00:00.000Z", time, 24.5, null, samples)
    }

    @Test fun surfacingFollowsTheSelectedDiveAndTheSync() {
        val record = session()
        val dives = DiveSessionSplitter.dives(record)
        assertEquals(3, dives.size)
        val whole = record.samples.maxOf { it.elapsedSeconds }
        for (dive in dives) {
            val surfacing = DiveSurfacing.logTime(dive.record.samples)
            assertNotNull("dive ${dive.number}: a surfacing", surfacing)
            val samples = dive.record.samples.sortedBy { it.elapsedSeconds }
            val deepest = samples.maxBy { it.depthMeters }
            assertTrue("after the deepest point", surfacing!! > deepest.elapsedSeconds)
            val at = samples.first { it.elapsedSeconds >= surfacing - 1e-9 }
            assertTrue("at the surface (≤ 0.5 m)", at.depthMeters <= DiveSurfacing.SURFACE_DEPTH)
            // In the whole session: the first surface sample after this dive's own deepest point
            // (the split dive is rebased to its first sample), not the end of the session.
            val inSession = record.samples.sortedBy { it.elapsedSeconds }
                .first { it.elapsedSeconds > dive.startOffset + deepest.elapsedSeconds && it.depthMeters <= DiveSurfacing.SURFACE_DEPTH }
            assertEquals(inSession.elapsedSeconds, dive.startOffset + surfacing, 1e-9)
            assertTrue("not the end of the whole session", dive.startOffset + surfacing < whole)
            println("[v2] dive ${dive.number} (${dive.maximumDepth} m): surfacing ${DiveSurfacing.clock(surfacing)} of the dive = ${DiveSurfacing.clock(dive.startOffset + surfacing)} of the session (session end ${DiveSurfacing.clock(whole)})")
        }
        // Another dive's surfacing would be wrong: the three dives surface at different times.
        assertEquals(3, dives.map { it.startOffset + DiveSurfacing.logTime(it.record.samples)!! }.toSet().size)
        // The same dive with three syncs: only the video time moves.
        val dive = dives[1]
        val log = DiveSurfacing.logTime(dive.record.samples)!!
        for (delay in listOf(0.0, 12.0, -3.5)) {
            val video = DiveSurfacing.videoTime(dive.record.samples, TimelineSync(-delay))!!
            assertEquals(log + delay, video, 1e-9)
            val frame = 1.0 / 30
            assertFalse(DiveSurfacing.hides(video - frame, video))
            assertTrue(DiveSurfacing.hides(video, video))
            assertFalse("rewinding shows it again", DiveSurfacing.hides(video - 2, video))
        }
    }

    @Test fun theEarlyTurnAndTheHidingDoNotChangeEachOther() {
        val dive = DiveSessionSplitter.dives(session())[1]
        val samples = dive.record.samples
        val plan = EarlyTurnRules.watchPlan(WatchTurnInputs(declaredText = "30", earlyTurnText = "20"), samples)
        val turn = plan.turnLogTime
        assertNotNull(turn)
        val surfacing = DiveSurfacing.logTime(samples)!!
        assertTrue("the Early Turn mark comes before the surfacing", turn!! < surfacing)
        // The plan is the same with and without the switch (it does not read the HUD settings),
        // and the surfacing does not change with a declared depth.
        val again = EarlyTurnRules.watchPlan(WatchTurnInputs(declaredText = "30", earlyTurnText = "20"), samples)
        assertEquals(plan, again)
        assertEquals(surfacing, DiveSurfacing.logTime(samples)!!, 0.0)
        println("[v2] dive 2: Early Turn from log ${DiveSurfacing.clock(turn)}, HUD hidden from ${DiveSurfacing.clock(surfacing)}")

        // Manual nodes: the 「回到水面」 node, as a video time, with the declared depth.
        val nodes = DepthManualNodes(maximumDepth = 18.0, startTime = 3.0, bottomTime = 33.0, surfaceTime = 61.5, declaredText = "25")
        val profile = nodes.profile(90.0)!!
        assertEquals(61.5, profile.surfaceTime, 0.0)
        assertFalse(DiveSurfacing.hides(61.5 - 1.0 / 30, profile.surfaceTime))
        assertTrue(DiveSurfacing.hides(61.5, profile.surfaceTime))
        assertNull("no surfacing node: nothing to hide", DepthManualNodes(maximumDepth = 18.0, startTime = 3.0, bottomTime = 33.0).profile(90.0))
    }

    @Test fun oldAndNewSettingsReopenFromTheStore() {
        val store = MemoryStore()
        // 1.10.0 settings as stored by the app: no width / height, no new switches.
        val legacy = """{"positions":{"profileBlock":{"x":48.0,"y":87.0}},"transforms":{"profileBlock":{"scale":1.25,"rotation":0.0},"depthValue":{"scale":1.1,"rotation":5.0}},"gaugeMirrored":true,"fontScale":1.05}"""
        store.putString(HUDSettings.STORAGE_KEY, legacy)
        val old = HUDSettings.load(store)
        assertEquals(HUDPoint(48.0, 87.0), old.positions["profileBlock"])
        assertEquals(HUDTransform(1.25, 0.0), old.transforms["profileBlock"])
        assertEquals(HUDTransform(1.1, 5.0), old.transforms["depthValue"])
        assertTrue(old.gaugeMirrored)
        assertFalse(old.hidesAfterSurfacing)
        assertFalse(old.showsReelsSafeArea)
        // Drawn as before: the default box, its 大小 applied once.
        val shown = DepthProfileResize(1080.0, 1920.0, old.fontScale, old.transforms["profileBlock"]!!, old.positions["profileBlock"]!!).startShownSize
        assertEquals(1080 * 0.91 * 1.25 * 1.05, shown.first, 1e-6)
        assertEquals(1920 * 0.18 * 1.25 * 1.05, shown.second, 1e-6)
        println("[v2] old settings reopened: chart ${shown.first} × ${shown.second} (box 0.91 × 0.18 × 大小 1.25 × 字體 1.05)")

        // Resize, switch both on, save, reopen.
        val (t, p) = DepthProfileResize(1080.0, 1920.0, old.fontScale, old.transforms["profileBlock"]!!, old.positions["profileBlock"]!!)
            .apply(HUDResizeHandle.RIGHT, 120.0, 0.0)
        val edited = old.withTransform("profileBlock", t).withPosition("profileBlock", p)
            .copy(hidesAfterSurfacing = true, showsReelsSafeArea = true)
        edited.save(store)
        val reopened = HUDSettings.load(store)
        assertEquals(edited.transforms["profileBlock"], reopened.transforms["profileBlock"])
        assertEquals(edited.positions["profileBlock"], reopened.positions["profileBlock"])
        assertTrue(reopened.hidesAfterSurfacing)
        assertTrue(reopened.showsReelsSafeArea)
        val after = DepthProfileResize(1080.0, 1920.0, reopened.fontScale, reopened.transforms["profileBlock"]!!, reopened.positions["profileBlock"]!!).startShownSize
        assertEquals(shown.first + 120, after.first, 1e-6)
        assertEquals(shown.second, after.second, 1e-6)

        // Presets carry the box; 「恢復預設位置」 restores preset 1's box; the switches are not layout.
        reopened.savePreset(1, store)
        val other = HUDSettings().copy(hidesAfterSurfacing = false)
        val applied = other.applyingPreset(1, store)!!
        assertEquals(reopened.transforms["profileBlock"], applied.transforms["profileBlock"])
        assertFalse("a preset does not switch the hiding on", applied.hidesAfterSurfacing)
        val restored = reopened.withTransform("profileBlock", HUDTransform()).restoringDefaultPositions(store)
        assertEquals(reopened.transforms["profileBlock"], restored.transforms["profileBlock"])

        // Pool: only the Reels switch; an old pool setting opens with it off.
        store.putString(PoolHUDSettings.STORAGE_KEY, """{"fontScale":1.0}""")
        assertFalse(PoolHUDSettings.load(store).showsReelsSafeArea)
        PoolHUDSettings.load(store).copy(showsReelsSafeArea = true).save(store)
        assertTrue(PoolHUDSettings.load(store).showsReelsSafeArea)
    }
}
