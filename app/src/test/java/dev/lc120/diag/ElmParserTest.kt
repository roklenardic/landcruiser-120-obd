package dev.lc120.diag

import dev.lc120.diag.elm.ElmParser
import dev.lc120.diag.elm.ElmResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Replies copied verbatim from the 12 December 2026 capture. */
class ElmParserTest {

    @Test
    fun singleFrame() {
        val r = ElmParser.parse("7E8 04 61 0C 12 C0 \r\r", "210C") as ElmResult.Data
        assertEquals(1, r.messages.size)
        assertEquals("7E8", r.messages[0].header)
        assertEquals(listOf(0x61, 0x0C, 0x12, 0xC0), r.messages[0].payload.toList())
    }

    @Test
    fun multiFrameIdentification() {
        val raw = "7E8 10 14 61 C1 4B 44 4A 31 \r7E8 21 32 23 23 31 4B 44 46 \r7E8 22 54 56 04 01 57 68 02 \r\r"
        val r = ElmParser.parse(raw, "21C1") as ElmResult.Data
        val p = r.messages.single().payload
        assertEquals(0x14, p.size)
        val text = String(p.copyOfRange(2, 15).map { it.toByte() }.toByteArray())
        assertEquals("KDJ12##1KDFTV", text)
        assertEquals(0x04, p[15]) // model year 2004
        assertEquals(0x01, p[16]) // diesel
    }

    @Test
    fun echoIsIgnored() {
        val r = ElmParser.parse("ATE0\rOK\r\r", "ATE0") as ElmResult.Text
        assertEquals(listOf("OK"), r.lines)
    }

    @Test
    fun errors() {
        assertTrue(ElmParser.parse("NO DATA\r\r", "2190") is ElmResult.Error)
        assertTrue(ElmParser.parse("BUS INIT: ...ERROR\r\r", "2100") is ElmResult.Error)
        assertTrue(ElmParser.parse("?\r\r", "XYZ") is ElmResult.Error)
    }

    @Test
    fun negativeResponseIsData() {
        // 7F 02 11 = service 02 not supported; the caller decides what that means.
        val r = ElmParser.parse("7E8 03 7F 02 11 \r\r", "020200") as ElmResult.Data
        assertEquals(listOf(0x7F, 0x02, 0x11), r.messages[0].payload.toList())
    }
}
