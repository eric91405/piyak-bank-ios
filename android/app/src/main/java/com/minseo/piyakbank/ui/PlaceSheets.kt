package com.minseo.piyakbank.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.minseo.piyakbank.core.*
import com.minseo.piyakbank.platform.PiyakViewModel
import com.minseo.piyakbank.platform.UiState
import kotlin.math.abs
import kotlin.math.max

/**
 * The older centred sheet with a title and an X. The place sheets use [IosSheet] now; this stays
 * for the screens that have not moved yet.
 */
@Composable
internal fun SheetDialog(
    title: String, onDismiss: () -> Unit, enabled: Boolean = true,
    bottomBar: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    DensityAwareDialog(onDismissRequest = { if (enabled) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.padding(14.dp).widthIn(max = 650.dp).fillMaxWidth(), shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.background, border = androidx.compose.foundation.BorderStroke(2.5.dp, LocalSticker.current.line)) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 22.dp, top = 10.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
                    IconButton(onClick = onDismiss, enabled = enabled) { Icon(Icons.Rounded.Close, "닫기") }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
                if (bottomBar != null) SheetBar {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, content = bottomBar)
                }
            }
        }
    }
}

/** The place's SF Symbol on iPhone, as near as Material has it (there is no carrot: a sprouting field). */
internal fun placeIcon(id: String): ImageVector = when (id) {
    "bedroom" -> Icons.Rounded.Bed
    "attic" -> Icons.Rounded.Bedtime
    "street" -> Icons.Rounded.Storefront
    "farm" -> Icons.Rounded.Grass
    "roof" -> Icons.Rounded.LocationCity
    "camp" -> Icons.Rounded.Festival
    else -> Icons.Rounded.Home
}

/** The tile behind a place's icon in the place list: the colour around the place, as on iPhone. */
private fun placeTint(id: String): Color = when (id) {
    "attic" -> Color(0xFFE9DCCB)
    "street" -> Color(0xFFC4E4FF)
    "farm" -> Color(0xFFBFE6A8)
    "roof" -> Color(0xFFF8CBBE)
    "camp" -> Color(0xFFA98FD0)
    else -> Color(0xFFEDE3F2)
}

/** The spot's SF Symbol on iPhone (`PiyakSpots`), as near as Material has it. */
internal fun spotIcon(spot: Spot): ImageVector = when (spot.kind) {
    Spot.Kind.furniture -> Icons.Rounded.Weekend
    Spot.Kind.floorProp -> Icons.Rounded.Eco
    Spot.Kind.wall -> Icons.Rounded.Photo
    Spot.Kind.rug -> Icons.Rounded.Layers
    Spot.Kind.bed -> Icons.Rounded.Bed
    Spot.Kind.telescope -> Icons.Rounded.AutoAwesome
    Spot.Kind.snackStall -> Icons.Rounded.Fastfood
    Spot.Kind.vending -> Icons.Rounded.LocalCafe
    Spot.Kind.outfitShop -> Icons.Rounded.Checkroom
    Spot.Kind.garden -> Icons.Rounded.Eco
    Spot.Kind.flowers -> Icons.Rounded.LocalFlorist
    Spot.Kind.photo -> Icons.Rounded.PhotoCamera
    Spot.Kind.bubbles -> Icons.Rounded.BubbleChart
    Spot.Kind.campfire -> Icons.Rounded.LocalFireDepartment
    Spot.Kind.hammock -> Icons.Rounded.Bedtime
    Spot.Kind.placeProp -> Icons.Rounded.PinDrop
}

/** The round sticker behind a spot's icon in 갈 곳 (`SpotPicker.tint` on iPhone). */
private fun spotTint(kind: Spot.Kind): Color = when (kind) {
    Spot.Kind.snackStall, Spot.Kind.campfire, Spot.Kind.floorProp -> Peach
    Spot.Kind.outfitShop, Spot.Kind.photo, Spot.Kind.wall, Spot.Kind.flowers, Spot.Kind.hammock, Spot.Kind.bed, Spot.Kind.telescope -> Lavender
    Spot.Kind.garden, Spot.Kind.furniture, Spot.Kind.placeProp -> Mint
    Spot.Kind.rug, Spot.Kind.vending, Spot.Kind.bubbles -> Sunflower
}

/** A small rounded label with an icon: the taste book's count, a price, a time. */
@Composable
internal fun Tag(text: String, icon: ImageVector? = null, color: Color = MaterialTheme.colorScheme.secondaryContainer) = StickerTag(text, color, icon)

/** A snack's or a crop's still picture from the bundled thumbnails. Grey until it has been tasted or picked. */
@Composable
internal fun AssetPicture(name: String, modifier: Modifier = Modifier, tasted: Boolean = true, scale: Float = 1f) {
    val context = LocalContext.current
    val bitmap = remember(name) { runCatching { context.assets.open("thumbs/$name.png").use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull() }
    Box(modifier, contentAlignment = Alignment.Center) {
        if (bitmap != null) Image(bitmap, contentDescription = null, contentScale = ContentScale.Fit,
            alpha = if (tasted) 1f else .35f, colorFilter = if (tasted) null else ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }),
            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale })
    }
}

