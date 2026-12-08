package com.minseo.piyakbank.ui

import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.minseo.piyakbank.core.*
import com.minseo.piyakbank.platform.PiyakViewModel
import com.minseo.piyakbank.platform.UiState
import com.minseo.piyakbank.scene.PiyakRoomView
import com.minseo.piyakbank.scene.SceneAssets
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.compose.ui.unit.DpOffset

/** The shelves of the shop, as on iPhone: the four outfit slots, every outdoor place's own props, then the room's five. */
private val Shelves: List<DecorSlot?> = listOf(DecorSlot.bodyFront, DecorSlot.headTop, DecorSlot.eyes, DecorSlot.neck, null,
    DecorSlot.bg, DecorSlot.wallDeco, DecorSlot.bigFurniture, DecorSlot.floorProp, DecorSlot.rug)

/** What the chick wears: these are seen up close by default in an item's sheet. */
private val Wearables = setOf(DecorSlot.bodyFront, DecorSlot.headTop, DecorSlot.eyes, DecorSlot.neck)

/**
 * The GL view ignores a rounded clip, so inside a 28-radius panel it keeps this far from every
 * edge; the panel's own colour, the same as the scene's backdrop, fills the margin.
 */
private val SceneInset = 10.dp

/** iOS `.navigationDestination` push: the new page slides in from the trailing edge over the old one. */
private const val PUSH_MS = 350

/**
 * 꾸미기, laid out as on iPhone: the chick's room as it is now, then the shop one shelf at a time,
 * with a switch to show only what is already owned. 도감과 배지 is pushed over it inside the tab.
 */
@Composable
internal fun ShopScreen(ui: UiState, viewModel: PiyakViewModel) {
    var collection by rememberSaveable { mutableStateOf(false) }
    // The shop keeps its shelf, switch and scroll position while the book is open, as a NavigationStack does.
    val pages = rememberSaveableStateHolder()
    AnimatedContent(
        targetState = collection,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            val move = tween<IntOffset>(PUSH_MS, easing = FastOutSlowInEasing)
            if (targetState) (slideInHorizontally(move) { it } togetherWith slideOutHorizontally(move) { -it / 3 }).apply { targetContentZIndex = 1f }
            else (slideInHorizontally(move) { -it / 3 } togetherWith slideOutHorizontally(move) { it }).apply { targetContentZIndex = -1f }
        },
        label = "collection",
    ) { open ->
        if (open) CollectionPage(ui, onBack = { collection = false })
        else pages.SaveableStateProvider("shop") { ShopPage(ui, viewModel, onCollection = { collection = true }) }
    }
}

