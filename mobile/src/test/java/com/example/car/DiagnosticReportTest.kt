package com.yohuadan.bj40launcher

import org.junit.Assert.*
import org.junit.Test

class DiagnosticReportTest {
    @Test fun rawActionsNeverUseTransportFallback() {
        assertTrue(diagnosticActions(0L).isEmpty())
        assertEquals(listOf("play", "pause", "toggle", "previous", "next", "forward", "rewind"),
            diagnosticActions(2359934L))
        assertEquals("bluetooth", diagnosticSource("com.nforetek.bt.customer.service"))
        assertEquals("radio", diagnosticSource("com.adayo.app.radio"))
        assertNull(MediaReading().bluetoothOutput)
        assertFalse(MediaReading(outputs = emptyList()).bluetoothOutput!!)
    }

    @Test fun countersSeparateInvalidGuidanceAndFreezeDoesNotRetainRoads() {
        val scene = SceneCapture()
        val item = AmapGuide(0, 3, "20", "private", "secret", "", "", "", 123)
        val sample = NavReading(10001, 0, 3, null, item, mapOf("ICON" to "number"))
        scene.navigation(500, sample)
        scene.navigation(800, sample.copy(guide = null))
        scene.navigation(1000, sample.copy(type = 10019, state = 40))
        scene.elapsed = 2000
        scene.mark("cluster", "normal")
        val report = scene.freeze()
        scene.mark("cluster", "unknown")
        assertEquals(1, report.observations.size)
        assertEquals(2, report.types[10001])
        assertEquals(1, report.valid)
        assertEquals(1.0, report.hz, 0.001)
        assertEquals(500L, report.lastValid)
        assertFalse(report.toString().contains("private"))
    }

    @Test fun timelineAndSchemaAreBounded() {
        val scene = SceneCapture()
        repeat(500) {
            scene.event(it.toLong(), "state", it.toString())
            scene.mark("cluster", "normal")
        }
        assertEquals(160, scene.events.size)
        assertEquals(340, scene.dropped)
        assertEquals(48, scene.observations.size)
        val fields = fieldSchema(setOf("TITLE", "authToken", "1234567890", "位置", "foo/bar")) { "sensitive" }
        assertEquals(mapOf("TITLE" to "text"), fields)
    }
}
