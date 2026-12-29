package dev.minimal.launcher.ui

import android.graphics.Typeface
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import dev.minimal.launcher.R
import dev.minimal.launcher.data.Store
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class LTheme(val bg: Color, val fg: Color, val eink: Boolean = false) {
    val dim get() = fg.copy(alpha = 0.55f)
    val faint get() = fg.copy(alpha = 0.18f)
    val card get() = fg.copy(alpha = 0.08f)
    val isLight get() = bg.luminance() > 0.5f
}

val presetThemes = listOf(
    LTheme(Color.Black, Color.White),
    LTheme(Color.White, Color.Black),
    LTheme(Color(0xFF2F4550), Color.White),
    LTheme(Color(0xFF3ECBBA), Color.White),
    LTheme(Color(0xFF8FE0D6), Color.Black),
    LTheme(Color(0xFFF2C14E), Color.Black),
    LTheme(Color(0xFFF49D5B), Color.Black),
    LTheme(Color(0xFFEE6352), Color.White),
)
const val THEME_EINK = 8
const val THEME_SYSTEM = 9
const val THEME_CUSTOM = 10

@Composable
fun currentTheme(): LTheme {
    val dark = isSystemInDarkTheme()
    return when (val t = Store.theme) {
        in presetThemes.indices -> presetThemes[t]
        THEME_EINK -> LTheme(Color.White, Color.Black, eink = true)
        THEME_SYSTEM -> if (dark) presetThemes[0] else presetThemes[1]
        else -> LTheme(Color(Store.customBg), if (Store.customDarkText) Color.Black else Color.White)
    }
}

val fontNames = listOf("Default", "Monospace", "Condensed", "Light", "Medium", "Thin", "Goldman", "Architect", "Orbitron", "OpenDyslexic")

fun fontFamily(i: Int): Pair<FontFamily, FontWeight> = when (i) {
    1 -> FontFamily.Monospace to FontWeight.Normal
    2 -> FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL)) to FontWeight.Normal
    3 -> FontFamily.SansSerif to FontWeight.Light
    4 -> FontFamily.SansSerif to FontWeight.Medium
    5 -> FontFamily.SansSerif to FontWeight.Thin
    6 -> FontFamily(Font(R.font.goldman)) to FontWeight.Normal
    7 -> FontFamily(Font(R.font.architect)) to FontWeight.Normal
    8 -> FontFamily(Font(R.font.orbitron)) to FontWeight.Normal
    9 -> FontFamily(Font(R.font.opendyslexic)) to FontWeight.Normal
    else -> FontFamily.SansSerif to FontWeight.Normal
}

val fontSizeNames = listOf("S", "M", "L", "XL")
private val sizeScale = listOf(0.85f, 1f, 1.15f, 1.3f)

val LocalT = staticCompositionLocalOf { presetThemes[0] }
val LocalScale = staticCompositionLocalOf { 1f }

/** Scaled text size. */
@Composable
fun sz(v: Int): TextUnit = (v * LocalScale.current).sp

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val t = currentTheme()
    val (fam, w) = fontFamily(Store.font)
    val scheme = if (t.isLight) lightColorScheme(
        primary = t.fg, onPrimary = t.bg, background = t.bg, onBackground = t.fg, surface = t.bg, onSurface = t.fg,
        surfaceVariant = t.card, onSurfaceVariant = t.dim, outline = t.dim, secondary = t.fg, onSecondary = t.bg,
        surfaceContainerHigh = t.bg, surfaceContainerHighest = t.faint, primaryContainer = t.faint, onPrimaryContainer = t.fg,
        tertiaryContainer = t.faint, secondaryContainer = t.faint, onSecondaryContainer = t.fg,
    ) else darkColorScheme(
        primary = t.fg, onPrimary = t.bg, background = t.bg, onBackground = t.fg, surface = t.bg, onSurface = t.fg,
        surfaceVariant = t.card, onSurfaceVariant = t.dim, outline = t.dim, secondary = t.fg, onSecondary = t.bg,
        surfaceContainerHigh = t.bg, surfaceContainerHighest = t.faint, primaryContainer = t.faint, onPrimaryContainer = t.fg,
        tertiaryContainer = t.faint, secondaryContainer = t.faint, onSecondaryContainer = t.fg,
    )
    val base = TextStyle(fontFamily = fam, fontWeight = w, color = t.fg)
    val typo = MaterialTheme.typography.let { ty ->
        ty.copy(
            bodyLarge = ty.bodyLarge.merge(base), bodyMedium = ty.bodyMedium.merge(base), bodySmall = ty.bodySmall.merge(base),
            titleLarge = ty.titleLarge.merge(base), titleMedium = ty.titleMedium.merge(base), titleSmall = ty.titleSmall.merge(base),
            labelLarge = ty.labelLarge.merge(base), labelMedium = ty.labelMedium.merge(base), labelSmall = ty.labelSmall.merge(base),
            headlineSmall = ty.headlineSmall.merge(base), headlineMedium = ty.headlineMedium.merge(base),
        )
    }
    MaterialTheme(colorScheme = scheme, typography = typo) {
        CompositionLocalProvider(LocalT provides t, LocalScale provides sizeScale[Store.fontSize.coerceIn(0, 3)]) {
            content()
        }
    }
}

// ---------- time & date formats ----------
val timeFormatNames = listOf("System", "3:28", "15:28", "3:28 PM")
val dateFormatNames = listOf("Wednesday, 16th December", "Wed, 16 Dec", "16 December", "16.12.2026", "12/16/2026", "Wednesday", "Hidden")

fun formatTime(d: Date, idx: Int, system24: Boolean): String = when (idx) {
    1 -> SimpleDateFormat("h:mm", Locale.US).format(d)
    2 -> SimpleDateFormat("HH:mm", Locale.US).format(d)
    3 -> SimpleDateFormat("h:mm a", Locale.US).format(d)
    else -> SimpleDateFormat(if (system24) "HH:mm" else "h:mm", Locale.US).format(d)
}

private fun ordinal(n: Int) = n.toString() + when {
    n % 100 in 11..13 -> "th"
    n % 10 == 1 -> "st"
    n % 10 == 2 -> "nd"
    n % 10 == 3 -> "rd"
    else -> "th"
}

fun formatDate(d: Date, idx: Int): String {
    val c = Calendar.getInstance().apply { time = d }
    val day = c.get(Calendar.DAY_OF_MONTH)
    return when (idx) {
        1 -> SimpleDateFormat("EEE, d MMM", Locale.US).format(d)
        2 -> SimpleDateFormat("d MMMM", Locale.US).format(d)
        3 -> SimpleDateFormat("dd.MM.yyyy", Locale.US).format(d)
        4 -> SimpleDateFormat("MM/dd/yyyy", Locale.US).format(d)
        5 -> SimpleDateFormat("EEEE", Locale.US).format(d)
        6 -> ""
        else -> SimpleDateFormat("EEEE", Locale.US).format(d) + ", " + ordinal(day) + " " + SimpleDateFormat("MMMM", Locale.US).format(d)
    }
}

fun hhmm(minutes: Int): String = "%02d:%02d".format(minutes / 60 % 24, minutes % 60)
