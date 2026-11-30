package com.bananaflow.depthstudio.core

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sign

/** Swift's `.rounded()` (schoolbook rounding, halves away from zero). */
fun Double.roundedAway(): Double = if (this.isFinite()) sign * floor(abs(this) + 0.5) else this

/** `String(format: "%.Nf", value)` with a fixed decimal point. */
fun Double.fixed(digits: Int): String = String.format(Locale.US, "%.${digits}f", this)

/** `String(format: "%02d", value)`. */
fun Int.twoDigits(): String = String.format(Locale.US, "%02d", this)

internal fun Double.clamp(low: Double, high: Double): Double = minOf(high, maxOf(low, this))

/** Full-width digits, letters and punctuation (０-９, ：, －…) to their ASCII forms. */
fun String.fullwidthToHalfwidth(): String = buildString(length) {
    for (ch in this@fullwidthToHalfwidth) {
        when (ch) {
            in '！'..'～' -> append((ch.code - 0xFEE0).toChar())
            '　' -> append(' ')
            else -> append(ch)
        }
    }
}
