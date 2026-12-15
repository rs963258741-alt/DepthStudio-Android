package com.bananaflow.depthstudio.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Port of iOS Version18Tests / EarlyTurnTests (logic parts): speed, temperature, manual nodes, averages, Early Turn. */
class Version18Test {
    private fun s(i: Int, t: Double, d: Double, v: Double? = null, temp: Double? = null) = DiveSample(i, t, d, temp, v)

    private fun speedTexts(v0: Double, v1: Double): List<String> {
        val interpolator = DiveDataInterpolator(listOf(s(0, 10.0, 5.0, v0), s(1, 14.0, 8.0, v1)))
        return listOf(0.0, 0.25, 0.5, 0.75, 1.0).map { HUDSpeedFormat.text(interpolator.reading(10 + 4 * it)!!.verticalSpeedMetersPerSecond) }
    }

    @Test fun speedChangesStepByStepAndIsNeverNegative() {
        assertEquals(listOf("0.6 m/s", "0.7 m/s", "0.8 m/s", "0.9 m/s", "1.0 m/s"), speedTexts(0.6, 1.0))
        assertEquals(listOf("1.0 m/s", "0.9 m/s", "0.8 m/s", "0.7 m/s", "0.6 m/s"), speedTexts(-1.0, -0.6))
        assertEquals(setOf("1.1 m/s"), speedTexts(1.12, 1.15).toSet())
        assertEquals("1.2 m/s", HUDSpeedFormat.text(1.20))
        assertEquals("0.7 m/s", HUDSpeedFormat.text(0.7))
        assertEquals("0.0 m/s", HUDSpeedFormat.text(-0.0))
        assertEquals("0.0 m/s", HUDSpeedFormat.text(-0.04))
        assertEquals("0.0 m/s", HUDSpeedFormat.text(null))
        assertEquals("0.0 m/s", HUDSpeedFormat.text(Double.NaN))
    }

    @Test fun derivedSpeedFromDepths() {
        val times = listOf(0.0, 1.0, 2.5, 4.0, 6.0, 7.5, 9.0, 10.0, 11.0, 13.0, 15.0, 16.5, 18.0, 20.0)
        val interpolator = DiveDataInterpolator(times.mapIndexed { i, t -> s(i, t, 10 - abs(10 - t)) })
        var t = 0.5
        while (t <= 9) { assertEquals("descent $t", 1.0, interpolator.reading(t)!!.verticalSpeedMetersPerSecond!!, 1e-9); t += 0.5 }
        t = 11.0
        while (t <= 19.5) {
            assertEquals("ascent $t", -1.0, interpolator.reading(t)!!.verticalSpeedMetersPerSecond!!, 1e-9)
            assertEquals("1.0 m/s", HUDSpeedFormat.text(interpolator.reading(t)!!.verticalSpeedMetersPerSecond))
            t += 0.5
        }
        assertEquals(0.0, interpolator.reading(10.0)!!.verticalSpeedMetersPerSecond!!, 1e-9)
        val parabolaTimes = listOf(0.0, 0.7, 2.0, 2.6, 4.0, 5.5, 6.0, 7.2, 8.0, 9.9, 10.3, 12.0)
        val smooth = DiveDataInterpolator(parabolaTimes.mapIndexed { i, x -> s(i, x, 25 - 0.25 * (x - 6) * (x - 6)) })
        for (i in 1 until parabolaTimes.size - 1) assertEquals(-0.5 * (parabolaTimes[i] - 6), smooth.sampleSpeeds[i], 1e-9)
        assertEquals(0.0, smooth.reading(6.0)!!.verticalSpeedMetersPerSecond!!, 1e-9)
        val merged = DiveDataInterpolator(listOf(s(0, 0.0, 0.0), s(1, 1.0, 1.0), s(2, 1.0, 1.2), s(3, 2.0, 2.0)))
        assertEquals(3, merged.samples.size)
        assertEquals(1.2, merged.reading(1.0)!!.depthMeters, 1e-9)
        assertTrue(merged.sampleSpeeds.all { it.isFinite() })
        val gapped = DiveDataInterpolator(listOf(s(0, 0.0, 0.0), s(1, 1.0, 1.0), s(2, 31.0, 7.0), s(3, 32.0, 8.0)))
        assertEquals(0.2, gapped.reading(15.0)!!.verticalSpeedMetersPerSecond!!, 1e-9)
        assertEquals(1.0, gapped.sampleSpeeds[1], 1e-9)
    }