/** Cards in rows of equal width, inside a column that already scrolls. */
@Composable
internal fun <T> CardRows(items: List<T>, minWidth: Dp = 150.dp, spacing: Dp = 12.dp, cell: @Composable (T) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = ((maxWidth + spacing) / (minWidth + spacing)).toInt().coerceIn(1, 4)
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            items.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    row.forEach { item -> Box(Modifier.weight(1f)) { cell(item) } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/**
 * Two columns whatever the width, as the iPhone's snack and seed grids (`LazyVGrid` of two flexible columns).
 * The middle of the first row has to show above the sheet's buy bar, or a short phone takes the sheet on to full height.
 */
@Composable
private fun <T> TwoColumns(items: List<T>, spacing: Dp = 12.dp, cell: @Composable (T) -> Unit) {
    val mustShow = LocalHalfSheetMustShow.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) {
        items.chunked(2).forEachIndexed { index, row ->
            Row(if (index == 0) mustShow else Modifier, horizontalArrangement = Arrangement.spacedBy(spacing), verticalAlignment = Alignment.CenterVertically) {
                row.forEach { item -> Box(Modifier.weight(1f)) { cell(item) } }
                if (row.size < 2) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private val Jua13 = TextStyle(fontFamily = Jua, fontSize = 13.sp, lineHeight = 16.sp, fontFeatureSettings = "tnum")
private val Jua15 = TextStyle(fontFamily = Jua, fontSize = 15.sp, lineHeight = 19.sp)
private val Jua16 = TextStyle(fontFamily = Jua, fontSize = 16.sp, lineHeight = 20.sp)
private val Jua17 = TextStyle(fontFamily = Jua, fontSize = 17.sp, lineHeight = 21.sp)
private val Jua18 = TextStyle(fontFamily = Jua, fontSize = 18.sp, lineHeight = 22.sp)
/** iOS caption2 (11 points), medium or bold. */
private val Caption2Medium = TextStyle(fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium)
private val Caption2Bold = TextStyle(fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)

/** The taste book's or the harvest book's count: a capsule sticker over a short shadow. */
@Composable
private fun BookBadge(text: String, icon: ImageVector, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.sticker(color, radius = 999.dp, depth = 2.dp).semantics(mergeDescendants = true) {}.padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = WarmInk)
        Text(text, style = Jua15, color = WarmInk)
    }
}

/** The book badge on the left, the points on the right, as the header of the snack and garden sheets. */
@Composable
private fun SheetHeader(badge: @Composable (Modifier) -> Unit, balance: Long) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        badge(Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(10.dp))
        PointBadge(balance)
    }
}

/** A card's price: a flat capsule, yellow on a plain card and white on the chosen yellow one. */
@Composable
private fun PriceCapsule(price: Int, selected: Boolean) {
    Text(price.toLong().points(), style = Jua13, color = WarmInk, maxLines = 1,
        modifier = Modifier.sticker(if (selected) Color.White else Sunflower, radius = 999.dp, depth = 0.dp, width = 2.dp).padding(horizontal = 8.dp, vertical = 3.dp))
}

/** A card that is picked rather than opened: a snack on the menu, a seed packet. The chosen one stands out further. */
@Composable
private fun ChoiceCard(selected: Boolean, label: String, state: String?, onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    StickerBox(
        Modifier.fillMaxWidth(), color = if (selected) Sunflower else MaterialTheme.colorScheme.surface, radius = 20.dp, depth = if (selected) 4.dp else 2.dp,
        inner = Modifier.clickable(onClick = onClick).clearAndSetSemantics {
            contentDescription = label; if (state != null) stateDescription = state; this.selected = selected; role = Role.RadioButton
            onClick { onClick(); true }
        },
    ) { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content) }
}

