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

/** Comic lettering, for titles, headers and buttons. Has one (heavy) weight. */
val Bangers = FontFamily(Font(R.font.bangers))

/** A readable comic-style face for everything else. */
val ComicNeue = FontFamily(
    Font(R.font.comic_neue_regular),
    Font(R.font.comic_neue_bold, FontWeight.Bold),
    Font(R.font.comic_neue_italic, style = FontStyle.Italic),
)

/** Colours the Material scheme has no slot for. */
@Immutable
data class ComicColors(
    /** The page behind everything: newsprint. */
    val paper: Color,
    /** Panels (cards) sitting on the page. */
    val panel: Color,
    /** Outlines. */
    val ink: Color,
    /** Hard drop shadows under panels. */
    val shadow: Color,
    val red: Color,
    val yellow: Color,
    val blue: Color,
    /** Narration caption boxes (section headers). */
    val caption: Color,
    val onCaption: Color,
    /** Background of the "up next" comic. */
    val highlight: Color,
    /** Halftone dots on the page. */
    val dots: Color,
    val dark: Boolean,
)

private val LightComic = ComicColors(
    paper = Color(0xFFF5EBD3),
    panel = Color(0xFFFFFCF5),
    ink = Color(0xFF17151A),
    shadow = Color(0xFF17151A),
    red = Color(0xFFD7262B),
    yellow = Color(0xFFFFD43B),
    blue = Color(0xFF1D5FC4),
    caption = Color(0xFFFFE873),
    onCaption = Color(0xFF17151A),
    highlight = Color(0xFFFFF1A6),
    dots = Color(0xFFD9C9A3),
    dark = false,
)

private val DarkComic = ComicColors(
    paper = Color(0xFF1E1A24),
    panel = Color(0xFF2C2733),
    ink = Color(0xFF050407),
    shadow = Color(0xFF050407),
    red = Color(0xFFE8363B),
    yellow = Color(0xFFFFD43B),
    blue = Color(0xFF2D6AD1),
    caption = Color(0xFFFFE066),
    onCaption = Color(0xFF17151A),
    highlight = Color(0xFF4A3F17),
    dots = Color(0xFF2A2531),
    dark = true,
)

val LocalComicColors = staticCompositionLocalOf { LightComic }

object Comic {
    val colors: ComicColors @Composable get() = LocalComicColors.current
}

private fun schemeFor(c: ComicColors) = if (c.dark) {
    darkColorScheme(
        primary = Color(0xFFFF6B6E),
        onPrimary = Color(0xFF2A0002),
        primaryContainer = c.highlight,
        onPrimaryContainer = Color(0xFFFFE9A8),
        secondary = c.blue,
        onSecondary = Color.White,
        secondaryContainer = Color(0xFF203B66),
        onSecondaryContainer = Color(0xFFDCE6FF),
        tertiary = c.yellow,
        onTertiary = c.onCaption,
        tertiaryContainer = Color(0xFF5A4A10),
        onTertiaryContainer = Color(0xFFFFE9A8),
        background = c.paper,
        onBackground = Color(0xFFF3EBDD),
        surface = c.paper,
        onSurface = Color(0xFFF3EBDD),
        onSurfaceVariant = Color(0xFFBDB3A4),
        surfaceContainerLowest = Color(0xFF18151D),
        surfaceContainerLow = Color(0xFF241F2A),
        surfaceContainer = c.panel,
        surfaceContainerHigh = Color(0xFF353040),
        surfaceContainerHighest = Color(0xFF3E3849),
        outline = Color(0xFF8C8478),
        outlineVariant = Color(0xFF4A4452),
        error = Color(0xFFFF8A80),
    )
} else {
    lightColorScheme(
        primary = c.red,
        onPrimary = Color.White,
        primaryContainer = c.highlight,
        onPrimaryContainer = c.ink,
        secondary = c.blue,
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFD3E2FF),
        onSecondaryContainer = Color(0xFF00204F),
        tertiary = Color(0xFF8A6A00),
        onTertiary = Color.White,
        tertiaryContainer = c.caption,
        onTertiaryContainer = c.ink,
        background = c.paper,
        onBackground = c.ink,
        surface = c.paper,
        onSurface = c.ink,
        onSurfaceVariant = Color(0xFF62584A),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = c.panel,
        surfaceContainer = c.panel,
        surfaceContainerHigh = Color(0xFFF9F0DC),
        surfaceContainerHighest = Color(0xFFF1E5C9),
        outline = c.ink,
        outlineVariant = Color(0xFFCDBE9C),
        error = Color(0xFFB3261E),
    )
}

private val ComicTypography = Typography().let { t ->
    fun TextStyle.letters(size: Int, spacing: Double = 1.0) =
        copy(fontFamily = Bangers, fontWeight = FontWeight.Normal, fontSize = size.sp, letterSpacing = spacing.sp)
    fun TextStyle.body(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        copy(fontFamily = ComicNeue, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = 0.sp)
    Typography(
        displayLarge = t.displayLarge.letters(57),
        displayMedium = t.displayMedium.letters(45),
        displaySmall = t.displaySmall.letters(36),
        headlineLarge = t.headlineLarge.letters(32),
        headlineMedium = t.headlineMedium.letters(28),
        headlineSmall = t.headlineSmall.letters(24),
        titleLarge = t.titleLarge.letters(26),
        titleMedium = t.titleMedium.letters(20, 0.8),
        titleSmall = t.titleSmall.body(16, 20, FontWeight.Bold),
        bodyLarge = t.bodyLarge.body(17, 22),
        bodyMedium = t.bodyMedium.body(15, 20),
        bodySmall = t.bodySmall.body(13, 17),
        labelLarge = t.labelLarge.body(15, 20, FontWeight.Bold),
        labelMedium = t.labelMedium.body(13, 16, FontWeight.Bold),
        labelSmall = t.labelSmall.body(12, 16, FontWeight.Bold),
    )
}

// Comic panels are boxes: keep corners tight.
private val ComicShapes = Shapes(
    extraSmall = RoundedCornerShape(3.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(10.dp),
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
