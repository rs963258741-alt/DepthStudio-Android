package com.bananaflow.depthstudio.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Port of iOS AppTests/PoolTimelineTests.swift. */
class PoolTimelineTest {
    private fun expectError(session: PoolSession, expected: PoolTimelineError) {
        try {
            PoolTimeline(session)
            fail("expected $expected")
        } catch (e: PoolTimelineError) {
            assertEquals(expected, e)
        }
    }

    @Test fun demoTotalsMatchTheDesignExample() {
        val timeline = PoolTimeline(PoolSession.demo)
        assertEquals(150.0, timeline.finalDistance, 0.0)
        assertEquals(148.0, timeline.totalTime, 1e-9)
        assertEquals(150.0 / 148.0, timeline.averageSpeed, 1e-9)
        assertEquals("1.01", PoolFormat.speed(timeline.averageSpeed))
        assertEquals(3, timeline.totalLaps)
        assertEquals(listOf("1.04", "1.00", "1.00"), timeline.segments.map { PoolFormat.speed(it.speed) })
    }

    @Test fun distanceAtEveryMarkedPointIsExact() {
        val timeline = PoolTimeline(PoolSession.demo)
        for (point in timeline.points) assertEquals(point.distance, timeline.distance(point.time), 0.01)
    }

    @Test fun distanceIsContinuousAndNeverGoesBackwards() {
        val timeline = PoolTimeline(PoolSession.demo)
        var previous = 0.0
        for (step in 0..3200) {
            val distance = timeline.distance(step * 0.05)
            assertTrue(distance >= previous - 1e-9)
            assertTrue("jump at ${step * 0.05}", distance - previous < 0.2)
            previous = distance
        }
        assertEquals(150.0, previous, 1e-9)
    }

    @Test fun simulatedSpeedVariesWithinPointThreeMetresPerSecond() {
        val timeline = PoolTimeline(PoolSession.demo)
        assertEquals(0, timeline.aiSegmentCount)
        for (segment in timeline.segments) {
            val speeds = timeline.steps
                .filter { it.startTime >= segment.startTime - 1e-9 && it.endTime <= segment.endTime + 1e-9 }
                .map { it.speed }
            assertFalse(speeds.isEmpty())
            val deviations = speeds.map { abs(it - segment.speed) }
            assertTrue(deviations.max() <= 0.3)
            assertTrue("speed should not stay fixed", deviations.max() >= 0.05)
            assertTrue("shown speed should change", speeds.map(PoolFormat::speed).toSet().size > 8)
            assertTrue(speeds.all { it > 0 })
        }
    }

    @Test fun readingsBeforeStartAndAfterFinish() {
        val timeline = PoolTimeline(PoolSession.demo)
        val before = timeline.reading(1.0)
        assertEquals(PoolReading.Phase.BEFORE_START, before.phase)
        assertEquals(0.0, before.distance, 0.0)
        assertEquals(0.0, before.speed, 0.0)
        assertEquals("01 / 03", PoolFormat.lap(before))
        val after = timeline.reading(200.0)
        assertEquals(PoolReading.Phase.FINISHED, after.phase)
        assertEquals(150.0, after.distance, 0.0)
        assertEquals(148.0, after.elapsedSeconds, 1e-9)
        assertEquals("03 / 03", PoolFormat.lap(after))
    }

    @Test fun lapCounting() {
        val timeline = PoolTimeline(PoolSession.demo)
        assertEquals(1, timeline.reading(30.0).lap)
        assertEquals(2, timeline.reading(75.0).lap)
        assertEquals(3, timeline.reading(149.9).lap)
    }

    @Test fun customFinalDistanceAndTwentyFiveMetrePool() {
        var session = PoolSession.create(50.0, 150.0)
        session = session.withFinalDistance(137.5)
        assertEquals(listOf(0.0, 50.0, 100.0, 137.5), session.nodes.map { it.distance })
        assertEquals(PoolNodeKind.FINISH, session.nodes.last().kind)
        session = session.withPoolLength(25.0)
        assertEquals(listOf(0.0, 25.0, 50.0, 75.0, 100.0, 125.0, 137.5), session.nodes.map { it.distance })
        for ((index, node) in session.nodes.withIndex()) session = session.withTime(index * 25.0, node.id)
        val timeline = PoolTimeline(session)
        assertEquals(6, timeline.totalLaps)
        assertEquals(137.5, timeline.distance(1000.0), 0.0)
    }

    @Test fun checkpointsAndValidation() {
        var session = PoolSession.create(50.0, 100.0)
        expectError(session, PoolTimelineError.MissingStart)
        session = session.addingCheckpoint(25.0)!!
        assertNull("duplicate distance", session.addingCheckpoint(25.0))
        assertNull("at the finish", session.addingCheckpoint(100.0))
        val ids = session.nodes.map { it.id } // 0, 25, 50, 100
        session = session.withTime(2.0, ids[0]).withTime(30.0, ids[2]).withTime(20.0, ids[1])
        expectError(session, PoolTimelineError.MissingFinish)
        session = session.withTime(10.0, ids[3])
        expectError(session, PoolTimelineError.TimeNotIncreasing(100.0))
        session = session.withTime(60.0, ids[3])
        assertNotNull(PoolTimeline(session))
    }

    @Test fun aiMotionShapesTheSpeedButKeepsSegmentDistances() {
        val times = (0..800).map { it * 0.2 }
        val motion = PoolMotionSignal(times, times.map { 1 + 0.5 * sin(it * 2) }, 0.8)
        val timeline = PoolTimeline(PoolSession.demo, motion)
        assertEquals(3, timeline.aiSegmentCount)
        for (point in timeline.points) assertEquals(point.distance, timeline.distance(point.time), 0.01)
        val fast = timeline.reading(6 * PI + PI / 4).speed
        val slow = timeline.reading(6 * PI + 3 * PI / 4).speed
        assertTrue(fast > slow + 0.3)
    }

    @Test fun aiMotionOnlyCoveringPartOfTheSwimFallsBackPerSegment() {
        val times = (0..275).map { it * 0.2 }
        val motion = PoolMotionSignal(times, times.map { 1 + 0.3 * sin(it) }, 0.5)
        val timeline = PoolTimeline(PoolSession.demo, motion)
        assertEquals(listOf(PoolSpeedSource.AI, PoolSpeedSource.SIMULATED, PoolSpeedSource.SIMULATED), timeline.segmentSources)
    }

    @Test fun timeParsing() {
        assertEquals(100.5, PoolFormat.parseTime("01:40.5")!!, 1e-9)
        assertEquals(100.0, PoolFormat.parseTime("100")!!, 1e-9)
        assertEquals(3750.0, PoolFormat.parseTime("1:02:30")!!, 1e-9)
        assertEquals(150.0, PoolFormat.parseTime("2：30")!!, 1e-9)
        assertEquals(150.0, PoolFormat.parseTime("２：３０")!!, 1e-9)
        assertNull(PoolFormat.parseTime("abc"))
        assertNull(PoolFormat.parseTime(""))
        assertEquals("01:40.5", PoolFormat.preciseClock(100.5))
        // A three-part time past the video's end is read as m:s.fraction (00:12:30 → 12.3 s).
        assertEquals(12.3, PoolFormat.parseTime("00:12:30", videoDuration = 60.0)!!, 1e-9)
    }
}
