package com.minseo.piyakbank.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ripple
import androidx.compose.foundation.indication
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.LayoutCoordinates
import kotlinx.coroutines.flow.first
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.max
import kotlin.math.roundToInt
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.ViewParent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

/*
 * The iOS 26 system pieces the iPhone app shows around its own stickers: sheets with glass
 * buttons in the toolbar, the popover a confirmationDialog becomes, menus, alerts and the
 * segmented control. Measured on the iPhone 17 simulator; each draws the same here.
 */

/** Whether the page is the dark one. */
@Composable
internal fun darkPage(): Boolean = MaterialTheme.colorScheme.background.luminance() < .5f

/** UIColor.secondaryLabel: the grey of notes in a Form and of an alert's message. */
@Composable
internal fun iosSecondary(): Color = if (darkPage()) Color(0x99EBEBF5) else Color(0x993C3C43)

/** UIColor.systemRed: a destructive action. */
@Composable
internal fun iosRed(): Color = if (darkPage()) Color(0xFFFF453A) else Color(0xFFFF3B30)

/** The glass of a popover, a menu or an alert. */
@Composable
private fun glass(): Color = if (darkPage()) Color(0xFF26272F) else Color(0xFFF9F9FB)

/** The capsule of a button inside an alert or a popover. */
@Composable
private fun glassButton(): Color = if (darkPage()) Color(0xFF393A42) else Color(0xFFE9E9EE)

/** A toolbar's glass capsule or circle: a little lighter than the page, with a hairline rim. */
@Composable
private fun Modifier.glassChip(shape: androidx.compose.ui.graphics.Shape): Modifier {
    val dark = darkPage()
    return this
        .then(if (dark) Modifier else Modifier.shadow(6.dp, shape, ambientColor = Color(0x22000000), spotColor = Color(0x22000000)))
        .background(if (dark) Color(0xFF2A2B37) else Color.White, shape)
        .border(0.7.dp, if (dark) Color(0x24FFFFFF) else Color(0x0F000000), shape)
}

/** A text button in a sheet's or a page's toolbar: 취소, 저장, 완료, 닫기. */
@Composable
internal fun GlassTextButton(label: String, bold: Boolean = false, enabled: Boolean = true, plain: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.heightIn(min = 44.dp).glassChip(shape).clip(shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal),
            color = if (!enabled) iosSecondary().copy(alpha = .5f) else if (plain) MaterialTheme.colorScheme.onBackground else accent(), maxLines = 1)
    }
}

/** A round glass button in a toolbar: back, add. The back chevron takes the text colour; others the accent. */
@Composable
internal fun GlassIconButton(icon: ImageVector, label: String, enabled: Boolean = true, tint: Color? = null, iconSize: Dp = 22.dp, onClick: () -> Unit) {
    // The glass circle is iOS's 44; the touch target around it is Android's 48, so the button
    // takes 2 more on each side than it shows (TitleBar's inset allows for it).
    val press = remember { MutableInteractionSource() }
    Box(
        Modifier.size(48.dp).clickable(press, indication = null, enabled = enabled, role = Role.Button, onClickLabel = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(44.dp).glassChip(CircleShape).clip(CircleShape).indication(press, ripple()), contentAlignment = Alignment.Center) {
            Icon(icon, label, Modifier.size(iconSize), tint = if (!enabled) iosSecondary().copy(alpha = .5f) else tint ?: accent())
        }
    }
}

/** A toolbar action of a sheet. */
/** A sheet's text button. `plain` draws the label in the text colour, as iOS does where no tint reaches the sheet (급여 계산). */
internal data class SheetAction(val label: String, val bold: Boolean = false, val enabled: Boolean = true, val plain: Boolean = false, val onClick: () -> Unit)

/**
 * What a half sheet's content puts on the part whose middle has to show above its bottom bar at half
 * height, such as the first row of snack or seed cards. As on iPhone the bar may cover their lower
 * edge, but on a short phone it would cover their middle too, and a tap on a card would press the
 * bar's buy button instead: once such a sheet has come to rest at half height it goes on up to full.
 */
