package com.rtrconnect.app

import org.junit.Assert.*
import org.junit.Test
import java.io.StringWriter
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource
import java.io.StringReader

class RideTest {
    private val ride = RideEntity(1, 0, 60_000)
    private val points = listOf(
        RidePoint(1, 0, 2_000, 0.0, 0.0, null),
        RidePoint(1, 1, 60_000, 0.0, 0.001, 12f)
    )

    @Test
    fun summaryUsesGpsRouteAndElapsedTime() {
        val summary = summarize(ride, points)
        assertEquals(60L, summary.durationSeconds)
        assertEquals(111.19, summary.meters, 0.1)
        assertEquals(1.853, summary.averageMps, 0.01)
        assertEquals(12f, summary.topMps, 0f)
    }

    @Test
    fun interruptedRideUsesLastPointAndEmptyRideHasNoDistance() {
        assertEquals(60L, summarize(ride.copy(endedAt = null), points).durationSeconds)
        assertEquals(0.0, summarize(ride.copy(endedAt = null), emptyList()).averageMps, 0.0)
    }

    @Test
    fun exportsPreserveLocationTimestampAndOptionalSpeed() {
        val csv = StringWriter().also { writeRideCsv(it, points) }.toString().lines()
        assertEquals("time_utc,latitude,longitude,phone_speed_mps", csv.first())
        assertEquals("1970-01-01T00:00:02Z,0.0,0.0,", csv[1])
        assertEquals("1970-01-01T00:01:00Z,0.0,0.001,12.0", csv[2])

        val gpx = StringWriter().also { writeRideGpx(it, points) }.toString()
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val document = factory.newDocumentBuilder().parse(InputSource(StringReader(gpx)))
        assertEquals("http://www.topografix.com/GPX/1/1", document.documentElement.namespaceURI)
        assertEquals(2, document.getElementsByTagName("trkpt").length)
        assertEquals("1970-01-01T00:01:00Z", document.getElementsByTagName("time").item(1).textContent)
    }
}
