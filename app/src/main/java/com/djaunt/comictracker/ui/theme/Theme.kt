package com.djaunt.comictracker.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.djaunt.comictracker.R

/** Headline capitals: tall, condensed, one weight. For titles, headers and buttons. */
val BebasNeue = FontFamily(Font(R.font.bebas_neue))

/** A clean, slightly narrow sans for everything else. */
val Barlow = FontFamily(
    Font(R.font.barlow_regular),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_bold, FontWeight.Bold),
    Font(R.font.barlow_italic, style = FontStyle.Italic),
)

/** Colours the Material scheme has no slot for. */
@Immutable
data class ComicColors(
    /** The page behind everything. */
    val paper: Color,
    /** Panels (cards) sitting on the page. */
    val panel: Color,
    /** Thin outlines around panels and controls. */
    val ink: Color,
    /** The soft shadow under panels. */
    val shadow: Color,
    /** The one bright colour: buttons, ticks, progress. */
    val accent: Color,
    val onAccent: Color,
    /** The accent where it sits on the night-sky masthead. */
    val accentBright: Color,
    /** The masthead (top bars) and section headers. */
    val masthead: Color,
    val onMasthead: Color,
    /** A lighter night blue, for groups of issues. */
    val group: Color,
    /** Body text. */
    val text: Color,
    val gold: Color,
    val red: Color,
    val green: Color,
    /** Background of the "up next" comic. */
    val highlight: Color,
    /** The faint diagonal streaks on the page. */
    val streaks: Color,
    val dark: Boolean,
)

private val LightComic = ComicColors(
    paper = Color(0xFFEEF1F6),
    panel = Color(0xFFFFFFFF),
    ink = Color(0xFFD3DAE5),
    shadow = Color(0x1F0A1020),
    accent = Color(0xFF0476F2),
    onAccent = Color.White,
    accentBright = Color(0xFF3D9BFF),
    masthead = Color(0xFF0A1020),
    onMasthead = Color.White,
    group = Color(0xFF142342),
    text = Color(0xFF0A1020),
    gold = Color(0xFFF5B700),
    red = Color(0xFFE4002B),
    green = Color(0xFF13A05A),
    highlight = Color(0xFFE2EEFF),
    streaks = Color(0x0D0476F2),
    dark = false,
)

private val DarkComic = ComicColors(
    paper = Color(0xFF060A14),
    panel = Color(0xFF0F1728),
    ink = Color(0xFF1F2C45),
    shadow = Color(0x66000000),
    accent = Color(0xFF1F86FF),
    onAccent = Color.White,
    accentBright = Color(0xFF3D9BFF),
    masthead = Color(0xFF000000),
    onMasthead = Color.White,
    group = Color(0xFF142342),
    text = Color(0xFFE8EEF8),
    gold = Color(0xFFF5B700),
    red = Color(0xFFFF4D5E),
    green = Color(0xFF13A05A),
    highlight = Color(0xFF102A52),
    streaks = Color(0x0B3D9BFF),
    dark = true,
)

val LocalComicColors = staticCompositionLocalOf { LightComic }

object Comic {
    val colors: ComicColors @Composable get() = LocalComicColors.current

    /** Each built-in era's own colour, the same as on the website. */
    fun eraColor(builtIn: String?): Color? = when (builtIn) {
        "flashpoint" -> Color(0xFFF5B700)
        "new-52" -> Color(0xFFE4002B)
        "dc-rebirth" -> Color(0xFF0476F2)
        "infinite-frontier" -> Color(0xFF7C4DFF)
        "dawn-of-dc" -> Color(0xFFFF7A00)
        "all-in" -> Color(0xFF00B3A4)
        "absolute" -> Color(0xFFD4007A)
        else -> null
    }
}

