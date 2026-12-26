package com.bananaflow.depthstudio.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Port of iOS Version19Tests (logic parts) for the 2026-12-24 V2 brief: the depth chart's own
 * width and height, 「出水後隱藏所有數據」 and the Reels safe area. "[v2]" lines are report data.
 */
class V2BriefTest {
    private fun s(i: Int, t: Double, d: Double) = DiveSample(i, t, d, null)

    // MARK: 01

    @Test fun briefExampleEdgesThenCornerAndSaveReload() {
        val fw = 600.0
        val fh = 1000.0
        var settings = HUDSettings(fontScale = 1.0)
            .withTransform("profileBlock", HUDTransform(1.0, 0.0, width = 300.0 / 600, height = 180.0 / 1000))
            .withPosition("profileBlock", HUDPoint(50.0, 50.0))
        fun resize(x: HUDSettings) = DepthProfileResize(fw, fh, x.fontScale, x.transforms["profileBlock"]!!, x.positions["profileBlock"]!!)
        fun shown(x: HUDSettings) = resize(x).startShownSize
        fun drag(handle: HUDResizeHandle, tx: Double, ty: Double) {
            val (t, p) = resize(settings).apply(handle, tx, ty)
            settings = settings.withTransform("profileBlock", t).withPosition("profileBlock", p)
        }
        fun left(x: HUDSettings) = fw * x.positions["profileBlock"]!!.x / 100 - shown(x).first / 2
        fun bottom(x: HUDSettings) = fh * x.positions["profileBlock"]!!.y / 100 + shown(x).second / 2

        assertEquals(300.0, shown(settings).first, 1e-6)
        assertEquals(180.0, shown(settings).second, 1e-6)
        val l = left(settings)
        val b = bottom(settings)
        drag(HUDResizeHandle.RIGHT, 150.0, 0.0)
        assertEquals(450.0, shown(settings).first, 1e-6)
        assertEquals(180.0, shown(settings).second, 1e-6)
        assertEquals("the left edge stays", l, left(settings), 1e-6)
        drag(HUDResizeHandle.TOP, 0.0, 80.0)
        assertEquals(450.0, shown(settings).first, 1e-6)
        assertEquals(100.0, shown(settings).second, 1e-6)
        assertEquals("the bottom edge stays", b, bottom(settings), 1e-6)
        drag(HUDResizeHandle.BOTTOM_RIGHT, 90.0, 20.0)
        assertEquals(540.0, shown(settings).first, 0.01)
        assertEquals(120.0, shown(settings).second, 0.01)
        assertEquals(1.2, settings.transforms["profileBlock"]!!.scale, 1e-9)
        println("[v2] brief example: 300×180 → 450×180 → 450×100 → corner ×1.2 = ${shown(settings)}")

        val reloaded = HUDSettings.decode(hudJson.encodeToString(HUDSettings.serializer(), settings))!!.mergingDefaults()
        assertEquals(settings.transforms["profileBlock"], reloaded.transforms["profileBlock"])
        assertEquals(settings.positions["profileBlock"], reloaded.positions["profileBlock"])
        assertEquals(540.0, shown(reloaded).first, 0.01)
        assertEquals(120.0, shown(reloaded).second, 0.01)
    }

    @Test fun resizeFollowsTheChartsOwnAxesAndLimits() {
        val rotated = HUDResize.resize(HUDResizeHandle.RIGHT, 300.0, 100.0, 90.0, 0.0, 50.0, 10.0, 10.0, 1000.0, 1000.0)
        assertEquals(350.0, rotated.width, 1e-6)
        assertEquals(100.0, rotated.height, 1e-6)
        assertEquals(0.0, rotated.centerShift.x, 1e-6)
        assertEquals(25.0, rotated.centerShift.y, 1e-6)
        val sideways = HUDResize.resize(HUDResizeHandle.RIGHT, 300.0, 100.0, 90.0, 80.0, 0.0, 10.0, 10.0, 1000.0, 1000.0)
        assertEquals(300.0, sideways.width, 1e-6)

        val resize = DepthProfileResize(1080.0, 1920.0, 0.9, HUDTransform(1.0, 30.0), HUDPoint(50.0, 89.0))
        val crushed = resize.apply(HUDResizeHandle.LEFT, 5000.0, 0.0).first
        assertEquals(DepthProfileBox.widthRange.start, crushed.width!!, 1e-9)
        val flattened = resize.apply(HUDResizeHandle.BOTTOM, 0.0, -5000.0).first
        assertEquals(DepthProfileBox.heightRange.start, flattened.height!!, 1e-9)
        assertTrue(DepthProfileBox.size(flattened, 1080.0, 1920.0).second > 0)
        val small = resize.apply(HUDResizeHandle.TOP_LEFT, 4000.0, 4000.0).first
        assertEquals(0.3, small.scale, 1e-9)
        assertNull(small.width)
        assertEquals(3.0, resize.apply(HUDResizeHandle.BOTTOM_RIGHT, 9000.0, 9000.0).first.scale, 1e-9)
        val wide = resize.apply(HUDResizeHandle.RIGHT, 2000 * cos(PI / 6), 2000 * sin(PI / 6)).first
        assertTrue("wide enough to cover the bottom", DepthProfileBox.size(wide, 1080.0, 1920.0).first * 0.9 > 1080)
        // Pinch: the ratio stays, within 30–300 %.
        assertEquals(1.5, DepthProfileResize.pinch(HUDTransform(1.0, 0.0, 1.0, 0.1), 1.5).scale, 1e-9)
        assertEquals(1.0, DepthProfileResize.pinch(HUDTransform(1.0, 0.0, 1.0, 0.1), 1.5).width!!, 1e-9)
        assertEquals(3.0, DepthProfileResize.pinch(HUDTransform(2.0, 0.0), 9.0).scale, 1e-9)
    }