@Composable
private fun ShopPage(ui: UiState, viewModel: PiyakViewModel, onCollection: () -> Unit) {
    val data = ui.data ?: return
    var shelf by rememberSaveable { mutableStateOf(DecorSlot.bodyFront.name) }
    var onlyOwned by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val owned = remember(data.owned) { data.owned.associateBy { it.catalogId } }
    val chosen = DecorSlot.entries.find { it.name == shelf }
    fun shelfItems(slot: DecorSlot) = Catalog.items.filter { it.slot == slot && (!onlyOwned || owned.containsKey(it.id)) }.sortedBy { it.price }
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.TopCenter) {
        // iOS: a VStack with 20 between its parts and 14 between the cards. The grid keeps 14, and
        // every part that is not a card row adds 6 above it. It runs on under the bar (EdgeTitleBar).
        LazyVerticalGrid(
            columns = GridCells.Adaptive(145.dp),
            modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().fillMaxHeight(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = LocalPageTop.current + TitleBarHeight + 20.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("취향을 하나씩 모아요", style = FormSubheadline, color = soft)
                        Text("삐약이의 작은 방", fontFamily = Jua, fontSize = 26.sp, lineHeight = 33.sp, modifier = Modifier.semantics { heading() })
                    }
                    PointBadge(DomainEngine.balance(data))
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { DecorRoom(ui, Modifier.padding(top = 6.dp).fillMaxWidth().height(260.dp)) }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.ShoppingBag, null, Modifier.size(20.dp))
                    Text("꾸미기 상점", fontFamily = Jua, fontSize = 19.sp, lineHeight = 24.sp, modifier = Modifier.weight(1f).semantics { heading() })
                    Row(Modifier.clip(RoundedCornerShape(20.dp)).toggleable(onlyOwned, role = Role.Switch, onValueChange = { onlyOwned = it }).padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("보유만", style = FormSubheadline)
                        IosSwitch(onlyOwned)
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                // iOS scrollClipDisabled: the chips run on to the screen's edges, starting 22 in.
                LazyRow(
                    Modifier.padding(top = 6.dp, bottom = 6.dp).bleed(20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 4.dp),
                ) {
                    items(Shelves) { slot ->
                        ShelfChip(slot?.label ?: "바깥 장소", slot?.let(::slotSymbol) ?: Icons.Rounded.Map, chosen == slot) { shelf = slot?.name ?: "places" }
                    }
                }
            }
            if (chosen != null) {
                val list = shelfItems(chosen)
                if (list.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { EmptyShelf() }
                items(list, key = { it.id }) { item -> ItemCard(item, owned[item.id]) { selected = item.id } }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("장소마다 하나씩 놓을 수 있고, 그 장소에서만 보여요. 삐약이가 산책하다 들러 구경해요.", style = FormSubheadline, color = soft)
                }
                val places = Places.all.filter { it.isOutdoor }.mapNotNull { place -> DecorSlot.placeProp(place.id)?.let { place to shelfItems(it) } }.filter { it.second.isNotEmpty() }
                if (places.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { EmptyShelf() }
                places.forEach { (place, list) ->
                    val open = PlaceUnlock.isOpen(place.id, data.ledger)
                    item(span = { GridItemSpan(maxLineSpan) }, key = "place-${place.id}") {
                        // 10 from the heading to the cards, as on iPhone, instead of the grid's 14.
                        Column(Modifier.padding(top = 6.dp).tighten(4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(placeIcon(place.id), null, Modifier.size(18.dp))
                                Text(place.title, fontFamily = Jua, fontSize = 18.sp, lineHeight = 23.sp, modifier = Modifier.weight(1f).semantics { heading() })
                                if (!open) LockTag()
                            }
                            if (!open) PlaceUnlock.prices[place.id]?.let { price ->
                                Text("홈의 ‘삐약이가 지낼 곳’에서 ${price.toLong().points()}로 열면 살 수 있어요.", style = FormCaption, color = soft)
                            }
                        }
                    }
                    items(list, key = { it.id }) { item -> ItemCard(item, owned[item.id], locked = !open) { selected = item.id } }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("포인트는 앱 안에서만 사용할 수 있어요. 실제 결제는 없어요.", style = FormCaption, color = soft, modifier = Modifier.padding(top = 6.dp, bottom = 10.dp))
            }
        }
        EdgeTitleBar("꾸미기") { TitleBarButton(BooksIcon, "도감", onClick = onCollection) }
    }
    selected?.let { id -> Catalog.find(id)?.let { item ->
        ItemDetail(item, ui, viewModel, onDismiss = { selected = null })
    } }
}

/** Measures `horizontal` wider on both sides than the space given, so the content runs past the page's margins. */
private fun Modifier.bleed(horizontal: Dp): Modifier = layout { measurable, constraints ->
    val extra = horizontal.roundToPx() * 2
    val wide = if (constraints.hasBoundedWidth) constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra) else constraints
    val placeable = measurable.measure(wide)
    val width = if (constraints.hasBoundedWidth) placeable.width - extra else placeable.width
    layout(width, placeable.height) { placeable.place(if (constraints.hasBoundedWidth) -extra / 2 else 0, 0) }
}

