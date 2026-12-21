package dev.lc120.diag

import dev.lc120.diag.ac.AcHistory
import dev.lc120.diag.ac.Segment
import dev.lc120.diag.session.Reading
import dev.lc120.diag.toyota.Pids
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AcHistoryTest {

    private fun d3(raw: String, t: Long) = Reading(Pids.UNKNOWN_D3, null, raw, t, bytes = true)

    /** Feeds one D3 reply per second; [raws] in order. */
    private fun feed(h: AcHistory, raws: List<String>, start: Long = 0) {
        raws.forEachIndexed { i, raw ->
            val t = start + i * 1000L
            h.sample(mapOf(Pids.UNKNOWN_D3.id to d3(raw, t)), t)
        }
    }

    @Test fun onlyChangingBitsGetLanes() {
        val h = AcHistory()
        feed(h, listOf("00 00 00 00 00", "00 00 00 80 00", "00 00 00 80 00", "00 00 00 00 00"))
        val lanes = h.lanes(0, 3_000)
        assertEquals(listOf("D3 4.7"), lanes.map { it.name })
        assertEquals(
            listOf(Segment(0, 1000, false), Segment(1000, 3000, true), Segment(3000, 3000, false)),
            lanes.single().segments,
        )
        assertEquals(false, lanes.single().onNow)
    }

    @Test fun sameReplyIsTakenOnce() {
        val h = AcHistory()
        val r = d3("00 00 00 80 00", 1000)
        h.sample(mapOf(Pids.UNKNOWN_D3.id to r), 1000)
        h.sample(mapOf(Pids.UNKNOWN_D3.id to r), 1500)
        h.sample(mapOf(Pids.UNKNOWN_D3.id to d3("00 00 00 00 00", 2000)), 2000)
        // Two replies, so one change and a lane with two segments.
        assertEquals(2, h.lanes(0, 2000).single().segments.size)
    }

    @Test fun gapEndsSegment() {
        val h = AcHistory()
        h.sample(mapOf(Pids.UNKNOWN_D3.id to d3("00 00 00 80", 0)), 0)
        h.sample(mapOf(Pids.UNKNOWN_D3.id to d3("00 00 00 00", 20_000)), 20_000)
        val seg = h.lanes(0, 20_000).single().segments
        assertEquals(Segment(0, 5_000, true), seg.first())
    }

    @Test fun oldSamplesAreDropped() {
        val h = AcHistory(keepMs = 10_000)
        feed(h, listOf("80", "00"))
        feed(h, listOf("00", "00"), start = 30_000)
        assertTrue(h.lanes(0, 31_000).isEmpty())
    }

    @Test fun valuesBlankWhenStale() {
        val h = AcHistory()
        val rpm = Reading(Pids.RPM, 800.0, "0C 80", 0)
        h.sample(mapOf(Pids.RPM.id to rpm), 1000)
        h.sample(mapOf(Pids.RPM.id to rpm), 5000)
        val pts = h.points(Pids.RPM, 0)
        assertEquals(800.0, pts[0].value!!, 0.0)
        assertNull(pts[1].value)
    }

    @Test fun errorTextIsIgnored() {
        assertNull(AcHistory.parse("NO DATA"))
        assertEquals(listOf(0, 0x80), AcHistory.parse("00 80")!!.toList())
    }

    @Test fun compressorLaneComesFirstAndAlwaysShows() {
        val h = AcHistory()
        fun e6(raw: String, t: Long) = Reading(Pids.STATUS_E6, null, raw, t, bytes = true)
        // Compressor off the whole time, brake pressed then released.
        h.sample(mapOf(Pids.STATUS_E6.id to e6("04 00 00", 0)), 0)
        h.sample(mapOf(Pids.STATUS_E6.id to e6("00 00 00", 1000)), 1000)
        val lanes = h.lanes(0, 1000)
        assertEquals(listOf("Compressor", "Brake"), lanes.map { it.label })
        assertEquals(false, lanes.first().onNow)
    }

    @Test fun duplicateBrakeBitsFromD3AreHidden() {
        val h = AcHistory()
        feed(h, listOf("00 00 00 00 03", "00 00 00 00 00"))
        assertTrue(h.lanes(0, 1000).isEmpty())
    }

    @Test fun roadSpeedByteHasNoLanes() {
        val h = AcHistory()
        feed(h, listOf("10 00 00 00 00", "2F 00 00 00 00", "35 00 00 00 00"))
        assertTrue(h.lanes(0, 2000).none { it.name.startsWith("D3 1.") })
    }
}
