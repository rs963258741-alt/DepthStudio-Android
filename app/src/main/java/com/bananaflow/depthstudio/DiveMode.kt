package com.bananaflow.depthstudio

/** The two kinds of footage the app works with (mirrors iOS `DiveMode`). Chosen at launch; each has its own screen. */
enum class DiveMode(
    val title: String,
    val tag: String,
    val subtitle: String,
    val highlights: List<String>,
) {
    DEPTH(
        title = "深度潛水",
        tag = "DEPTH · OPEN WATER",
        subtitle = "海洋／深潛池的垂直下潛。匯入 Garmin FIT 或 ATMOS UDDF，疊加深度、時間、水溫與下潛曲線。",
        highlights = listOf("深度", "下潛曲線", "水溫", "垂直速度"),
    ),
    POOL(
        title = "泳池平潛",
        tag = "POOL · DYNAMIC APNEA",
        subtitle = "泳池水平閉氣潛泳（DYN／DYNB／DNF）。疊加距離、趟數、時間與速度。",
        highlights = listOf("距離", "趟數", "時間", "速度"),
    ),
}
