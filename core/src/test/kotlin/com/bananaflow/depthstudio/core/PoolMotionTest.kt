package com.bananaflow.depthstudio.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PoolMotionTest {
    /** A textured background with a bright textured "swimmer" square at (sx, sy), shifted by (bx, by). */
    private fun frame(sx: Int, sy: Int, bx: Int = 0, by: Int = 0): GrayFrame {
        val w = 160
        val h = 96
        val noise = Random(7)
        val background = IntArray((w + 40) * (h + 40)) { noise.nextInt(40, 120) }
        val swimmerTexture = Random(11).let { r -> IntArray(24 * 16) { r.nextInt(150, 255) } }
        val luma = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            val inside = x in sx until sx + 24 && y in sy until sy + 16
            if (inside) swimmerTexture[(y - sy) * 24 + (x - sx)] else background[(y + 20 - by) * (w + 40) + (x + 20 - bx)]
        }
        return GrayFrame(w, h, luma)
    }

    @Test fun swimmerMovingOverAStillPoolIsFound() {
        val m = FrameMotion.measure(frame(40, 40), frame(44, 40))!!
        assertTrue(m.foundSwimmer)
        assertEquals(4.0, m.relativeMotion, 1.0)
    }

    @Test fun stillSceneHasNoMotion() {
        val m = FrameMotion.measure(frame(40, 40), frame(40, 40))!!
        assertEquals(0.0, m.relativeMotion, 0.01)
    }

    @Test fun fasterSwimmingGivesALargerSignal() {
        val acc = MotionAccumulator()
        var x = 10
        for (i in 0..12) {
            val step = if (i < 6) 2 else 5
            acc.add(frame(x, 40), i * 0.2)
            x += step
        }
        val signal = assertNotNullSignal(acc.signal())
        assertTrue(signal.values.last() > signal.values.first() + 5)
        assertTrue(signal.detectionRate > 0.5)
    }

    private fun assertNotNullSignal(s: PoolMotionSignal?): PoolMotionSignal {
        assertNotNull(s)
        return s!!
    }
}
