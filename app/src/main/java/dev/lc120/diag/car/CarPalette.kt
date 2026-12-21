package dev.lc120.diag.car

import dev.lc120.diag.dashboard.Severity
import dev.lc120.diag.session.LinkState
import dev.lc120.diag.theme.Tokens

/** Car dashboard colours (direction A): orange when normal, amber/coral for warnings, nothing when stale. */
object CarPalette {
    fun fill(severity: Severity, stale: Boolean): Int? = if (stale) null else when (severity) {
        Severity.NORMAL -> Tokens.ORANGE
        Severity.WARN -> Tokens.WARN
        Severity.ALARM -> Tokens.CRIT
    }

    fun valueText(severity: Severity, stale: Boolean): Int = if (stale) Tokens.SUBTLE else when (severity) {
        Severity.NORMAL -> Tokens.TEXT
        Severity.WARN -> Tokens.WARN_FG
        Severity.ALARM -> Tokens.CRIT_FG
    }

    fun label(severity: Severity, stale: Boolean): Int =
        if (stale || severity == Severity.NORMAL) Tokens.SUBTLE else valueText(severity, false)

    fun status(link: LinkState): Int = when (link) {
        is LinkState.Ready -> Tokens.ONLINE_FG
        is LinkState.Busy -> Tokens.MUTED
        is LinkState.Failed -> Tokens.CRIT_FG
        LinkState.Disconnected -> Tokens.SUBTLE
    }
}
