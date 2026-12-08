package com.minseo.piyakbank.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.minseo.piyakbank.core.*
import com.minseo.piyakbank.platform.PiyakViewModel
import com.minseo.piyakbank.platform.UiState
import kotlin.math.abs

/** A sheet over the home screen: a title with 닫기, scrolling content and a bar that stays at the bottom. */
@Composable
internal fun SheetDialog(
    title: String, onDismiss: () -> Unit, enabled: Boolean = true,
    bottomBar: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    DensityAwareDialog(onDismissRequest = { if (enabled) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.padding(14.dp).widthIn(max = 650.dp).fillMaxWidth(), shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.background) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 22.dp, top = 10.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
                    IconButton(onClick = onDismiss, enabled = enabled) { Icon(Icons.Rounded.Close, "닫기") }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
                if (bottomBar != null) Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, content = bottomBar)
                }
            }
        }
    }
}

internal fun placeIcon(id: String): ImageVector = when (id) {
    "bedroom" -> Icons.Rounded.Bed
    "attic" -> Icons.Rounded.Roofing
    "street" -> Icons.Rounded.Storefront
    "farm" -> Icons.Rounded.Agriculture
    "roof" -> Icons.Rounded.Apartment
    "camp" -> Icons.Rounded.Forest
    else -> Icons.Rounded.Home
}

internal fun spotIcon(spot: Spot): ImageVector = when (spot.kind) {
    Spot.Kind.furniture -> Icons.Rounded.Chair
    Spot.Kind.floorProp -> Icons.Rounded.LocalFlorist
    Spot.Kind.wall -> Icons.Rounded.Photo
    Spot.Kind.rug -> Icons.Rounded.Layers
    Spot.Kind.bed -> Icons.Rounded.Bed
    Spot.Kind.telescope -> Icons.Rounded.Nightlight
    Spot.Kind.snackStall -> Icons.Rounded.BakeryDining
    Spot.Kind.vending -> Icons.Rounded.LocalDrink
    Spot.Kind.outfitShop -> Icons.Rounded.Checkroom
    Spot.Kind.garden -> Icons.Rounded.Yard
    Spot.Kind.flowers -> Icons.Rounded.LocalFlorist
    Spot.Kind.photo -> Icons.Rounded.PhotoCamera
    Spot.Kind.bubbles -> Icons.Rounded.BubbleChart
    Spot.Kind.campfire -> Icons.Rounded.LocalFireDepartment
    Spot.Kind.hammock -> Icons.Rounded.Bedtime
    Spot.Kind.placeProp -> spot.slots.firstOrNull()?.let(::slotIcon) ?: Icons.Rounded.AutoAwesome
}

/** A small rounded label with an icon: the taste book's count, a price, a time. */
@Composable
internal fun Tag(text: String, icon: ImageVector? = null, color: Color = MaterialTheme.colorScheme.secondaryContainer, content: Color = MaterialTheme.colorScheme.onSecondaryContainer) {
    Surface(color = color, contentColor = content, shape = RoundedCornerShape(50)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(icon, null, Modifier.size(17.dp))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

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

/** A card that is picked rather than opened: a snack on the menu, a seed packet. */
@Composable
private fun ChoiceCard(selected: Boolean, label: String, state: String, onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(20.dp), tonalElevation = if (selected) 3.dp else 1.dp,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).clearAndSetSemantics {
            contentDescription = label; stateDescription = state; this.selected = selected; role = Role.RadioButton
            onClick { onClick(); true }
        },
    ) { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content) }
}

// MARK: - 삐약이가 지낼 곳

