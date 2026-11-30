package com.bananaflow.depthstudio.ui

import com.bananaflow.depthstudio.core.DiveRecord
import com.bananaflow.depthstudio.core.DiveSample

/** The V8.18 demo dive (ATMOS Mission 2, 37 waypoints, 11.9 m), as in iOS `ContentView.demoDiveRecord`. */
object DemoData {
    val depthRecord: DiveRecord by lazy {
        val depths = listOf(
            0.0, 2.3, 3.0, 3.3, 3.4, 3.9, 5.0, 5.7, 6.5, 7.7, 8.3, 8.8, 9.1, 9.9, 10.5, 11.2, 11.5, 11.9, 11.9, 11.9, 11.9,
            11.2, 10.8, 10.1, 9.5, 8.8, 8.2, 7.5, 6.8, 5.9, 5.2, 4.3, 3.5, 2.7, 1.8, 0.9, 0.0,
        )
        DiveRecord(
            manufacturer = "ATMOS", computerModel = "ATMOS MISSION 2", serialNumber = null, dateTime = null,
            durationSeconds = 36.0, maximumDepthMeters = 11.9, averageDepthMeters = 6.9,
            samples = depths.mapIndexed { i, d -> DiveSample(i, i.toDouble(), d, 29.4) },
        )
    }
}