/** Takes `by` less room below than it draws, so the grid's next row comes that much closer. */
private fun Modifier.tighten(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, (placeable.height - by.roundToPx()).coerceAtLeast(constraints.minHeight)) { placeable.place(0, 0) }
}

/** A shelf of the shop: the chosen one is a raised yellow sticker, the rest are outlined. */
@Composable
private fun ShelfChip(title: String, icon: ImageVector, chosen: Boolean, onClick: () -> Unit) {
    val line = LocalSticker.current.line
    val ink = if (chosen) WarmInk else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.stickerShape(if (chosen) Sunflower else MaterialTheme.colorScheme.surface, line, 999.dp, if (chosen) 3.dp else 0.dp, 2.dp)
            .clip(RoundedCornerShape(percent = 50)).selectable(chosen, role = Role.Tab, onClick = onClick)
            // iOS pads 11 above and below; the 44 floor keeps the touch target of a 21-point line.
            .heightIn(min = 44.dp).padding(horizontal = 14.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(17.dp), tint = ink)
        Text(title, style = MaterialTheme.typography.labelLarge, color = ink)
    }
}

/** iOS ContentUnavailableView: a large grey symbol, a bold system title and the note under it. */
@Composable
private fun EmptyShelf() {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Rounded.Inventory2, null, Modifier.size(52.dp), tint = soft)
        Text("아직 비어 있어요", style = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.Center)
        Text("보유만 보기를 끄고 마음에 드는 아이템을 찾아보세요.", style = FormSubheadline, color = soft, textAlign = TextAlign.Center)
    }
}

/** The lilac "잠겨 있어요" tag of a closed place, its lock at the tag's 13-point text size. */
@Composable
private fun LockTag() {
    Row(Modifier.sticker(Lavender, radius = 10.dp, depth = 0.dp, width = 2.dp).padding(horizontal = 9.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Lock, null, Modifier.size(13.dp), tint = WarmInk)
        Text("잠겨 있어요", style = MaterialTheme.typography.labelMedium, color = WarmInk)
    }
}

/**
 * One item on a shelf: its picture, its name, and a tag with the price or where an owned item is.
 * `locked`: the item's outdoor place is still closed, so it cannot be bought yet.
 */
@Composable
internal fun ItemCard(item: CatalogItem, ownership: OwnedItem?, modifier: Modifier = Modifier, locked: Boolean = false, onClick: () -> Unit) {
    val wearing = ownership?.equipped == true
    val has = ownership != null
    val line = LocalSticker.current.line
    StickerBox(modifier.fillMaxWidth(), radius = 22.dp, depth = 4.dp, inner = Modifier.clickable(onClick = onClick).semantics(mergeDescendants = true) {
        contentDescription = "${item.name}, ${if (has) "보유" else item.price.toLong().points()}${if (locked && !has) ", 장소를 열어야 살 수 있어요" else ""}. 미리 보기"
    }) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth().height(122.dp).sticker(MaterialTheme.colorScheme.background, radius = 16.dp, depth = 0.dp, width = 2.dp).clip(RoundedCornerShape(16.dp))) {
                ItemThumbnail(item.id, item.name, Modifier.fillMaxSize().alpha(if (locked && !has) .55f else 1f), plain = true)
                if (wearing || (locked && !has)) Box(
                    Modifier.align(Alignment.TopEnd).padding(7.dp).size(26.dp).stickerShape(if (wearing) Sunflower else Lavender, line, 13.dp, 0.dp, 2.dp),
                    contentAlignment = Alignment.Center,
                ) { Icon(if (wearing) Icons.Rounded.Check else Icons.Rounded.Lock, null, Modifier.size(15.dp), tint = WarmInk) }
            }
            Text(item.name, fontFamily = Jua, fontSize = 16.sp, lineHeight = 21.sp)
            StickerTag(if (has) (if (wearing) "함께하는 중" else "보관함에 있어요") else item.price.toLong().points(),
                color = if (has) (if (wearing) Mint else Lavender) else if (locked) MaterialTheme.colorScheme.surface else Sunflower)
        }
    }
}

