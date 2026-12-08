package com.minseo.piyakbank.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.platform.LocalDensity

/** The parts of the sticker look that follow light and dark mode: outlines with their hard shadow, and the empty part of a progress bar. */
internal data class StickerColors(val line: Color, val track: Color)
internal val LocalSticker = staticCompositionLocalOf { StickerColors(WarmInk, Color.White) }

/**
 * The B-3 sticker: a bright shape with a dark outline and a hard shadow down and to the
 * right, like a sticker on a toy box. The shadow is drawn outside the layout bounds, so a
 * sticker takes no more room than its shape. `depth` 0 draws the outline without a shadow.
 */
internal fun Modifier.stickerShape(fill: Color, line: Color, radius: Dp, depth: Dp, width: Dp = 2.5.dp, shade: Color = line): Modifier = drawBehind {
    val r = min(radius.toPx(), size.minDimension / 2)
    val d = depth.toPx()
    if (d > 0) drawRoundRect(shade, topLeft = Offset(d, d), size = size, cornerRadius = CornerRadius(r))
    drawRoundRect(fill, cornerRadius = CornerRadius(r))
    val w = width.toPx()
    if (w > 0) drawRoundRect(line, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), cornerRadius = CornerRadius(max(0f, r - w / 2)), style = Stroke(w))
}

@Composable
internal fun Modifier.sticker(fill: Color = MaterialTheme.colorScheme.surface, radius: Dp = 18.dp, depth: Dp = 3.dp, width: Dp = 2.5.dp, shade: Color? = null): Modifier {
    val line = LocalSticker.current.line
    return stickerShape(fill, line, radius, depth, width, shade ?: line)
}

/** What is written on a sticker: the page's text colour on a plain card, ink on every bright fill. */
@Composable
internal fun inkOn(fill: Color): Color = with(MaterialTheme.colorScheme) { if (fill == surface || fill == background || fill == surfaceVariant) onSurface else WarmInk }

/** The fills that stay the same in the dark. */
private fun bright(fill: Color) = fill == Sunflower || fill == Mint || fill == Lavender || fill == Peach || fill == Color.White

/**
 * What stands on a sticker. A bright sticker looks the same in the dark, so everything on it
 * (soft text, accents, the empty part of a progress bar) keeps the light colours there.
 */
@Composable
internal fun OnSticker(fill: Color, contentColor: Color = inkOn(fill), content: @Composable () -> Unit) {
    if (!bright(fill)) CompositionLocalProvider(LocalContentColor provides contentColor, content = content)
    else {
        val sticker = LocalSticker.current
        MaterialTheme(colorScheme = LightColors) {
            CompositionLocalProvider(LocalContentColor provides contentColor, LocalSticker provides sticker.copy(track = Color.White), content = content)
        }
    }
}

/** The fixed bar under a sheet's scrolling part: a plain strip under an ink line. */
@Composable
internal fun SheetBar(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        Box(Modifier.fillMaxWidth().height(2.5.dp).background(LocalSticker.current.line))
        content()
    }
}

/** A picture panel: clipped to its shape, with the outline drawn on top so the picture never covers it, and a hard shadow. */
@Composable
internal fun Modifier.stickerPanel(radius: Dp = 28.dp, depth: Dp = 4.dp): Modifier {
    val line = LocalSticker.current.line
    val shape = RoundedCornerShape(radius)
    return drawBehind {
        val d = depth.toPx()
        drawRoundRect(line, topLeft = Offset(d, d), size = size, cornerRadius = CornerRadius(min(radius.toPx(), size.minDimension / 2)))
    }.clip(shape).border(2.5.dp, line, shape)
}

/** Mint paper with small dots, behind the room. */
internal fun Modifier.dotPaper(): Modifier = drawBehind {
    drawRect(Mint)
    val step = DotStep.toPx(); val radius = DotRadius.toPx(); val dot = WarmInk.copy(alpha = .13f)
    var x = DotFirst.toPx()
    while (x < size.width) {
        var y = DotFirst.toPx()
        while (y < size.height) { drawCircle(dot, radius, Offset(x, y)); y += step }
        x += step
    }
}

private val DotStep = 20.dp
private val DotFirst = 10.dp
private val DotRadius = 1.6.dp

/**
 * Where dotPaper's dots fall on a 3D view placed `at` inside the paper, for PiyakRoomView.dots: the
 * view covers the paper, while on iPhone the paper shows through SceneKit's clear background.
 */
@Composable
internal fun dotGrid(at: DpOffset?): FloatArray? {
    val density = LocalDensity.current
    return remember(at, density) {
        at?.let { offset ->
            with(density) {
                val step = DotStep.toPx()
                fun first(edge: Dp) = ((DotFirst - edge).toPx() % step + step) % step
                floatArrayOf(first(offset.x), first(offset.y), step, DotRadius.toPx())
            }
        }
    }
}

/** A sticker card or row. `inner` goes inside the outline, clipped to it: a click and its ripple belong there. */
@Composable
internal fun StickerBox(
    modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surface, radius: Dp = 18.dp, depth: Dp = 3.dp, width: Dp = 2.5.dp,
    inner: Modifier = Modifier, content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.sticker(color, radius, depth, width).clip(RoundedCornerShape(radius)).then(inner), propagateMinConstraints = true) {
        OnSticker(color) { content() }
    }
}

