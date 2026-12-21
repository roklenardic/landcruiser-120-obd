package dev.lc120.diag

import dev.lc120.diag.car.CarPalette
import dev.lc120.diag.dashboard.Severity
import dev.lc120.diag.session.LinkState
import dev.lc120.diag.theme.Tokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Car dashboard colours follow the AdvTracker rule: normal is brand orange, warnings use status colours. */
class CarPaletteTest {
    @Test fun normalIsOrange() = assertEquals(Tokens.ORANGE, CarPalette.fill(Severity.NORMAL, false))
    @Test fun warnIsAmber() = assertEquals(Tokens.WARN, CarPalette.fill(Severity.WARN, false))
    @Test fun alarmIsCoral() = assertEquals(Tokens.CRIT, CarPalette.fill(Severity.ALARM, false))
    @Test fun staleHasNoFill() = assertNull(CarPalette.fill(Severity.ALARM, true))
    @Test fun warnValueTextUsesForeground() = assertEquals(Tokens.WARN_FG, CarPalette.valueText(Severity.WARN, false))
    @Test fun staleValueTextIsSubtle() = assertEquals(Tokens.SUBTLE, CarPalette.valueText(Severity.NORMAL, true))
    @Test fun statusColours() {
        assertEquals(Tokens.ONLINE_FG, CarPalette.status(LinkState.Ready("x")))
        assertEquals(Tokens.MUTED, CarPalette.status(LinkState.Busy("x")))
        assertEquals(Tokens.CRIT_FG, CarPalette.status(LinkState.Failed("x")))
        assertEquals(Tokens.SUBTLE, CarPalette.status(LinkState.Disconnected))
    }
}