/** The turn, zoom and reset count of an item's close-up. */
private data class Inspection(val yaw: Float, val zoom: Float, val reset: Int)

/**
 * 마음에 드나요?, as iOS ItemDetailSheet: a full-height sheet with 닫기, the item in 3D with
 * buttons to turn and zoom it, its name, and one action. After any saved change the sheet
 * closes, and the "도감에 쏙!" card follows a new item. A failure shows the app's
 * "변경하지 못했어요" alert over the sheet.
 *
 * `onSetOut`: the item was bought or put out from a spot of the place (갈 곳), which then
 * closes its own shop so the place shows what changed.
 */
@Composable
internal fun ItemDetail(item: CatalogItem, ui: UiState, viewModel: PiyakViewModel, onDismiss: () -> Unit, onSetOut: (() -> Unit)? = null) {
    val data = ui.data ?: return
    val ownership = data.owned.find { it.catalogId == item.id }
    val owns = ownership != null
    val wearing = ownership?.equipped == true
    val balance = DomainEngine.balance(data)
    val outdoor = item.slot.outdoorPlace?.let(Places::find)
    val placeOpen = outdoor == null || PlaceUnlock.isOpen(outdoor.id, data.ledger)
    val worn = remember(data.owned) { equippedMap(data.owned) }
    val tried = worn + (item.slot.name to item.id)
    val working = data.active?.tracking?.working == true
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    var confirmPurchase by rememberSaveable(item.id) { mutableStateOf(false) }
    var submittedAt by rememberSaveable(item.id) { mutableStateOf<Long?>(null) }
    var settingOut by rememberSaveable(item.id) { mutableStateOf(false) }
    // iOS showWholeRoom for what the chick wears, showInPlace for a place's own prop.
    var wider by rememberSaveable(item.id) { mutableStateOf(false) }
    var yaw by rememberSaveable(item.id) { mutableFloatStateOf(0f) }
    var zoom by rememberSaveable(item.id) { mutableFloatStateOf(1f) }
    var reset by rememberSaveable(item.id) { mutableIntStateOf(0) }
    fun resetInspection() { yaw = 0f; zoom = 1f; reset++ }
    ActionCompletion(ui, submittedAt) {
        submittedAt = null
        if (settingOut) onSetOut?.invoke()
        onDismiss()
    }
    IosSheet(
        title = "마음에 드나요?", onDismiss = onDismiss,
        leading = SheetAction("닫기", enabled = !ui.busy) { onDismiss() },
        dismissible = !ui.busy,
        contentPadding = PaddingValues(20.dp),
    ) {
        // iOS attaches the purchase confirmation to the sheet's whole scroll view, so it is anchored to this box.
        Box(Modifier.fillMaxWidth()) {
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxWidth().align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (outdoor != null) {
                // A place's own prop: the prop up close, or the place itself with the prop set out.
                val backdrop = if (wider) outdoorBackdrop(outdoor.id) else Lavender
                Box(Modifier.fillMaxWidth().height(320.dp).stickerPanel(28.dp).background(backdrop)) {
                    if (wider) ItemScene(
                        tried, preview = null, PiyakRoomView.Stage(place = outdoor.id, layouts = ui.settings.layouts, wide = true), working,
                        inspectable = false, backdrop = backdrop, inspection = null,
                        modifier = Modifier.fillMaxSize().padding(SceneInset).semantics { contentDescription = sceneDescription(tried, room = true, place = outdoor) },
                    )
                    else ItemThumbnail(item.id, item.name, Modifier.fillMaxSize().padding(28.dp), plain = true)
                }
                IosSegmented(listOf("가까이 보기", "${outdoor.title}에서 보기"), if (wider) 1 else 0, { wider = it == 1 })
            } else {
                // Clothes are tried on the chick alone first; everything for the room is seen in the room.
                val close = item.slot in Wearables && !wider
                Box(Modifier.fillMaxWidth().height(320.dp).stickerPanel(28.dp).background(Lavender)) {
                    ItemScene(
                        // As on iPhone the close-up is the chick alone in all it wears with this tried on; the room shows it too.
                        tried, preview = if (close) SceneAssets.CLOSE_UP else null,
                        PiyakRoomView.Stage(place = Places.all[0].id, layouts = ui.settings.layouts), working,
                        inspectable = true, backdrop = Lavender, inspection = Inspection(yaw, zoom, reset),
                        modifier = Modifier.fillMaxSize().padding(SceneInset).semantics {
                            contentDescription = sceneDescription(tried, room = !close, place = null)
                        },
                    )
                }
                InspectionControls(zoom, onTurn = { yaw += it }, onZoom = { zoom = it }, onReset = { resetInspection() })
                if (item.slot in Wearables) IosSegmented(listOf("가까이 보기", "방에서 보기"), if (wider) 1 else 0, { wider = it == 1; resetInspection() })
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.TouchApp, null, Modifier.size(14.dp), tint = soft)
                    Text("버튼으로 돌려 보세요. 드래그와 두 손가락 확대도 가능해요", style = FormCaption, color = soft, modifier = Modifier.weight(1f, fill = false))
                }
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(item.name, fontFamily = Jua, fontSize = 26.sp, lineHeight = 33.sp, textAlign = TextAlign.Center)
                Text(if (outdoor != null) "${outdoor.title} 전용 소품 · 그곳에서만 보여요" else "${item.slot.label} · 미리 보는 중",
                    style = FormSubheadline, color = soft, textAlign = TextAlign.Center)
            }
            if (owns) {
                GameButton(
                    onClick = { settingOut = !wearing; submittedAt = ui.actionRevision; if (wearing) viewModel.unequip(item.slot) else viewModel.equip(item.id) },
                    // The room always has a theme: the one in use cannot be put away.
                    enabled = !ui.busy && !(wearing && item.slot == DecorSlot.bg), modifier = Modifier.fillMaxWidth(),
                ) { Text(if (wearing) "보관함에 넣기" else "함께하기") }
            } else {
                // The price as a tilted yellow tag, like the point badge.
                Text(item.price.toLong().points(), fontFamily = Jua, fontSize = 28.sp, lineHeight = 34.sp, color = WarmInk, maxLines = 1,
                    modifier = Modifier.rotate(-2f).sticker(Sunflower, radius = 14.dp).padding(horizontal = 16.dp, vertical = 6.dp))
                if (outdoor != null && !placeOpen) {
                    // A closed place's prop would never show, so it waits for the place.
                    GameButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) { Text("${outdoor.title}을 먼저 열어 주세요") }
                    PlaceUnlock.prices[outdoor.id]?.let { price ->
                        Text("홈의 ‘삐약이가 지낼 곳’에서 ${price.toLong().points()}로 열면 살 수 있어요.", style = FormCaption, color = soft, textAlign = TextAlign.Center)
                    }
                } else {
                    val affordable = balance >= item.price
                    Text(if (affordable) "구매 후 남는 포인트: ${(balance - item.price).points()}" else "현재 보유 포인트: ${balance.points()}", style = FormSubheadline, color = soft)
                    GameButton(onClick = { confirmPurchase = true }, enabled = affordable && !ui.busy, modifier = Modifier.fillMaxWidth()) {
                        Text(if (affordable) "포인트로 데려오기" else "${(item.price - balance).points()} 더 필요해요")
                    }
                    Text("근무를 마치면 포인트를 받을 수 있어요. 현금 결제는 없어요.", style = FormCaption, color = soft)
                }
            }
        }
        if (confirmPurchase) IosConfirm(
            "${item.price.toLong().points()}로 데려올까요?", null,
            listOf(IosAction("구매하고 꾸미기") { settingOut = true; submittedAt = ui.actionRevision; viewModel.purchase(item.id) }),
            onDismiss = { confirmPurchase = false },
        )
        }
    }
}

