package com.bananaflow.depthstudio.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A small grayscale frame (luma 0…255, row-major). */
class GrayFrame(val width: Int, val height: Int, val luma: IntArray) {
    init {
        require(luma.size == width * height) { "frame size" }
    }

    operator fun get(x: Int, y: Int): Int = luma[y * width + x]
}

/**
 * Motion between two frames (the Android counterpart of iOS `FrameMotion`, which uses Apple
 * Vision optical flow and human detection). Block matching gives a coarse flow field; the
 * pool background moves with the median flow, and blocks that move differently are taken as
 * the swimmer. The swimmer's motion relative to the background works both for a fixed camera
 * and for a camera following the swimmer.
 */
object FrameMotion {
    data class Measurement(val relativeMotion: Double, val foundSwimmer: Boolean)

    const val BLOCK = 8
    const val RADIUS = 6
    /** Blocks flatter than this (water, sky) give no reliable flow. */
    private const val MIN_TEXTURE = 6.0
    /** Flow differing from the background by this many pixels marks the swimmer. */
    private const val SWIMMER_THRESHOLD = 1.0

    fun measure(first: GrayFrame, second: GrayFrame): Measurement? {
        if (first.width != second.width || first.height != second.height) return null
        val flows = ArrayList<Pair<Double, Double>>()
        var y = RADIUS
        while (y + BLOCK + RADIUS <= first.height) {
            var x = RADIUS
            while (x + BLOCK + RADIUS <= first.width) {
                if (texture(first, x, y) >= MIN_TEXTURE) flows.add(blockFlow(first, second, x, y))
                x += BLOCK
            }
            y += BLOCK
        }
        if (flows.size < 6) return null
        val bgX = median(flows.map { it.first })
        val bgY = median(flows.map { it.second })
        val residuals = flows.map { (it.first - bgX) to (it.second - bgY) }
        val swimmer = residuals.filter { sqrt(it.first * it.first + it.second * it.second) > SWIMMER_THRESHOLD }
        if (swimmer.size >= 2 && swimmer.size <= flows.size * 0.6) {
            val mx = swimmer.sumOf { it.first } / swimmer.size
            val my = swimmer.sumOf { it.second } / swimmer.size
            return Measurement(sqrt(mx * mx + my * my), foundSwimmer = true)
        }
        return Measurement(sqrt(bgX * bgX + bgY * bgY), foundSwimmer = false)
    }

    private fun texture(frame: GrayFrame, x0: Int, y0: Int): Double {
        var sum = 0.0
        var sumSq = 0.0
        for (y in y0 until y0 + BLOCK) for (x in x0 until x0 + BLOCK) {
            val v = frame[x, y].toDouble()
            sum += v
            sumSq += v * v
        }
        val n = (BLOCK * BLOCK).toDouble()
        val mean = sum / n
        return sqrt(max(0.0, sumSq / n - mean * mean))
    }

    /** Displacement of the block at (x0, y0) from [first] to [second] (smallest absolute difference). */
    private fun blockFlow(first: GrayFrame, second: GrayFrame, x0: Int, y0: Int): Pair<Double, Double> {
        var best = Int.MAX_VALUE
        var bestDx = 0
        var bestDy = 0
        for (dy in -RADIUS..RADIUS) for (dx in -RADIUS..RADIUS) {
            var sad = 0
            var y = 0
            while (y < BLOCK && sad < best) {
                val r1 = (y0 + y) * first.width + x0
                val r2 = (y0 + y + dy) * second.width + x0 + dx
                for (x in 0 until BLOCK) sad += abs(first.luma[r1 + x] - second.luma[r2 + x])
                y++
            }
            // Prefer no motion on ties (flat areas).
            if (sad < best || (sad == best && abs(dx) + abs(dy) < abs(bestDx) + abs(bestDy))) {
                best = sad
                bestDx = dx
                bestDy = dy
            }
        }
        return bestDx.toDouble() to bestDy.toDouble()
    }

    private fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }
}

/** Collects frame motion in time order and builds the smoothed signal (iOS `MotionAccumulator`). */
class MotionAccumulator {
    private var previous: Pair<GrayFrame, Double>? = null
    private val times = ArrayList<Double>()
    private val values = ArrayList<Double>()
    private var framesWithSwimmer = 0
    private var analysedPairs = 0
    var imagesReceived = 0
        private set

    fun add(frame: GrayFrame?, time: Double) {
        if (frame == null) return
        imagesReceived += 1
        val last = previous
        if (last != null && time > last.second + 0.001) {
            FrameMotion.measure(last.first, frame)?.let { m ->
                analysedPairs += 1
                if (m.foundSwimmer) framesWithSwimmer += 1
                times.add((last.second + time) / 2)
                values.add(m.relativeMotion / (time - last.second))
            }
        }
        previous = frame to time
    }

    val failureReason: String
        get() = if (imagesReceived < 2) "只讀到 $imagesReceived 個影格" else "可分析的影格不足（${times.size} 組）"

    /** Smoothed signal (five-sample moving average), or null when too few pairs were analysed. */
    fun signal(): PoolMotionSignal? {
        if (times.size < 3) return null
        val smoothed = values.indices.map { i ->
            val low = max(0, i - 2)
            val high = min(values.size - 1, i + 2)
            (low..high).sumOf { values[it] } / (high - low + 1)
        }
        val rate = if (analysedPairs > 0) framesWithSwimmer.toDouble() / analysedPairs else 0.0
        return PoolMotionSignal(times.toList(), smoothed, rate)
    }
}
