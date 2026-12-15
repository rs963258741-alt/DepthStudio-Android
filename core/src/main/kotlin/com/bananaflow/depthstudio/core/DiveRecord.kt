package com.bananaflow.depthstudio.core

import kotlinx.serialization.Serializable

@Serializable
data class DiveSample(
    val id: Int,
    val elapsedSeconds: Double,
    val depthMeters: Double,
    val temperatureCelsius: Double?,
    /**
     * Signed vertical speed at this sample (m/s, positive = descending) when the source gives
     * one (the manual nodes' profile, 1.8). Watch logs leave it null; the speed is then derived
     * from the depths (DiveDataInterpolator).
     */
    val verticalSpeedMetersPerSecond: Double? = null,
)

@Serializable
data class DiveRecord(
    val manufacturer: String?,
    val computerModel: String?,
    val serialNumber: String?,
    val dateTime: String?,
    val durationSeconds: Double?,
    val maximumDepthMeters: Double?,
    val averageDepthMeters: Double?,
    val samples: List<DiveSample>,
)

/** An import failure with a message for the user (Traditional Chinese, same texts as iOS). */
class DiveLogException(message: String) : Exception(message)

/** Water temperature in °C from a value in the file's own unit, converted once (1.8). */
object WaterTemperature {
    fun celsius(value: Double, units: String?): Double? {
        if (!value.isFinite()) return null
        val key = (units ?: "").lowercase().replace("°", "").replace("º", "").trim()
        val celsius = when (key) {
            "k", "kelvin" -> value - 273.15
            "f", "degf", "fahrenheit" -> (value - 32) * 5 / 9
            else -> value
        }
        return if (celsius in -10.0..60.0) celsius else null
    }
}