    @Test fun oldSettingsKeepTheChartAndItsScale() {
        // A 1.10 setting: transforms without width / height, no new switches.
        val legacy = """{"transforms":{"profileBlock":{"scale":1.4,"rotation":10.0}},"gaugeMirrored":true}"""
        val decoded = HUDSettings.decode(legacy)!!.mergingDefaults()
        assertFalse(decoded.hidesAfterSurfacing)
        assertFalse(decoded.showsReelsSafeArea)
        assertTrue(decoded.gaugeMirrored)
        val t = decoded.transforms["profileBlock"]!!
        assertEquals(1.4, t.scale, 0.0)
        assertNull(t.width)
        assertNull(t.height)
        val (w, h) = DepthProfileBox.size(t, 2160.0, 3840.0)
        assertEquals(2160 * 0.91, w, 1e-6)
        assertEquals(3840 * 0.18, h, 1e-6)
        println("[v2] old settings: chart box $w × $h × 大小 ${t.scale} (not applied twice)")
        val pool = PoolHUDSettings.decode("""{"transforms":{"profileBlock":{"scale":1.2,"rotation":0.0,"width":2.0}}}""")!!.mergingDefaults()
        assertFalse(pool.showsReelsSafeArea)
        assertNull("the pool chart keeps its box", pool.transforms["profileBlock"]!!.width)

        // Presets keep the box; other fields never keep one; out-of-range values are clamped.
        val store = MemoryStore()
        HUDSettings().withTransform("profileBlock", HUDTransform(1.0, 0.0, 1.0, 0.12)).savePreset(2, store)
        val applied = HUDSettings().applyingPreset(2, store)!!
        assertEquals(1.0, applied.transforms["profileBlock"]!!.width!!, 0.0)
        assertEquals(0.12, applied.transforms["profileBlock"]!!.height!!, 0.0)
        val odd = HUDSettings()
            .withTransform("depthValue", HUDTransform(1.0, 0.0, 2.0, 2.0))
            .withTransform("profileBlock", HUDTransform(1.0, 0.0, 99.0, 0.0001))
            .mergingDefaults()
        assertNull(odd.transforms["depthValue"]!!.width)
        assertEquals(DepthProfileBox.widthRange.endInclusive, odd.transforms["profileBlock"]!!.width!!, 0.0)
        assertEquals(DepthProfileBox.heightRange.start, odd.transforms["profileBlock"]!!.height!!, 0.0)
    }

    // MARK: 02

