package com.minseo.piyakbank.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.minseo.piyakbank.core.*
import com.minseo.piyakbank.platform.UiState
import java.time.ZoneId

internal fun milestoneIcon(milestone: Milestone): ImageVector = when (milestone) {
    Milestone.firstShift -> Icons.AutoMirrored.Rounded.DirectionsWalk
    Milestone.hours10, Milestone.hours50, Milestone.hours100, Milestone.hours300 -> Icons.Rounded.Schedule
    Milestone.streak3, Milestone.streak7 -> Icons.Rounded.LocalFireDepartment
    Milestone.fullWeek -> Icons.Rounded.EventAvailable
    Milestone.level5, Milestone.level10 -> Icons.Rounded.Spa
    Milestone.collect10, Milestone.collectHalf, Milestone.collectAll -> Icons.AutoMirrored.Rounded.MenuBook
}

/** Work figures for the badges: the shifts, the timer points and the items of this bank, at this minute. */
@Composable
internal fun rememberWorkStats(ui: UiState): WorkStats? {
    val data = ui.data ?: return null
    val zone = ZoneId.systemDefault()
    return remember(data.records, data.active?.segments, data.ledger, data.owned, ui.settings.pay.firstWeekday, ui.now / 60_000, zone) {
        WorkStats.of(data, ui.now, ui.settings.pay.firstWeekday, zone)
    }
}

/**
 * 도감과 배지: the work badges, the item book, the taste book and the harvest book.
 * Nothing here is bought or saved; badges mark what was done and give no points.
 */
@Composable
internal fun CollectionSheet(ui: UiState, onDismiss: () -> Unit) {
    val data = ui.data ?: return
    val stats = rememberWorkStats(ui) ?: return
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("근무 배지", "아이템 도감", "맛 도감", "수확 도감")
    DensityAwareDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(12.dp).widthIn(max = 760.dp).fillMaxWidth().fillMaxHeight(.94f), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.background, border = androidx.compose.foundation.BorderStroke(2.5.dp, LocalSticker.current.line)) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 8.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("도감과 배지", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "도감 닫기") }
                }
                // The cards' hard shadows fall to the right and below.
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 22.dp, top = 14.dp, bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Summary("배지", CollectionBook.earned(stats), Milestone.entries.size, Icons.Rounded.WorkspacePremium, Lavender, Modifier.weight(1f).fillMaxHeight())
                        Summary("도감", stats.ownedItems, maxOf(1, stats.catalogItems), Icons.AutoMirrored.Rounded.MenuBook, Mint, Modifier.weight(1f).fillMaxHeight())
                    }
                    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        tabs.forEachIndexed { index, title -> BookTab(title, tab == index) { tab = index } }
                    }
                    when (tab) {
                        0 -> CollectionBook.badges(stats).forEach { BadgeRow(it) }
                        1 -> remember(data.owned) { CollectionBook.shelves(data.owned) }.forEach { ItemShelf(it) }
                        2 -> TasteBook(remember(data.ledger) { CollectionBook.tastings(data.ledger) })
                        else -> HarvestBook(remember(data.ledger) { CollectionBook.harvests(data.ledger) })
                    }
                    Text("배지는 기록을 기념할 뿐 포인트를 주지 않아요. 근무 시간에는 직접 추가한 기록도 들어가요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun Summary(title: String, value: Int, total: Int, icon: ImageVector, color: Color, modifier: Modifier) {
    GameCard(modifier.semantics(mergeDescendants = true) {}, color = color) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, Modifier.size(20.dp))
            Text(title, style = MaterialTheme.typography.titleSmall)
        }
        Text("$value / $total", style = MaterialTheme.typography.headlineMedium)
        StickerProgress(value.toFloat() / total, fill = WarmInk, track = Color.White)
    }
}

