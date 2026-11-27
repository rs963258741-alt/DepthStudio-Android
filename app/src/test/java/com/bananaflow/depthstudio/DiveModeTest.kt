package com.bananaflow.depthstudio

import org.junit.Assert.assertEquals
import org.junit.Test

class DiveModeTest {
    @Test
    fun modesMatchIos() {
        assertEquals(listOf("深度潛水", "泳池平潛"), DiveMode.entries.map { it.title })
        DiveMode.entries.forEach { assertEquals(4, it.highlights.size) }
    }
}