/**
 * The sticker button. Pressing pushes it into its shadow; a disabled one turns translucent, as on iPhone.
 */
@Composable
internal fun GameButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    color: Color = Sunflower, contentColor: Color = inkOn(color), shade: Color? = null,
    contentPadding: PaddingValues? = null,
    /** A smaller one for a panel or a dialog. */
    small: Boolean = false,
    /** A rounder corner than usual, such as half the size for a round button. */
    corner: Dp? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val radius = corner ?: if (small) 14.dp else 18.dp
    val depth = if (small) 3.dp else 4.dp
    val sink = depth - 1.dp
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // iOS GameButtonStyle: a 0.1-second ease-out press into the shadow, no ripple, and 45 % opacity when disabled.
    val push by animateFloatAsState(if (pressed && enabled) 1f else 0f, tween(100, easing = LinearOutSlowInEasing), label = "press")
    val line = LocalSticker.current.line
    Row(
        modifier
            .minimumInteractiveComponentSize()
            .graphicsLayer { val moved = sink.toPx() * push; translationX = moved; translationY = moved; alpha = if (enabled) 1f else .45f }
            .stickerShape(color, line, radius, depth - sink * push, shade = shade ?: line)
            .clip(RoundedCornerShape(radius))
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .defaultMinSize(minWidth = if (small) 44.dp else 58.dp, minHeight = if (small) 40.dp else 54.dp)
            .padding(contentPadding ?: if (small) PaddingValues(horizontal = 13.dp, vertical = 8.dp) else PaddingValues(horizontal = 14.dp, vertical = 15.dp)),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        OnSticker(color, contentColor) {
            ProvideTextStyle((if (small) MaterialTheme.typography.labelLarge else ButtonText).copy(textAlign = TextAlign.Center)) { content() }
        }
    }
}

/** iOS GameButtonStyle's label: Jua 19 on a 24-point line. */
internal val ButtonText = TextStyle(fontFamily = Jua, fontSize = 19.sp, lineHeight = 24.sp)

/** The plain white sticker button: a second choice next to the yellow one. */
@Composable
internal fun SoftButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    contentPadding: PaddingValues? = null, small: Boolean = false, content: @Composable RowScope.() -> Unit,
) = GameButton(onClick, modifier, enabled, MaterialTheme.colorScheme.surface, contentPadding = contentPadding, small = small, content = content)

/** The dark "finish" button of the work controls. */
@Composable
internal fun DarkButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    GameButton(onClick, modifier, enabled, WarmInk, Sunflower, DarkButtonShade, content = content)

/** An outlined progress bar. */
@Composable
internal fun StickerProgress(value: Float, modifier: Modifier = Modifier, fill: Color = Sunflower, height: Dp = 10.dp, track: Color = LocalSticker.current.track) {
    val line = LocalSticker.current.line
    val fraction = if (value.isFinite()) value.coerceIn(0f, 1f) else 0f
    Canvas(modifier.fillMaxWidth().height(height).semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }) {
        val round = CornerRadius(size.height / 2)
        val whole = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, round)) }
        clipPath(whole) {
            drawRect(track)
            drawRect(fill, size = Size(size.width * fraction, size.height))
        }
        val w = 2.dp.toPx()
        drawRoundRect(line, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), cornerRadius = CornerRadius(max(0f, size.height / 2 - w / 2)), style = Stroke(w))
    }
}

/** A small flat label such as a price or a state: Jua on a fill with a thin outline. */
@Composable
internal fun StickerTag(text: String, color: Color = MaterialTheme.colorScheme.surface, icon: ImageVector? = null, modifier: Modifier = Modifier) {
    Row(modifier.sticker(color, radius = 10.dp, depth = 0.dp, width = 2.dp).padding(horizontal = 9.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, Modifier.size(13.dp), tint = inkOn(color))
        Text(text, style = MaterialTheme.typography.labelMedium, color = inkOn(color))
    }
}

/** The app's own tab bar: an outlined white bar whose current tab is a yellow sticker. */
@Composable
internal fun StickerTabBar(tabs: List<Pair<String, ImageVector>>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val line = LocalSticker.current.line
    val haptics = LocalHapticFeedback.current
    Row(modifier.fillMaxWidth().sticker(radius = 22.dp, depth = 4.dp).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        tabs.forEachIndexed { index, (title, icon) ->
            val current = index == selected
            val shape = RoundedCornerShape(14.dp)
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .then(if (current) Modifier.stickerShape(Sunflower, line, 14.dp, 0.dp, 2.dp) else Modifier)
                    .clip(shape).selectable(selected = current, role = Role.Tab, interactionSource = null, indication = null, onClick = {
                        if (!current) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(index)
                    }).padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                val tint = if (current) WarmInk else MaterialTheme.colorScheme.onSurface
                Icon(icon, null, Modifier.size(20.dp), tint = tint)
                Text(title, style = MaterialTheme.typography.labelSmall, color = tint, textAlign = TextAlign.Center, maxLines = 2)
            }
        }
    }
}
