package dev.lc120.diag

import dev.lc120.diag.dtc.CodeText
import dev.lc120.diag.dtc.Dtc
import dev.lc120.diag.dtc.DtcDescriptions
import dev.lc120.diag.dtc.DtcSource
import dev.lc120.diag.session.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import dev.lc120.diag.toyota.Pids
import org.junit.Test

class DtcTest {
    private fun bytes(hex: String) = hex.split(" ").map { it.toInt(16) }.toIntArray()

    @Test fun decodesJ2012() {
        assertEquals("P0401", Dtc.decode(0x04, 0x01))
        assertEquals("P1126", Dtc.decode(0x11, 0x26))
        assertEquals("C1241", Dtc.decode(0x52, 0x41))
        assertEquals("B2799", Dtc.decode(0xA7, 0x99))
        assertEquals("U0100", Dtc.decode(0xC1, 0x00))
        assertNull(Dtc.decode(0, 0))
    }

    @Test fun noCodesAsSeenOnTheTruck() {
        // 12 December capture: 13B0 → 53 00, 07 → 47 00.
        assertEquals(emptyList<String>(), Dtc.parse("13B0", bytes("53 00")))
        assertEquals(emptyList<String>(), Dtc.parse("07", bytes("47 00")))
    }

    @Test fun countThenPairs() {
        assertEquals(listOf("P0401", "P0087"), Dtc.parse("03", bytes("43 02 04 01 00 87")))
    }

    @Test fun pairsWithoutCountAndPadding() {
        assertEquals(listOf("P0704"), Dtc.parse("03", bytes("43 07 04 00 00")))
    }

    @Test fun refusedOrForeignReplyIsNull() {
        assertNull(Dtc.parse("13B0", bytes("7F 13 11")))
        assertNull(Dtc.parse("03", bytes("61 0C 0B F6")))
    }

    @Test fun mergeMarksPendingOnlyCodes() {
        val report = Dtc.Report(
            mapOf(
                DtcSource.TOYOTA_B0 to listOf("P0401"),
                DtcSource.OBD_PENDING to listOf("P0401", "P0087"),
                DtcSource.OBD_STORED to null,
            ),
            0,
        )
        val codes = report.codes
        assertEquals(listOf("P0087", "P0401"), codes.map { it.code })
        assertEquals("P0087 · pending", CodeText.title(codes[0]))
        assertEquals("P0401", CodeText.title(codes[1]))
    }

    @Test fun descriptionsAndFallback() {
        val d = DtcDescriptions(DtcDescriptions.parse("# comment\nP0401\tEGR flow insufficient\n"))
        val report = Dtc.Report(mapOf(DtcSource.OBD_STORED to listOf("P0401", "P1999")), 0)
        val lines = CodeText.lines(report, true, d)
        assertEquals("EGR flow insufficient", lines[0].second)
        assertTrue(lines[1].second.startsWith("Engine / transmission, Toyota-specific"))
    }

    @Test fun requestsAreNeverBlockedAndNeverClear() {
        DtcSource.entries.forEach { assertNull(Session.blockedReason(it.request)) }
        assertTrue(Session.blockedReason("04") != null)
        assertTrue(Session.blockedReason("14") != null)
    }

    @Test fun sinceClearedLine() {
        val r = Dtc.Report(
            mapOf(DtcSource.TOYOTA_B0 to emptyList()), 0,
            mapOf(Pids.DISTANCE_SINCE_CLEAR.id to 6031.0, Pids.WARMUPS_SINCE_CLEAR.id to 53.0, Pids.MIL_DISTANCE.id to 0.0),
        )
        assertEquals(
            "Since codes were last cleared" to "6031 km · 53 warm-ups · 0 km with the check-engine light on",
            CodeText.sinceCleared(r),
        )
        assertNull(CodeText.sinceCleared(Dtc.Report(mapOf(DtcSource.TOYOTA_B0 to emptyList()), 0)))
    }
}
