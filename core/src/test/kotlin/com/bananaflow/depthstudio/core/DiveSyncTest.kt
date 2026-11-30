package com.bananaflow.depthstudio.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Port of iOS AppTests/SmartSyncTests.swift (sync core). */
class DiveSyncTest {
    private fun sample(i: Int, t: Double, d: Double) = DiveSample(i, t, d, 28.0)

    private val fullDive: List<DiveSample>
        get() = (0..70).map { s ->
            val t = s.toDouble()
            val depth = when {
                t < 5 -> 0.0
                t < 35 -> (t - 5) / 30 * 30
                t <= 38 -> 30.0
                t < 65 -> 30 - (t - 38) / 27 * 30
                else -> 0.0
            }
            sample(s, t, depth)
        }

    @Test fun landmarksComeFromTheRecordedSamplesOnly() {
        val marks = DiveLogLandmarks.of(fullDive)!!
        assertEquals(30.0, marks.maximumDepth, 0.001)
        assertEquals(35.0, marks.firstMaximumTime, 0.0)
        assertEquals(38.0, marks.lastMaximumTime, 0.0)
        assertEquals(3.0, marks.holdDuration, 0.0)
        assertEquals(38.0, marks.maximumTime(MaximumDepthEvent.ASCENT_START), 0.0)
        assertEquals(5.0, marks.descentStartTime!!, 0.0)
        assertEquals(65.0, marks.surfaceTime!!, 0.0)
        val partial = DiveLogLandmarks.of(fullDive.filter { it.elapsedSeconds in 10.0..55.0 })!!
        assertNull(partial.descentStartTime)
        assertNull(partial.surfaceTime)
        assertNull(DiveLogLandmarks.of(listOf(sample(0, 0.0, 0.0))))
    }

    @Test fun smartSyncPutsTheMaximumAtTheMarkedVideoTime() {
        val samples = fullDive.filter { it.elapsedSeconds <= 34 || it.elapsedSeconds >= 36 } + sample(999, 35.0, 30.0)
        val marks = DiveLogLandmarks.of(samples)!!
        var state = DiveSyncState()
        assertEquals(DiveSyncMode.SMART, state.mode)
        state = state.set(SyncPoint.MAXIMUM, 42.3, marks)
        assertEquals(7.3, state.delay, 0.001)
        assertEquals(35.0, state.timelineSync.watchTime(42.3), 0.001)
        assertEquals(42.7, state.watchTime(50.0), 0.001)
        assertEquals("數據延後 7.3 秒顯示", DiveSyncState.describe(state.delay))
        assertEquals("−2.0 秒", DiveSyncState.signedSeconds(-2.0))
        state = state.withMaximumEvent(MaximumDepthEvent.ASCENT_START, marks)
        assertEquals(42.3 - 38, state.delay, 0.001)
        state = state.set(SyncPoint.MAXIMUM, null, marks)
        assertEquals(0.0, state.delay, 0.0)
    }

    @Test fun advancedSyncChecksTheExtraPoints() {
        val marks = DiveLogLandmarks.of(fullDive)!!
        val state = DiveSyncState(mode = DiveSyncMode.ADVANCED)
            .set(SyncPoint.MAXIMUM, 42.0, marks).set(SyncPoint.DESCENT_START, 13.0, marks).set(SyncPoint.SURFACE, 73.0, marks)
        assertEquals(7.0, state.delay, 0.0)
        val checks = state.checks(marks).associateBy { it.anchor }
        assertEquals(8.0, checks[SyncPoint.DESCENT_START]!!.difference!!, 0.0)
        assertEquals(1.0, checks[SyncPoint.DESCENT_START]!!.error!!, 0.0)
        assertEquals(SyncCheck.Level.GOOD, checks[SyncPoint.DESCENT_START]!!.level)
        assertEquals(SyncCheck.Level.GOOD, checks[SyncPoint.SURFACE]!!.level)
        assertEquals(0.0, checks[SyncPoint.MAXIMUM]!!.error!!, 0.0)
        assertEquals(SyncCheck.Level.ADJUST, SyncCheck.level(2.4))
        assertEquals(SyncCheck.Level.RECHECK, SyncCheck.level(-3.5))
        val partial = DiveLogLandmarks.of(fullDive.filter { it.elapsedSeconds in 10.0..55.0 })
        assertEquals(SyncCheck.Level.NO_DATA, state.checks(partial).first { it.anchor == SyncPoint.SURFACE }.level)
        val minimal = DiveSyncState(mode = DiveSyncMode.ADVANCED).set(SyncPoint.MAXIMUM, 42.0, marks)
        assertEquals(SyncCheck.Level.NOT_SET, minimal.checks(marks).first { it.anchor == SyncPoint.SURFACE }.level)
    }

    @Test fun timesMustBeInsideTheVideoAndInOrder() {
        var state = DiveSyncState()
        assertNotNull(state.problem(70.0, SyncPoint.MAXIMUM, 60.0))
        assertNull(state.problem(42.0, SyncPoint.MAXIMUM, 60.0))
        state = state.set(SyncPoint.MAXIMUM, 42.0, null)
        assertNotNull(state.problem(45.0, SyncPoint.DESCENT_START, 60.0))
        assertNull(state.problem(13.0, SyncPoint.DESCENT_START, 60.0))
        assertNotNull(state.problem(40.0, SyncPoint.SURFACE, 60.0))
        assertNull(state.problem(55.0, SyncPoint.SURFACE, 60.0))
    }

    @Test fun modesShareTheTimesAndManualChangesAreNotSilentlyReplaced() {
        val marks = DiveLogLandmarks.of(fullDive)!!
        var state = DiveSyncState().set(SyncPoint.MAXIMUM, 42.3, marks).select(DiveSyncMode.ADVANCED)
        assertEquals(42.3, state.videoMaximum!!, 0.0)
        state = state.select(DiveSyncMode.MANUAL)
        assertEquals(7.3, state.delay, 0.001)
        assertEquals(0.0, state.residual(marks)!!, 0.0)
        state = state.nudge(0.1).nudge(0.1)
        assertEquals(7.5, state.delay, 0.001)
        assertEquals(-0.2, state.residual(marks)!!, 0.001)
        state = state.select(DiveSyncMode.SMART)
        assertEquals(7.5, state.delay, 0.001)
        assertEquals(7.3, state.pendingCalculation(marks)!!, 0.001)
        state = state.applyCalculation(marks)!!
        assertEquals(7.3, state.delay, 0.001)
        assertNull(state.pendingCalculation(marks))

        var manual = DiveSyncState(mode = DiveSyncMode.MANUAL).set(SyncPoint.MAXIMUM, 10.0, marks)
        assertEquals(0.0, manual.delay, 0.0)
        manual = manual.withDelay(DiveSyncState.parseDelay("+250")!!)
        assertEquals(250.0, manual.delay, 0.0)
        assertEquals(-2.5, DiveSyncState.parseDelay("−2.5秒")!!, 0.0)
        assertEquals(-2.0, DiveSyncState.parseDelay("－２")!!, 0.0)
        assertNull(DiveSyncState.parseDelay("abc"))
        assertNull(DiveSyncState.parseDelay("99999"))
        manual = manual.set(SyncPoint.POINT, 20.0, marks)
        assertNull(manual.applyPoint())
        manual = manual.withPointWatchTime(12.5).applyPoint()!!
        assertEquals(7.5, manual.delay, 0.001)
        manual = manual.reset()
        assertEquals(DiveSyncMode.MANUAL, manual.mode)
        assertNull(manual.videoMaximum)
        assertEquals(0.0, manual.delay, 0.0)
    }
}