/** The name and the two-line blurb of a snack or a seed card. */
@Composable
private fun CardTitle(name: String, blurb: String, selected: Boolean) {
    Text(name, style = Jua17, color = if (selected) WarmInk else MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
    Box(Modifier.fillMaxWidth().heightIn(min = 28.dp), contentAlignment = Alignment.Center) {
        Text(blurb, style = Caption2Medium, color = if (selected) WarmInk.copy(alpha = .75f) else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** What the bottom bar says under its button. */
@Composable
private fun BarNote(text: String) = Text(text, style = FormCaption, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)

/** The note under a sheet's cards. */
@Composable
private fun SheetNote(text: String) = Text(text, style = FormCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)

// MARK: - 삐약이가 지낼 곳

/** iPhone's `PlacePickerSheet`: a grouped list of the places under the points, at half height first. */
@Composable
internal fun PlacePickerSheet(ui: UiState, viewModel: PiyakViewModel, onDismiss: () -> Unit) {
    val data = ui.data ?: return
    val balance = DomainEngine.balance(data)
    val current = Places.stored(ui.settings.place, data.ledger)
    var asking by rememberSaveable { mutableStateOf<String?>(null) }
    var short by rememberSaveable { mutableStateOf<String?>(null) }
    var submittedAt by rememberSaveable { mutableStateOf<Long?>(null) }
    // Where each row's hairline starts (see PlaceRow); the title's edge until it is measured.
    val lineStarts = remember { mutableStateMapOf<String, Dp>() }
    ActionCompletion(ui, submittedAt) { submittedAt = null; asking = null; onDismiss() }
    IosSheet("삐약이가 지낼 곳", onDismiss, trailing = SheetAction("닫기", bold = true, enabled = !ui.busy, onClick = onDismiss), half = true, dismissible = !ui.busy) {
        // The confirmation belongs to the whole list, as on iPhone: it floats over the top of the list with its arrow pointing down at it.
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                FormSection(header = "보유 포인트 ${balance.points()}", lead = true) {
                    Places.all.forEachIndexed { index, place ->
                        val open = PlaceUnlock.isOpen(place.id, data.ledger)
                        val selected = open && place == current
                        val price = place.price ?: 0
                        PlaceRow(place, open, selected, balance, enabled = !ui.busy, onLineStart = { x -> if (lineStarts[place.id] != x) lineStarts[place.id] = x }) {
                            when {
                                selected -> onDismiss()
                                open -> { submittedAt = ui.actionRevision; viewModel.goTo(place.id) }
                                balance >= price -> asking = place.id
                                else -> short = place.id
                            }
                        }
                        if (index < Places.all.lastIndex) HorizontalDivider(Modifier.padding(start = lineStarts[place.id] ?: 76.dp, end = 16.dp), thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .35f))
                    }
                }
                Text("한 번 연 곳은 계속 갈 수 있어요. 방 가구와 소품은 우리 방·침실·다락방에 모두 놓여요. 바깥에는 삐약이가 입은 옷·모자·안경·목 장식이 함께 나가고, 장소마다 ‘갈 곳’의 소품 자리에서 전용 소품을 하나씩 놓을 수 있어요.",
                    style = FormFootnote, color = iosSecondary(), modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp))
            }
            asking?.let(Places::find)?.let { place ->
                val price = place.price ?: 0
                IosConfirm(
                    "${place.title} 열기",
                    "지금 ${balance.points()}가 있어요. 열고 나면 ${(balance - price).coerceAtLeast(0).points()}가 남아요.",
                    listOf(IosAction("${price.toLong().points()}로 열고 가기", enabled = !ui.busy && balance >= price) {
                        submittedAt = ui.actionRevision; viewModel.unlockPlace(place.id)
                    }),
                    onDismiss = { asking = null },
                )
            }
        }
    }
    short?.let(Places::find)?.let { place ->
        val price = place.price ?: 0
        IosAlert(
            "포인트가 조금 부족해요",
            "${place.title}${Spots.josa(place.title, "은", "는")} ${price.toLong().points()}로 열 수 있어요. ${(price - balance).coerceAtLeast(0).points()} 더 모으면 돼요. 휴식을 뺀 타이머 10분마다 100P를 받아요.",
            listOf(IosAction("확인", bold = true) {}),
            onDismiss = { short = null },
        )
    }
}

/**
 * A row of the place list: the place's tile, its name and summary, then a check where the chick
 * is or the price of a closed place. `onLineStart`: where the hairline under the row starts. As
 * a SwiftUI List lines it up with the row's last label, it starts under the title, or under the
 * price of a closed place.
 */