private fun schemeFor(c: ComicColors) = if (c.dark) {
    darkColorScheme(
        primary = Color(0xFF5EAAFF),
        onPrimary = Color(0xFF001B3D),
        primaryContainer = c.highlight,
        onPrimaryContainer = Color(0xFFD6E6FF),
        secondary = c.accentBright,
        onSecondary = Color(0xFF001B3D),
        secondaryContainer = c.group,
        onSecondaryContainer = Color(0xFFD6E6FF),
        tertiary = c.gold,
        onTertiary = c.masthead,
        tertiaryContainer = Color(0xFF4A3A00),
        onTertiaryContainer = Color(0xFFFFE08A),
        background = c.paper,
        onBackground = c.text,
        surface = c.paper,
        onSurface = c.text,
        onSurfaceVariant = Color(0xFF97A3BA),
        surfaceContainerLowest = Color(0xFF03060D),
        surfaceContainerLow = Color(0xFF0B1220),
        surfaceContainer = c.panel,
        surfaceContainerHigh = Color(0xFF162036),
        surfaceContainerHighest = Color(0xFF1D2942),
        outline = Color(0xFF3A4A68),
        outlineVariant = c.ink,
        error = Color(0xFFFF8A8A),
    )
} else {
    lightColorScheme(
        primary = c.accent,
        onPrimary = c.onAccent,
        primaryContainer = c.highlight,
        onPrimaryContainer = c.text,
        secondary = c.group,
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFD6E4FA),
        onSecondaryContainer = Color(0xFF001B3D),
        tertiary = Color(0xFF7A5C00),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFFE08A),
        onTertiaryContainer = c.text,
        background = c.paper,
        onBackground = c.text,
        surface = c.paper,
        onSurface = c.text,
        onSurfaceVariant = Color(0xFF56607A),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = c.panel,
        surfaceContainer = c.panel,
        surfaceContainerHigh = Color(0xFFF4F6FA),
        surfaceContainerHighest = Color(0xFFE6EAF1),
        outline = Color(0xFF8792A8),
        outlineVariant = c.ink,
        error = Color(0xFFB3261E),
    )
}

private val ComicTypography = Typography().let { t ->
    fun TextStyle.caps(size: Int, spacing: Double = 0.8) =
        copy(fontFamily = BebasNeue, fontWeight = FontWeight.Normal, fontSize = size.sp, lineHeight = (size * 1.1).sp, letterSpacing = spacing.sp)
    fun TextStyle.body(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        copy(fontFamily = Barlow, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = 0.sp)
    Typography(
        displayLarge = t.displayLarge.caps(60),
        displayMedium = t.displayMedium.caps(48),
        displaySmall = t.displaySmall.caps(38),
        headlineLarge = t.headlineLarge.caps(34),
        headlineMedium = t.headlineMedium.caps(30),
        headlineSmall = t.headlineSmall.caps(26),
        titleLarge = t.titleLarge.caps(28),
        titleMedium = t.titleMedium.caps(21, 1.0),
        titleSmall = t.titleSmall.body(16, 20, FontWeight.Bold),
        bodyLarge = t.bodyLarge.body(17, 23),
        bodyMedium = t.bodyMedium.body(15, 20),
        bodySmall = t.bodySmall.body(13, 17),
        labelLarge = t.labelLarge.body(15, 20, FontWeight.SemiBold),
        labelMedium = t.labelMedium.body(13, 16, FontWeight.SemiBold),
        labelSmall = t.labelSmall.body(12, 16, FontWeight.SemiBold),
    )
}

// Sharp edges: barely-rounded corners everywhere.
private val ComicShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(2.dp),
    medium = RoundedCornerShape(3.dp),
    large = RoundedCornerShape(4.dp),
    extraLarge = RoundedCornerShape(6.dp),
)

@Composable
fun ComicTrackerTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val comic = if (dark) DarkComic else LightComic
    val scheme = schemeFor(comic)
    CompositionLocalProvider(LocalComicColors provides comic) {
        MaterialTheme(colorScheme = scheme, typography = ComicTypography, shapes = ComicShapes) {
            // Panels aren't Material surfaces, so set the default text colour once for everything.
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface, content = content)
        }
    }
}