/** iOS inspectionControls: five sticker buttons under the panel, π/8 a turn and 0.15 a zoom step within 0.7–1.6. */
@Composable
private fun InspectionControls(zoom: Float, onTurn: (Float) -> Unit, onZoom: (Float) -> Unit, onReset: () -> Unit) {
    val percent = (zoom * 100).roundToInt()
    Row(
        Modifier.semantics { isTraversalGroup = true; contentDescription = "3D 미리보기 조절"; stateDescription = "확대 ${percent}퍼센트" },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // SF Symbols arrow.counterclockwise and arrow.clockwise: one open circular arrow, and its mirror.
        InspectButton(Icons.Rounded.Replay, "왼쪽으로 회전") { onTurn(-TURN_DEGREES) }
        InspectButton(Icons.Rounded.Replay, "오른쪽으로 회전", mirrored = true) { onTurn(TURN_DEGREES) }
        InspectButton(Icons.Rounded.ZoomOut, "축소", enabled = zoom > .7001f) { onZoom(max(.7f, zoom - .15f)) }
        InspectButton(Icons.Rounded.ZoomIn, "확대", enabled = zoom < 1.5999f) { onZoom(min(1.6f, zoom + .15f)) }
        InspectButton(Icons.AutoMirrored.Rounded.Undo, "원래대로", onClick = onReset)
    }
}

