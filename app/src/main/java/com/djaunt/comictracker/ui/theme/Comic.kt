package com.djaunt.comictracker.ui.theme

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Drawing helpers
// ---------------------------------------------------------------------------

/** A comic panel: hard drop shadow, flat fill, ink outline. Draws behind the content. */
fun Modifier.comicPanel(
    color: Color,
    ink: Color,
    shadowColor: Color,
    shape: Shape = RectangleShape,
    border: Dp = 2.5.dp,
    shadow: Dp = 4.dp,
): Modifier = drawWithCache {
    val b = border.toPx()
    val s = shadow.toPx()
    // Inset by half the stroke so the whole outline stays inside the bounds (never clipped).
    val outline = shape.createOutline(Size(size.width - b, size.height - b), layoutDirection, this)
    val stroke = Stroke(b, join = StrokeJoin.Round)
    onDrawBehind {
        translate(b / 2, b / 2) {
            if (s > 0f) translate(s, s) { drawOutline(outline, shadowColor) }
            drawOutline(outline, color)
            if (b > 0f) drawOutline(outline, ink, style = stroke)
        }
    }
}

/**
 * Ben-Day halftone: a grid of dots on a 45° slant, growing from [from] to [to]
 * (fractions of [maxRadius]) across the width.
 */
fun Modifier.halftone(
    color: Color,
    spacing: Dp = 8.dp,
    maxRadius: Dp = 3.dp,
    from: Float = 0f,
    to: Float = 1f,
): Modifier = drawWithCache {
    val sp = spacing.toPx()
    val maxR = maxRadius.toPx()
    val path = Path()
    var row = 0
    var y = 0f
    while (y < size.height + sp) {
        var x = if (row % 2 == 0) 0f else sp / 2
        while (x < size.width + sp) {
            val t = (x / size.width).coerceIn(0f, 1f)
            val r = maxR * (from + (to - from) * t)
            if (r > 0.3f) path.addOval(Rect(Offset(x, y), r))
            x += sp
        }
        y += sp / 2
        row++
    }
    onDrawBehind { clipRect { drawPath(path, color) } }
}

/** An even sprinkle of tiny dots, like cheap newsprint. Drawn with a tiled shader, so it's cheap. */
fun Modifier.paperDots(color: Color, spacing: Dp = 7.dp, radius: Dp = 0.9.dp): Modifier = drawWithCache {
    val sp = ceil(spacing.toPx()).toInt().coerceAtLeast(2)
    val r = radius.toPx()
    val tile = ImageBitmap(sp, sp)
    val canvas = androidx.compose.ui.graphics.Canvas(tile)
    val paint = Paint().apply { this.color = color; isAntiAlias = true }
    canvas.drawCircle(Offset(sp / 4f, sp / 4f), r, paint)
    canvas.drawCircle(Offset(sp * 3 / 4f, sp * 3 / 4f), r, paint)
    val brush = ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
    onDrawBehind { drawRect(brush) }
}

/** The page every screen sits on. */
@Composable
fun Modifier.comicPage(): Modifier {
    val c = Comic.colors
    return background(c.paper).paperDots(c.dots)
}

// ---------------------------------------------------------------------------
// Shapes
// ---------------------------------------------------------------------------

/** A speech balloon with its tail on the top edge, pointing up and to the left. */
class SpeechBubbleShape(
    private val tailX: Dp = 26.dp,
    private val tailHeight: Dp = 12.dp,
    private val corner: Dp = 16.dp,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val th = tailHeight.toPx()
        val tx = tailX.toPx()
        val body = Path().apply {
            addRoundRect(RoundRect(Rect(0f, th, size.width, size.height), CornerRadius(corner.toPx())))
        }
        val tail = Path().apply {
            moveTo(tx, th + 2f)
            lineTo(tx - th * 0.6f, 0f)
            lineTo(tx + th * 1.4f, th + 2f)
            close()
        }
        Outline.Generic(Path.combine(PathOperation.Union, body, tail))
    }
}

