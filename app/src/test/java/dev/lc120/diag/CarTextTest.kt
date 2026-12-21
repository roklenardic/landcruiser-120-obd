package dev.lc120.diag

import dev.lc120.diag.car.CarText
import dev.lc120.diag.dashboard.Severity
import dev.lc120.diag.session.LinkState
import dev.lc120.diag.session.Reading
import dev.lc120.diag.toyota.Pids
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Short, driver-readable texts for the car screens (review I5, I6, M1). */
class CarTextTest {

    @Test fun statusPlain() {
        assertEquals("● Connected", CarText.status(LinkState.Ready("Vgate")))
        assertEquals("Not connected", CarText.status(LinkState.Disconnected))
    }

    @Test fun statusShortensKnownErrors() {
        assertEquals(
            "Dongle connection lost",
            CarText.status(LinkState.Failed("Bluetooth link lost: read failed, socket might closed or timeout, read ret: -1")),
        )
        assertEquals(
            "Bluetooth permission missing: open the app on the phone",
            CarText.status(LinkState.Failed("Need android.permission.BLUETOOTH_CONNECT permission for AttributionSource{uid=1}")),
        )
        assertEquals("Dongle not responding", CarText.status(LinkState.Failed("No reply from dongle")))
    }

    @Test fun statusCapsUnknownErrors() {
        val s = CarText.status(LinkState.Failed("x".repeat(200)))
        assertTrue(s.length <= CarText.MAX_STATUS)
        assertTrue(s.endsWith("…"))
    }

    private val now = 1_000_000L

    @Test fun detailsFreshUsesDecimalPoint() {
        val r = Reading(Pids.VOLTAGE, 14.023, "36 C7", now - 500)
        assertEquals("14.02 V   raw 36 C7", CarText.detail(Pids.VOLTAGE, r, now))
    }

    @Test fun detailsStaleShowsDash() {
        val r = Reading(Pids.VOLTAGE, 14.023, "36 C7", now - 3_001)
        assertEquals("—", CarText.detail(Pids.VOLTAGE, r, now))
    }

    @Test fun detailsMissingShowsDash() {
        assertEquals("—", CarText.detail(Pids.VOLTAGE, null, now))
    }

    @Test fun gaugeLabelWarns() {
        assertEquals("COOLANT", CarText.gaugeLabel("Coolant", Severity.NORMAL))
        assertEquals("⚠ INTAKE AIR", CarText.gaugeLabel("Intake air", Severity.WARN))
        assertEquals("⚠ BATTERY", CarText.gaugeLabel("BATTERY", Severity.ALARM))
    }

    @Test fun elapsedFormats() {
        assertEquals("00:07", CarText.elapsed(7_400))
        assertEquals("12:04", CarText.elapsed(724_000))
        assertEquals("1:02:03", CarText.elapsed(3_723_000))
    }

    @Test fun statusWhileReconnecting() {
        assertEquals("Dongle lost · reconnecting…", CarText.status(LinkState.Failed("Bluetooth link lost: x"), reconnecting = true))
        assertEquals("Dongle connection lost", CarText.status(LinkState.Failed("Bluetooth link lost: x"), reconnecting = false))
    }

    @Test fun disconnectOfferedWhileRecordingDropout() {
        assertTrue(CarText.linkActive(LinkState.Ready("x"), recording = false))
        assertTrue(CarText.linkActive(LinkState.Failed("lost"), recording = true))
        assertFalse(CarText.linkActive(LinkState.Failed("lost"), recording = false))
        assertFalse(CarText.linkActive(LinkState.Disconnected, recording = true))
    }
}