/** π/8 in degrees. */
private const val TURN_DEGREES = 22.5f

/** A plain-style iOS button on a small white sticker: the symbol dims while pressed and when it cannot be used. */
@Composable
private fun InspectButton(icon: ImageVector, label: String, enabled: Boolean = true, mirrored: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp).sticker(MaterialTheme.colorScheme.surface, radius = 14.dp, depth = 2.dp, width = 2.dp)
            .clip(shape).clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, Modifier.size(21.dp).graphicsLayer { if (mirrored) scaleX = -1f }, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (!enabled) .3f else if (pressed) .55f else 1f))
    }
}

/** The chick's room as it is now on the decorate tab: still, and only to look at, as iOS CharacterComposite(). */
@Composable
private fun DecorRoom(ui: UiState, modifier: Modifier) {
    val data = ui.data ?: return
    val worn = remember(data.owned) { equippedMap(data.owned) }
    val working = data.active?.tracking?.working == true
    val stage = PiyakRoomView.Stage(place = Places.all[0].id, layouts = ui.settings.layouts, onBreak = data.active != null && !working)
    Box(modifier.stickerPanel(28.dp).dotPaper()) {
        ItemScene(
            worn, preview = null, stage, working, inspectable = false, backdrop = Mint, inspection = null,
            dotsAt = DpOffset(SceneInset, SceneInset),
            modifier = Modifier.fillMaxSize().padding(SceneInset).semantics { contentDescription = sceneDescription(worn, room = true, place = null) },
        )
    }
}

/**
 * A still 3D scene, paused and resumed with the screen, as HomeScreen's room is hosted.
 * `inspectable` lets touch turn and zoom it; `inspection` is where the sheet's buttons put the camera.
 */
