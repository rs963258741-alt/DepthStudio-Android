package com.bananaflow.depthstudio.core

import kotlinx.serialization.Serializable

@Serializable
data class DiveSample(
    val id: Int,
    val elapsedSeconds: Double,
    val depthMeters: Double,
    val temperatureCelsius: Double?,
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