    @Test fun surfacingOfTheSelectedDive() {
        val points = listOf(0.0 to 0.0, 5.0 to 0.2, 10.0 to 0.1, 15.0 to 3.0, 25.0 to 20.0, 30.0 to 20.0, 45.0 to 3.0, 49.0 to 1.0,
            50.0 to 0.4, 50.5 to 1.0, 55.0 to 0.8, 60.0 to 0.5, 61.0 to 0.3, 62.0 to 0.0)
        val dive = points.mapIndexed { i, (t, d) -> s(i, t, d) }
        assertEquals(60.0, DiveSurfacing.logTime(dive)!!, 0.0)
        assertEquals(60.0, DiveSurfacing.logTime(dive.shuffled())!!, 0.0)
        assertEquals(16.0, DiveSurfacing.logTime(listOf(s(0, 0.0, 0.3), s(1, 1.0, 2.0), s(2, 8.0, 12.0), s(3, 15.0, 2.0), s(4, 16.0, 0.4)))!!, 0.0)
        val gap = listOf(s(0, 0.0, 0.0), s(1, 5.0, 10.0), s(2, 9.0, 0.4), s(3, 19.0, 2.0), s(4, 25.0, 0.2), s(5, 26.2, 0.1))
        assertEquals("a gap is not filled with zeros", 25.0, DiveSurfacing.logTime(gap)!!, 0.0)
        assertNull("ends under water", DiveSurfacing.logTime(listOf(s(0, 0.0, 0.0), s(1, 10.0, 15.0), s(2, 20.0, 4.0))))
        assertNull("no real descent", DiveSurfacing.logTime(listOf(s(0, 0.0, 0.0), s(1, 4.0, 1.0), s(2, 8.0, 0.0))))
        assertNull(DiveSurfacing.logTime(emptyList()))
        val early = listOf(s(0, 0.0, 0.0), s(1, 10.0, 18.0), s(2, 11.0, 18.0), s(3, 20.0, 6.0), s(4, 30.0, 0.0), s(5, 31.0, 0.0))
        assertEquals("the turn is not the surface", 30.0, DiveSurfacing.logTime(early)!!, 0.0)

        // data time = video time + offset (offset = −delay).
        assertEquals(72.0, DiveSurfacing.videoTime(dive, TimelineSync(-12.0))!!, 1e-9)
        assertEquals(56.5, DiveSurfacing.videoTime(dive, TimelineSync(3.5))!!, 1e-9)
        println("[v2] surfacing: log 60 s → video 72.000 (delay 12) / 56.500 (delay −3.5)")

        assertFalse(DiveSurfacing.hides(2159.0 / 30, 72.0))
        assertTrue(DiveSurfacing.hides(2160.0 / 30, 72.0))
        assertFalse(DiveSurfacing.hides(70.0, 72.0))
        assertFalse(DiveSurfacing.hides(80.0, null))
        assertEquals("01:12.000", DiveSurfacing.clock(72.0))
        assertEquals("01:11.967", DiveSurfacing.clock(71.967))

        val manual = DepthManualNodes(maximumDepth = 20.0, startTime = 10.0, bottomTime = 40.0, surfaceTime = 72.0).profile(90.0)
        assertNotNull(manual)
        assertEquals(72.0, manual!!.surfaceTime, 0.0)
    }

    // MARK: 03

    @Test fun reelsSafeAreaFrameAndCheck() {
        val area = ReelsSafeArea.rect(1080.0, 1920.0)
        val inner = ReelsSafeArea.notch(1080.0, 1920.0)
        println("[v2] Reels 1080×1920: x ${area.left}…${area.right}, y ${area.top}…${area.bottom}, buttons from x ${inner.x}, y ${inner.y}")
        assertEquals(70.0, area.left, 0.01)
        assertEquals(1025.0, area.right, 0.01)
        assertEquals(250.0, area.top, 0.01)
        assertEquals(1500.0, area.bottom, 0.01)
        assertEquals(880.0, inner.x, 0.01)
        assertEquals(860.0, inner.y, 0.01)
        assertEquals(
            listOf(70 to 250, 1025 to 250, 1025 to 860, 880 to 860, 880 to 1500, 70 to 1500),
            ReelsSafeArea.outline(1080.0, 1920.0).map { Math.round(it.x).toInt() to Math.round(it.y).toInt() },
        )
        assertTrue(ReelsSafeArea.applies(1080.0 / 1920))
        assertTrue(ReelsSafeArea.applies(2160.0 / 3840))
        assertFalse(ReelsSafeArea.applies(16.0 / 9))
        assertFalse(ReelsSafeArea.applies(4.0 / 5))
        fun inside(x: Double, y: Double, w: Double, h: Double, degrees: Double = 0.0) =
            ReelsSafeArea.contains(x, y, w, h, degrees, 1080.0, 1920.0)
        assertTrue("the whole upper part", inside(547.5, 555.0, 955.0, 610.0))
        assertTrue("the whole left part", inside(475.0, 875.0, 810.0, 1250.0))
        assertFalse("the outer rectangle reaches under the buttons", inside(547.5, 875.0, 955.0, 1250.0))
        assertTrue("right side above the buttons", inside(960.0, 700.0, 100.0, 50.0))
        assertFalse("on the buttons", inside(960.0, 900.0, 100.0, 50.0))
        assertFalse("half on the buttons", inside(960.0, 840.0, 100.0, 50.0))
        assertTrue(inside(500.0, 1460.0, 100.0, 60.0))
        assertFalse("account name and caption", inside(500.0, 1480.0, 100.0, 60.0))
        assertTrue(inside(500.0, 330.0, 300.0, 100.0))
        assertFalse("300 tall when turned", inside(500.0, 330.0, 300.0, 100.0, 90.0))
        assertFalse("an edge crosses the buttons' corner", inside(840.0, 900.0, 300.0, 60.0, 45.0))
        val (cw, ch) = DepthProfileBox.size(HUDTransform(), 1080.0, 1920.0)
        assertFalse(ReelsSafeArea.contains(540.0, 1920 * 0.89, cw, ch, 0.0, 1080.0, 1920.0))
    }
}