@Composable
private fun PlaceRow(place: Place, open: Boolean, selected: Boolean, balance: Long, enabled: Boolean, onLineStart: (Dp) -> Unit, onClick: () -> Unit) {
    val line = LocalSticker.current.line
    val density = LocalDensity.current
    val price = place.price ?: 0
    // The row and the price text, to measure where the price starts in the row.
    val parts = remember { arrayOfNulls<LayoutCoordinates>(2) }
    val measure = {
        val row = parts[0]; val text = parts[1]
        if (row != null && text != null && row.isAttached && text.isAttached) onLineStart(with(density) { row.localPositionOf(text, Offset.Zero).x.toDp() })
    }
    Row(
        Modifier.fillMaxWidth()
            .onGloballyPositioned { parts[0] = it; measure() }
            .clickable(enabled = enabled, onClickLabel = if (open) "여기로 가기" else "포인트로 열기", onClick = onClick)
            .semantics(mergeDescendants = true) {
                this.selected = selected
                stateDescription = if (selected) "지금 지내는 곳" else if (open) "열려 있어요" else "${price.toLong().points()}로 열 수 있어요"
            }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).stickerShape(placeTint(place.id), line, 14.dp, 0.dp, 2.dp), contentAlignment = Alignment.Center) {
            Icon(placeIcon(place.id), null, Modifier.size(22.dp), tint = WarmInk)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(place.title, style = Jua18, color = MaterialTheme.colorScheme.onSurface)
            Text(place.summary, style = FormCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (selected) Box(Modifier.size(30.dp).stickerShape(Sunflower, line, 15.dp, 0.dp, 2.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Check, null, Modifier.size(17.dp), tint = WarmInk)
        } else if (!open) {
            // Yellow over a short shadow when the points are there; a plain outlined tag when not.
            // Measured on iPhone: the lock and the price sit apart as a List lays out a Label.
            val affordable = balance >= price
            val ink = if (affordable) WarmInk else MaterialTheme.colorScheme.onSurface
            Row(
                Modifier.sticker(if (affordable) Sunflower else MaterialTheme.colorScheme.surface, radius = 999.dp, depth = if (affordable) 2.dp else 0.dp, width = 2.dp)
                    .padding(start = 12.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(19.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Lock, null, Modifier.size(17.dp), tint = ink)
                Text(price.toLong().points(), style = TextStyle(fontFamily = Jua, fontSize = 14.sp, lineHeight = 17.sp, fontFeatureSettings = "tnum"), color = ink, maxLines = 1,
                    modifier = Modifier.onGloballyPositioned { parts[1] = it; measure() })
            }
        }
    }
    // Back to the title's edge when the price goes away (the place was opened).
    if (open) LaunchedEffect(Unit) { parts[1] = null; onLineStart(76.dp) }
}

// MARK: - 갈 곳

/**
 * Where the 갈 곳 popover goes: to the left of its button with the arrow pointing at it, kept on
 * screen. `anchor` is the button in window coordinates; without it the layout the popover is
 * composed in is the source.
 */
private class SpotPopoverPosition(
    private val anchor: IntRect?, private val margin: Int, private val top: Int, private val bottom: Int, private val gap: Int,
    private val tip: MutableState<Int?>,
) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val source = anchor ?: anchorBounds
        val x = (source.left - gap - popupContentSize.width).coerceIn(margin, max(margin, windowSize.width - margin - popupContentSize.width))
        val y = (source.center.y - popupContentSize.height / 2).coerceIn(top, max(top, windowSize.height - bottom - popupContentSize.height))
        tip.value = source.center.y - y
        return IntOffset(x, y)
    }
}

/** A rounded rectangle with a little arrow on its right edge at `tip` from the top, pointing right. */
private fun sidePopoverShape(radius: Float, arrow: Float, tip: Float?) = GenericShape { size, _ ->
    val right = size.width - arrow
    val r = minOf(radius, size.height / 2, right / 2)
    addRoundRect(RoundRect(0f, 0f, right, size.height, CornerRadius(r)))
    if (tip != null) {
        val half = arrow * 1.6f
        val low = r + half; val high = size.height - r - half
        val y = if (low <= high) tip.coerceIn(low, high) else size.height / 2
        moveTo(right - 1f, y - half); lineTo(size.width, y); lineTo(right - 1f, y + half); close()
    }
}

/**
 * iPhone's `SpotPicker`: a 310-wide popover to the left of the 갈 곳 button with its arrow
 * pointing at it, on the page colour, listing the spots of the place. Tapping outside closes it.
 * `anchor`: the button in window coordinates, or null to point at the layout this is composed
 * in (the button's own box, through [SpotPopover]).
 */
@Composable
internal fun SpotPicker(place: Place, ui: UiState, anchor: IntRect?, onPick: (Spot) -> Unit, onDismiss: () -> Unit) {
    val data = ui.data ?: return
    val density = LocalDensity.current
    HoldCelebrations()
    val tip = remember { mutableStateOf<Int?>(null) }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val position = remember(anchor, density, top, nav) {
        with(density) { SpotPopoverPosition(anchor, 12.dp.roundToPx(), (top + 8.dp).roundToPx(), (nav + 13.dp).roundToPx(), 4.dp.roundToPx(), tip) }
    }
    // Kept between the status bar and the navigation bar; the list scrolls when the window is short.
    val window = LocalWindowInfo.current.containerSize.height
    val tallest = (with(density) { window.toDp() } - top - nav - 21.dp).coerceAtLeast(160.dp)
    val grow = remember { Animatable(.85f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, spring(dampingRatio = .8f, stiffness = 600f)) }
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val arrow = 12.dp
        val at = tip.value
        val shape = remember(at, density) { with(density) { sidePopoverShape(34.dp.toPx(), arrow.toPx(), at?.toFloat()) } }
        Column(
            Modifier
                .graphicsLayer {
                    scaleX = grow.value; scaleY = grow.value; alpha = ((grow.value - .85f) / .15f).coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(1f, if (at != null && size.height > 0f) (at / size.height).coerceIn(0f, 1f) else .5f)
                }
                .shadow(18.dp, shape, ambientColor = Color(0x40000000), spotColor = Color(0x40000000))
                .background(MaterialTheme.colorScheme.background, shape)
                .clip(shape)
                .padding(end = arrow)
                .width(310.dp)
                .heightIn(max = tallest)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("어디로 갈까?", style = Jua18, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.semantics { heading() })
            Spots.spots(place.id).forEach { spot -> SpotRow(spot, spotDetail(spot, data) ?: spot.caption, spot.kind == Spot.Kind.garden && harvestWaits(place.id, data)) { onPick(spot) } }
        }
    }
}

