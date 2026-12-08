package com.minseo.piyakbank.ui

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.RotateLeft
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.minseo.piyakbank.core.*
import com.minseo.piyakbank.platform.PiyakViewModel
import com.minseo.piyakbank.platform.UiState
import com.minseo.piyakbank.scene.PiyakRoomView
import java.time.Instant
import java.time.ZoneId

@Composable
internal fun HomeScreen(
    ui: UiState, viewModel: PiyakViewModel, onShop: () -> Unit, onHistory: () -> Unit = {}, onControlsHeightChanged: (Dp) -> Unit = {},
    /** The height of the feedback banner shown just above the work controls, zero when there is none. */
    feedbackHeight: Dp = 0.dp,
) {
    val data = ui.data ?: return
    val density = LocalDensity.current
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmSession by rememberSaveable { mutableStateOf("") }
    var confirmStage by rememberSaveable { mutableStateOf("") }
    var submittedAt by rememberSaveable { mutableStateOf<Long?>(null) }
    // Above both columns: turning the phone moves the room panel, not what is open over it.
    val visit = rememberSaveable(saver = PlaceVisit.Saver) { PlaceVisit() }
    var collection by rememberSaveable { mutableStateOf(false) }
    val stats = rememberWorkStats(ui) ?: return
    val active = data.active
    val running = active?.segments?.lastOrNull()?.hourlyWage?.let { it > 0 } == true
    ActionCompletion(ui, submittedAt) { confirm = null; submittedAt = null }
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(ui.now).atZone(zone).toLocalDate()
    val completedToday = remember(data.records, today, zone) {
        data.records.sumOf { EarningsCalculator.earnedOn(it.segments, today, ui.now, zone) }
    }
    val activeToday = active?.let { EarningsCalculator.earnedOn(it.segments, today, ui.now, zone) } ?: 0L
    val todayPay = completedToday + activeToday
    val insights = remember(data.records, data.active?.segments, ui.settings.pay, ui.now / 60_000, zone) { PayInsights.of(data, ui.settings.pay, ui.now, zone) }
    // This week's work and the next badge: two cards, or one row of chips while the place is shown tall.
    val quests: @Composable () -> Unit = {
        if (visit.wide) QuestChips(insights, stats, onHistory, onCollection = { collection = true })
        else QuestCards(insights, stats, onHistory, onCollection = { collection = true })
    }
    val payday: (@Composable BoxScope.() -> Unit)? = if (visit.wide) null else Quests.paydayCount(insights)?.let { count ->
        { PaydaySticker(count, Quests.paydayLabel(insights).orEmpty(), onHistory, Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 16.dp)) }
    }
    Column(Modifier.fillMaxSize()) {
        // While a banner is up the scrolling area stops above it: the banner covers no button,
        // and what it would have hidden can still be scrolled into view and pressed.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(bottom = feedbackHeight)) {
            val wide = maxWidth >= 760.dp
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 1080.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    ScreenHeading("삐약이의 하루", today.format(KoreanDate)) { PointBadge(DomainEngine.balance(data)) }
                    if (wide) {
                        Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1.15f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                                Room(ui, animationChanged = { viewModel.updateAnimation(it) }, visit = visit, overlay = payday)
                                GrowthCard(data, stats, onCollection = { collection = true })
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                                EarningsCard(ui, todayPay, running)
                                quests()
                                ShopLink(onShop)
                            }
                        }
                    } else {
                        Room(ui, animationChanged = { viewModel.updateAnimation(it) }, visit = visit, overlay = payday)
                        EarningsCard(ui, todayPay, running)
                        quests()
                        GrowthCard(data, stats, onCollection = { collection = true })
                        ShopLink(onShop)
                    }
                }
            }
        }
        Box(Modifier.onSizeChanged { size -> onControlsHeightChanged(with(density) { size.height.toDp() }) }.background(MaterialTheme.colorScheme.background)) {
            // The buttons' hard shadows fall to the right and below.
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 24.dp, top = 8.dp, bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (active == null) {
                    GameButton(onClick = { confirmSession = ""; confirmStage = ui.timerStage; confirm = "start" }, enabled = !ui.busy, modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().heightIn(min = 56.dp)) {
                        Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text("삐약이와 근무 시작", modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                } else {
                    val rest = if (running) "잠깐 쉬기" else "다시 근무"
                    val pause: @Composable (Modifier) -> Unit = { place ->
                        SoftButton(onClick = { if (running) viewModel.pause(active.id, ui.timerStage) else viewModel.resume(active.id, ui.timerStage) }, enabled = !ui.busy, modifier = place.heightIn(min = 56.dp)) {
                            Icon(if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null)
                            // The label fills what the icon leaves, like the start button's.
                            Spacer(Modifier.width(5.dp)); Text(rest, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                    val finish: @Composable (Modifier) -> Unit = { place ->
                        DarkButton(onClick = { confirmSession = active.id; confirmStage = ui.timerStage; confirm = "finish" }, enabled = !ui.busy, modifier = place.heightIn(min = 56.dp)) {
                            Icon(Icons.Rounded.Check, null); Spacer(Modifier.width(5.dp)); Text("근무 마치기", modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                    // Side by side only while both labels stay on one line: with a large font a
                    // half-width button would cut "근무 마치기" in the middle of a word.
                    val measurer = rememberTextMeasurer()
                    val label = MaterialTheme.typography.titleMedium
                    val widest = remember(rest, label, density) {
                        with(density) { maxOf(measurer.measure(rest, label, maxLines = 1).size.width, measurer.measure("근무 마치기", label, maxLines = 1).size.width).toDp() }
                    }
                    BoxWithConstraints(Modifier.widthIn(max = 740.dp).fillMaxWidth()) {
                        // Icon, gap and the button's own padding, with a little room to spare.
                        if ((maxWidth - 12.dp) / 2 >= widest + 66.dp) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pause(Modifier.weight(1f)); finish(Modifier.weight(1f))
                        } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            pause(Modifier.fillMaxWidth()); finish(Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
    PlaceVisitHost(visit, ui, viewModel)
    if (collection) CollectionSheet(ui, onDismiss = { collection = false })
    if (confirm != null) DensityAwareAlertDialog(
        onDismissRequest = { if (!ui.busy) { confirm = null; submittedAt = null } },
        icon = { Icon(if (confirm == "start") Icons.Rounded.WbSunny else Icons.Rounded.Celebration, null) },
        title = { Text(if (confirm == "start") "오늘도 함께 일해요" else "근무를 마치고 기록할까요?") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (confirm == "start") {
                Text("기본 시급 ${ui.settings.wage.toLong().won()}으로 예상 수익을 기록해요.")
                Text("시급은 설정에서 바꿀 수 있어요. 근무 중에는 잠깐 쉬기를 눌러 휴식을 기록해 주세요.")
            } else Text("근무 기록을 저장하고 꾸미기 포인트를 받아요. 휴식을 제외한 타이머 근무 시간으로 계산해요.")
            InfoText("10분에 100P · 한국 시간 하루 최대 4,800P\n같은 날의 짧은 근무 시간도 합산해요.")
            if (confirmStage != ui.timerStage) ErrorText("다른 화면에서 근무 상태가 변경됐어요. 닫은 뒤 다시 확인해 주세요.")
            ErrorText(ui.error)
        } },
        confirmButton = { GameButton(small = true, onClick = { submittedAt = ui.actionRevision; if (confirm == "start") viewModel.start(confirmStage) else viewModel.finish(confirmSession, confirmStage) }, enabled = !ui.busy && confirmStage == ui.timerStage) { Text(if (confirm == "start") "근무 시작" else "근무 마치기") } },
        dismissButton = { TextButton(onClick = { confirm = null; submittedAt = null }, enabled = !ui.busy) { Text("취소") } },
    )
}

/**
 * The chick's place. On the home screen (`visit`) it is where the chick lives now, with the
 * buttons to move it and to send it to a spot; in a preview it shows the item being tried.
 */
@Composable
internal fun Room(
    ui: UiState,
    modifier: Modifier = Modifier,
    onboarding: Boolean = false,
    previewItemId: String? = null,
    animationChanged: ((Boolean) -> Unit)? = null,
    visit: PlaceVisit? = null,
    /** Drawn over the 3D view, such as the payday sticker in its corner. */
    overlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var room by remember { mutableStateOf<PiyakRoomView?>(null) }
    var activity by remember { mutableStateOf("반가워! 오늘도 함께해") }
    var controls by rememberSaveable { mutableStateOf(false) }
    val data = ui.data
    val worn = remember(data?.owned) {
        data?.owned.orEmpty().filter { it.equipped }.mapNotNull { owned -> Catalog.items.find { it.id == owned.catalogId }?.let { it.slot.name to it.id } }.toMap()
    }
    val working = data?.active?.tracking?.working == true
    val preview = previewItemId?.let(Catalog::find)
    // A place's own prop is tried out where it stands, since it is seen nowhere else.
    val away = preview?.slot?.outdoorPlace?.let(Places::find)
    val home = if (data != null && !onboarding) Places.stored(ui.settings.place, data.ledger) else Places.all[0]
    val place = away ?: if (previewItemId != null && !home.isIndoor) Places.all[0] else home
    val equipped = if (away != null) worn + (preview.slot.name to preview.id) else worn
    val growing = if (previewItemId == null && place.id == Garden.PLACE) data?.let(Garden::planting) else null
    val stage = PiyakRoomView.Stage(
        place = place.id, layouts = ui.settings.layouts,
        onBreak = previewItemId == null && data?.active != null && !working,
        garden = growing?.let { PiyakRoomView.Garden(it.crop.id, it.crop.name, it.stage) },
        wide = away != null || visit?.wide == true,
    )
    DisposableEffect(lifecycleOwner, room) {
        val current = room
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
    // The open sheets act on this scene: the chick walks to a spot, eats, plants, poses.
    DisposableEffect(visit, room) {
        val current = room
        if (visit != null && current != null) visit.view = current
        onDispose { if (visit != null && visit.view === current) visit.view = null }
    }
    // Mint dot paper inside a sticker outline; the 3D view between the two rows is cleared to the same mint.
    Column(modifier.stickerPanel().dotPaper(), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp), tint = WarmInk)
            Text(if (away != null) "${away.title}에 놓아 볼까요?" else if (previewItemId != null) "우리 방에 놓아 볼까요?" else activity, color = WarmInk, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            if (!onboarding && data != null) Text("Lv. ${DomainEngine.level(data)}", color = WarmInk, style = MaterialTheme.typography.labelLarge)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val roomHeight = if (visit?.wide == true) (maxWidth * 1.08f).coerceIn(300.dp, 560.dp) else (maxWidth * 0.77f).coerceIn(230.dp, 380.dp)
            // Keep the spoken description on a Compose parent. AndroidView's native
            // accessibility exclusion otherwise also hides semantics on its modifier.
            Box(Modifier.fillMaxWidth().height(roomHeight).semantics(mergeDescendants = true) {
                contentDescription = if (place.isIndoor) "삐약이와 가구가 있는 3D 방. 아래 버튼으로 놀아 주거나 시점을 바꿀 수 있어요."
                    else "삐약이가 있는 ${place.title}. 아래 버튼으로 놀아 주거나 갈 곳을 고를 수 있어요."
            }) {
                AndroidView(
                    factory = { context -> PiyakRoomView(context).also { view ->
                        view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        view.onInteraction = { activity = "함께 놀아 줘서 고마워!" }
                        view.onActivityChanged = { activity = it }
                        view.backdrop = Mint.toArgb()
                        room = view
                    } },
                    update = { it.configure(equipped, ui.settings.animationEnabled && previewItemId == null, working, if (away != null) null else previewItemId, stage) },
                    modifier = Modifier.matchParentSize(),
                )
            }
            if (overlay != null) Box(Modifier.fillMaxWidth().height(roomHeight)) { overlay() }
        }
        if (!onboarding) {
            if (visit != null && data != null) {
                val waits = harvestWaits(place.id, data)
                FlowRow(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PanelButton(placeIcon(place.id), place.title, "삐약이가 지낼 곳 고르기, 지금 ${place.title}", enabled = !ui.busy) { visit.places = true }
                    PanelButton(Icons.AutoMirrored.Rounded.DirectionsWalk, "갈 곳", if (waits) "삐약이가 갈 곳 고르기, 텃밭을 수확할 수 있어요" else "삐약이가 갈 곳 고르기", dot = waits) { visit.spots = true }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(onClick = { controls = !controls }) { Icon(Icons.AutoMirrored.Rounded.RotateRight, "방 시점 조절", tint = WarmInk) }
                if (animationChanged != null) IconButton(onClick = { animationChanged(!ui.settings.animationEnabled) }, enabled = !ui.busy) {
                    Icon(if (ui.settings.animationEnabled) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (ui.settings.animationEnabled) "삐약이 움직임 멈추기" else "삐약이 움직임 재생", tint = WarmInk)
                }
                GameButton(onClick = { room?.playInteraction() }, color = Color.White, small = true) {
                    Icon(Icons.Rounded.TouchApp, null, Modifier.size(19.dp)); Spacer(Modifier.width(5.dp)); Text("놀아주기")
                }
            }
            if (controls) FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton(onClick = { room?.rotateBy(-15f) }) { Icon(Icons.AutoMirrored.Rounded.RotateLeft, "왼쪽으로 회전", tint = WarmInk) }
                IconButton(onClick = { room?.rotateBy(15f) }) { Icon(Icons.AutoMirrored.Rounded.RotateRight, "오른쪽으로 회전", tint = WarmInk) }
                IconButton(onClick = { room?.zoomBy(1.15f) }) { Icon(Icons.Rounded.ZoomIn, "방 확대", tint = WarmInk) }
                IconButton(onClick = { room?.zoomBy(0.87f) }) { Icon(Icons.Rounded.ZoomOut, "방 축소", tint = WarmInk) }
                IconButton(onClick = { room?.resetCamera() }) { Icon(Icons.Rounded.CenterFocusStrong, "기본 시점으로", tint = WarmInk) }
                if (visit != null) IconButton(onClick = { visit.wide = !visit.wide }) {
                    Icon(if (visit.wide) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull, if (visit.wide) "${place.title} 작게 보기" else "${place.title} 크게 보기", tint = WarmInk)
                }
            }
        }
        Text(if (previewItemId != null) "미리보기는 구매하거나 장착하기 전까지 저장되지 않아요"
            else if (visit != null && place.isOutdoor) "삐약이를 톡 누르거나 ‘갈 곳’에서 할 일을 골라 보세요"
            else "삐약이를 톡 누르거나 방을 돌려 보세요", color = WarmInk.copy(alpha = .75f), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp))
    }
}

/** A button on the room panel: where the chick lives, where it can go. `dot`: something waits there. */
@Composable
private fun PanelButton(icon: ImageVector, title: String, description: String, enabled: Boolean = true, dot: Boolean = false, onClick: () -> Unit) {
    GameButton(onClick = onClick, enabled = enabled, color = Color.White, small = true, modifier = Modifier.semantics { contentDescription = description }) {
        Box(contentAlignment = Alignment.TopEnd) {
            Icon(icon, null, Modifier.size(19.dp))
            if (dot) Box(Modifier.size(8.dp).background(Color(0xFFD64545), CircleShape))
        }
        Spacer(Modifier.width(6.dp))
        Text(title, modifier = Modifier.clearAndSetSemantics {})
    }
}

/** The two quests side by side; one under the other when a large font leaves a half-width card too little room. */
@Composable
private fun QuestCards(insights: PayInsights, stats: WorkStats, onHistory: () -> Unit, onCollection: () -> Unit) {
    val week = remember(insights) { Quests.week(insights) }
    val badge = remember(stats) { Quests.badge(stats) }
    val surface = MaterialTheme.colorScheme.surface
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 300.dp && LocalDensity.current.fontScale <= 1.3f) Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuestCard(week, Lavender, WarmInk, Modifier.weight(1f).fillMaxHeight(), onHistory)
            QuestCard(badge, surface, Peach, Modifier.weight(1f).fillMaxHeight(), onCollection)
        } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            QuestCard(week, Lavender, WarmInk, Modifier.fillMaxWidth(), onHistory)
            QuestCard(badge, surface, Peach, Modifier.fillMaxWidth(), onCollection)
        }
    }
}

@Composable
private fun QuestCard(card: Quests.Card, color: Color, bar: Color, modifier: Modifier, onClick: () -> Unit) {
    StickerBox(modifier, color = color, inner = Modifier.clickable(onClickLabel = card.action, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = card.description }) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // The value drops under the title when the two no longer share a line.
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(card.title, style = MaterialTheme.typography.titleSmall)
                Text(card.value, style = MaterialTheme.typography.labelMedium)
            }
            StickerProgress(card.ratio, fill = bar, height = 10.dp)
            Text(card.detail, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
        }
    }
}

/** The same facts as one row of small stickers, for the tall view. */
@Composable
private fun QuestChips(insights: PayInsights, stats: WorkStats, onHistory: () -> Unit, onCollection: () -> Unit) {
    val chips = remember(insights, stats) { Quests.chips(insights, stats) }
    val surface = MaterialTheme.colorScheme.surface
    // Room for the hard shadows of the last chip and of the row.
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 4.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        chips.forEach { chip ->
            GameButton(onClick = if (chip.kind == Quests.Kind.BADGE) onCollection else onHistory, small = true,
                color = when (chip.kind) { Quests.Kind.WEEK -> Lavender; Quests.Kind.BADGE -> surface; Quests.Kind.PAYDAY -> Peach }) { Text(chip.text) }
        }
    }
}

