package com.minseo.piyakbank.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.minseo.piyakbank.core.*
import com.minseo.piyakbank.platform.UiState
import java.time.ZoneId

/** iOS Milestone.symbol, in the nearest Material icons. */
internal fun milestoneIcon(milestone: Milestone): ImageVector = when (milestone) {
    Milestone.firstShift -> Icons.AutoMirrored.Rounded.DirectionsWalk
    // clock.badge.checkmark.fill: the filled clock.
    Milestone.hours10, Milestone.hours50, Milestone.hours100, Milestone.hours300 -> Icons.Rounded.AccessTimeFilled
    Milestone.streak3, Milestone.streak7 -> Icons.Rounded.LocalFireDepartment
    Milestone.fullWeek -> Icons.Rounded.EventAvailable
    Milestone.level5, Milestone.level10 -> Icons.Rounded.Eco
    Milestone.collect10, Milestone.collectHalf, Milestone.collectAll -> BooksIcon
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

private val BookTabs = listOf("근무 배지", "아이템 도감", "맛 도감", "수확 도감")

/**
 * 도감과 배지 as iOS pushes it from a tab: a page with back on the left, over the tab that
 * opened it, its tab bar still below. Nothing here is bought or saved; badges mark what was
 * done and give no points.
 */
@Composable
internal fun CollectionPage(ui: UiState, onBack: () -> Unit, modifier: Modifier = Modifier) {
    BackHandler(onBack = onBack)
    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = LocalPageTop.current + TitleBarHeight), horizontalAlignment = Alignment.CenterHorizontally) {
            // iOS pads the page by 20 under its 54-point bar; the bar here is 48, so 26 at the top.
            CollectionBody(ui, Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 20.dp))
        }
        EdgeTitleBar("도감과 배지", leading = { BackButton(onBack) })
    }
}

/** iOS CollectionView's scroll content: the two summaries, the segmented picker, the chosen book and its note. */
@Composable
private fun CollectionBody(ui: UiState, modifier: Modifier) {
    val data = ui.data ?: return
    val stats = rememberWorkStats(ui) ?: return
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Summary("배지", CollectionBook.earned(stats), Milestone.entries.size, Icons.Rounded.WorkspacePremium, Lavender, Modifier.weight(1f).fillMaxHeight())
            Summary("도감", stats.ownedItems, maxOf(1, stats.catalogItems), BooksIcon, Mint, Modifier.weight(1f).fillMaxHeight())
        }
        IosSegmented(BookTabs, tab, { tab = it })
        when (tab) {
            0 -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { CollectionBook.badges(stats).forEach { BadgeRow(it) } }
            1 -> remember(data.owned) { CollectionBook.shelves(data.owned) }.forEach { ItemShelf(it) }
            2 -> TasteBook(remember(data.ledger) { CollectionBook.tastings(data.ledger) })
            else -> HarvestBook(remember(data.ledger) { CollectionBook.harvests(data.ledger) })
        }
        Text("배지는 기록을 기념할 뿐 포인트를 주지 않아요. 근무 시간에는 직접 추가한 기록도 들어가요.", style = FormCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A bright quest-style sticker, like the home screen's weekly card. */
@Composable
private fun Summary(title: String, value: Int, total: Int, icon: ImageVector, color: Color, modifier: Modifier) {
    GameCard(modifier.semantics(mergeDescendants = true) {}, color = color) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, null, Modifier.size(18.dp))
                Text(title, fontFamily = Jua, fontSize = 16.sp, lineHeight = 21.sp)
            }
            Text("$value / $total", fontFamily = Jua, fontSize = 28.sp, lineHeight = 35.sp, maxLines = 1)
            StickerProgress(value.toFloat() / total, fill = WarmInk, track = Color.White)
        }
    }
}

@Composable
private fun BadgeRow(badge: CollectionBook.Badge) {
    val line = LocalSticker.current.line
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    GameCard(Modifier.alpha(if (badge.done) 1f else .92f).semantics(mergeDescendants = true) { stateDescription = badge.state }) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).stickerShape(if (badge.done) Sunflower else MaterialTheme.colorScheme.background, if (badge.done) line else line.copy(alpha = .35f), 24.dp, 0.dp, 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(milestoneIcon(badge.milestone), null, Modifier.size(22.dp), tint = if (badge.done) WarmInk else soft)
            }
            // iOS ends the row with Spacer(minLength: 0) after the usual 14 of spacing, so the bar stops 14 short.
            Column(Modifier.weight(1f).padding(end = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(badge.milestone.title, fontFamily = Jua, fontSize = 16.sp, lineHeight = 21.sp, modifier = Modifier.weight(1f, fill = false))
                    if (badge.done) Icon(Icons.Rounded.Verified, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Text(badge.milestone.detail, style = FormCaption, color = soft)
                if (!badge.done) {
                    StickerProgress(badge.ratio, fill = Peach, height = 9.dp, modifier = Modifier.clearAndSetSemantics {})
                    Text(badge.progress, style = Caption2, color = soft, modifier = Modifier.clearAndSetSemantics {})
                }
            }
        }
    }
}