@Composable
private fun BookTab(title: String, selected: Boolean, onClick: () -> Unit) {
    val line = LocalSticker.current.line
    val fill = if (selected) Sunflower else MaterialTheme.colorScheme.surface
    Box(
        Modifier.stickerShape(fill, line, 14.dp, if (selected) 0.dp else 2.dp, 2.dp).clip(RoundedCornerShape(14.dp))
            .selectable(selected = selected, role = Role.Tab, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(title, style = MaterialTheme.typography.labelLarge, color = inkOn(fill)) }
}

@Composable
private fun BadgeRow(badge: CollectionBook.Badge) {
    val line = LocalSticker.current.line
    GameCard(Modifier.semantics(mergeDescendants = true) { stateDescription = badge.state }) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).stickerShape(if (badge.done) Sunflower else MaterialTheme.colorScheme.background, if (badge.done) line else MaterialTheme.colorScheme.outlineVariant, 24.dp, 0.dp, 2.dp), contentAlignment = Alignment.Center) {
                Icon(milestoneIcon(badge.milestone), null, tint = if (badge.done) WarmInk else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(badge.milestone.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f, fill = false))
                    if (badge.done) Icon(Icons.Rounded.Verified, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Text(badge.milestone.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!badge.done) {
                    StickerProgress(badge.ratio, fill = Peach, height = 9.dp, modifier = Modifier.clearAndSetSemantics {})
                    Text(badge.progress, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clearAndSetSemantics {})
                }
            }
        }
    }
}

@Composable
private fun BookHeader(icon: ImageVector, title: String, count: Int, total: Int) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
        Text("$count / $total", style = MaterialTheme.typography.titleSmall, color = if (count == total) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One page of a book: a picture, a name and a line under it. What is not collected yet stays faint, with a lock. */
@Composable
private fun BookCell(picture: String, collected: Boolean, title: String, detail: String?, description: String) {
    val line = LocalSticker.current.line
    val paper = MaterialTheme.colorScheme.background
    Column(
        Modifier.fillMaxWidth()
            .then(if (collected) Modifier.stickerShape(paper, line, 14.dp, 0.dp, 2.dp) else Modifier.background(paper.copy(alpha = .65f), RoundedCornerShape(14.dp)))
            .clearAndSetSemantics { contentDescription = description }.padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(56.dp)) {
            AssetPicture(picture, Modifier.fillMaxSize(), tasted = collected)
            if (!collected) Icon(Icons.Rounded.Lock, null, Modifier.size(14.dp).align(Alignment.TopEnd), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val faint = if (collected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        Text(title, style = MaterialTheme.typography.labelSmall, color = faint, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ItemShelf(shelf: CollectionBook.Shelf) {
    GameCard {
        BookHeader(slotIcon(shelf.slot), shelf.slot.label, shelf.owned, shelf.entries.size)
        CardRows(shelf.entries, minWidth = 76.dp, spacing = 10.dp) { entry ->
            val price = entry.item.price.toLong().points()
            BookCell(entry.item.id.replace('.', '_'), entry.owned, if (entry.owned) entry.item.name else price, null,
                if (entry.owned) "${entry.item.name}, 모음" else "아직 모으지 않은 아이템, $price")
        }
    }
}

@Composable
private fun TasteBook(tastings: List<CollectionBook.Tasting>) {
    GameCard {
        BookHeader(Icons.Rounded.BakeryDining, "골목 간식·음료", tastings.count { it.tasted }, tastings.size)
        CardRows(tastings, minWidth = 96.dp, spacing = 10.dp) { tasting ->
            val price = tasting.snack.price.toLong().points()
            BookCell("snack_${tasting.snack.id}", tasting.tasted, tasting.title, tasting.detail(price), tasting.description(price))
        }
        Text("상점가 골목의 간식 수레와 자판기에서 포인트로 사 줄 수 있어요. 간식과 음료는 배지·레벨과 상관없어요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HarvestBook(harvests: List<CollectionBook.Harvest>) {
    GameCard {
        BookHeader(Icons.Rounded.ShoppingBasket, "텃밭 수확", harvests.count { it.picked }, harvests.size)
        CardRows(harvests, minWidth = 96.dp, spacing = 10.dp) { harvest ->
            BookCell("crop_${harvest.crop.id}", harvest.picked, harvest.title, harvest.detail, harvest.description)
        }
        Text("텃밭 농장의 내 텃밭에 씨앗을 심고, 근무 타이머로 일한 만큼 키워서 수확해요. 수확은 배지·레벨과 상관없어요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