/** The payday as a tilted peach sticker in the corner of the place. */
@Composable
private fun PaydaySticker(count: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    GameButton(onClick, modifier.rotate(-4f).semantics { contentDescription = label }, color = Peach, small = true,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("월급날", style = MaterialTheme.typography.labelSmall, modifier = Modifier.clearAndSetSemantics {})
            Text(count, style = MaterialTheme.typography.titleMedium, modifier = Modifier.clearAndSetSemantics {})
        }
    }
}

@Composable
private fun EarningsCard(ui: UiState, amount: Long, working: Boolean) {
    val data = ui.data ?: return
    val active = data.active
    val rewardZone = ZoneId.of("Asia/Seoul")
    val today = Instant.ofEpochMilli(ui.now).atZone(rewardZone).toLocalDate()
    val points = remember(data.receipts, today) { RewardPolicy.daily(data.receipts.flatMap { it.intervals }).find { it.day == today }?.points ?: 0L }
    GameCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("오늘의 예상 수익", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (active != null) Text(if (working) "● 근무 중" else "Ⅱ 쉬는 중", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        }
        Text(amount.won(), style = MaterialTheme.typography.displaySmall)
        if (active != null) {
            Text("유급 ${paidTime(active.segments, ui.now)}", style = MaterialTheme.typography.bodyMedium)
            Text("이번 근무 ${EarningsCalculator.total(active.segments, ui.now).won()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (EarningsCalculator.workingMillis(active.segments, ui.now) > 12 * 3_600_000L) InfoText("근무를 마쳤나요? 한 타이머의 보상은 누적 유급 24시간까지만 계산돼요. 예상 수익은 계속 기록돼요.")
        }
        Text("세전 단순 추정치 · 실제 급여와 다를 수 있어요", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text("오늘 근무로 받은 꾸미기 포인트", style = MaterialTheme.typography.bodySmall)
        Text("${points.points()} / 4,800 P", style = MaterialTheme.typography.titleMedium)
        InfoText("시급과 무관하게 타이머 10분에 100P\n근무를 마치면 적립돼요. 한도는 근무한 날의 한국 시간 00시 기준이에요.")
    }
}

@Composable
private fun GrowthCard(data: AppState, stats: WorkStats, onCollection: () -> Unit) {
    val earned = data.ledger.filter { it.kind == PointKind.ACCRUAL }.sumOf { it.amount }
    val level = DomainEngine.level(data)
    GameCard(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.EmojiEvents, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Column {
                Text("함께 자라는 삐약이", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text("Lv. $level · 함께 모은 ${earned.points()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
        StickerProgress((earned % 4800).toFloat() / 4800f)
        Text("다음 레벨까지 ${(4800 - earned % 4800).points()} · 아이템을 사도 레벨은 유지돼요", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        // The next badge to work for, and the way into the books.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(CollectionBook.nextLine(stats), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.weight(1f))
            CollectionButton("도감", onCollection)
        }
    }
}

/** The small white button that opens 도감과 배지. */
@Composable
internal fun CollectionButton(title: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    GameButton(onClick, modifier.semantics { contentDescription = "도감과 배지 열기" }, color = Color.White, small = true) {
        Icon(Icons.AutoMirrored.Rounded.MenuBook, null, Modifier.size(19.dp)); Spacer(Modifier.width(6.dp))
        Text(title, modifier = Modifier.clearAndSetSemantics {})
    }
}

@Composable
private fun ShopLink(onClick: () -> Unit) {
    GameButton(onClick, modifier = Modifier.fillMaxWidth(), color = Mint, contentPadding = PaddingValues(18.dp)) {
        Icon(Icons.Rounded.Redeem, null, Modifier.size(32.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("작은 방, 커다란 취향", style = MaterialTheme.typography.titleMedium)
            Text("모은 포인트로 우리 방을 꾸며요", style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Rounded.ChevronRight, null)
    }
}
