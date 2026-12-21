package dev.lc120.diag

import dev.lc120.diag.toyota.StatusBits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Values from the 21 December 2026 drives (FINDINGS.md). */
class StatusBitsTest {
    private fun b(raw: String) = StatusBits.parse(raw)!!

    @Test fun e6AcAndBrake() {
        assertEquals(true, StatusBits.acCompressor(b("20 00 00")))
        assertEquals(false, StatusBits.acCompressor(b("04 00 00")))
        assertEquals(true, StatusBits.brake(b("24 00 00")))
        assertEquals(false, StatusBits.brake(b("20 00 00")))
    }

    @Test fun d3BrakeSwitchesAndSpeed() {
        assertEquals(3, StatusBits.brakeSwitches(b("0D 00 00 00 03")))
        assertEquals(0, StatusBits.brakeSwitches(b("0E 00 00 80 00")))
        assertNull(StatusBits.brakeSwitches(b("0E 00")))
        assertEquals(59, StatusBits.roadSpeed(b("3B 00 00 80 00")))
    }

    @Test fun eeEgrAndAccel() {
        assertEquals(true, StatusBits.egrValve(b("08 00")))
        assertEquals(true, StatusBits.accelReleased(b("00 04")))
        assertEquals(false, StatusBits.accelReleased(b("08 00")))
    }

    @Test fun parseRejectsJunk() {
        assertNull(StatusBits.parse("NO DATA"))
        assertNull(StatusBits.parse(""))
    }
}