/** A spot in 갈 곳: its round sticker, the title and what is there now, and a walking chick. */
@Composable
private fun SpotRow(spot: Spot, detail: String, waiting: Boolean, onPick: () -> Unit) {
    val line = LocalSticker.current.line
    val dot = accent()
    Row(
        Modifier.fillMaxWidth().sticker(MaterialTheme.colorScheme.surface, radius = 18.dp, depth = 2.dp).clip(RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClick = onPick)
            .clearAndSetSemantics {
                contentDescription = "${spot.title}. $detail"; role = Role.Button
                onClick(label = "삐약이를 그곳으로 보내기") { onPick(); true }
            }
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).stickerShape(if (waiting) Sunflower else spotTint(spot.kind), line, 20.dp, 2.dp), contentAlignment = Alignment.Center) {
            Icon(spotIcon(spot), null, Modifier.size(20.dp), tint = WarmInk)
            if (waiting) Box(Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp).size(11.dp).background(dot, CircleShape).border(2.dp, Color.White, CircleShape))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(spot.title, style = Jua16, color = MaterialTheme.colorScheme.onSurface)
            Text(detail, style = FormCaption, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Rounded.DirectionsWalk, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// MARK: - 자리에서 파는 것

/**
 * What a decor spot sells: a shelf for each of its slots and, on the furniture spot, where the
 * room's pieces stand. `onChange`: something was bought, set out or moved; the chick goes to
 * see it once the sheet closes. Half open it leaves the place in view and undimmed.
 */
@Composable
internal fun SpotShopSheet(spot: Spot, place: Place, ui: UiState, viewModel: PiyakViewModel, onChange: () -> Unit, onDismiss: () -> Unit) {
    val data = ui.data ?: return
    val owned = remember(data.owned) { data.owned.associateBy { it.catalogId } }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    IosSheet(spot.title, onDismiss, trailing = SheetAction("닫기", bold = true, enabled = !ui.busy, onClick = onDismiss), half = true, dim = false,
        dismissible = !ui.busy, contentPadding = PaddingValues(20.dp), spacing = 20.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(spot.caption, style = FormSubheadline, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            PointBadge(DomainEngine.balance(data))
        }
        if (spot.kind == Spot.Kind.furniture && place.isIndoor) RoomLayoutPicker(place.id, ui, viewModel, onChange)
        spot.slots.forEach { slot ->
            val list = remember(slot) { Catalog.items.filter { it.slot == slot }.sortedBy { it.price } }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (spot.slots.size > 1 || spot.kind == Spot.Kind.furniture) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(slotSymbol(slot), null, Modifier.size(20.dp))
                    Text(slot.label, style = Jua18, modifier = Modifier.semantics { heading() })
                }
                if (list.isEmpty()) Text("아직 파는 것이 없어요", style = FormSubheadline, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else CardRows(list, minWidth = 145.dp, spacing = 14.dp) { item -> ItemCard(item, owned[item.id]) { selected = item.id } }
            }
        }
        SheetNote("포인트는 앱 안에서만 사용할 수 있어요. 실제 결제는 없어요.")
    }
    selected?.let(Catalog::find)?.let { item ->
        ItemDetail(item, ui, viewModel, onDismiss = { selected = null }, onSetOut = { onChange(); onDismiss() })
    }
}