/** A jagged starburst, for things worth shouting about. */
class BurstShape(private val points: Int = 12, private val inner: Float = 0.72f) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val cx = size.width / 2
        val cy = size.height / 2
        val path = Path()
        val n = points * 2
        for (i in 0 until n) {
            // Alternate long and short spikes, a little uneven, like it was inked by hand.
            val wobble = if (i % 4 == 0) 1f else if (i % 4 == 2) 0.92f else 1f
            val r = if (i % 2 == 0) wobble else inner
            val a = -PI / 2 + i * 2 * PI / n
            val x = cx + (cx * r * cos(a)).toFloat()
            val y = cy + (cy * r * sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

// ---------------------------------------------------------------------------
// Components
// ---------------------------------------------------------------------------

/**
 * An outlined comic panel. With [onClick] it's pressable: it sinks into its
 * shadow while held.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ComicPanel(
    modifier: Modifier = Modifier,
    color: Color = Comic.colors.panel,
    shape: Shape = RoundedCornerShape(3.dp),
    border: Dp = 2.5.dp,
    shadow: Dp = 5.dp,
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
            .padding(end = shadow, bottom = shadow)
            .offset(sink, sink)
            .comicPanel(color, c.ink, c.shadow, shape, border, shadow - sink)
            .clip(shape)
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

/** Title lettering: coloured fill, thick ink outline and a drop shadow. */
@Composable
fun ComicTitle(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleLarge,
    fill: Color = Comic.colors.yellow,
    outline: Color = Comic.colors.ink,
    maxLines: Int = 1,
) {
    val px = with(LocalDensity.current) { 4.dp.toPx() }
    val strokeStyle = style.copy(drawStyle = Stroke(width = px, join = StrokeJoin.Round))
    Box(modifier) {
        Text(text, style = strokeStyle, color = outline, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.offset(2.dp, 2.dp))
        Text(text, style = strokeStyle, color = outline, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        Text(text, style = style, color = fill, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** The red masthead with halftone shading and an ink rule under it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComicTopBar(
    title: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    below: @Composable () -> Unit = {},
) {
    val c = Comic.colors
    Column(
        Modifier
            .background(c.red)
            .halftone(Color.Black.copy(alpha = 0.16f), spacing = 9.dp, maxRadius = 3.4.dp, from = -0.2f, to = 1f)
    ) {
        TopAppBar(
            title = title,
            navigationIcon = navigationIcon,
            actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                titleContentColor = Color.White,
                navigationIconContentColor = Color.White,
                actionIconContentColor = Color.White,
            ),
        )
        below()
        Box(Modifier.fillMaxWidth().height(3.dp).background(c.ink))
    }
}

/** A thick, outlined progress bar with a halftone track. */
@Composable
fun ComicProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 14.dp,
    fill: Color = Comic.colors.red,
) {
    val c = Comic.colors
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .drawWithCache {
                val b = 2.dp.toPx()
                val r = CornerRadius(3.dp.toPx())
                val inner = Rect(b / 2, b / 2, size.width - b / 2, size.height - b / 2)
                val filled = inner.copy(right = inner.left + inner.width * fraction.coerceIn(0f, 1f))
                val shine = filled.copy(top = filled.top + b, bottom = filled.top + b + size.height * 0.18f)
                    .let { it.copy(left = it.left + b * 1.5f, right = (it.right - b * 1.5f).coerceAtLeast(it.left + b * 1.5f)) }
                onDrawBehind {
                    drawRoundRect(c.panel, inner.topLeft, inner.size, r)
                    if (filled.width > 0f) {
                        drawRoundRect(fill, filled.topLeft, filled.size, r)
                        drawRoundRect(Color.White.copy(alpha = 0.35f), shine.topLeft, shine.size, CornerRadius(shine.height / 2))
                    }
                    drawRoundRect(c.ink, inner.topLeft, inner.size, r, style = Stroke(b))
                }
            }
    )
}

/** A chunky checkbox: red with a white tick when checked. [state] Indeterminate shows a dash. */
@Composable
fun ComicCheckbox(
    state: ToggleableState,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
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
                    color = if (on) c.red else c.panel,
                    ink = c.ink,
                    shadowColor = c.shadow,
                    shape = RoundedCornerShape(4.dp),
                    border = 2.dp,
                    shadow = if (on) 0.dp else 2.dp,
                ),
            contentAlignment = Alignment.Center,
        ) {
            when (state) {
                ToggleableState.On -> Icon(Icons.Default.Check, contentDescription, tint = Color.White, modifier = Modifier.size(size - 4.dp))
                ToggleableState.Indeterminate -> Icon(Icons.Default.Remove, contentDescription, tint = c.red, modifier = Modifier.size(size - 6.dp))
                ToggleableState.Off -> Unit
            }
        }
    }
}

@Composable
fun ComicCheckbox(checked: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier) =
    ComicCheckbox(ToggleableState(checked), onClick, modifier)

