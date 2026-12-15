package com.bananaflow.depthstudio.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** Port of the iOS session-splitting, FIT and settings tests (Version17Tests, SmartSyncTests). */
class DiveLogTest {
    private fun session(dives: List<Pair<Double, Int>>, surfaceNoise: Double = 0.1): DiveRecord {
        val samples = ArrayList<DiveSample>()
        var time = 0.0
        fun add(depth: Double) {
            samples.add(DiveSample(samples.size, time, depth, 26.0))
            time += 1
        }
        for ((depth, length) in dives) {
            for (i in 0 until 20) add(if (i % 2 == 0) surfaceNoise else 0.0)
            for (second in 0..length) add(depth * sin(PI * second / length))
        }
        repeat(20) { add(0.0) }
        return DiveRecord("Garmin", "Descent", "1", "2026-11-29T08:00:00.000Z", time, dives.firstOrNull()?.first, null, samples)
    }

    @Test fun aSessionIsSplitIntoSingleDivesWithTheirOwnMaximum() {
        val dives = DiveSessionSplitter.dives(session(listOf(11.7 to 40, 24.5 to 70, 18.0 to 60)))
        assertEquals(3, dives.size)
        assertEquals(listOf(1, 2, 3), dives.map { it.number })
        assertEquals(listOf(11.7, 24.5, 18.0), dives.map { (it.maximumDepth * 10).roundedAway() / 10 })
        assertEquals("the deepest dive first", 1, DiveSessionSplitter.defaultIndex(dives))
        for (dive in dives) {
            val samples = dive.record.samples
            assertEquals(0.0, samples.first().elapsedSeconds, 0.0)
            assertTrue(samples.first().depthMeters < DiveSessionSplitter.SURFACE_DEPTH)
            assertTrue(samples.last().depthMeters < DiveSessionSplitter.SURFACE_DEPTH)
            assertEquals(samples.indices.toList(), samples.map { it.id })
            assertEquals(samples.last().elapsedSeconds, dive.record.durationSeconds!!, 0.0)
            assertNotNull(DiveLogLandmarks.of(samples))
        }
        assertEquals("2026-11-29T08:01:21.000Z", dives[1].record.dateTime)
        assertTrue(DiveSessionSplitter.title(dives[1]).startsWith("第 2 潛・最大 24.5 m・01:1"))
    }

    @Test fun realGarminApneaSessionIsSplitIntoItsTenDives() {
        val bytes = javaClass.classLoader.getResourceAsStream("garmin-apnea-session.fit")!!.readBytes()
        val record = GarminFitParser().parse(bytes)
        assertEquals(5139, record.samples.size)
        assertEquals(5138.0, record.durationSeconds!!, 0.5)
        assertEquals("the deepest summary, not the first", 35.956, record.maximumDepthMeters!!, 0.01)
        assertNotNull(record.samples.first().temperatureCelsius)

        val dives = DiveSessionSplitter.dives(record)
        val garminMaxima = listOf(11.718, 3.419, 6.521, 23.469, 5.64, 35.814, 8.076, 7.26, 9.186, 35.956)
        val garminTimes = listOf(62.9, 11.0, 16.0, 77.0, 13.0, 90.0, 22.0, 18.0, 29.0, 82.0)
        assertEquals(10, dives.size)
        for ((index, dive) in dives.withIndex()) {
            assertEquals("dive ${dive.number} maximum", garminMaxima[index], dive.maximumDepth, 0.1)
            assertEquals("dive ${dive.number} time", garminTimes[index], dive.duration, 5.0)
            assertTrue(dive.record.samples.last().depthMeters < DiveSessionSplitter.SURFACE_DEPTH)
            assertNotNull(DiveLogLandmarks.of(dive.record.samples))
            if (index > 0) assertTrue(dive.record.samples.first().depthMeters < DiveSessionSplitter.SURFACE_DEPTH)
        }
        assertEquals(10, dives[DiveSessionSplitter.defaultIndex(dives)].number)
        assertEquals(2.337, dives.first().record.samples.first().depthMeters, 0.001)
    }

    @Test fun singleDivesAndSurfaceNoiseAreNotSplit() {
        assertTrue(DiveSessionSplitter.dives(session(listOf(12.0 to 40))).isEmpty())
        assertTrue(DiveSessionSplitter.dives(session(listOf(1.5 to 6, 14.0 to 50), surfaceNoise = 1.0)).isEmpty())
    }