@Composable
private fun ItemScene(
    equipped: Map<String, String>, preview: String?, stage: PiyakRoomView.Stage, working: Boolean,
    inspectable: Boolean, backdrop: Color, inspection: Inspection?, modifier: Modifier,
    /** Where this view sits on dot paper, to carry the dots under the room; null on a plain colour. */
    dotsAt: DpOffset? = null,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var view by remember { mutableStateOf<PiyakRoomView?>(null) }
    DisposableEffect(lifecycleOwner, view) {
        val current = view
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> current?.onHostResume()
                Lifecycle.Event.ON_PAUSE -> current?.onHostPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) current?.onHostResume()
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer); current?.onHostPause() }
    }
    val argb = backdrop.toArgb()
    val grid = dotGrid(dotsAt)
    AndroidView(
        factory = { context -> PiyakRoomView(context).also { created ->
            created.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            created.backdrop = argb
            created.dots = grid
            view = created
        } },
        update = { room ->
            if (room.backdrop != argb) room.backdrop = argb
            if (!(room.dots contentEquals grid)) room.dots = grid
            room.inspectable = inspectable
            // iOS CharacterComposite's animateLife is off on both: the chick stands still.
            room.configure(equipped, false, working, preview, stage)
            if (inspection != null) room.inspect(inspection.yaw, inspection.zoom, inspection.reset)
        },
        modifier = modifier,
    )
}

/** Each slot's item id, for what is equipped now. */
private fun equippedMap(owned: List<OwnedItem>): Map<String, String> =
    owned.filter { it.equipped }.mapNotNull { mine -> Catalog.find(mine.catalogId)?.let { it.slot.name to it.id } }.toMap()

/** What iOS CharacterComposite reads out: where the chick is and what it has on. */
private fun sceneDescription(equipped: Map<String, String>, room: Boolean, place: Place?): String {
    // A place's own prop is only there; other places' props are not in the scene.
    val names = DecorSlot.entries.filter { it.outdoorPlace == null || (room && it.outdoorPlace == place?.id) }
        .mapNotNull { slot -> equipped[slot.name]?.let(Catalog::find)?.name }
    val wearing = if (names.isEmpty()) "기본 차림이에요" else "${names.joinToString(", ")}을 착용했어요"
    return when {
        place != null && place.isOutdoor -> "${place.title}의 삐약이. $wearing"
        room -> "삐약이의 방. $wearing"
        else -> "삐약이. $wearing"
    }
}

/** iOS PiyakPlace.backdrop for the outdoor places. */
private fun outdoorBackdrop(id: String): Color = when (id) {
    "street" -> Color(0xFFC4E4FF)
    "farm" -> Color(0xFFBFE6A8)
    "roof" -> Color(0xFFF8CBBE)
    "camp" -> Color(0xFFA98FD0)
    else -> Mint
}

/** iOS DecorSlot.symbol: the nearest Material icon, or a drawn one where Material has none. */
internal fun slotSymbol(slot: DecorSlot): ImageVector = when (slot) {
    DecorSlot.bg -> Icons.Rounded.House
    DecorSlot.wallDeco -> Icons.Rounded.Photo
    DecorSlot.bigFurniture -> Icons.Rounded.Weekend
    DecorSlot.floorProp -> Icons.Rounded.Eco
    DecorSlot.rug -> Icons.Rounded.Layers
    DecorSlot.bodyFront -> TShirtIcon
    DecorSlot.headTop -> CrownIcon
    DecorSlot.eyes -> GlassesIcon
    DecorSlot.headband -> Icons.Rounded.AutoAwesome
    DecorSlot.neck -> Icons.Rounded.Favorite
    DecorSlot.streetProp -> Icons.Rounded.Storefront
    DecorSlot.farmProp -> Icons.Rounded.Grass
    DecorSlot.roofProp -> Icons.Rounded.LocationCity
    DecorSlot.campProp -> Icons.Rounded.Festival
}

/**
 * A 24-unit icon from SVG path data: `fill` is painted, `stroke` is drawn as rounded 1.9-unit lines.
 * `holes`: the fill is even-odd, so a shape inside another is cut out of it.
 */
private fun drawnIcon(name: String, fill: String? = null, stroke: String? = null, holes: Boolean = false): ImageVector =
    ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        if (fill != null) addPath(pathData = addPathNodes(fill), pathFillType = if (holes) PathFillType.EvenOdd else PathFillType.NonZero, fill = SolidColor(Color.Black))
        if (stroke != null) addPath(pathData = addPathNodes(stroke), stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    }.build()