/** iOS caption2: 11 points. */
private val Caption2 = TextStyle(fontSize = 11.sp, lineHeight = 13.sp)

/** A book's heading: its symbol in the text colour, its name in Jua 18, and the count in Jua 16. */
@Composable
private fun BookHeader(icon: ImageVector, title: String, count: Int, total: Int) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(18.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
        Text("$count / $total", fontFamily = Jua, fontSize = 16.sp, lineHeight = 21.sp,
            color = if (count == total) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * One page of a book: a picture, a name and a line under it. What is not collected yet stays
 * faint, with a small lock. `bold`: the taste and harvest books write the name in bold.
 */
@Composable
private fun BookCell(picture: String, collected: Boolean, title: String, detail: String?, description: String, bold: Boolean) {
    val line = LocalSticker.current.line
    val paper = MaterialTheme.colorScheme.background
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.fillMaxWidth()
            .then(if (collected) Modifier.stickerShape(paper, line, 14.dp, 0.dp, 2.dp) else Modifier.background(paper.copy(alpha = .65f), RoundedCornerShape(14.dp)))
            .clearAndSetSemantics { contentDescription = description }.padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.size(56.dp)) {
            AssetPicture(picture, Modifier.fillMaxSize(), tasted = collected)
            if (!collected) Icon(Icons.Rounded.Lock, null, Modifier.size(11.dp).align(Alignment.TopEnd), tint = soft)
        }
        // One line that shrinks to 70 % before it would be cut, as iOS minimumScaleFactor(0.7).
        BasicText(
            title, Modifier.fillMaxWidth(),
            style = TextStyle(color = if (collected) MaterialTheme.colorScheme.onSurface else soft, fontSize = 11.sp, lineHeight = 1.2.em,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center),
            maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 7.7.sp, maxFontSize = 11.sp, stepSize = .1.sp),
        )
        if (detail != null) Text(detail, style = Caption2, color = soft, textAlign = TextAlign.Center)
    }
}

/** iOS LazyVGrid(.adaptive(minimum:), spacing: 10): as many equal columns as fit, with no upper limit. */
@Composable
private fun <T> BookGrid(items: List<T>, minWidth: Dp, cell: @Composable (T) -> Unit) {
    val spacing = 10.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = ((maxWidth + spacing) / (minWidth + spacing)).toInt().coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            items.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(spacing), verticalAlignment = Alignment.CenterVertically) {
                    row.forEach { item -> Box(Modifier.weight(1f)) { cell(item) } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun ItemShelf(shelf: CollectionBook.Shelf) {
    GameCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BookHeader(slotSymbol(shelf.slot), shelf.slot.label, shelf.owned, shelf.entries.size)
            BookGrid(shelf.entries, minWidth = 76.dp) { entry ->
                val price = entry.item.price.toLong().points()
                BookCell(entry.item.id.replace('.', '_'), entry.owned, if (entry.owned) entry.item.name else price, null,
                    if (entry.owned) "${entry.item.name}, 모음" else "아직 모으지 않은 아이템, $price", bold = false)
            }
        }
    }
}

@Composable
private fun TasteBook(tastings: List<CollectionBook.Tasting>) {
    GameCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BookHeader(Icons.Rounded.BakeryDining, "골목 간식·음료", tastings.count { it.tasted }, tastings.size)
            BookGrid(tastings, minWidth = 96.dp) { tasting ->
                val price = tasting.snack.price.toLong().points()
                BookCell("snack_${tasting.snack.id}", tasting.tasted, tasting.title, tasting.detail(price), tasting.description(price), bold = true)
            }
            Text("상점가 골목의 간식 수레와 자판기에서 포인트로 사 줄 수 있어요. 간식과 음료는 배지·레벨과 상관없어요.", style = FormCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun HarvestBook(harvests: List<CollectionBook.Harvest>) {
    GameCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BookHeader(Icons.Rounded.ShoppingBasket, "텃밭 수확", harvests.count { it.picked }, harvests.size)
            BookGrid(harvests, minWidth = 96.dp) { harvest ->
                BookCell("crop_${harvest.crop.id}", harvest.picked, harvest.title, harvest.detail, harvest.description, bold = true)
            }
            Text("텃밭 농장의 내 텃밭에 씨앗을 심고, 근무 타이머로 일한 만큼 키워서 수확해요. 수확은 배지·레벨과 상관없어요.", style = FormCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