/** 놓는 자리: the room's fixed spots for the big furniture, the floor prop and the wall decoration. Free. */
@Composable
private fun RoomLayoutPicker(room: String, ui: UiState, viewModel: PiyakViewModel, onPick: () -> Unit) {
    val options = Rooms.layouts(room)
    val current = Rooms.layout(room, ui.settings.layouts)
    var submittedAt by rememberSaveable { mutableStateOf<Long?>(null) }
    // Only a saved choice moves the furniture, and only then does the chick go and look.
    ActionCompletion(ui, submittedAt) { submittedAt = null; onPick() }
    // iOS gives a selection tick whenever the layout changes.
    val haptic = rememberHaptic()
    var felt by remember { mutableStateOf(current.id) }
    LaunchedEffect(current.id) { if (current.id != felt) { felt = current.id; haptic(HapticFeedbackType.SegmentTick) } }
    val choose = { id: String -> if (!ui.busy && id != current.id) { submittedAt = ui.actionRevision; viewModel.chooseLayout(room, id) } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.GridOn, null, Modifier.size(20.dp))
            Text("놓는 자리", style = Jua18, modifier = Modifier.semantics { heading() })
        }
        // Room for the cards' shadows inside the scroll, which clips.
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 2.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            options.forEach { option ->
                val selected = option.id == current.id
                StickerBox(
                    color = if (selected) Sunflower else MaterialTheme.colorScheme.surface, depth = if (selected) 4.dp else 2.dp,
                    inner = Modifier.clickable(enabled = !ui.busy) { choose(option.id) }.clearAndSetSemantics {
                        contentDescription = "${option.title}. ${option.summary}"; this.selected = selected; role = Role.RadioButton
                        onClick { choose(option.id); true }
                    },
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        RoomLayoutMap(option, Modifier.size(112.dp, 91.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(option.title, style = MaterialTheme.typography.labelLarge)
                            if (selected) Icon(Icons.Rounded.CheckCircle, null, Modifier.size(13.dp), tint = WarmInk)
                        }
                    }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.semantics(mergeDescendants = true) {}) {
            LegendItem(LayoutColors.furniture, "큰 가구", round = false)
            LegendItem(LayoutColors.prop, "바닥 소품", round = true)
            // A capsule in a square frame, as on iPhone: round.
            LegendItem(LayoutColors.wall, "벽 장식", round = true)
            if (current.fixtures.isNotEmpty()) LegendItem(LayoutColors.fixture, if (room == "attic") "망원경·상자" else "침대", round = false)
        }
        Text("${current.summary}. 고르면 바로 바뀌고 포인트는 들지 않아요.", style = FormCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LegendItem(color: Color, title: String, round: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).background(color, if (round) CircleShape else RoundedCornerShape(3.dp)))
        Text(title, style = Caption2Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private object LayoutColors {
    val furniture = Color(0xFF87C7B4)
    val prop = Color(0xFFF2A9B5)
    val wall = Color(0xFFE7B95A)
    val fixture = Color(0xFFC6B7E6)
}

/** The room seen from above: back wall at the top, the left wall on the left, the open front at the bottom. */
@Composable
private fun RoomLayoutMap(layout: RoomLayout, modifier: Modifier = Modifier) {
    val line = LocalSticker.current.line
    Canvas(modifier.clip(RoundedCornerShape(10.dp)).clearAndSetSemantics {}) {
        val sx = size.width / 4.8f; val sz = size.height / 3.9f
        fun point(x: Double, z: Double) = Offset(((x + 2.4) * sx).toFloat(), ((z + 1.95) * sz).toFloat())
        fun box(x: Double, z: Double, hx: Double, hz: Double, color: Color, radius: Float = 0f, oval: Boolean = false) {
            val a = point(x - hx, z - hz); val b = point(x + hx, z + hz)
            val extent = Size(b.x - a.x, b.y - a.y)
            if (oval) drawOval(color, a, extent) else drawRoundRect(color, a, extent, CornerRadius(radius))
        }
        val wallLine = 5.dp.toPx()
        drawRect(Color(if (layout.room == "attic") 0xFFE6C9A4 else 0xFFF6E7CF))
        // Walls: back and left, thicker than the outline.
        drawRect(Color(0xFFC9AE92), Offset.Zero, Size(size.width, wallLine))
        drawRect(Color(0xFFC9AE92), Offset.Zero, Size(wallLine, size.height))
        // The door (or the attic's hatch in the floor) and the window.
        if (layout.room == "attic") box(-1.5, 1.35, .3, .36, Color(0xFFC59D73), 2.dp.toPx()) else box(-2.33, 1.0, .1, .5, Color(0xFFE6B592))
        when (layout.room) {
            "bedroom" -> box(-2.33, -1.0, .1, .55, Color(0xFFA9DDEE))
            "attic" -> box(Rooms.ATTIC_WINDOW_X, -1.9, Rooms.ATTIC_WINDOW_RADIUS, .12, Color(0xFF5F6CA8), oval = true)
            else -> box(1.25, -1.9, .67, .1, Color(0xFFA9DDEE))
        }
        layout.fixtures.forEach { box(it.x, it.z, it.halfX, it.halfZ, LayoutColors.fixture, 4.dp.toPx()) }
        box(layout.furniture.x, layout.furniture.z, .66, .4, LayoutColors.furniture, 4.dp.toPx())
        box(layout.prop.x, layout.prop.z, .34, .34, LayoutColors.prop, oval = true)
        // The wall decoration hangs on the back wall, or on the left wall when turned.
        val mark = 7.dp.toPx()
        if (abs(layout.wall.yaw) > .1) drawRoundRect(LayoutColors.wall, Offset(1.dp.toPx(), point(0.0, layout.wall.z - .38).y), Size(mark, .76f * sz), CornerRadius(mark / 2))
        else drawRoundRect(LayoutColors.wall, Offset(point(layout.wall.x - .38, 0.0).x, 1.dp.toPx()), Size(.76f * sx, mark), CornerRadius(mark / 2))
        // The chick's usual spot.
        val home = point(ActivityPlan.home.x, ActivityPlan.home.z)
        drawCircle(Sunflower, 6.dp.toPx(), home)
        drawCircle(line, 6.dp.toPx(), home, style = Stroke(1.5.dp.toPx()))
        drawRoundRect(line, cornerRadius = CornerRadius(10.dp.toPx()), style = Stroke(2.dp.toPx() * 2))
    }
}

// MARK: - 간식 수레와 자판기

/** 상점가 골목의 간식 수레(`cart`)나 자판기. 하나 골라 포인트로 사 주면 삐약이가 바로 먹거나 마신다. */
@Composable
internal fun SnackStallSheet(stand: String, ui: UiState, viewModel: PiyakViewModel, onServed: (Snack) -> Unit, onDismiss: () -> Unit) {
    val data = ui.data ?: return
    val cart = stand == "cart"
    val items = if (cart) SnackStall.menu else SnackStall.drinks
    val balance = DomainEngine.balance(data)
    val eaten = remember(data.ledger) { SnackStall.eaten(data.ledger) }
    var selected by rememberSaveable { mutableStateOf(items.first().id) }
    var bought by rememberSaveable { mutableStateOf<String?>(null) }
    var submittedAt by rememberSaveable { mutableStateOf<Long?>(null) }
    // Only a saved purchase is served.
    ActionCompletion(ui, submittedAt) { submittedAt = null; bought?.let(SnackStall::find)?.let(onServed) }
    val choice = SnackStall.find(selected)
    IosSheet(if (cart) "간식 수레" else "자판기", onDismiss, leading = SheetAction("닫기", enabled = !ui.busy, onClick = onDismiss), half = true,
        dismissible = !ui.busy, contentPadding = PaddingValues(20.dp), spacing = 16.dp, bottomBar = {
            if (choice != null) {
                val affordable = balance >= choice.price
                GameButton(onClick = { bought = choice.id; submittedAt = ui.actionRevision; viewModel.buySnack(choice.id) }, enabled = affordable && !ui.busy,
                    modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                    Text(if (affordable) "${choice.name} 사 주기 · ${choice.price.toLong().points()}" else "${(choice.price - balance).points()} 더 필요해요", textAlign = TextAlign.Center)
                }
                BarNote(if (affordable) "사고 나면 ${(balance - choice.price).points()}가 남아요" else "휴식을 뺀 타이머 10분마다 100P를 받아요")
            }
        }) {
        SheetHeader({ modifier ->
            BookBadge("맛 도감 ${SnackStall.all.count { (eaten[it.id] ?: 0) > 0 }} / ${SnackStall.all.size}", Icons.Rounded.Restaurant, Lavender, modifier)
        }, balance)
        TwoColumns(items) { snack ->
            val count = eaten[snack.id] ?: 0
            val chosen = selected == snack.id
            ChoiceCard(chosen, "${snack.name}, ${snack.price.toLong().points()}. ${snack.blurb}",
                if (count == 0) (if (snack.isDrink) "아직 안 마셔 봤어요" else "아직 안 먹어 봤어요") else "${count}번 ${if (snack.isDrink) "마셨어요" else "먹었어요"}",
                onClick = { selected = snack.id }) {
                AssetPicture("snack_${snack.id}", Modifier.fillMaxWidth().height(84.dp))
                CardTitle(snack.name, snack.blurb, chosen)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    PriceCapsule(snack.price, chosen)
                    Spacer(Modifier.weight(1f))
                    Text(if (count == 0) "처음이에요" else "${count}번 ${if (snack.isDrink) "마심" else "먹음"}", style = Caption2Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = when { count == 0 -> MaterialTheme.colorScheme.primary; chosen -> WarmInk.copy(alpha = .7f); else -> MaterialTheme.colorScheme.onSurfaceVariant })
                }
            }
        }
        SheetNote(if (cart) "간식은 사자마자 삐약이가 먹어요. 포인트만 쓰고 레벨은 그대로예요. 먹어 본 간식은 도감의 ‘맛 도감’에 남아요."
            else "음료는 사자마자 삐약이가 마셔요. 포인트만 쓰고 레벨은 그대로예요. 마셔 본 음료도 도감의 ‘맛 도감’에 남아요.")
    }
}

// MARK: - 내 텃밭

/**
 * 텃밭 농장의 내 텃밭. 비어 있으면 씨앗을 고르고, 자라는 동안은 얼마나 컸는지 보여 주고, 다 자라면
 * 수확한다. 작물은 근무 타이머로 일한 시간만큼만 자란다.
 */
@Composable
internal fun GardenSheet(ui: UiState, viewModel: PiyakViewModel, onPlanted: (Crop) -> Unit, onHarvested: (Crop) -> Unit, onDismiss: () -> Unit) {
    val data = ui.data ?: return
    val balance = DomainEngine.balance(data)
    // `ui.data` carries the running shift up to this second, so the crop grows while the sheet is open.
    val planting = Garden.planting(data)
    var selected by rememberSaveable { mutableStateOf(Garden.crops.first().id) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var submittedAt by rememberSaveable { mutableStateOf<Long?>(null) }
    ActionCompletion(ui, submittedAt) {
        submittedAt = null
        val done = pending; pending = null
        val crop = done?.substringAfter(':')?.let(Garden::find)
        if (crop != null) { if (done.startsWith("plant:")) onPlanted(crop) else onHarvested(crop) }
    }
    val choice = Garden.find(selected)
    IosSheet("내 텃밭", onDismiss, leading = SheetAction("닫기", enabled = !ui.busy, onClick = onDismiss), half = true,
        dismissible = !ui.busy, contentPadding = PaddingValues(20.dp), spacing = 16.dp, bottomBar = {
            if (planting != null) {
                GameButton(onClick = { pending = "harvest:${planting.crop.id}"; submittedAt = ui.actionRevision; viewModel.harvest() }, enabled = planting.isReady && !ui.busy,
                    modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                    Text(if (planting.isReady) "${planting.crop.name} 수확하기" else "아직 자라는 중이에요", textAlign = TextAlign.Center)
                }
                BarNote(if (planting.isReady) "수확해도 포인트는 생기지 않아요" else "근무 타이머를 켜 두면 자라요")
            } else if (choice != null) {
                val affordable = balance >= choice.price
                GameButton(onClick = { pending = "plant:${choice.id}"; submittedAt = ui.actionRevision; viewModel.plant(choice.id) }, enabled = affordable && !ui.busy,
                    modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                    Text(if (affordable) "${choice.name} 씨앗 심기 · ${choice.price.toLong().points()}" else "${(choice.price - balance).points()} 더 필요해요", textAlign = TextAlign.Center)
                }
                BarNote(if (affordable) "사고 나면 ${(balance - choice.price).points()}가 남아요" else "휴식을 뺀 타이머 10분마다 100P를 받아요")
            }
        }) {
        val harvested = remember(data.ledger) { Garden.harvested(data.ledger) }
        SheetHeader({ modifier ->
            BookBadge("수확 도감 ${Garden.crops.count { (harvested[it.id] ?: 0) > 0 }} / ${Garden.crops.size}", Icons.Rounded.ShoppingBasket, Mint, modifier)
        }, balance)
        if (planting != null) StickerBox(Modifier.fillMaxWidth().then(LocalHalfSheetMustShow.current), color = if (planting.isReady) Sunflower else MaterialTheme.colorScheme.surface,
            radius = 24.dp, depth = 3.dp, inner = Modifier.semantics(mergeDescendants = true) {}) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AssetPicture("crop_${planting.crop.id}", Modifier.fillMaxWidth().height(120.dp), scale = (.55 + .45 * planting.progress).toFloat())
                Text(if (planting.isReady) "${planting.crop.name} 다 자랐어요!" else "${planting.crop.name} 자라는 중",
                    style = TextStyle(fontFamily = Jua, fontSize = 22.sp, lineHeight = 27.sp), color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
                Text(GardenText.stage(planting.stage), style = FormSubheadline.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                StickerProgress(planting.progress.toFloat(), fill = Mint, height = 14.dp, track = Color.White)
                Text(if (planting.isReady) "근무 ${GardenText.hours(planting.crop.growMillis)}을 채웠어요. 수확하면 수확 도감에 남아요."
                    else "근무 ${GardenText.duration(planting.remainingMillis)} 더 하면 다 자라요 · 지금 ${GardenText.duration(planting.grownMillis)}",
                    style = FormFootnote.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        } else TwoColumns(Garden.crops) { crop ->
            val chosen = selected == crop.id
            ChoiceCard(chosen, "${crop.name} 씨앗, ${crop.price.toLong().points()}. 근무 ${GardenText.hours(crop.growMillis)}이면 다 자라요", null, onClick = { selected = crop.id }) {
                AssetPicture("crop_${crop.id}", Modifier.fillMaxWidth().height(84.dp))
                CardTitle(crop.name, crop.blurb, chosen)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    PriceCapsule(crop.price, chosen)
                    Spacer(Modifier.weight(1f))
                    val soft = if (chosen) WarmInk.copy(alpha = .7f) else MaterialTheme.colorScheme.onSurfaceVariant
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Schedule, null, Modifier.size(12.dp), tint = soft)
                        Text(GardenText.hours(crop.growMillis), style = Caption2Bold, color = soft, maxLines = 1)
                    }
                }
            }
        }
        SheetNote("씨앗을 심은 뒤 근무 타이머로 일한 시간만큼 자라요. 쉬는 시간과 직접 추가한 기록은 세지 않아요. 한 번에 한 가지만 심을 수 있고, 시들지 않아요.")
    }
}