    @Test fun temperatureUnitsAreConvertedOnce() {
        assertEquals(25.0, WaterTemperature.celsius(298.15, "K")!!, 1e-9)
        assertEquals(25.0, WaterTemperature.celsius(77.0, "°F")!!, 1e-9)
        assertEquals(25.0, WaterTemperature.celsius(77.0, "F")!!, 1e-9)
        assertEquals(25.0, WaterTemperature.celsius(25.0, "°C")!!, 1e-9)
        assertEquals(25.0, WaterTemperature.celsius(25.0, null)!!, 1e-9)
        assertNull(WaterTemperature.celsius(298.15, "C"))
        assertNull(WaterTemperature.celsius(Double.NaN, "C"))
        val uddf = """<?xml version="1.0" encoding="UTF-8"?>
            <uddf version="3.2.1"><profiledata><repetitiongroup><dive><samples>
            <waypoint><divetime>0</divetime><depth>0</depth><temperature>298.15</temperature></waypoint>
            <waypoint><divetime>10</divetime><depth>10</depth><temperature>297.15</temperature></waypoint>
            <waypoint><divetime>20</divetime><depth>0</depth></waypoint>
            </samples></dive></repetitiongroup></profiledata></uddf>"""
        val temps = AtmosUddfParser().parse(uddf.toByteArray()).samples.map { it.temperatureCelsius }
        assertEquals(25.0, temps[0]!!, 1e-9)
        assertEquals(24.0, temps[1]!!, 1e-9)
        assertNull(temps[2])
    }

    @Test fun garminTemperatureMatchesTheFile() {
        val bytes = javaClass.classLoader.getResourceAsStream("garmin-apnea-session.fit")!!.readBytes()
        val record = GarminFitParser().parse(bytes)
        for (dive in DiveSessionSplitter.dives(record).filter { it.maximumDepth > 20 }) {
            val samples = dive.record.samples
            val interpolator = DiveDataInterpolator(samples)
            for (sample in samples) {
                assertEquals(sample.temperatureCelsius!!, interpolator.reading(sample.elapsedSeconds)!!.temperatureCelsius!!, 1e-9)
            }
        }
    }

    private fun nodes(d: Double?, t0: Double?, t1: Double?, t2: Double?, declared: String = "") = DepthManualNodes(d, t0, t1, t2, declared)

    @Test fun manualNodesThirtyMetreExample() {
        val example = nodes(30.0, 10.0, 30.0, 55.0)
        assertEquals(emptyList<DepthManualNodes.Problem>(), example.problems(60.0))
        val profile = example.profile(60.0)!!
        val speeds = profile.averageSpeeds
        assertEquals("1.5 m/s", DiveAverageSpeeds.text(speeds.descent))
        assertEquals("1.2 m/s", DiveAverageSpeeds.text(speeds.ascent))
        assertEquals("1.3 m/s", DiveAverageSpeeds.text(speeds.overall))
        assertEquals(60.0 / 45, speeds.overall!!, 1e-12)
        val interpolator = DiveDataInterpolator(profile.record.samples)
        fun reading(video: Double) = interpolator.reading(profile.sync.watchTime(video))
        assertEquals(0.0, reading(10.0)!!.depthMeters, 1e-9)
        assertEquals(30.0, reading(30.0)!!.depthMeters, 1e-9)
        assertEquals(0.0, reading(55.0)!!.depthMeters, 1e-9)
        assertNull(reading(9.9))
        assertNull(reading(55.1))
        assertEquals("0.0 m/s", HUDSpeedFormat.text(reading(30.0)!!.verticalSpeedMetersPerSecond))
        assertEquals(10.0, reading(20.0)!!.elapsedSeconds, 1e-9)
        assertEquals(30.0, profile.record.maximumDepthMeters!!, 0.0)
        assertTrue(profile.record.samples.all { it.temperatureCelsius == null })
        var last = ""
        var changes = 0
        for (step in 1 until 200) {
            val t = 10 + step * 0.1
            val v = profile.speed(t)!!
            if (t < 30) assertTrue("descent $t: $v", v in (1.35 - 1e-9)..(1.65 + 1e-9))
            if (t > 30) assertTrue("ascent $t: $v", v in (-1.32 - 1e-9)..(-1.08 + 1e-9))
            val text = HUDSpeedFormat.text(reading(t)?.verticalSpeedMetersPerSecond)
            if (text != last) { changes++; last = text }
        }
        assertTrue(changes > 4)
        val moved = nodes(30.0, 10.0, 35.0, 55.0).profile(60.0)!!
        assertEquals("1.2 m/s", DiveAverageSpeeds.text(moved.averageSpeeds.descent))
        assertEquals("1.5 m/s", DiveAverageSpeeds.text(moved.averageSpeeds.ascent))
        assertEquals("1.3 m/s", DiveAverageSpeeds.text(moved.averageSpeeds.overall))
        assertEquals(30.0, DiveDataInterpolator(moved.record.samples).reading(moved.sync.watchTime(35.0))!!.depthMeters, 1e-9)
    }