internal val LocalHalfSheetMustShow = staticCompositionLocalOf<Modifier> { Modifier }

/** The centred title of a page or a sheet: Jua 18 in the text colour, as the iPhone's sticker titles. */
internal val BarTitle = TextStyle(fontFamily = Jua, fontSize = 18.sp, lineHeight = 22.sp)

/**
 * A sheet from the bottom as on iOS 26: the page colour, large rounded top corners, a toolbar
 * of glass buttons around a centred title, and content that scrolls. A `half` sheet opens at
 * half the height with a grabber (medium and large detents), floating 8 in from the sides and
 * just above the bottom edge as iOS 26 does, and fills the width once pulled up; its bottom bar
 * stays at the visible bottom while it is half open.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun IosSheet(
    title: String?, onDismiss: () -> Unit,
    leading: SheetAction? = null, trailing: SheetAction? = null,
    half: Boolean = false, dismissible: Boolean = true, dim: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
    spacing: Dp = 0.dp,
    bottomBar: (@Composable ColumnScope.() -> Unit)? = null,
    /** What iOS attaches to the whole sheet, such as a confirmationDialog: it is anchored on the sheet's bounds. */
    overlay: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val pageView = LocalView.current
    HoldCelebrations()
    val canClose by rememberUpdatedState(dismissible)
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = !half, confirmValueChange = { it != SheetValue.Hidden || canClose })
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val page = MaterialTheme.colorScheme.background
    var barHeight by remember { mutableIntStateOf(0) }
    // How much of the sheet hangs below the bottom of the screen, and how far it floats (1 at half height, 0 open).
    var hidden by remember { mutableFloatStateOf(0f) }
    var float by remember { mutableFloatStateOf(0f) }
    // iOS 26 floats a half-height sheet 8 points in from the sides and 10 above the bottom edge; open, it fills the width.
    val side = with(density) { 8.dp.toPx() }
    val below = with(density) { (if (nav < 32.dp) 10.dp else nav + 6.dp).toPx() }
    val radius = with(density) { 38.dp.toPx() }
    // The sheet, the bar, and what has to show above the bar at half height (see LocalHalfSheetMustShow).
    val placed = remember { arrayOfNulls<LayoutCoordinates>(3) }
    key(density.density, density.fontScale) {
        ModalBottomSheet(
            onDismissRequest = { if (canClose) onDismiss() },
            sheetState = state,
            modifier = Modifier.padding(top = top),
            sheetMaxWidth = 700.dp,
            shape = RectangleShape,
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            tonalElevation = 0.dp,
            // iOS 26 dims what is behind a sheet to about half in dark mode (measured: ×0.52).
            scrimColor = if (dim) Color.Black.copy(alpha = if (darkPage()) .48f else .3f) else Color.Transparent,
            dragHandle = null,
            contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        ) {
            // iOS leaves the status bar as the page had it under a sheet. The sheet has a window of its own, which
            // starts with the theme's icons: give it the page's, so dark icons over the place stay dark.
            SameStatusBarAs(page = pageView)
            // As on iPhone, a half-height sheet goes up to full height when the keyboard comes up.
            val typing = WindowInsets.isImeVisible
            LaunchedEffect(typing) { if (typing && half) runCatching { state.expand() } }
            // Once it has come to rest at half height the first time, a sheet whose must-show part has its middle under
            // the bar (a short phone: a tap on a first card would press the bar) goes on to full height.
            if (half && bottomBar != null) LaunchedEffect(state) {
                snapshotFlow { state.currentValue == SheetValue.PartiallyExpanded && state.targetValue == SheetValue.PartiallyExpanded }.first { it }
                withFrameNanos { }
                val (sheet, bar, row) = placed
                if (sheet == null || bar == null || row == null || !sheet.isAttached || !bar.isAttached || !row.isAttached) return@LaunchedEffect
                if (sheet.localBoundingBoxOf(row, clipBounds = false).center.y > sheet.localBoundingBoxOf(bar, clipBounds = false).top) runCatching { state.expand() }
            }
            Box(
                Modifier.fillMaxSize()
                    .onGloballyPositioned { c ->
                        val root = c.findRootCoordinates().size.height
                        hidden = (c.positionInRoot().y + c.size.height - root).coerceAtLeast(0f)
                        float = if (half && c.size.height > 0) (hidden / (c.size.height / 2f)).coerceIn(0f, 1f) else 0f
                        placed[0] = c
                    }
                    // In from the sides while it floats.
                    .layout { measurable, constraints ->
                        val inset = (side * float).roundToInt()
                        val placeable = measurable.measure(constraints.copy(
                            minWidth = (constraints.minWidth - inset * 2).coerceAtLeast(0), maxWidth = (constraints.maxWidth - inset * 2).coerceAtLeast(0)))
                        layout(constraints.maxWidth, placeable.height) { placeable.place(inset, 0) }
                    }
                    // The card: rounded on top, and on the bottom too while it floats above the edge.
                    .drawWithContent {
                        val bottom = size.height - hidden - below * float
                        val card = androidx.compose.ui.graphics.Path().apply {
                            addRoundRect(androidx.compose.ui.geometry.RoundRect(
                                0f, 0f, size.width, if (float > 0f) bottom else size.height,
                                topLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(radius), topRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(radius),
                                bottomRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(radius * float), bottomLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(radius * float),
                            ))
                        }
                        clipPath(card) {
                            drawRect(page)
                            this@drawWithContent.drawContent()
                        }
                    },
            ) {
                Column(Modifier.fillMaxSize()) {
                    if (title != null || leading != null || trailing != null) {
                        Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp).heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                            if (title != null) Text(title, style = BarTitle, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 84.dp).semantics { heading() })
                            if (leading != null) Box(Modifier.align(Alignment.CenterStart)) { GlassTextButton(leading.label, leading.bold, leading.enabled, leading.plain, leading.onClick) }
                            if (trailing != null) Box(Modifier.align(Alignment.CenterEnd)) { GlassTextButton(trailing.label, trailing.bold, trailing.enabled, trailing.plain, trailing.onClick) }
                        }
                    }
                    // A sheet's own bar sets where its first section starts, wherever the sheet was opened from.
                    CompositionLocalProvider(LocalLeadTop provides 4.dp,
                        LocalHalfSheetMustShow provides Modifier.onGloballyPositioned { placed[2] = it }) {
                        Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                                .padding(contentPadding).padding(bottom = with(density) { barHeight.toDp() })
                                .then(if (bottomBar == null) Modifier.navigationBarsPadding().imePadding() else Modifier),
                            verticalArrangement = Arrangement.spacedBy(spacing), content = content,
                        )
                    }
                }
                if (bottomBar != null) Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        // Half open, part of the sheet hangs below the screen: lift the bar by as much so it stays in sight.
                        .offset { IntOffset(0, -(hidden + below * float).roundToInt()) }
                        .onSizeChanged { barHeight = it.height }
                        .onGloballyPositioned { placed[1] = it }
                        .background(page)
                        .then(if (float > 0f) Modifier else Modifier.navigationBarsPadding()).imePadding()
                        .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally, content = bottomBar,
                )
                if (half) Box(Modifier.align(Alignment.TopCenter).padding(top = 5.dp).size(36.dp, 5.dp).background(Color(0x66888890), RoundedCornerShape(50)))
                overlay?.invoke(this)
            }
        }
    }
}

