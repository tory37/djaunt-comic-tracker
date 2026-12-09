package com.djaunt.comictracker.ui.theme

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.djaunt.comictracker.R
import kotlin.math.ceil

// ---------------------------------------------------------------------------
// Drawing helpers
// ---------------------------------------------------------------------------

/** A panel: a soft shadow below, flat fill, thin outline. Draws behind the content. */
fun Modifier.comicPanel(
    color: Color,
    ink: Color,
    shadowColor: Color,
    shape: Shape = RectangleShape,
    border: Dp = 1.dp,
    shadow: Dp = 3.dp,
): Modifier = drawWithCache {
    val b = border.toPx()
    val s = shadow.toPx()
    // Inset by half the stroke so the whole outline stays inside the bounds (never clipped).
    val outline = shape.createOutline(Size(size.width - b, size.height - b), layoutDirection, this)
    val stroke = Stroke(b, join = StrokeJoin.Miter)
    onDrawBehind {
        translate(b / 2, b / 2) {
            if (s > 0f) {
                translate(0f, s) { drawOutline(outline, shadowColor.copy(alpha = shadowColor.alpha * 0.5f)) }
                translate(0f, s / 2) { drawOutline(outline, shadowColor) }
            }
            drawOutline(outline, color)
            if (b > 0f) drawOutline(outline, ink, style = stroke)
        }
    }
}

/** A solid bar down the left edge, the width of [width]. */
fun Modifier.leftStripe(color: Color, width: Dp = 4.dp): Modifier = drawWithContent {
    drawContent()
    drawRect(color, size = Size(width.toPx(), size.height))
}

/** Faint diagonal streaks, like light rain over a night city. A tiled shader, so it's cheap. */
fun Modifier.streaks(color: Color, spacing: Dp = 22.dp, width: Dp = 1.dp): Modifier = drawWithCache {
    val n = ceil(spacing.toPx()).toInt().coerceAtLeast(4)
    val tile = ImageBitmap(n, n)
    val canvas = androidx.compose.ui.graphics.Canvas(tile)
    val paint = Paint().apply { this.color = color; isAntiAlias = true; strokeWidth = width.toPx() }
    val f = n.toFloat()
    // Lines x + y = 0, n and 2n, so the tile joins up with its neighbours.
    canvas.drawLine(Offset(-1f, 1f), Offset(1f, -1f), paint)
    canvas.drawLine(Offset(0f, f), Offset(f, 0f), paint)
    canvas.drawLine(Offset(f - 1f, f + 1f), Offset(f + 1f, f - 1f), paint)
    val brush = ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
    onDrawBehind { drawRect(brush) }
}

/** The page every screen sits on. */
@Composable
fun Modifier.comicPage(): Modifier {
    val c = Comic.colors
    return background(c.paper).streaks(c.streaks)
}

/** A square with its top-right corner cut off: the panel shape. */
fun cutCorner(size: Dp = 12.dp) = CutCornerShape(topEnd = size)

/** Opposite corners cut: the button shape. */
fun cutButton(size: Dp = 10.dp) = CutCornerShape(topStart = size, bottomEnd = size)

// ---------------------------------------------------------------------------
// Components
// ---------------------------------------------------------------------------

