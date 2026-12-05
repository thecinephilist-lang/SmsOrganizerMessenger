package app.smsorganizer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import app.smsorganizer.data.AppSettings
import app.smsorganizer.data.Look
import app.smsorganizer.data.ThemeMode

data class PersianColor(val name: String, val color: Color)

/** The only colors the slider / theme creator can pick: the Persian range. */
val PersianPalette = listOf(
    PersianColor("Persian red", Color(0xFFCC3333)),
    PersianColor("Persian orange", Color(0xFFD99058)),
    PersianColor("Persian green", Color(0xFF00A693)),
    PersianColor("Persian blue", Color(0xFF1C39BB)),
    PersianColor("Persian indigo", Color(0xFF32127A)),
    PersianColor("Persian plum", Color(0xFF701C1C)),
    PersianColor("Persian rose", Color(0xFFFE28A2)),
    PersianColor("Persian pink", Color(0xFFF77FBE)),
)

fun persian(i: Int) = PersianPalette[i.coerceIn(0, PersianPalette.lastIndex)].color

/** Resolves (primary, accent) from either the quick slider or the active user-made theme. */
fun seedColors(s: AppSettings): Pair<Color, Color> {
    val t = s.customThemes.getOrNull(s.activeCustomTheme)
    return if (t != null) persian(t.primaryIdx) to persian(t.accentIdx) else persian(s.persianIdx).let { it to it }
}

fun buildScheme(primary: Color, accent: Color, dark: Boolean, look: Look): ColorScheme {
    val ios = look == Look.IOS
    val bg = if (dark) (if (ios) Color.Black else Color(0xFF141218)) else (if (ios) Color(0xFFF2F2F7) else Color(0xFFFEF7FF))
    val card = if (dark) (if (ios) Color(0xFF1C1C1E) else Color(0xFF211F26)) else (if (ios) Color.White else Color(0xFFF3EDF7))
    val text = if (dark) Color(0xFFF2F2F2) else Color(0xFF1C1B1F)
    val sub = if (dark) Color(0xFFA4A4AC) else Color(0xFF6B6B72)
    val p = if (dark) lerp(primary, Color.White, 0.4f) else primary
    val a = if (dark) lerp(accent, Color.White, 0.4f) else accent
    fun on(c: Color) = if (c.luminance() > 0.45f) Color(0xFF1A1A1A) else Color.White
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = p, onPrimary = on(p),
        primaryContainer = lerp(bg, p, if (dark) 0.28f else 0.16f), onPrimaryContainer = text,
        secondary = a, onSecondary = on(a), secondaryContainer = lerp(bg, a, if (dark) 0.28f else 0.16f), onSecondaryContainer = text,
        background = bg, onBackground = text, surface = bg, onSurface = text, onSurfaceVariant = sub,
        surfaceVariant = card, surfaceContainer = card, surfaceContainerHigh = card, surfaceContainerHighest = card,
        outlineVariant = if (dark) Color(0x1AFFFFFF) else Color(0x14000000),
    )
}

@Composable
fun OrganizerTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.AUTO -> isSystemInDarkTheme()
    }
    val (p, a) = seedColors(settings)
    val r = if (settings.look == Look.IOS) 12.dp else 16.dp
    val d = LocalDensity.current
    // "Text size" in Settings multiplies the system font scale, so it respects both.
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * settings.fontScale.coerceIn(0.7f, 1.6f))) {
        MaterialTheme(
            colorScheme = buildScheme(p, a, dark, settings.look),
            shapes = Shapes(small = RoundedCornerShape(r / 2), medium = RoundedCornerShape(r), large = RoundedCornerShape(r + 4.dp)),
            content = content,
        )
    }
}