/** An action of a popover, a menu or an alert. */
internal data class IosAction(
    val label: String, val destructive: Boolean = false, val bold: Boolean = false,
    val icon: ImageVector? = null, val enabled: Boolean = true, val onClick: () -> Unit,
)

/**
 * Where iOS 26 puts a confirmationDialog, measured on the simulator: centred on the view the dialog
 * is attached to, under it when there is room, else over it with the arrow pointing down; when the
 * view fills the screen (Home, 기록) it sits along the bottom, 10 points above the home indicator,
 * with the arrow on top in the middle.
 */
private class PopoverPosition(private val margin: Int, private val bottomMargin: Int, private val gap: Int, private val arrow: MutableState<Int?>, private val arrowUp: MutableState<Boolean>) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(margin, max(margin, windowSize.width - margin - popupContentSize.width))
        val below = anchorBounds.bottom + gap
        val above = anchorBounds.top - gap - popupContentSize.height
        val y = when {
            below + popupContentSize.height <= windowSize.height - bottomMargin -> { arrowUp.value = true; below }
            above >= margin -> { arrowUp.value = false; above }
            else -> { arrowUp.value = true; (windowSize.height - bottomMargin - popupContentSize.height).coerceAtLeast(margin) }
        }
        arrow.value = (anchorBounds.center.x - x).coerceIn(0, popupContentSize.width)
        return IntOffset(x, y)
    }
}