/**
 * An outlined panel. With [onClick] it's pressable: it sinks onto its shadow
 * while held. [stripe] draws a bar of colour down its left edge.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ComicPanel(
    modifier: Modifier = Modifier,
    color: Color = Comic.colors.panel,
    shape: Shape = cutCorner(),
    border: Dp = 1.dp,
    shadow: Dp = 3.dp,
    stripe: Color? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Comic.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sink by animateDpAsState(if (pressed) shadow * 0.7f else 0.dp, label = "sink")
    Column(
        modifier
            .padding(bottom = shadow)
            .offset(0.dp, sink)
            .comicPanel(color, c.ink, c.shadow, shape, border, shadow - sink)
            .clip(shape)
            .then(if (stripe != null) Modifier.leftStripe(stripe, 5.dp) else Modifier)
            .then(
                if (onClick != null) {
                    Modifier.combinedClickable(
                        interactionSource = interaction,
                        indication = ripple(),
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                } else {
                    Modifier
                }
            ),
        content = content,
    )
}

/** Masthead lettering: plain capitals. */
@Composable
fun ComicTitle(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleLarge,
    fill: Color = Comic.colors.onMasthead,
    maxLines: Int = 1,
) {
    Text(
        text.uppercase(),
        style = style.copy(letterSpacing = 1.2.sp),
        color = fill,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * The app's name in the masthead: the Djaunt dragon in the theme's blue, the Djaunt wordmark above
 * [name]. The logo comes from the Djaunt branding repo as it is (its one-colour version), never redrawn.
 */
@Composable
fun DjauntTitle(name: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(R.drawable.djaunt_dragon),
            contentDescription = null,
            tint = Comic.colors.accentBright,
            modifier = Modifier.size(width = 38.dp, height = 34.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Icon(
                painterResource(R.drawable.djaunt_wordmark),
                contentDescription = "Djaunt",
                tint = Comic.colors.onMasthead,
                modifier = Modifier.size(width = 84.dp, height = 9.dp),
            )
            Spacer(Modifier.height(3.dp))
            ComicTitle(name, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

/** The night-sky masthead: a blue glow in the corner, faint streaks, and a coloured rule under it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComicTopBar(
    title: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    rule: Color = Comic.colors.accent,
    below: @Composable () -> Unit = {},
) {
    val c = Comic.colors
    Column(
        Modifier
            .background(c.masthead)
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(c.accent.copy(alpha = 0.35f), Color.Transparent),
                        center = Offset(size.width, 0f),
                        radius = size.width * 0.75f,
                    )
                )
            }
            .streaks(Color.White.copy(alpha = 0.035f), spacing = 16.dp)
    ) {
        TopAppBar(
            title = title,
            navigationIcon = navigationIcon,
            actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                titleContentColor = c.onMasthead,
                navigationIconContentColor = c.onMasthead,
                actionIconContentColor = c.onMasthead,
            ),
        )
        below()
        Box(Modifier.fillMaxWidth().height(3.dp).background(rule))
    }
}

/** A thin, square-ended progress bar. */
@Composable
fun ComicProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    fill: Color = Comic.colors.accent,
) {
    val c = Comic.colors
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .drawBehind {
                drawRect(c.ink)
                val w = size.width * fraction.coerceIn(0f, 1f)
                if (w > 0f) drawRect(fill, size = Size(w, size.height))
            }
    )
}

/** A square checkbox: blue with a white tick when checked. [state] Indeterminate shows a dash. */
@Composable
fun ComicCheckbox(
    state: ToggleableState,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    contentDescription: String? = null,
) {
    val c = Comic.colors
    val on = state == ToggleableState.On
    val toggle = if (onClick != null) {
        Modifier.triStateToggleable(state = state, role = Role.Checkbox, onClick = onClick)
    } else {
        Modifier
    }
    Box(modifier.size(48.dp).then(toggle), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(size)
                .comicPanel(
                    color = if (on) c.accent else c.panel,
                    ink = if (on) c.accent else MaterialTheme.colorScheme.outline,
                    shadowColor = Color.Transparent,
                    shape = RectangleShape,
                    border = 2.dp,
                    shadow = 0.dp,
                ),
            contentAlignment = Alignment.Center,
        ) {
            when (state) {
                ToggleableState.On -> Icon(Icons.Default.Check, contentDescription, tint = c.onAccent, modifier = Modifier.size(size - 4.dp))
                ToggleableState.Indeterminate -> Icon(Icons.Default.Remove, contentDescription, tint = c.accent, modifier = Modifier.size(size - 6.dp))
                ToggleableState.Off -> Unit
            }
        }
    }
}

@Composable
fun ComicCheckbox(checked: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier) =
    ComicCheckbox(ToggleableState(checked), onClick, modifier)

/** A pressable button with two corners cut off and capitals on it. */
@Composable
fun ComicButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = Comic.colors.accent,
    contentColor: Color = Comic.colors.onAccent,
    shadow: Dp = 0.dp,
    textStyle: TextStyle = MaterialTheme.typography.titleMedium,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = cutButton()
    val fill = when {
        !enabled -> MaterialTheme.colorScheme.surfaceContainerHighest
        pressed -> lerp(color, Color.Black, 0.18f)
        else -> color
    }
    Row(
        modifier
            .then(if (shadow > 0.dp && enabled) Modifier.shadow(shadow, shape) else Modifier)
            .clip(shape)
            .background(fill)
            .then(if (color == Comic.colors.panel) Modifier.border(1.dp, MaterialTheme.colorScheme.outline, shape) else Modifier)
            .then(
                if (enabled) {
                    Modifier.combinedClickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (enabled) contentColor else MaterialTheme.colorScheme.onSurfaceVariant,
            LocalTextStyle provides textStyle,
        ) { content() }
    }
}

/** The big blue action button. */
@Composable
fun ComicFab(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ComicButton(
        onClick = onClick,
        modifier = modifier,
        shadow = 8.dp,
        textStyle = MaterialTheme.typography.headlineSmall,
    ) {
        Icon(icon, null, Modifier.size(24.dp))
        Spacer(Modifier.width(8.dp))
        Text(text.uppercase(), modifier = Modifier.padding(top = 2.dp))
    }
}

/** A small square label. Outlined when it's the colour of the panel under it. */
@Composable
fun ComicTag(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Comic.colors.panel,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    style: TextStyle = MaterialTheme.typography.labelMedium,
) {
    val c = Comic.colors
    Text(
        text,
        style = style,
        color = contentColor,
        maxLines = 1,
        modifier = modifier
            .comicPanel(color, if (color == c.panel) c.ink else color, Color.Transparent, RectangleShape, border = 1.dp, shadow = 0.dp)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** An eight-sided badge (a square with its corners cut), for numbers and short shouts. */
@Composable
fun ComicBadge(
    modifier: Modifier = Modifier,
    color: Color = Comic.colors.accent,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier.background(color, CutCornerShape(28)),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** A callout: a tinted box with a bar of the accent colour down its left edge. */
@Composable
fun Callout(modifier: Modifier = Modifier, color: Color = Comic.colors.highlight, content: @Composable BoxScope.() -> Unit) {
    val c = Comic.colors
    Box(
        modifier
            .background(color)
            .leftStripe(c.accent, 4.dp)
            .padding(start = 16.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        content = content,
    )
}

/** A dialog drawn as a panel with an accent rule along the top. Same slots as Material's AlertDialog. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ComicAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    val c = Comic.colors
    val shape = cutCorner(18.dp)
    BasicAlertDialog(onDismissRequest = onDismissRequest, modifier = modifier) {
        Column(
            Modifier
                .shadow(16.dp, shape)
                .clip(shape)
                .background(c.panel)
                .drawWithContent {
                    drawContent()
                    drawRect(c.accent, size = Size(size.width, 4.dp.toPx()))
                }
                .padding(start = 22.dp, end = 16.dp, top = 22.dp, bottom = 10.dp)
        ) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                if (title != null) {
                    ProvideTextStyle(MaterialTheme.typography.headlineSmall) { title() }
                    Spacer(Modifier.height(10.dp))
                }
                if (text != null) {
                    ProvideTextStyle(MaterialTheme.typography.bodyLarge) {
                        Box(Modifier.weight(1f, fill = false).padding(end = 6.dp)) { text() }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                FlowRow(
                    Modifier.align(Alignment.End),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                ) {
                    dismissButton?.invoke()
                    confirmButton()
                }
            }
        }
    }
}

/** Material's dropdown menu, squared off. */
@Composable
fun ComicMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Comic.colors
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        scrollState = scrollState,
        shape = RoundedCornerShape(2.dp),
        containerColor = c.panel,
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, c.ink),
        content = content,
    )
}

/** Text field colours that sit on the page: panel fill, thin outline, blue when focused. */
@Composable
fun comicFieldColors(): TextFieldColors {
    val c = Comic.colors
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = c.panel,
        unfocusedContainerColor = c.panel,
        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        focusedBorderColor = c.accent,
        focusedLabelColor = c.accent,
        cursorColor = c.accent,
    )
}

/** A thin rule. */
@Composable
fun InkRule(modifier: Modifier = Modifier, thickness: Dp = 1.dp, color: Color = Comic.colors.ink) {
    Box(modifier.fillMaxWidth().height(thickness).drawBehind { drawRect(color) })
}