@Composable
internal fun PlacePickerSheet(ui: UiState, viewModel: PiyakViewModel, onDismiss: () -> Unit) {
    val data = ui.data ?: return
    val balance = DomainEngine.balance(data)
    val current = Places.stored(ui.settings.place, data.ledger)
    var asking by rememberSaveable { mutableStateOf<String?>(null) }
    var short by rememberSaveable { mutableStateOf<String?>(null) }
    var submittedAt by rememberSaveable { mutableStateOf<Long?>(null) }
    ActionCompletion(ui, submittedAt) { submittedAt = null; asking = null; onDismiss() }
    SheetDialog("삐약이가 지낼 곳", onDismiss, enabled = !ui.busy) {
        Text("보유 포인트 ${balance.points()}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Places.all.forEach { place ->
            val open = PlaceUnlock.isOpen(place.id, data.ledger)
            val selected = open && place == current
            val price = place.price ?: 0
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(20.dp), tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth().clickable(enabled = !ui.busy, onClickLabel = if (open) "여기로 가기" else "포인트로 열기") {
                    when {
                        selected -> onDismiss()
                        open -> { submittedAt = ui.actionRevision; viewModel.goTo(place.id) }
                        balance >= price -> asking = place.id
                        else -> short = place.id
                    }
                }.semantics(mergeDescendants = true) {
                    this.selected = selected
                    stateDescription = if (selected) "지금 지내는 곳" else if (open) "열려 있어요" else "${price.toLong().points()}로 열 수 있어요"
                }) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(46.dp).background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                        Icon(placeIcon(place.id), null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(place.title, style = MaterialTheme.typography.titleMedium)
                        Text(place.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (selected) Box(Modifier.size(30.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    } else if (!open) Tag(price.toLong().points(), Icons.Rounded.Lock,
                        color = if (balance >= price) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        content = if (balance >= price) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Text("한 번 연 곳은 계속 갈 수 있어요. 방 가구와 소품은 우리 방·침실·다락방에 모두 놓여요. 바깥에는 삐약이가 입은 옷·모자·안경·목 장식이 함께 나가고, 장소마다 ‘갈 곳’의 소품 자리에서 전용 소품을 하나씩 놓을 수 있어요.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    asking?.let(Places::find)?.let { place ->
        val price = place.price ?: 0
        DensityAwareAlertDialog(
            onDismissRequest = { if (!ui.busy) asking = null },
            title = { Text("${place.title} 열기") },
            text = { Text("지금 ${balance.points()}가 있어요. 열고 나면 ${(balance - price).coerceAtLeast(0).points()}가 남아요.") },
            confirmButton = { Button(onClick = { submittedAt = ui.actionRevision; viewModel.unlockPlace(place.id) }, enabled = !ui.busy && balance >= price) { Text("${price.toLong().points()}로 열고 가기") } },
            dismissButton = { TextButton(onClick = { asking = null }, enabled = !ui.busy) { Text("취소") } },
        )
    }
    short?.let(Places::find)?.let { place ->
        val price = place.price ?: 0
        DensityAwareAlertDialog(
            onDismissRequest = { short = null },
            title = { Text("포인트가 조금 부족해요") },
            text = { Text("${place.title}${Spots.josa(place.title, "은", "는")} ${price.toLong().points()}로 열 수 있어요. ${(price - balance).coerceAtLeast(0).points()} 더 모으면 돼요. 휴식을 뺀 타이머 10분마다 100P를 받아요.") },
            confirmButton = { TextButton(onClick = { short = null }) { Text("확인") } },
        )
    }
}

// MARK: - 갈 곳

@Composable
internal fun SpotPickerSheet(place: Place, ui: UiState, onPick: (Spot) -> Unit, onDismiss: () -> Unit) {
    val data = ui.data ?: return
    SheetDialog("어디로 갈까?", onDismiss) {
        Spots.spots(place.id).forEach { spot ->
            val detail = spotDetail(spot, data) ?: spot.caption
            val waiting = spot.kind == Spot.Kind.garden && harvestWaits(place.id, data)
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(18.dp), tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "삐약이를 그곳으로 보내기") { onPick(spot) }.semantics(mergeDescendants = true) {
                    contentDescription = "${spot.title}. $detail"
                }) {
                Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        Box(Modifier.size(40.dp).background(if (waiting) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(spotIcon(spot), null, Modifier.size(21.dp), tint = if (waiting) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                        if (waiting) Box(Modifier.size(11.dp).background(MaterialTheme.colorScheme.error, CircleShape).border(2.dp, MaterialTheme.colorScheme.surface, CircleShape))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(spot.title, style = MaterialTheme.typography.titleMedium)
                        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Rounded.DirectionsWalk, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

// MARK: - 자리에서 파는 것

/**
 * What a decor spot sells: a shelf for each of its slots and, on the furniture spot, where the
 * room's pieces stand. `onChange`: something was bought, set out or moved; the chick goes to
 * see it once the sheet closes.
 */
@Composable
internal fun SpotShopSheet(spot: Spot, place: Place, ui: UiState, viewModel: PiyakViewModel, onChange: () -> Unit, onDismiss: () -> Unit) {
    val data = ui.data ?: return
    val owned = remember(data.owned) { data.owned.associateBy { it.catalogId } }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    SheetDialog(spot.title, onDismiss, enabled = !ui.busy) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(spot.caption, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            PointBadge(DomainEngine.balance(data))
        }
        if (spot.kind == Spot.Kind.furniture && place.isIndoor) RoomLayoutPicker(place.id, ui, viewModel, onChange)
        spot.slots.forEach { slot ->
            val list = remember(slot) { Catalog.items.filter { it.slot == slot }.sortedBy { it.price } }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (spot.slots.size > 1 || spot.kind == Spot.Kind.furniture) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(slotIcon(slot), null, Modifier.size(20.dp))
                    Text(slot.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                }
                if (list.isEmpty()) Text("아직 파는 것이 없어요", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else CardRows(list, minWidth = 132.dp) { item -> ItemCard(item, owned[item.id]) { selected = item.id } }
            }
        }
        Text("포인트는 앱 안에서만 사용할 수 있어요. 실제 결제는 없어요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    val choose = { id: String -> if (!ui.busy && id != current.id) { submittedAt = ui.actionRevision; viewModel.chooseLayout(room, id) } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.GridView, null, Modifier.size(20.dp))
            Text("놓는 자리", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            options.forEach { option ->
                val selected = option.id == current.id
                Surface(
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(18.dp), tonalElevation = if (selected) 3.dp else 1.dp,
                    modifier = Modifier.clickable(enabled = !ui.busy) { choose(option.id) }.clearAndSetSemantics {
                        contentDescription = "${option.title}. ${option.summary}"; this.selected = selected; role = Role.RadioButton
                        onClick { choose(option.id); true }
                    },
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        RoomLayoutMap(option, Modifier.size(112.dp, 91.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(option.title, style = MaterialTheme.typography.labelLarge)
                            if (selected) Icon(Icons.Rounded.CheckCircle, null, Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.semantics(mergeDescendants = true) {}) {
            LegendItem(LayoutColors.furniture, "큰 가구")
            LegendItem(LayoutColors.prop, "바닥 소품")
            LegendItem(LayoutColors.wall, "벽 장식")
            if (current.fixtures.isNotEmpty()) LegendItem(LayoutColors.fixture, if (room == "attic") "망원경·상자" else "침대")
        }
        Text("${current.summary}. 고르면 바로 바뀌고 포인트는 들지 않아요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LegendItem(color: Color, title: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).background(color, RoundedCornerShape(3.dp)))
        Text(title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private object LayoutColors {
    val furniture = Color(0xFF87C7B4)
    val prop = Color(0xFFF2A9B5)
    val wall = Color(0xFFE7B95A)
    val fixture = Color(0xFFC6B7E6)
    val line = Color(0xFF382C29)
}

/** The room seen from above: back wall at the top, the left wall on the left, the open front at the bottom. */
@Composable
private fun RoomLayoutMap(layout: RoomLayout, modifier: Modifier = Modifier) {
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
        drawCircle(LayoutColors.line, 6.dp.toPx(), home, style = Stroke(1.5.dp.toPx()))
        drawRoundRect(LayoutColors.line, cornerRadius = CornerRadius(10.dp.toPx()), style = Stroke(2.dp.toPx() * 2))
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
    SheetDialog(if (cart) "간식 수레" else "자판기", onDismiss, enabled = !ui.busy, bottomBar = {
        if (choice != null) {
            val affordable = balance >= choice.price
            Button(onClick = { bought = choice.id; submittedAt = ui.actionRevision; viewModel.buySnack(choice.id) }, enabled = affordable && !ui.busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(18.dp)) {
                Text(if (affordable) "${choice.name} 사 주기 · ${choice.price.toLong().points()}" else "${(choice.price - balance).points()} 더 필요해요", textAlign = TextAlign.Center)
            }
            Text(if (affordable) "사고 나면 ${(balance - choice.price).points()}가 남아요" else "휴식을 뺀 타이머 10분마다 100P를 받아요",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Tag("맛 도감 ${SnackStall.all.count { (eaten[it.id] ?: 0) > 0 }} / ${SnackStall.all.size}", Icons.Rounded.Restaurant)
            PointBadge(balance)
        }
        CardRows(items, minWidth = 140.dp) { snack ->
            val count = eaten[snack.id] ?: 0
            ChoiceCard(selected == snack.id, "${snack.name}, ${snack.price.toLong().points()}. ${snack.blurb}",
                if (count == 0) (if (snack.isDrink) "아직 안 마셔 봤어요" else "아직 안 먹어 봤어요") else "${count}번 ${if (snack.isDrink) "마셨어요" else "먹었어요"}",
                onClick = { selected = snack.id }) {
                AssetPicture("snack_${snack.id}", Modifier.fillMaxWidth().height(84.dp))
                Text(snack.name, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Text(snack.blurb, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.heightIn(min = 38.dp))
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(snack.price.toLong().points(), style = MaterialTheme.typography.labelLarge)
                    Text(if (count == 0) "처음이에요" else "${count}번 ${if (snack.isDrink) "마심" else "먹음"}", style = MaterialTheme.typography.bodySmall,
                        color = if (count == 0) MaterialTheme.colorScheme.error else LocalContentColor.current)
                }
            }
        }
        Text(if (cart) "간식은 사자마자 삐약이가 먹어요. 포인트만 쓰고 레벨은 그대로예요. 먹어 본 간식은 도감의 ‘맛 도감’에 남아요."
            else "음료는 사자마자 삐약이가 마셔요. 포인트만 쓰고 레벨은 그대로예요. 마셔 본 음료도 도감의 ‘맛 도감’에 남아요.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    SheetDialog("내 텃밭", onDismiss, enabled = !ui.busy, bottomBar = {
        if (planting != null) {
            Button(onClick = { pending = "harvest:${planting.crop.id}"; submittedAt = ui.actionRevision; viewModel.harvest() }, enabled = planting.isReady && !ui.busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(18.dp)) {
                Text(if (planting.isReady) "${planting.crop.name} 수확하기" else "아직 자라는 중이에요", textAlign = TextAlign.Center)
            }
            Text(if (planting.isReady) "수확해도 포인트는 생기지 않아요" else "근무 타이머를 켜 두면 자라요", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (choice != null) {
            val affordable = balance >= choice.price
            Button(onClick = { pending = "plant:${choice.id}"; submittedAt = ui.actionRevision; viewModel.plant(choice.id) }, enabled = affordable && !ui.busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(18.dp)) {
                Text(if (affordable) "${choice.name} 씨앗 심기 · ${choice.price.toLong().points()}" else "${(choice.price - balance).points()} 더 필요해요", textAlign = TextAlign.Center)
            }
            Text(if (affordable) "사고 나면 ${(balance - choice.price).points()}가 남아요" else "휴식을 뺀 타이머 10분마다 100P를 받아요",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }) {
        val harvested = remember(data.ledger) { Garden.harvested(data.ledger) }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Tag("수확 도감 ${Garden.crops.count { (harvested[it.id] ?: 0) > 0 }} / ${Garden.crops.size}", Icons.Rounded.ShoppingBasket,
                color = MaterialTheme.colorScheme.tertiaryContainer, content = MaterialTheme.colorScheme.onTertiaryContainer)
            PointBadge(balance)
        }
        if (planting != null) Surface(color = if (planting.isReady) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            contentColor = if (planting.isReady) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(24.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AssetPicture("crop_${planting.crop.id}", Modifier.fillMaxWidth().height(120.dp), scale = (.55 + .45 * planting.progress).toFloat())
                Text(if (planting.isReady) "${planting.crop.name} 다 자랐어요!" else "${planting.crop.name} 자라는 중", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text(GardenText.stage(planting.stage), style = MaterialTheme.typography.labelLarge)
                LinearProgressIndicator(progress = { planting.progress.toFloat() }, modifier = Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.tertiary, trackColor = MaterialTheme.colorScheme.surfaceVariant)
                Text(if (planting.isReady) "근무 ${GardenText.hours(planting.crop.growMillis)}을 채웠어요. 수확하면 수확 도감에 남아요."
                    else "근무 ${GardenText.duration(planting.remainingMillis)} 더 하면 다 자라요 · 지금 ${GardenText.duration(planting.grownMillis)}",
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
        } else CardRows(Garden.crops, minWidth = 140.dp) { crop ->
            ChoiceCard(selected == crop.id, "${crop.name} 씨앗, ${crop.price.toLong().points()}. 근무 ${GardenText.hours(crop.growMillis)}이면 다 자라요", crop.blurb, onClick = { selected = crop.id }) {
                AssetPicture("crop_${crop.id}", Modifier.fillMaxWidth().height(84.dp))
                Text(crop.name, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Text(crop.blurb, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.heightIn(min = 38.dp))
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(crop.price.toLong().points(), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Schedule, null, Modifier.size(14.dp))
                        Text(GardenText.hours(crop.growMillis), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Text("씨앗을 심은 뒤 근무 타이머로 일한 시간만큼 자라요. 쉬는 시간과 직접 추가한 기록은 세지 않아요. 한 번에 한 가지만 심을 수 있고, 시들지 않아요.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