/**
 * What a confirmationDialog shows on iOS 26: a glass card with a little arrow, the title, the
 * message, and each action as a capsule. Tapping outside cancels, as there is no 취소 row.
 * Put it in the box of the view the iOS dialog is attached to (see PopoverPosition): for a
 * dialog on a whole screen, a box that fills the screen.
 */
@Composable
internal fun IosConfirm(title: String?, message: String?, actions: List<IosAction>, onDismiss: () -> Unit) {
    val density = LocalDensity.current
    HoldCelebrations()
    val arrow = remember { mutableStateOf<Int?>(null) }
    val arrowUp = remember { mutableStateOf(true) }
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val position = remember(density, nav) {
        with(density) { PopoverPosition(16.dp.roundToPx(), (nav + 10.dp).roundToPx(), 2.dp.roundToPx(), arrow, arrowUp) }
    }
    val grow = remember { Animatable(.85f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, spring(dampingRatio = .8f, stiffness = 600f)) }
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val fill = glass()
        val tip = arrow.value
        val shape = remember(tip, arrowUp.value, density) { popoverShape(with(density) { 34.dp.toPx() }, with(density) { 12.dp.toPx() }, tip?.toFloat(), arrowUp.value) }
        Column(
            Modifier.graphicsLayer { scaleX = grow.value; scaleY = grow.value; alpha = ((grow.value - .85f) / .15f).coerceIn(0f, 1f) }
                // iOS keeps the card 240 points wide and wraps the message inside it.
                .width(240.dp)
                .shadow(18.dp, shape, ambientColor = Color(0x40000000), spotColor = Color(0x40000000))
                .background(fill, shape).border(0.7.dp, if (darkPage()) Color(0x1FFFFFFF) else Color(0x0F000000), shape)
                .padding(top = if (tip != null && arrowUp.value) 12.dp else 0.dp, bottom = if (tip != null && !arrowUp.value) 12.dp else 0.dp)
                .padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 16.dp),
        ) {
            if (title != null) Text(title, style = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(horizontal = 14.dp).semantics { heading() })
            if (message != null) Text(message, style = TextStyle(fontSize = 17.sp, lineHeight = 22.sp), color = iosSecondary(),
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = if (title != null) 4.dp else 0.dp))
            Spacer(Modifier.height(if (title != null || message != null) 20.dp else 0.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                actions.forEach { action -> CapsuleButton(action, Modifier.fillMaxWidth()) { onDismiss(); action.onClick() } }
            }
        }
    }
}

