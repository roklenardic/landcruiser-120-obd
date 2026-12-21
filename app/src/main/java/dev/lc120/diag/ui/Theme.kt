package dev.lc120.diag.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import dev.lc120.diag.R
import dev.lc120.diag.dashboard.Severity
import dev.lc120.diag.theme.Tokens

/** AdvTracker dark theme for Compose; colours come from [Tokens]. */
object C {
    val surface = Color(Tokens.SURFACE)
    val inset = Color(Tokens.INSET)
    val raised = Color(Tokens.RAISED)
    val hairline = Color(Tokens.HAIRLINE)
    val text = Color(Tokens.TEXT)
    val muted = Color(Tokens.MUTED)
    val subtle = Color(Tokens.SUBTLE)
    val orange = Color(Tokens.ORANGE)
    val orangeText = Color(Tokens.ORANGE_TEXT)
    val recBg = Color(Tokens.REC_BG)
    val onlineFg = Color(Tokens.ONLINE_FG)
    val warn = Color(Tokens.WARN)
    val warnBg = Color(Tokens.WARN_BG)
    val warnFg = Color(Tokens.WARN_FG)
    val crit = Color(Tokens.CRIT)
    val critBg = Color(Tokens.CRIT_BG)
    val critFg = Color(Tokens.CRIT_FG)

    /** Tile colours for a gauge: (background, border, foreground, trend line). Normal stays grey. */
    fun tile(severity: Severity, stale: Boolean): List<Color> = when {
        stale -> listOf(raised, hairline, subtle, subtle)
        severity == Severity.ALARM -> listOf(critBg, crit, critFg, crit)
        severity == Severity.WARN -> listOf(warnBg, warn, warnFg, warn)
        else -> listOf(raised, hairline, text, muted)
    }
}

val Inter = FontFamily(Font(R.font.inter_regular, FontWeight.Normal), Font(R.font.inter_bold, FontWeight.Bold))
val Montserrat = FontFamily(Font(R.font.montserrat_bold, FontWeight.Bold))
val Mono = FontFamily(Font(R.font.jetbrains_mono_regular, FontWeight.Normal), Font(R.font.jetbrains_mono_bold, FontWeight.Bold))

private val scheme = darkColorScheme(
    primary = C.orange,
    onPrimary = C.surface,
    primaryContainer = C.recBg,
    onPrimaryContainer = C.orangeText,
    secondary = C.orangeText,
    onSecondary = C.surface,
    tertiary = C.muted,
    background = C.surface,
    onBackground = C.text,
    surface = C.surface,
    onSurface = C.text,
    surfaceVariant = C.raised,
    onSurfaceVariant = C.muted,
    surfaceContainerLowest = C.inset,
    surfaceContainerLow = C.raised,
    surfaceContainer = C.raised,
    surfaceContainerHigh = C.raised,
    surfaceContainerHighest = C.raised,
    outline = C.subtle,
    outlineVariant = C.hairline,
    error = C.critFg,
    onError = C.surface,
)

private val typography = Typography().let { t ->
    t.copy(
        headlineSmall = t.headlineSmall.copy(fontFamily = Montserrat, fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontFamily = Montserrat, fontWeight = FontWeight.Bold),
        titleMedium = t.titleMedium.copy(fontFamily = Inter, fontWeight = FontWeight.Bold),
        titleSmall = t.titleSmall.copy(fontFamily = Inter, fontWeight = FontWeight.Bold),
        bodyLarge = t.bodyLarge.copy(fontFamily = Inter),
        bodyMedium = t.bodyMedium.copy(fontFamily = Inter),
        bodySmall = t.bodySmall.copy(fontFamily = Inter),
        labelLarge = t.labelLarge.copy(fontFamily = Inter, fontWeight = FontWeight.Bold),
        labelMedium = t.labelMedium.copy(fontFamily = Inter),
        labelSmall = t.labelSmall.copy(fontFamily = Inter),
    )
}

/** Always dark: the app is used in a cab and at night. */
@Composable
fun DiagTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography) {
        Surface(Modifier.fillMaxSize(), color = C.surface, content = content)
    }
}