/** tshirt.fill */
private val TShirtIcon: ImageVector by lazy {
    drawnIcon("TShirt", fill = "M8.6 3.2C9.2 4.6 10.5 5.4 12 5.4C13.5 5.4 14.8 4.6 15.4 3.2L20.6 5.6C21.2 5.9 21.4 6.5 21.2 7.1L19.8 10.2" +
        "C19.6 10.7 19 10.9 18.5 10.7L17.3 10.2L17.3 19.8C17.3 20.5 16.8 21 16.1 21L7.9 21C7.2 21 6.7 20.5 6.7 19.8L6.7 10.2L5.5 10.7" +
        "C5 10.9 4.4 10.7 4.2 10.2L2.8 7.1C2.6 6.5 2.8 5.9 3.4 5.6Z")
}

/** crown.fill */
private val CrownIcon: ImageVector by lazy {
    drawnIcon("Crown", fill = "M3.2 8.2L7.6 11.6L11.2 5.4C11.6 4.8 12.4 4.8 12.8 5.4L16.4 11.6L20.8 8.2C21.3 7.8 22 8.3 21.9 8.9L20.3 16.6" +
        "L3.7 16.6L2.1 8.9C2 8.3 2.7 7.8 3.2 8.2Z M4.2 18.2L19.8 18.2L19.8 19.6C19.8 20.3 19.3 20.8 18.6 20.8L5.4 20.8C4.7 20.8 4.2 20.3 4.2 19.6Z")
}

/** books.vertical.fill: three books standing, the middle one with two bands, and one leaning on them. Used for 도감. */
internal val BooksIcon: ImageVector by lazy {
    drawnIcon("Books", holes = true, fill = "M3 5.3H4.4A1 1 0 0 1 5.4 6.3V20.1A1 1 0 0 1 4.4 21.1H3A1 1 0 0 1 2 20.1V6.3A1 1 0 0 1 3 5.3Z" +
        " M7.7 8H10.9A1 1 0 0 1 11.9 9V20.1A1 1 0 0 1 10.9 21.1H7.7A1 1 0 0 1 6.7 20.1V9A1 1 0 0 1 7.7 8Z" +
        " M8.5 10.1H10.1A0.4 0.4 0 0 1 10.1 10.9H8.5A0.4 0.4 0 0 1 8.5 10.1Z M8.5 18.3H10.1A0.4 0.4 0 0 1 10.1 19.1H8.5A0.4 0.4 0 0 1 8.5 18.3Z" +
        " M14.1 2.9H16A1 1 0 0 1 17 3.9V20.1A1 1 0 0 1 16 21.1H14.1A1 1 0 0 1 13.1 20.1V3.9A1 1 0 0 1 14.1 2.9Z" +
        " M18.2 5.5L19.8 5.3C20.3 5.25 20.6 5.5 20.65 6L22.1 20C22.15 20.5 21.9 20.8 21.4 20.85L19.6 21.1C19.1 21.15 18.8 20.9 18.75 20.4L17.4 6.5C17.35 6 17.7 5.55 18.2 5.5Z")
}

/** eyeglasses */
private val GlassesIcon: ImageVector by lazy {
    drawnIcon("Glasses", stroke = "M2.5 14.5A3.6 3.6 0 1 0 9.7 14.5A3.6 3.6 0 1 0 2.5 14.5Z M14.3 14.5A3.6 3.6 0 1 0 21.5 14.5A3.6 3.6 0 1 0 14.3 14.5Z" +
        " M9.7 14C10.9 12.9 13.1 12.9 14.3 14 M2.7 13.2L4.4 7.6C4.6 7 5.1 6.6 5.7 6.6L6.6 6.6 M21.3 13.2L19.6 7.6C19.4 7 18.9 6.6 18.3 6.6L17.4 6.6")
}
