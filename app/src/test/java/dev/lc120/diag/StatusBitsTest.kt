package dev.lc120.diag

import dev.lc120.diag.toyota.StatusBits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Values from the 21 December 2026 drive (FINDINGS.md). */
class StatusBitsTest {
    private fun b(raw: String) = StatusBits.parse(raw)!!

    @Test fun clutch() {
        assertEquals(3, StatusBits.clutch(b("0D 00 00 00 03")))
        assertEquals(2, StatusBits.clutch(b("07 00 00 00 02")))
        assertEquals(0, StatusBits.clutch(b("0E 00 00 80 00")))
        assertEquals(false, StatusBits.clutchIn(b("0E 00 00 80 00")))
        assertNull(StatusBits.clutch(b("0E 00")))
    }

    @Test fun roadSpeed() = assertEquals(59, StatusBits.roadSpeed(b("3B 00 00 80 00")))

    @Test fun accelReleased() {
        assertEquals(true, StatusBits.accelReleased(b("00 04")))
        assertEquals(false, StatusBits.accelReleased(b("08 00")))
    }

    @Test fun warm() {
        assertEquals(false, StatusBits.warm(b("91 00 50")))
        assertEquals(true, StatusBits.warm(b("8D 00 92")))
        assertNull(StatusBits.warm(b("8D 00 33")))
    }

    @Test fun parseRejectsJunk() {
        assertNull(StatusBits.parse("NO DATA"))
        assertNull(StatusBits.parse(""))
    }
}