/** A rounded rectangle with a little pointed arrow on its top or bottom edge at `tip` from the left. */
private fun popoverShape(radius: Float, arrow: Float, tip: Float?, up: Boolean) = GenericShape { size, _ ->
    val top = if (tip != null && up) arrow else 0f
    val bottom = if (tip != null && !up) size.height - arrow else size.height
    val r = minOf(radius, (bottom - top) / 2, size.width / 2)
    addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, top, size.width, bottom, androidx.compose.ui.geometry.CornerRadius(r)))
    if (tip != null) {
        val x = tip.coerceIn(r + arrow, size.width - r - arrow)
        if (up) { moveTo(x - arrow * 1.6f, top + 1f); lineTo(x, 0f); lineTo(x + arrow * 1.6f, top + 1f); close() }
        else { moveTo(x - arrow * 1.6f, bottom - 1f); lineTo(x, size.height); lineTo(x + arrow * 1.6f, bottom - 1f); close() }
    }
}

/** A capsule button of an alert or a popover: 17-point text on grey glass, red when destructive. */
@Composable
private fun CapsuleButton(action: IosAction, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier.heightIn(min = 48.dp).clip(shape).background(glassButton(), shape)
            .clickable(enabled = action.enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(action.label, style = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = if (action.bold) FontWeight.SemiBold else FontWeight.Medium),
            color = when { !action.enabled -> iosSecondary(); action.destructive -> iosRed(); else -> accent() }, textAlign = TextAlign.Center)
    }
}

/** Where a menu goes: its corner over the corner of its source, growing up when there is no room below. */
private class MenuPosition(private val margin: Int, private val bottomMargin: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = (anchorBounds.right - popupContentSize.width + margin / 2).coerceIn(margin, max(margin, windowSize.width - margin - popupContentSize.width))
        val y = if (anchorBounds.top + popupContentSize.height <= windowSize.height - bottomMargin) anchorBounds.top
            else (anchorBounds.bottom - popupContentSize.height).coerceAtLeast(margin)
        return IntOffset(x, y)
    }
}

/** The iOS 26 menu: a glass panel over its source with a row per action, icons in the accent. Put it in the source's box. */
@Composable
internal fun IosMenu(actions: List<IosAction>, onDismiss: () -> Unit, selected: Int? = null) {
    val density = LocalDensity.current
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val position = remember(density, nav) { with(density) { MenuPosition(8.dp.roundToPx(), (nav + 13.dp).roundToPx()) } }
    val grow = remember { Animatable(.8f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, spring(dampingRatio = .82f, stiffness = 700f)) }
    // A long menu (월급날 has 32 choices) stays between the bars and scrolls, opening at the checked row as on iOS.
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val window = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val tallest = (window - top - nav - 21.dp).coerceAtLeast(160.dp)
    val scroll = rememberScrollState()
    var checkedAt by remember { mutableIntStateOf(-1) }
    var shown by remember { mutableIntStateOf(0) }
    LaunchedEffect(checkedAt, shown) { if (checkedAt >= 0 && shown > 0) scroll.scrollTo((checkedAt - shown / 3).coerceAtLeast(0)) }
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val shape = RoundedCornerShape(34.dp)
        Column(
            Modifier.graphicsLayer {
                scaleX = grow.value; scaleY = grow.value; alpha = ((grow.value - .8f) / .2f).coerceIn(0f, 1f)
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0f)
            }.width(IntrinsicSize.Max).widthIn(min = 248.dp, max = 320.dp).heightIn(max = tallest)
                .shadow(18.dp, shape, ambientColor = Color(0x40000000), spotColor = Color(0x40000000))
                .background(glass(), shape).border(0.7.dp, if (darkPage()) Color(0x1FFFFFFF) else Color(0x0F000000), shape).clip(shape)
                .padding(vertical = 9.dp).onSizeChanged { shown = it.height }.verticalScroll(scroll),
        ) {
            actions.forEachIndexed { index, action ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        .then(if (selected != null && index == selected) Modifier.onGloballyPositioned { checkedAt = it.positionInParent().y.roundToInt() } else Modifier)
                        .clickable(enabled = action.enabled, role = Role.Button) { onDismiss(); action.onClick() }
                        .padding(start = 18.dp, end = 24.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) {
                        when {
                            selected != null && index == selected -> Icon(Icons.Rounded.Check, "선택됨", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
                            action.icon != null -> Icon(action.icon, null, Modifier.size(22.dp), tint = accent())
                        }
                    }
                    Text(action.label, style = TextStyle(fontSize = 17.sp, lineHeight = 22.sp),
                        color = when { !action.enabled -> iosSecondary(); action.destructive -> iosRed(); else -> MaterialTheme.colorScheme.onSurface })
                }
            }
        }
    }
}