    @Test fun manualNodesRefuseInvalidValues() {
        fun fields(n: DepthManualNodes, duration: Double? = 60.0) = n.problems(duration).map { it.field }.toSet()
        assertEquals(setOf(DepthManualNodes.Field.MAXIMUM_DEPTH), fields(nodes(null, 10.0, 30.0, 55.0)))
        assertEquals(setOf(DepthManualNodes.Field.MAXIMUM_DEPTH), fields(nodes(0.0, 10.0, 30.0, 55.0)))
        assertEquals(setOf(DepthManualNodes.Field.MAXIMUM_DEPTH), fields(nodes(-5.0, 10.0, 30.0, 55.0)))
        assertEquals(setOf(DepthManualNodes.Field.MAXIMUM_DEPTH), fields(nodes(Double.NaN, 10.0, 30.0, 55.0)))
        assertEquals(setOf(DepthManualNodes.Field.START), fields(nodes(30.0, null, 30.0, 55.0)))
        assertEquals(setOf(DepthManualNodes.Field.BOTTOM), fields(nodes(30.0, 30.0, 30.0, 55.0)))
        assertEquals(setOf(DepthManualNodes.Field.BOTTOM), fields(nodes(30.0, 35.0, 30.0, 55.0)))
        assertEquals(setOf(DepthManualNodes.Field.SURFACE), fields(nodes(30.0, 10.0, 30.0, 30.0)))
        assertEquals(setOf(DepthManualNodes.Field.SURFACE), fields(nodes(30.0, 10.0, 30.0, 61.0)))
        assertEquals(setOf(DepthManualNodes.Field.START), fields(nodes(30.0, -1.0, 30.0, 55.0)))
        assertEquals(emptySet<DepthManualNodes.Field>(), fields(nodes(30.0, 0.0, 30.0, 60.0)))
        assertNull(nodes(30.0, 10.0, 30.0, 61.0).profile(60.0))
        assertNotNull(nodes(30.0, 10.0, 30.0, 61.0).profile(null))
    }

    @Test fun averageSpeedsFromAWatchLog() {
        val times = listOf(0.0, 4.0, 8.0, 12.0, 16.0, 20.0, 24.0, 28.0, 32.0, 36.0, 40.0)
        val depths = listOf(0.0, 5.0, 10.0, 15.0, 20.0, 20.0, 15.0, 10.0, 5.0, 2.0, 0.0)
        val samples = times.indices.map { s(it, times[it], depths[it]) }
        val speeds = DiveAverageSpeeds.of(DiveLogLandmarks.of(samples))
        assertEquals(20.0 / 16, speeds.descent!!, 1e-12)
        assertEquals(20.0 / 24, speeds.ascent!!, 1e-12)
        assertEquals(1.0, speeds.overall!!, 1e-12)
        val partial = DiveAverageSpeeds.of(DiveLogLandmarks.of(samples.drop(2)))
        assertEquals("—", DiveAverageSpeeds.text(partial.descent))
        assertEquals("—", DiveAverageSpeeds.text(partial.overall))
        assertNotEquals("—", DiveAverageSpeeds.text(partial.ascent))
        assertEquals("1.3 m/s", DiveAverageSpeeds.text(1.25))
    }

    // Early Turn

    private val watchSamples: List<DiveSample> = (0..84).map { i ->
        val t = i * 0.5
        val depth = if (t <= 20) t else if (t <= 22) 20.0 else maxOf(0.0, 20 - (t - 22))
        s(i, t, depth, temp = 28.0)
    }