/** A pressable, outlined button with lettering. */
@Composable
fun ComicButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = Comic.colors.red,
    contentColor: Color = Color.White,
    shadow: Dp = 4.dp,
    textStyle: TextStyle = MaterialTheme.typography.titleMedium,
    content: @Composable RowScope.() -> Unit,
) {
    val c = Comic.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sink by animateDpAsState(if (pressed && enabled) shadow * 0.8f else 0.dp, label = "sink")
    val shape = RoundedCornerShape(5.dp)
    val fill = if (enabled) color else MaterialTheme.colorScheme.surfaceContainerHighest
    Row(
        modifier
            .padding(end = shadow, bottom = shadow)
            .offset(sink, sink)
            .comicPanel(fill, c.ink, c.shadow, shape, 2.5.dp, if (enabled) shadow - sink else 0.dp)
            .clip(shape)
            .then(
                if (enabled) {
                    Modifier.combinedClickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (enabled) contentColor else MaterialTheme.colorScheme.onSurfaceVariant,
            LocalTextStyle provides textStyle,
        ) { content() }
    }
}

/** The big yellow action button. */
@Composable
fun ComicFab(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Comic.colors
    ComicButton(
        onClick = onClick,
        modifier = modifier,
        color = c.yellow,
        contentColor = c.onCaption,
        shadow = 5.dp,
        textStyle = MaterialTheme.typography.headlineSmall,
    ) {
        Icon(icon, null, Modifier.size(26.dp))
        Spacer(Modifier.width(8.dp))
        Text(text.uppercase())
    }
}

/** A small outlined label, optionally tilted, like a sticker slapped on the page. */
@Composable
fun ComicTag(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Comic.colors.panel,
    contentColor: Color = Comic.colors.ink,
    tilt: Float = 0f,
    style: TextStyle = MaterialTheme.typography.labelMedium,
) {
    val c = Comic.colors
    Text(
        text,
        style = style,
        color = contentColor,
        maxLines = 1,
        modifier = modifier
            .rotate(tilt)
            .comicPanel(color, c.ink, c.shadow, RoundedCornerShape(3.dp), border = 1.5.dp, shadow = 2.dp)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** Text in a starburst. */
@Composable
fun ComicBurst(
    modifier: Modifier = Modifier,
    color: Color = Comic.colors.yellow,
    points: Int = 12,
    content: @Composable BoxScope.() -> Unit,
) {
    val c = Comic.colors
    Box(
        modifier.comicPanel(color, c.ink, c.shadow, BurstShape(points), border = 2.dp, shadow = 3.dp),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** A speech balloon around [content]. */
@Composable
fun SpeechBubble(modifier: Modifier = Modifier, color: Color = Comic.colors.panel, content: @Composable BoxScope.() -> Unit) {
    val c = Comic.colors
    Box(
        modifier
            .comicPanel(color, c.ink, c.shadow, SpeechBubbleShape(), border = 2.dp, shadow = 0.dp)
            .padding(start = 14.dp, end = 14.dp, top = 12.dp + 8.dp, bottom = 9.dp),
        content = content,
    )
}

/** A dialog drawn as a comic panel. Same slots as Material's AlertDialog. */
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
    BasicAlertDialog(onDismissRequest = onDismissRequest, modifier = modifier) {
        Column(
            Modifier
                .padding(end = 6.dp, bottom = 6.dp)
                .comicPanel(c.panel, c.ink, c.shadow, RoundedCornerShape(4.dp), border = 3.dp, shadow = 6.dp)
                .padding(start = 22.dp, end = 16.dp, top = 20.dp, bottom = 10.dp)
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

/** Material's dropdown menu, inked. */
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
        shape = RoundedCornerShape(4.dp),
        containerColor = c.panel,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(2.5.dp, c.ink),
        content = content,
    )
}

/** Text field colours that sit on the page: panel fill, ink outline, red when focused. */
@Composable
fun comicFieldColors(): TextFieldColors {
    val c = Comic.colors
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = c.panel,
        unfocusedContainerColor = c.panel,
        unfocusedBorderColor = if (c.dark) MaterialTheme.colorScheme.outline else c.ink,
        focusedBorderColor = c.red,
        focusedLabelColor = c.red,
        cursorColor = c.red,
    )
}

/** An ink rule. */
@Composable
fun InkRule(modifier: Modifier = Modifier, thickness: Dp = 2.dp, color: Color = Comic.colors.ink) {
    Box(modifier.fillMaxWidth().height(thickness).drawBehind { drawRect(color) })
}
