package com.bananaflow.depthstudio.core

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import javax.xml.parsers.SAXParserFactory

/** ATMOS UDDF dive logs (mirrors iOS `AtmosUDDFParser`). */
class AtmosUddfParser {
    fun parse(data: ByteArray): DiveRecord {
        val handler = Handler()
        try {
            val factory = SAXParserFactory.newInstance()
            factory.isNamespaceAware = false
            // Never resolve external entities.
            runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            factory.newSAXParser().parse(InputSource(ByteArrayInputStream(data)), handler)
        } catch (e: Exception) {
            throw DiveLogException("UDDF 檔案格式不正確，無法讀取。")
        }
        if (!handler.foundDive) throw DiveLogException("UDDF 檔案中找不到潛水紀錄。")
        val ordered = handler.samples.sortedBy { it.elapsedSeconds }
        if (ordered.isEmpty()) throw DiveLogException("UDDF 檔案沒有有效的深度資料。")
        return DiveRecord(
            manufacturer = handler.manufacturer, computerModel = handler.model, serialNumber = handler.serial,
            dateTime = handler.dateTime, durationSeconds = handler.duration, maximumDepthMeters = handler.maxDepth,
            averageDepthMeters = handler.avgDepth, samples = ordered,
        )
    }

    private class Handler : DefaultHandler() {
        val path = ArrayList<String>()
        var text = StringBuilder()
        var waypoint: MutableMap<String, String>? = null
        val samples = ArrayList<DiveSample>()
        var manufacturer: String? = null
        var model: String? = null
        var serial: String? = null
        var dateTime: String? = null
        var duration: Double? = null
        var maxDepth: Double? = null
        var avgDepth: Double? = null
        var foundDive = false

        override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
            val name = qName.substringAfter(':').lowercase()
            path.add(name)
            text = StringBuilder()
            if (name == "dive") foundDive = true
            if (name == "waypoint") waypoint = HashMap()
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            text.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            val name = qName.substringAfter(':').lowercase()
            val value = text.toString().trim()
            val point = waypoint
            if (point != null) {
                if (name != "waypoint" && value.isNotEmpty()) point[name] = value
                if (name == "waypoint") {
                    append(point)
                    waypoint = null
                }
            } else if (value.isNotEmpty()) {
                when (name) {
                    "name" -> {
                        if (path.takeLast(2) == listOf("manufacturer", "name")) {
                            // Keep the dive-computer manufacturer, not the generator's company.
                            if (path.contains("divecomputer")) manufacturer = value
                        } else if (path.contains("divecomputer") && model == null &&
                            value.contains("mission", ignoreCase = true)
                        ) {
                            model = value
                        }
                    }
                    "model" -> model = value
                    "serialnumber" -> serial = value
                    "datetime" -> dateTime = value
                    "diveduration" -> duration = value.toDoubleOrNull()
                    "greatestdepth" -> maxDepth = value.toDoubleOrNull()
                    "averagedepth" -> avgDepth = value.toDoubleOrNull()
                }
            }
            if (path.isNotEmpty()) path.removeAt(path.size - 1)
            text = StringBuilder()
        }

        private fun append(values: Map<String, String>) {
            val t = values["divetime"]?.toDoubleOrNull() ?: return
            val d = values["depth"]?.toDoubleOrNull() ?: return
            if (!t.isFinite() || !d.isFinite() || d < 0) return
            // UDDF stores temperatures in kelvin (converted once).
            val celsius = values["temperature"]?.toDoubleOrNull()?.let { WaterTemperature.celsius(it, "K") }
            samples.add(DiveSample(samples.size, t, d, celsius))
        }
    }
}