    @Test fun uddfParsesAtmosWaypoints() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <uddf version="3.2.1">
              <diver><owner><equipment><divecomputer id="dc"><name>ATMOS Mission One</name>
                <manufacturer><name>ATMOS</name></manufacturer><serialnumber>X1</serialnumber></divecomputer></equipment></owner></diver>
              <profiledata><repetitiongroup><dive id="d1">
                <informationbeforedive><datetime>2026-01-01T10:00:00</datetime></informationbeforedive>
                <samples>
                  <waypoint><divetime>0</divetime><depth>0.0</depth><temperature>300.15</temperature></waypoint>
                  <waypoint><divetime>10</divetime><depth>12.5</depth><temperature>299.15</temperature></waypoint>
                  <waypoint><divetime>20</divetime><depth>0.2</depth></waypoint>
                </samples>
                <informationafterdive><greatestdepth>12.5</greatestdepth><diveduration>20</diveduration></informationafterdive>
              </dive></repetitiongroup></profiledata>
            </uddf>
        """.trimIndent()
        val record = AtmosUddfParser().parse(xml.toByteArray())
        assertEquals(3, record.samples.size)
        assertEquals(12.5, record.maximumDepthMeters!!, 0.0)
        assertEquals(20.0, record.durationSeconds!!, 0.0)
        assertEquals("ATMOS", record.manufacturer)
        assertEquals("ATMOS Mission One", record.computerModel)
        assertEquals(27.0, record.samples[0].temperatureCelsius!!, 1e-9)
        assertNull(record.samples[2].temperatureCelsius)
        val reading = DiveDataInterpolator(record.samples).reading(5.0)!!
        assertEquals(6.25, reading.depthMeters, 1e-9)
        // 1.8: the sample speeds (1.25 and the turn's ~0.01) interpolated, not the segment's average.
        assertEquals((1.25 + (1.25 - 1.23) / 2) / 2, reading.verticalSpeedMetersPerSecond!!, 1e-9)
        assertNull(DiveDataInterpolator(record.samples).reading(25.0))
    }

    @Test fun removedAndMergedFieldsAreGoneAndOldSettingsStillLoad() {
        assertEquals(
            listOf("identityGroup", "depthValue", "elapsedValue", "tempValue", "speedValue", "profileBlock", "depthGauge"),
            DepthHUDItems.all.map { it.id },
        )
        val old = """{"positions":{"elapsedValue":{"x":40,"y":30},"elapsedLabel":{"x":40,"y":24},"hudBrand":{"x":10,"y":3},"maxDepth":{"x":80,"y":96}},"visibility":{"elapsedLabel":false,"maxDepth":true,"tempValue":false},"styles":{"tempLabel":{"shadow":0.5}}}"""
        val settings = HUDSettings.decode(old)!!.mergingDefaults()
        assertEquals(HUDPoint(40.0, 30.0), settings.positions["elapsedValue"])
        assertNull(settings.positions["elapsedLabel"])
        assertNull(settings.positions["hudBrand"])
        assertNull(settings.visibility["maxDepth"])
        assertEquals(false, settings.visibility["tempValue"])
        assertNull(settings.styles["tempLabel"])
        assertEquals(DepthHUDItems.all.map { it.id }.toSet(), settings.positions.keys)

        val pool = PoolHUDSettings.decode("""{"visibility":{"totalDistance":true,"footerBrand":true,"lapLabel":true}}""")!!.mergingDefaults()
        assertNull(pool.visibility["totalDistance"])
        assertEquals(PoolHUDItems.all.map { it.id }.toSet(), pool.visibility.keys)
    }

    @Test fun removedRocOptionFallsBackToChineseTaipei() {
        assertTrue(HUDCountryOption.all.none { it.id == "roc" })
        assertEquals("chinesetaipei", HUDSettings.decode("""{"country":"roc"}""")!!.mergingDefaults().country)
        assertEquals("chinesetaipei", PoolHUDSettings.decode("""{"country":"roc"}""")!!.mergingDefaults().country)
    }

    @Test fun presetsSaveAndRestore() {
        val store = MemoryStore()
        var settings = HUDSettings().withPosition("depthValue", HUDPoint(30.0, 40.0)).withLayout(opacity = 0.5)
        settings.savePreset(1, store)
        assertEquals(setOf(1), settings.savedPresetSlots(store))
        settings = HUDSettings()
        val applied = settings.applyingPreset(1, store)!!
        assertEquals(HUDPoint(30.0, 40.0), applied.positions["depthValue"])
        assertEquals(0.5, applied.opacity, 0.0)
        assertNull(settings.applyingPreset(2, store))
        val moved = HUDSettings().withPosition("depthValue", HUDPoint(70.0, 70.0)).restoringDefaultPositions(store)
        assertEquals(HUDPoint(30.0, 40.0), moved.positions["depthValue"])
        // Settings round-trip and pool falls back to the depth athlete name.
        HUDSettings(displayName = "Banana").save(store)
        assertEquals("Banana", HUDSettings.load(store).displayName)
        assertEquals("Banana", PoolHUDSettings.load(store).displayName)
    }

    @Test fun exportNamesNeverRepeat() {
        val store = MemoryStore()
        assertEquals("DJI_0001", ExportNaming.baseName("DJI_0001.MP4"))
        assertEquals("DJI_0001", ExportNaming.baseName("DJI_0001_DepthStudio_03.mp4"))
        assertEquals("DepthStudio", ExportNaming.baseName(null))
        assertEquals("a_b", ExportNaming.baseName("a/b.mov"))
        val first = ExportNaming.nextFileName("DJI_0001.MP4", store) { false }
        assertEquals("DJI_0001_DepthStudio.mp4", first)
        ExportNaming.recordExport(first, "DJI_0001.MP4", store)
        assertEquals("DJI_0001_DepthStudio_02.mp4", ExportNaming.nextFileName("DJI_0001.MP4", store) { false })
        assertEquals("DJI_0001_DepthStudio_03.mp4",
            ExportNaming.nextFileName("DJI_0001.MP4", store) { it == "DJI_0001_DepthStudio_02.mp4" })
    }

    @Test fun exportSizingFollowsTheSource() {
        assertEquals(PixelSize(3840, 2160), ExportSizing.renderSize(16.0 / 9, 3840, 2160))
        assertEquals(PixelSize(2160, 3840), ExportSizing.renderSize(9.0 / 16, 3840, 2160))
        assertEquals(PixelSize(1080, 1920), ExportSizing.renderSize(9.0 / 16, 1920, 1080))
        assertEquals(PixelSize(2880, 2880), ExportSizing.renderSize(1.0, 3840, 2160))
        assertEquals("4K", ExportSizing.qualityLabel(PixelSize(2160, 3840)))
        assertEquals("1080P", ExportSizing.qualityLabel(PixelSize(1080, 1920)))
        val snapped = HUDSnapping.snap(50.5, 30.0, 0.0, listOf(HUDPoint(20.0, 30.4)), 360.0, 640.0)
        assertEquals(HUDPoint(50.0, 30.4), snapped)
    }
}