    private fun watchPlan(declared: String, earlyTurn: String) = EarlyTurnRules.watchPlan(WatchTurnInputs(declared, earlyTurn), watchSamples)

    @Test fun watchDeclaredAndEarlyTurn() {
        val plan = watchPlan("30", "20")
        assertEquals(30.0, plan.declaredDepth!!, 0.0)
        assertEquals(20.0, plan.turnDepth!!, 0.0)
        assertEquals(20.0, plan.turnLogTime!!, 1e-9)
        assertTrue(plan.messages.toString(), plan.messages.isEmpty())
        val interpolator = DiveDataInterpolator(watchSamples)
        assertFalse(plan.showsTurn(interpolator.reading(12.0)))
        assertTrue(plan.showsTurn(interpolator.reading(20.0)))
        assertTrue(plan.showsTurn(interpolator.reading(34.0)))
        assertFalse(plan.showsTurn(null))
        assertEquals(EarlyTurnPlan.NONE, watchPlan("", ""))
        assertNull(watchPlan("30", "").turnDepth)
        assertNull(watchPlan("", "20").declaredDepth)
        assertEquals(20.0, watchPlan("", "20").turnDepth!!, 0.0)
    }

    @Test fun manualDeclaredJudgement() {
        for ((depth, shows) in listOf(20.0 to true, 29.9 to true, 30.0 to false, 32.0 to false)) {
            val n = nodes(depth, 10.0, 30.0, 55.0, "30")
            val profile = n.profile(60.0)!!
            val plan = EarlyTurnRules.manualPlan(DepthEntry.of(n.declaredText), profile)
            assertEquals(30.0, plan.declaredDepth!!, 0.0)
            assertEquals("$depth", shows, plan.turnDepth != null)
            if (shows) {
                assertEquals(depth, plan.turnDepth!!, 0.0)
                assertEquals(20.0, plan.turnLogTime!!, 1e-9)
            }
        }
        assertEquals(EarlyTurnPlan.NONE, EarlyTurnRules.manualPlan(DepthEntry.of(""), nodes(20.0, 10.0, 30.0, 55.0).profile(60.0)))
        assertNull(EarlyTurnRules.manualPlan(DepthEntry.Depth(30.0), null).turnDepth)
    }

    @Test fun invalidAndUnreachedValues() {
        assertEquals(DepthEntry.Empty, DepthEntry.of(""))
        assertEquals(DepthEntry.Empty, DepthEntry.of("   "))
        assertEquals(DepthEntry.Depth(20.0), DepthEntry.of("20"))
        assertEquals(DepthEntry.Depth(29.9), DepthEntry.of("29.9"))
        assertEquals(DepthEntry.Depth(20.5), DepthEntry.of("20,5"))
        assertEquals(DepthEntry.Depth(20.0), DepthEntry.of("２０"))
        assertEquals(DepthEntry.Depth(20.0), DepthEntry.of("20 m"))
        for (bad in listOf("0", "-3", "abc", "nan", "inf", "1e999", "2..0")) assertEquals(bad, DepthEntry.Invalid, DepthEntry.of(bad))
        val badTurn = watchPlan("30", "0")
        assertNull(badTurn.turnDepth)
        assertTrue(badTurn.messages.any { "請修正" in it })
        val badDeclared = watchPlan("-5", "15")
        assertNull(badDeclared.declaredDepth)
        assertEquals(15.0, badDeclared.turnDepth!!, 0.0)
        val notLess = watchPlan("20", "20")
        assertNull(notLess.turnDepth)
        assertTrue(notLess.messages.any { "應小於宣告深度" in it })
        val unreached = watchPlan("30", "25")
        assertNull(unreached.turnDepth)
        assertTrue(unreached.messages.any { "本潛次未達設定深度" in it })
        val deeper = watchPlan("30", "15")
        assertEquals(15.0, deeper.turnLogTime!!, 1e-9)
        assertTrue(deeper.messages.any { "繼續下潛" in it })
        assertEquals(12.25, watchPlan("", "12.25").turnLogTime!!, 1e-9)
        assertEquals("20 m", EarlyTurnRules.depthText(20.0))
        assertEquals("29.9 m", EarlyTurnRules.depthText(29.9))
        assertEquals("29.95 m", EarlyTurnRules.depthText(29.95))
    }
}