/** The iOS 26 alert: a centred glass card, title and message on the left, capsule buttons side by side. */
@Composable
internal fun IosAlert(title: String, message: String?, actions: List<IosAction>, onDismiss: () -> Unit) {
    DensityAwareDialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(34.dp)
        Column(
            Modifier.widthIn(max = 320.dp).fillMaxWidth().background(glass(), shape)
                .border(0.7.dp, if (darkPage()) Color(0x1FFFFFFF) else Color(0x0F000000), shape)
                .padding(start = 16.dp, end = 16.dp, top = 21.dp, bottom = 15.dp),
        ) {
            Text(title, style = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 14.dp).semantics { heading() })
            if (message != null) Text(message, style = TextStyle(fontSize = 15.sp, lineHeight = 20.sp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .78f),
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp))
            Spacer(Modifier.height(22.dp))
            if (actions.size == 2) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                actions.forEach { action -> CapsuleButton(action, Modifier.weight(1f)) { onDismiss(); action.onClick() } }
            } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                actions.forEach { action -> CapsuleButton(action, Modifier.fillMaxWidth()) { onDismiss(); action.onClick() } }
            }
        }
    }
}

/** The iOS segmented control: a capsule track with a sliding capsule under the chosen part. */
@Composable
internal fun IosSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val dark = darkPage()
    val haptics = LocalHapticFeedback.current
    var width by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val part = if (options.isEmpty()) 0.dp else with(density) { (width / options.size).toDp() }
    val x by animateDpAsState(part * selected.coerceAtLeast(0), tween(250, easing = FastOutSlowInEasing), label = "segment")
    Box(
        modifier.fillMaxWidth().heightIn(min = 36.dp).background(if (dark) Color(0x3D767680) else Color(0x1F767680), RoundedCornerShape(50))
            .padding(2.dp).onSizeChanged { width = it.width },
    ) {
        Box(Modifier.matchParentSize()) {
            if (selected in options.indices && width > 0) Box(
                Modifier.offset(x = x).width(part).fillMaxHeight()
                    .shadow(if (dark) 0.dp else 3.dp, RoundedCornerShape(50))
                    .background(if (dark) Color(0xFF636366) else Color.White, RoundedCornerShape(50)),
            )
        }
        Row(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, option ->
                Box(
                    Modifier.weight(1f).heightIn(min = 32.dp).clip(RoundedCornerShape(50))
                        .selectable(selected = index == selected, role = Role.Tab, interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            if (index != selected) { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onSelect(index) }
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(option, style = TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = if (index == selected) FontWeight.SemiBold else FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** A light tap of the phone, as the iPhone's success and selection haptics. */
@Composable
internal fun rememberHaptic(): (HapticFeedbackType) -> Unit {
    val haptics = LocalHapticFeedback.current
    return remember(haptics) { { type -> haptics.performHapticFeedback(type) } }
}

/** Gives the window this is shown in (a sheet's) the status bar icons of the page's window under it. */
@Composable
private fun SameStatusBarAs(page: View) {
    val view = LocalView.current
    DisposableEffect(view, page) {
        var parent: ViewParent? = view.parent
        while (parent != null && parent !is DialogWindowProvider) parent = parent.parent
        val sheet = (parent as? DialogWindowProvider)?.window
        val under = page.context.findActivity()?.window
        if (sheet != null && under != null) {
            WindowCompat.getInsetsController(sheet, sheet.decorView).isAppearanceLightStatusBars =
                WindowCompat.getInsetsController(under, page).isAppearanceLightStatusBars
        }
        onDispose { }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

