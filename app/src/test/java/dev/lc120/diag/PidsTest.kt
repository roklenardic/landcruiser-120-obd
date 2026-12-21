package dev.lc120.diag

import dev.lc120.diag.elm.ElmParser
import dev.lc120.diag.elm.ElmResult
import dev.lc120.diag.session.Session
import dev.lc120.diag.toyota.Pid
import dev.lc120.diag.toyota.Pids
import dev.lc120.diag.toyota.decodeOrNull
import dev.lc120.diag.toyota.mode21Data
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Each case: a real reply from the 12 December 2026 capture and the value ELMScan showed
 * on screen for it (screen lags the bus by 1–2 s; see FINDINGS.md).
 */
class PidsTest {

    private fun decode(pid: Pid, raw: String): Double {
        val r = ElmParser.parse(raw, pid.request) as ElmResult.Data
        val data = mode21Data(r.messages.single(), pid)
        assertNotNull("reply is not 61 ${"%02X".format(pid.id)}", data)
        return pid.decodeOrNull(data!!)!!
    }

    @Test fun rpmIdle() = assertEquals(1200.0, decode(Pids.RPM, "7E8 04 61 0C 12 C0"), 0.5)          // screen 1196
    @Test fun rpmRev() = assertEquals(1876.0, decode(Pids.RPM, "7E8 04 61 0C 1D 52"), 0.5)           // screen 1876
    @Test fun coolant() = assertEquals(32.0, decode(Pids.COOLANT, "7E8 03 61 05 48"), 0.0)           // screen 32 °C
    @Test fun load() = assertEquals(23.1, decode(Pids.LOAD, "7E8 03 61 04 3B"), 0.05)                // screen 23.1 %
    @Test fun map() = assertEquals(96.0, decode(Pids.MAP, "7E8 03 61 0B 60"), 0.0)                   // screen 96 kPa
    @Test fun egr() = assertEquals(63.14, decode(Pids.EGR_TARGET, "7E8 03 61 2C A1"), 0.01)         // screen 63.14 %
    @Test fun baro() = assertEquals(98.0, decode(Pids.BARO, "7E8 03 61 33 62"), 0.0)                 // screen 98 kPa
    @Test fun voltage() = assertEquals(14.02, decode(Pids.VOLTAGE, "7E8 04 61 42 36 C7"), 0.005)     // screen 14.0 V
    @Test fun runTime() = assertEquals(191.0, decode(Pids.RUN_TIME, "7E8 04 61 1F 00 BF"), 0.0)      // screen 190 s
    @Test fun speed() = assertEquals(0.0, decode(Pids.SPEED, "7E8 03 61 0D 00"), 0.0)                // screen 0 km/h

    @Test fun accel() = assertEquals(
        4.3, decode(Pids.ACCEL_BLOCK, "7E8 10 08 61 DD 0B 5A 21 35 \r7E8 21 F5 9B 00 00 00 00 00"), 0.05,
    ) // screen 4.3 %

    @Test fun maf() {
        // ELMScan's l/h = MAF * 3600 / 14.7 / 740 (petrol formula): 34.93 g/s -> 11.5 l/h on screen.
        val maf = decode(Pids.MAF, "7E8 04 61 10 0D A5")
        assertEquals(34.93, maf, 0.001)
        assertEquals(11.5, maf * 3600 / 14.7 / 740, 0.1)
    }

    @Test fun intakeAir() = assertEquals(31.0, decode(Pids.INTAKE_AIR, "7E8 03 61 0F 47"), 0.0)
    @Test fun railPressure() = assertEquals(91.84, decode(Pids.RAIL, "7E8 04 61 23 23 E0"), 0.01)

    @Test fun wrongPidIsRejected() {
        val r = ElmParser.parse("7E8 03 61 05 48", "2105") as ElmResult.Data
        assertNull(mode21Data(r.messages.single(), Pids.RPM))
    }

    @Test fun writeServicesAreBlocked() {
        assertNotNull(Session.blockedReason("04"))
        assertNotNull(Session.blockedReason("3001"))
        assertNotNull(Session.blockedReason("11 01"))
        assertNull(Session.blockedReason("ATRV"))
        assertNull(Session.blockedReason("21DF"))
        assertNull(Session.blockedReason("0100"))
        assertNull(Session.blockedReason("3E"))
    }
}
