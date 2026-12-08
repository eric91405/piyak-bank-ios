package com.minseo.piyakbank.ui

import android.view.View
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateLeft
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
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
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.ui.unit.DpOffset
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * 삐약이 tab, laid out as on iPhone (B-3): the place fills the top of a phone screen with the
 * level, payday and points on it like stickers, the yellow work card sits half on it, and the
 * quests, today's points, the growth note and the way to the shop follow. A tablet shows the
 * place and the cards side by side.
 */
@Composable
internal fun HomeScreen(
    ui: UiState, viewModel: PiyakViewModel, onShop: () -> Unit, onHistory: () -> Unit = {}, onControlsHeightChanged: (Dp) -> Unit = {},
    /** The height of the feedback banner shown just above the work controls, zero when there is none. */
    feedbackHeight: Dp = 0.dp,
    /** The status bar's height when the place runs up under it, zero when the screen already starts below it. */
    topInset: Dp = 0.dp,
) {
    val data = ui.data ?: return
    val density = LocalDensity.current
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmSession by rememberSaveable { mutableStateOf("") }
    var confirmStage by rememberSaveable { mutableStateOf("") }
    var submittedAt by rememberSaveable { mutableStateOf<Long?>(null) }
    // The shift whose finish was sent, and the balance before it: the 오늘도 수고했어요! alert tells the difference.
    var finishing by rememberSaveable { mutableStateOf<String?>(null) }
    var balanceBefore by rememberSaveable { mutableLongStateOf(0L) }
    var reward by rememberSaveable { mutableStateOf<String?>(null) }
    val haptic = rememberHaptic()
    // Above both layouts: turning the phone moves the place, not what is open over it.
    val visit = rememberSaveable(saver = PlaceVisit.Saver) { PlaceVisit() }
    var collection by rememberSaveable { mutableStateOf(false) }
    val stats = rememberWorkStats(ui) ?: return
    val active = data.active
    val running = active?.segments?.lastOrNull()?.hourlyWage?.let { it > 0 } == true
    ActionCompletion(ui, submittedAt) {
        confirm = null; submittedAt = null
        val finished = finishing
        finishing = null
        if (finished != null && data.records.any { it.id == finished }) {
            reward = rewardMessage(data, finished, balanceBefore, ui.now)
            haptic(HapticFeedbackType.Confirm)
        }
    }
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(ui.now).atZone(zone).toLocalDate()
    val completedToday = remember(data.records, today, zone) {
        data.records.sumOf { EarningsCalculator.earnedOn(it.segments, today, ui.now, zone) }
    }
    val activeToday = active?.let { EarningsCalculator.earnedOn(it.segments, today, ui.now, zone) } ?: 0L
    val todayPay = completedToday + activeToday
    val insights = remember(data.records, data.active?.segments, ui.settings.pay, ui.now / 60_000, zone) { PayInsights.of(data, ui.settings.pay, ui.now, zone) }
    // The points cap counts Korean days.
    val rewardDay = Instant.ofEpochMilli(ui.now).atZone(RewardPolicy.zone).toLocalDate()
    val todayPoints = remember(data.receipts, rewardDay) { RewardPolicy.daily(data.receipts.flatMap { it.intervals }).find { it.day == rewardDay }?.points ?: 0L }
    val earned = remember(data.ledger) { data.ledger.filter { it.kind == PointKind.ACCRUAL }.sumOf { it.amount } }
    val expanded = visit.wide
    // How far the work card sits on the place.
    val overlap = if (expanded) 44.dp else 50.dp
    val scroll = rememberScrollState()
    // Where the work card's bottom edge is on screen: above it the status bar lies on the light place or the yellow card.
    var cardBottom by remember { mutableFloatStateOf(Float.POSITIVE_INFINITY) }
    // As on iPhone the page does not bounce or stretch past its ends.
    CompositionLocalProvider(LocalOverscrollFactory provides null) {
    // Covered by 도감과 배지, Home is not read out by TalkBack.
    BoxWithConstraints(Modifier.fillMaxSize().then(if (collection) Modifier.clearAndSetSemantics { } else Modifier)) {
        val twoColumns = maxWidth >= 760.dp
        // This week's work and the next badge: two cards, or one row of chips while a phone shows the place tall.
        val quests: @Composable () -> Unit = {
            if (expanded && !twoColumns) QuestChips(insights, stats, onHistory, onCollection = { collection = true })
            else QuestCards(insights, stats, onHistory, onCollection = { collection = true })
        }
        val target = if (twoColumns) (if (expanded) 600.dp else 420.dp) else phonePanelHeight(maxHeight, topInset, expanded, overlap)
        // iOS: .spring(response: 0.42, dampingFraction: 0.86) on the whole panel, none with reduced motion.
        val panelHeight by animateDpAsState(target, if (ui.settings.animationEnabled) spring(dampingRatio = .86f, stiffness = 224f) else snap(), label = "panel")
        val side = minOf(360.dp, (maxWidth - 62.dp) * .45f)
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = feedbackHeight)) {
                if (twoColumns) {
                    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = topInset).padding(horizontal = 20.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(Modifier.widthIn(max = 1080.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                            ScreenHeading("삐약이의 하루", today.format(KoreanDate)) { PointBadge(DomainEngine.balance(data)) }
                            Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.Top) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                                    ScenePanel(ui, data, visit, panelHeight, 0.dp, overlap, framed = true, insights, onHistory)
                                    GrowthCard(earned, stats, onCollection = { collection = true })
                                }
                                Column(Modifier.width(side), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                                    WorkCard(ui, running, todayPay, todayPoints, compact = false)
                                    quests()
                                    TodayPointsCard(ui, todayPoints)
                                    ShopLink(onShop)
                                }
                            }
                        }
                    }
                } else {
                    // iOS colours the status bar for what is under it: dark over the place and the yellow work card, the page's
                    // own colour once the card has scrolled up past it. Android keeps one colour per window, so Home sets it here.
                    if (topInset > 0.dp) {
                        val half = with(density) { topInset.toPx() } / 2f
                        val overLight by remember(half) { derivedStateOf { cardBottom > half } }
                        StatusBarIcons(dark = (overLight && !collection) || !darkPage())
                    }
                    Column(Modifier.fillMaxSize().verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(Modifier.widthIn(max = 640.dp)) {
                            ScenePanel(ui, data, visit, panelHeight, topInset, overlap, framed = false, insights, onHistory)
                            // The work card is a sticker half on the place.
                            WorkCard(ui, running, todayPay, todayPoints, compact = expanded,
                                Modifier.padding(horizontal = 20.dp).pullUp(overlap).onGloballyPositioned { cardBottom = it.boundsInWindow().bottom })
                            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = if (expanded) 12.dp else 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                                quests()
                                TodayPointsCard(ui, todayPoints)
                                GrowthCard(earned, stats, onCollection = { collection = true })
                                ShopLink(onShop)
                            }
                        }
                    }
                }
            }
            // iOS: the two buttons side by side, 20 in from each side, 10 above and 8 below, at most 640 wide.
            Box(Modifier.fillMaxWidth().onSizeChanged { size -> onControlsHeightChanged(with(density) { size.height.toDp() }) }
                .background(MaterialTheme.colorScheme.background).padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 8.dp), contentAlignment = Alignment.TopCenter) {
                if (active == null) Row(Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                    GameButton(onClick = { confirmSession = ""; confirmStage = ui.timerStage; confirm = "start" }, enabled = !ui.busy, modifier = Modifier.weight(1f)) {
                        ControlLabel(Icons.Rounded.PlayArrow, "삐약이와 근무 시작")
                    }
                } else {
                    val rest = if (running) "잠깐 쉬기" else "계속 일하기"
                    // White while it pauses, yellow once it is the way back to work.
                    val pause: @Composable (Modifier) -> Unit = { place ->
                        GameButton(onClick = { if (running) viewModel.pause(active.id, ui.timerStage) else viewModel.resume(active.id, ui.timerStage) }, enabled = !ui.busy,
                            modifier = place, color = if (running) Color.White else Sunflower) {
                            ControlLabel(if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, rest)
                        }
                    }
                    val finish: @Composable (Modifier) -> Unit = { place ->
                        DarkButton(onClick = { confirmSession = active.id; confirmStage = ui.timerStage; confirm = "finish" }, enabled = !ui.busy, modifier = place) {
                            ControlLabel(Icons.Rounded.Check, "근무 마치기")
                        }
                    }
                    // Side by side as on iPhone; stacked only when a large font would split a label mid-word.
                    val measurer = rememberTextMeasurer()
                    val widest = remember(rest, density) {
                        with(density) { maxOf(measurer.measure(rest, ButtonText, maxLines = 1).size.width, measurer.measure("근무 마치기", ButtonText, maxLines = 1).size.width).toDp() }
                    }
                    BoxWithConstraints(Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                        // The icon, its gap and the button's own padding and edge.
                        if ((maxWidth - 12.dp) / 2 >= widest + 62.dp) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pause(Modifier.weight(1f)); finish(Modifier.weight(1f))
                        } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            pause(Modifier.fillMaxWidth()); finish(Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
        // iOS attaches this dialog to the whole screen, so it sits along the bottom over the buttons.
        if (confirm == "finish") IosConfirm(
            "근무를 마치고 기록할까요?",
            "휴식을 뺀 근무 6초당 1P (10분에 100P)를 같은 날끼리 합산해요. 한국 시간의 근무 날짜별로 최대 4,800P를 받아요. 시급은 포인트에 영향을 주지 않아요.",
            listOf(IosAction("근무 마치기", enabled = !ui.busy && confirmStage == ui.timerStage) {
                submittedAt = ui.actionRevision; finishing = confirmSession; balanceBefore = DomainEngine.balance(data)
                viewModel.finish(confirmSession, confirmStage)
            }),
            onDismiss = { confirm = null },
        )
    }
    // 도감과 배지 is pushed over Home as on iPhone: it slides in from the right and the tab bar stays.
    // Home stays put underneath, so the place is not rebuilt on the way back.
    val push by animateFloatAsState(if (collection) 1f else 0f, tween(350, easing = FastOutSlowInEasing), label = "collection")
    if (collection || push > 0f) Box(
        Modifier.fillMaxSize().graphicsLayer { translationX = size.width * (1f - push) }
            // Taps on its empty parts must not reach Home underneath.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
            .background(MaterialTheme.colorScheme.background).padding(top = topInset)
    ) { CollectionPage(ui, onBack = { collection = false }) }
    }
    PlaceVisitHost(visit, ui, viewModel)
    if (confirm == "start") StartSheet(ui, stale = confirmStage != ui.timerStage, onCancel = { if (!ui.busy) { confirm = null; submittedAt = null } }) { wage ->
        submittedAt = ui.actionRevision
        viewModel.start(confirmStage, wage)
    }
    reward?.let { message -> IosAlert("오늘도 수고했어요!", message, listOf(IosAction("삐약이와 계속하기", bold = true) {}), onDismiss = { reward = null }) }
}

/** A work button's label as iOS's Label: the icon and the words together in the middle. */
@Composable
private fun RowScope.ControlLabel(icon: ImageVector, text: String) {
    Icon(icon, null, Modifier.size(20.dp))
    Spacer(Modifier.width(8.dp))
    Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** What iOS's 오늘도 수고했어요! alert says after a shift is saved (SessionController.StopReward.message). */
private fun rewardMessage(data: AppState, session: String, before: Long, now: Long): String {
    val accruals = data.ledger.filter { it.kind == PointKind.ACCRUAL && it.relatedId == session }.sortedBy { it.createdMillis }
    val points = accruals.sumOf { it.amount }
    val lines = mutableListOf(if (points > 0) "근무를 저장하고 총 ${points.points()}를 적립했어요." else "근무를 저장했어요. 이번에 추가된 포인트는 없어요.")
    lines += "보유 포인트: ${before.points()} → ${DomainEngine.balance(data).points()}"
    val today = Instant.ofEpochMilli(now).atZone(RewardPolicy.zone).toLocalDate()
    val days = accruals.map { Instant.ofEpochMilli(it.createdMillis).atZone(RewardPolicy.zone).toLocalDate() to it.amount }
    if (days.size > 1 || days.firstOrNull()?.let { it.first != today } == true) {
        lines += "근무한 날짜별 적립 (한국 시간)"
        days.forEach { (day, amount) -> lines += "${day.monthValue}월 ${day.dayOfMonth}일: ${amount.points()}" }
    }
    lines += "휴식을 뺀 근무 6초당 1P를 같은 날끼리 합산해요. 날짜별 한도는 ${RewardPolicy.dailyPointLimit.points()}예요."
    return lines.joinToString("\n")
}

/** iOS WageEntrySheet: 출근 준비, the wage for this shift, the notes and 근무 시작. */
@Composable
private fun StartSheet(ui: UiState, stale: Boolean, onCancel: () -> Unit, onStart: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf(ui.settings.wage.toString()) }
    val wage = text.toIntOrNull()
    val valid = wage != null && wage in 1..EarningsCalculator.maximumWage
    val ink = MaterialTheme.colorScheme.onSurface
    IosSheet("출근 준비", onDismiss = onCancel, leading = SheetAction("취소", onClick = onCancel), half = true, dismissible = !ui.busy) {
        FormSection("오늘의 시급", footer = "1~1,000,000원. 입력한 시급은 다음 근무에도 기억해요. 휴식은 무급으로 계산해요.", lead = true) {
            FormRow {
                val style = TextStyle(fontFamily = Jua, fontSize = 28.sp, lineHeight = 34.sp, color = ink)
                BasicTextField(
                    text, { text = it.filter(Char::isDigit).take(7) }, singleLine = true, textStyle = style,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    cursorBrush = SolidColor(accent()),
                    modifier = Modifier.weight(1f).semantics { contentDescription = "시급, 원" },
                    decorationBox = { field -> Box { if (text.isEmpty()) Text("시급", style = style.copy(color = iosSecondary().copy(alpha = .5f))); field() } },
                )
                Text("원 / 시간", style = FormBody, color = iosSecondary())
            }
        }
        FormSection {
            Text("시급은 예상 수익에만 반영돼요. 꾸미기 포인트는 휴식을 뺀 타이머 10분에 100P, 하루 최대 4,800P예요. 현금으로 바꿀 수 없어요.",
                style = FormFootnote, color = iosSecondary(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp))
            FormDivider()
            Text("예상 수익에는 세금·수당·사업장별 정산 규칙이 반영되지 않아요.",
                style = FormFootnote, color = iosSecondary(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp))
            FormDivider()
            Box(Modifier.padding(horizontal = 16.dp, vertical = 11.dp)) {
                GameButton(onClick = { wage?.let(onStart) }, enabled = valid && !ui.busy && !stale, modifier = Modifier.fillMaxWidth()) { Text("근무 시작") }
            }
        }
        // The shift changed in another window while this was open: starting now would act on a state the person did not see.
        if (stale) Text("다른 화면에서 근무 상태가 변경됐어요. 닫은 뒤 다시 확인해 주세요.", style = FormFootnote, color = iosRed(), modifier = Modifier.padding(16.dp))
    }
}

/** The place's height on a phone: every side button fits under the sticker row and above the work card. */
private fun phonePanelHeight(full: Dp, top: Dp, expanded: Boolean, overlap: Dp): Dp {
    val buttons = top + 70.dp + 44.dp * 3 + 10.dp * 2 + 16.dp + overlap
    return when {
        full < 480.dp -> maxOf(buttons, full * if (expanded) .92f else .7f)
        expanded -> maxOf(500.dp, buttons, full * .7f)
        else -> maxOf(buttons, full * .56f)
    }
}

/** Lays this out [by] higher, over the end of what comes before it, and takes that much less room. */
/** Dark or light status bar icons while this is on screen; leaving, the page's own again. */
@Composable
private fun StatusBarIcons(dark: Boolean) {
    val view = LocalView.current
    val page = !darkPage()
    if (view.isInEditMode) return
    DisposableEffect(view, dark, page) {
        val window = view.context.activity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = dark
        onDispose { controller?.isAppearanceLightStatusBars = page }
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

private fun Modifier.pullUp(by: Dp) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val up = by.roundToPx()
    layout(placeable.width, (placeable.height - up).coerceAtLeast(0)) { placeable.place(0, -up) }
}

/** The colour around an outdoor place, the same as on iPhone. */
private fun placeBackdrop(id: String): Color = when (id) {
    "street" -> Color(0xFFC4E4FF)
    "farm" -> Color(0xFFBFE6A8)
    "roof" -> Color(0xFFF8CBBE)
    "camp" -> Color(0xFFA98FD0)
    else -> Mint
}

/**
 * The chick's place on the home screen with the stickers on it: level, payday and points, what
 * the chick is doing, and the round buttons to show it taller, to move it and to send it to a
 * spot. On a phone it runs to the screen's edges with its bottom corners rounded (`framed` off);
 * on a tablet it is a framed panel.
 */
@Composable
private fun ScenePanel(
    ui: UiState, data: AppState, visit: PlaceVisit, height: Dp, top: Dp, overlap: Dp, framed: Boolean,
    insights: PayInsights, onHistory: () -> Unit,
) {
    var room by remember { mutableStateOf<PiyakRoomView?>(null) }
    var activity by remember { mutableStateOf("반가워! 오늘도 함께해") }
    val place = Places.stored(ui.settings.place, data.ledger)
    val worn = rememberWorn(data)
    val working = data.active?.tracking?.working == true
    val onBreak = data.active != null && !working
    val expanded = visit.wide
    val growing = if (place.id == Garden.PLACE) Garden.planting(data) else null
    val stage = PiyakRoomView.Stage(
        place = place.id, layouts = ui.settings.layouts, onBreak = onBreak,
        garden = growing?.let { PiyakRoomView.Garden(it.crop.id, it.crop.name, it.stage) }, wide = expanded, home = true,
    )
    // The open sheets act on this scene: the chick walks to a spot, eats, plants, poses.
    DisposableEffect(visit, room) {
        val current = room
        if (current != null) visit.view = current
        onDispose { if (visit.view === current) visit.view = null }
    }
    val earned = data.ledger.filter { it.kind == PointKind.ACCRUAL }.sumOf { it.amount }
    val within = earned.mod(RewardPolicy.pointsPerLevel)
    val radius = if (framed) 32.dp else 36.dp
    val shape = if (framed) RoundedCornerShape(radius) else RoundedCornerShape(bottomStart = radius, bottomEnd = radius)
    val line = LocalSticker.current.line
    // The 3D view is a SurfaceView, which Compose's clip does not round: it keeps clear of the
    // rounded corners, and the paper around it draws them. On a phone the work card covers the strip.
    val sceneTop = when {
        framed -> 56.dp
        expanded && place.isIndoor -> top + 56.dp
        else -> 0.dp
    }
    // On a phone the scene runs to the panel's bottom as on iPhone; the page colour painted over the two
    // bottom corners rounds it, since a SurfaceView is not clipped.
    val sceneBottom = if (framed) radius else 0.dp
    val page = MaterialTheme.colorScheme.background
    val haptic = rememberHaptic()
    Box(
        Modifier.fillMaxWidth().height(height).panelEdge(line, page, framed, radius).clip(shape)
            .then(if (place.isIndoor) Modifier.dotPaper() else Modifier.background(placeBackdrop(place.id)))
    ) {
        RoomScene(
            ui, worn, stage, preview = null, animated = ui.settings.animationEnabled, working = working,
            dotsAt = if (place.isIndoor) DpOffset(0.dp, sceneTop) else null,
            // Keep the spoken description and the actions on a Compose parent: AndroidView's own
            // accessibility exclusion would also hide semantics on its modifier.
            modifier = Modifier.fillMaxWidth().padding(top = sceneTop).height((height - sceneTop - sceneBottom).coerceAtLeast(0.dp))
                .semantics(mergeDescendants = true) {
                    contentDescription = sceneDescription(place, worn)
                    // As on iOS the room on the home screen only plays with a tap; it does not turn or zoom.
                    onClick(label = "삐약이와 놀기") { room?.playInteraction(); true }
                },
            // iOS gives a selection tap and leaves the bubble to what the scene says.
            onView = { room = it }, onActivity = { activity = it }, onInteraction = { haptic(HapticFeedbackType.SegmentTick) },
        )
        // The camera's flash covers the place, under the stickers, as on iPhone.
        PhotoFlash(visit, Modifier.matchParentSize())
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = top + 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val count = if (expanded) null else Quests.paydayCount(insights)
            HudRow(
                level = { LevelBadge(DomainEngine.level(data), RewardPolicy.pointsPerLevel - within, within.toFloat() / RewardPolicy.pointsPerLevel) },
                payday = count?.let { { PaydaySticker(it, Quests.paydayLabel(insights).orEmpty(), onHistory) } },
                points = { PointBadge(DomainEngine.balance(data)) },
            )
            ActivityBubble(activity, onBreak, Modifier.padding(end = 70.dp))
        }
        Column(Modifier.align(Alignment.TopEnd).padding(end = 14.dp, top = top + 70.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // iOS arrow.up.left.and.arrow.down.right: Material's arrows point the other diagonal, so they are mirrored.
            RoundButton(if (expanded) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                if (expanded) "${place.title} 작게 보기" else "${place.title} 크게 보기", mirrored = true) { visit.wide = !visit.wide }
            RoundButton(placeIcon(place.id), "삐약이가 지낼 곳 고르기, 지금 ${place.title}") { visit.places = true }
            val waits = harvestWaits(place.id, data)
            // iOS shows 갈 곳 as a popover beside this button, its arrow pointing at it.
            Box {
                RoundButton(Icons.Rounded.PinDrop, if (waits) "삐약이가 갈 곳 고르기, 텃밭을 수확할 수 있어요" else "삐약이가 갈 곳 고르기",
                    color = if (waits) Sunflower else Peach, dot = waits, hint = "고른 곳으로 삐약이가 걸어가면, 그곳에서 사고 꾸밀 수 있어요") { visit.spots = true }
                SpotPopover(visit, ui)
            }
        }
    }
}

/**
 * The ink edge of the place: all round a framed panel, along the bottom and its corners when it
 * runs to the screen's edges. There the page colour also fills outside the two bottom corners,
 * over the 3D view, which a rounded clip does not cut.
 */
private fun Modifier.panelEdge(line: Color, page: Color, framed: Boolean, radius: Dp) = drawWithContent {
    drawContent()
    val w = 2.5.dp.toPx(); val r = radius.toPx(); val half = w / 2
    if (framed) {
        drawRoundRect(line, topLeft = Offset(half, half), size = Size(size.width - w, size.height - w), cornerRadius = CornerRadius(r - half), style = Stroke(w))
    } else {
        val bottom = size.height
        val corners = Path().apply {
            moveTo(0f, bottom - r)
            arcTo(Rect(Offset(r, bottom - r), r), 180f, -90f, false)
            lineTo(0f, bottom); close()
            moveTo(size.width, bottom - r)
            arcTo(Rect(Offset(size.width - r, bottom - r), r), 0f, 90f, false)
            lineTo(size.width, bottom); close()
        }
        drawPath(corners, page)
        val edge = Path().apply {
            moveTo(half, bottom - r)
            arcTo(Rect(Offset(r, bottom - r), r - half), 180f, -90f, false)
            lineTo(size.width - r, bottom - half)
            arcTo(Rect(Offset(size.width - r, bottom - r), r - half), 90f, -90f, false)
        }
        drawPath(edge, line, style = Stroke(w))
    }
}

/** What VoiceOver says for the scene on iPhone (CharacterComposite.accessibilityDescription). */
private fun sceneDescription(place: Place, worn: Map<String, String>): String {
    val names = DecorSlot.entries.filter { it.outdoorPlace == null || it.outdoorPlace == place.id }
        .mapNotNull { slot -> worn[slot.name]?.let(Catalog::find)?.name }
    val wearing = if (names.isEmpty()) "기본 차림이에요" else "${names.joinToString(", ")}을 착용했어요"
    return when {
        !place.isIndoor -> "${place.title}의 삐약이. $wearing"
        place.id != Places.all[0].id -> "삐약이의 ${place.title}. $wearing"
        else -> "삐약이의 방. $wearing"
    }
}

/** The level on the left and the points on the right; the payday sticker goes beside the points while there is room for it. */
@Composable
private fun HudRow(level: @Composable () -> Unit, payday: (@Composable () -> Unit)?, points: @Composable () -> Unit) {
    Layout(contents = listOf(level, payday ?: {}, points), modifier = Modifier.fillMaxWidth()) { (levels, paydays, pointss), constraints ->
        val gap = 10.dp.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val p = pointss.first().measure(loose)
        val l = levels.first().measure(loose.copy(maxWidth = (constraints.maxWidth - p.width - gap).coerceAtLeast(0)))
        val d = paydays.firstOrNull()?.measure(loose)?.takeIf { it.width <= constraints.maxWidth - p.width - l.width - 2 * gap }
        val height = maxOf(l.height, p.height, d?.height ?: 0)
        layout(constraints.maxWidth, height) {
            l.place(0, (height - l.height) / 2)
            p.place(constraints.maxWidth - p.width, (height - p.height) / 2)
            d?.place(constraints.maxWidth - p.width - gap - d.width, (height - d.height) / 2)
        }
    }
}

/** The white level pill: the level in a yellow coin, then the points to the next one. */
@Composable
private fun LevelBadge(level: Int, toNext: Long, progress: Float) {
    val line = LocalSticker.current.line
    OnSticker(Color.White) {
        Row(
            Modifier.sticker(Color.White, radius = 999.dp, depth = 3.dp).heightIn(min = 44.dp).padding(start = 4.dp, end = 12.dp)
                .clearAndSetSemantics { contentDescription = "레벨 $level, 다음 레벨까지 ${toNext.points()}" },
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.size(34.dp).stickerShape(Sunflower, line, 17.dp, 0.dp, 2.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("Lv.", fontFamily = Jua, fontSize = 9.sp, lineHeight = 9.sp, color = WarmInk, maxLines = 1)
                Text("$level", fontFamily = Jua, fontSize = 15.sp, lineHeight = 15.sp, color = WarmInk, maxLines = 1)
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("다음 레벨까지 ${toNext.commas()}P", fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = WarmInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                StickerProgress(progress, Modifier.width(116.dp), height = 9.dp, track = Color.White)
            }
        }
    }
}

/** What the chick is doing, in a white speech bubble. */
@Composable
private fun ActivityBubble(text: String, resting: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomEnd = 14.dp, bottomStart = 4.dp)
    Row(
        modifier.background(Color.White, shape).border(2.dp, LocalSticker.current.line, shape).padding(horizontal = 12.dp, vertical = 8.dp)
            .clearAndSetSemantics { contentDescription = "삐약이 지금: $text" },
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (resting) Icons.Rounded.Bedtime else Icons.Rounded.AutoAwesome, null, Modifier.size(17.dp), tint = WarmInk)
        Text(text, style = MaterialTheme.typography.labelLarge, color = WarmInk)
    }
}

/** A round sticker button on the place: a plain button on iOS, so it does not sink. `dot`: something waits there. */
@Composable
private fun RoundButton(icon: ImageVector, label: String, color: Color = Color.White, dot: Boolean = false, mirrored: Boolean = false, hint: String? = null, onClick: () -> Unit) {
    Box {
        Box(
            Modifier.size(44.dp).sticker(color, radius = 22.dp, depth = 2.dp).clip(CircleShape)
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = hint, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(18.dp).graphicsLayer { if (mirrored) scaleX = -1f }, tint = WarmInk)
        }
        if (dot) Box(Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp).size(12.dp).background(MaterialTheme.colorScheme.primary, CircleShape).border(2.dp, Color.White, CircleShape))
    }
}

/** The yellow work card: the running clock, or today's estimate before work. */
@Composable
private fun WorkCard(ui: UiState, working: Boolean, todayPay: Long, todayPoints: Long, compact: Boolean, modifier: Modifier = Modifier) {
    val active = ui.data?.active
    val tag = when {
        active == null -> "오늘의 예상 수익"
        working -> "근무 중 · 휴식 제외"
        else -> "쉬는 중 · 휴식 제외"
    }
    StickerBox(modifier.fillMaxWidth(), color = Sunflower, radius = if (compact) 22.dp else 24.dp, depth = 5.dp, inner = Modifier.semantics(mergeDescendants = true) {}) {
        Row(Modifier.padding(horizontal = if (compact) 16.dp else 18.dp, vertical = if (compact) 12.dp else 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tag, style = MaterialTheme.typography.labelMedium, color = Sunflower, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.background(WarmInk, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
                FitText(if (active != null) clock(EarningsCalculator.workingMillis(active.segments, ui.now)) else todayPay.won(), if (compact) 40.sp else 50.sp, Jua)
            }
            Column(Modifier.widthIn(max = 150.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val amount = if (compact) 22.sp else 24.sp
                if (active != null) {
                    val wage = active.segments.lastOrNull { it.hourlyWage > 0 }?.hourlyWage ?: ui.settings.wage
                    FitText("오늘 예상", 12.sp, weight = FontWeight.Bold)
                    FitText(todayPay.won(), amount, Jua)
                    FitText("시급 ${wage.toLong().won()} · 세전", 12.sp)
                } else {
                    FitText("오늘 적립", 12.sp, weight = FontWeight.Bold)
                    FitText(todayPoints.points(), amount, Jua)
                    FitText("하루 최대 ${RewardPolicy.dailyPointLimit.points()}", 12.sp)
                }
            }
        }
    }
}

/** One line that shrinks to fit, down to half its size. */
@Composable
internal fun FitText(text: String, size: TextUnit, family: FontFamily? = null, weight: FontWeight? = null, modifier: Modifier = Modifier) {
    BasicText(text, modifier, style = TextStyle(color = LocalContentColor.current, fontFamily = family, fontWeight = weight, fontSize = size), maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = size * .5f, maxFontSize = size, stepSize = 1.sp))
}

private fun clock(millis: Long): String {
    val total = (millis / 1000).coerceAtLeast(0)
    return String.format(Locale.ROOT, "%d:%02d:%02d", total / 3600, total % 3600 / 60, total % 60)
}

/** How points and the estimate work, below the first screen. */
@Composable
private fun TodayPointsCard(ui: UiState, points: Long) {
    val active = ui.data?.active
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val caption = FormCaption
    GameCard(spacing = 10.dp) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("오늘 근무로 적립된 포인트", style = CardTitle)
            Text("${points.points()} / ${RewardPolicy.dailyPointLimit.points()}", style = FormSubheadline, fontWeight = FontWeight.Bold)
        }
        // iOS counts the 12 hours from the shift's start, breaks included.
        val start = active?.segments?.firstOrNull()?.startMillis
        if (start != null && ui.now - start > 12 * 3_600_000L) {
            StickerBox(color = Peach, radius = 14.dp, depth = 0.dp, width = 2.dp) {
                Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Schedule, null, Modifier.size(16.dp))
                    Text("근무를 마쳤나요? 한 타이머의 보상은 누적 유급 24시간까지만 계산돼요. 그 뒤에는 근무를 마치고 새로 시작해 주세요. 예상 수익은 계속 기록돼요.",
                        style = caption, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (active != null) Text("이번 근무 ${EarningsCalculator.total(active.segments, ui.now).won()} · 세전 단순 추정치", style = caption, color = soft)
        Text("시급과 무관하게 타이머 10분에 100P · 근무를 마치면 적립돼요", style = caption, color = soft)
        Text("한국 시간 기준 · 자정을 넘긴 근무는 날짜별로 나눠 적립해요", style = caption, color = soft)
        val notice = rewardDayNotice(ui.now)
        if (notice != null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Public, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
            Text(notice, style = caption, color = MaterialTheme.colorScheme.primary)
        } else Text("하루 한도는 한국 시간 00시에 새로 시작해요", style = caption, color = soft)
        Text("예상 수익은 세전 단순 추정치라 실제 급여와 다를 수 있어요", style = caption, color = soft)
    }
}

/** A card's Jua 16 title, as iOS PB.F.display(16). */
private val CardTitle = TextStyle(fontFamily = Jua, fontSize = 16.sp, lineHeight = 20.sp)

private val ResetClock: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 a h:mm", Locale.KOREAN)

/**
 * Earnings and the calendar follow the device's day; the point cap follows a fixed Korean day.
 * Outside Korea those are different "todays", so say when the cap starts again on the device's clock.
 */
internal fun rewardDayNotice(now: Long, zone: ZoneId = ZoneId.systemDefault()): String? {
    val instant = Instant.ofEpochMilli(now)
    if (zone.rules.getOffset(instant) == RewardPolicy.zone.rules.getOffset(instant)) return null
    val reset = instant.atZone(RewardPolicy.zone).toLocalDate().plusDays(1).atStartOfDay(RewardPolicy.zone).withZoneSameInstant(zone)
    return "포인트 하루 한도는 한국 시간 00시, 내 기기 시각으로 ${reset.format(ResetClock)}에 새로 시작해요. 예상 수익과 달력은 기기 시간대를 따라요."
}

/** How the chick grows, and the next badge with the way into the books. */
@Composable
private fun GrowthCard(earned: Long, stats: WorkStats, onCollection: () -> Unit) {
    val next = remember(stats) { Milestone.next(stats) }
    val within = earned.mod(RewardPolicy.pointsPerLevel)
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    val caption = FormCaption
    GameCard(spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Eco, null, Modifier.size(16.dp))
            Text("삐약이의 성장 노트", style = CardTitle, modifier = Modifier.weight(1f).semantics { heading() })
            Text("${within.points()} / ${RewardPolicy.pointsPerLevel.points()}", style = caption, color = soft)
        }
        StickerProgress(within.toFloat() / RewardPolicy.pointsPerLevel)
        Text("타이머 보상 4,800P를 모을 때마다 한 레벨씩 자라요. 하루 한도 안에서 인정된 근무 8시간에 해당해요. 포인트를 써도 레벨은 유지돼요.", style = caption, color = soft)
        HorizontalDivider(thickness = Dp.Hairline, color = if (darkPage()) Color(0x99545458) else Color(0x4A3C3C43))
        Row(
            Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null, onClickLabel = "도감과 배지를 열어요", role = Role.Button, onClick = onCollection),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(30.dp).background(accent.copy(alpha = .1f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(next?.let(::milestoneIcon) ?: Icons.Rounded.WorkspacePremium, null, Modifier.size(17.dp), tint = accent)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (next != null) {
                    Text("다음 배지 · ${next.title}", style = caption, fontWeight = FontWeight.Bold)
                    Text(next.detail, style = TextStyle(fontSize = 11.sp, lineHeight = 13.sp), color = soft)
                } else Text("모든 배지를 모았어요", style = caption, fontWeight = FontWeight.Bold)
            }
            Text("도감", style = caption, fontWeight = FontWeight.Bold, color = accent)
            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(14.dp), tint = soft)
        }
    }
}

/** The equipped items, slot by slot. */
@Composable
private fun rememberWorn(data: AppState?): Map<String, String> = remember(data?.owned) {
    data?.owned.orEmpty().filter { it.equipped }.mapNotNull { owned -> Catalog.items.find { it.id == owned.catalogId }?.let { it.slot.name to it.id } }.toMap()
}

/** The 3D view of a place, paused and resumed with the screen. */
@Composable
private fun RoomScene(
    ui: UiState, equipped: Map<String, String>, stage: PiyakRoomView.Stage, preview: String?, animated: Boolean, working: Boolean,
    modifier: Modifier, onView: (PiyakRoomView?) -> Unit, onActivity: (String) -> Unit, onInteraction: () -> Unit,
    backdrop: Color = Mint,
    /** Where this view sits on dot paper, to carry the dots under the room; null on a plain colour. */
    dotsAt: DpOffset? = null,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val argb = backdrop.toArgb()
    val grid = dotGrid(dotsAt)
    var view by remember { mutableStateOf<PiyakRoomView?>(null) }
    val activity by rememberUpdatedState(onActivity)
    val interaction by rememberUpdatedState(onInteraction)
    val ready by rememberUpdatedState(onView)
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
        ready(current)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer); current?.onHostPause(); ready(null) }
    }
    Box(modifier) {
        AndroidView(
            factory = { context -> PiyakRoomView(context).also { created ->
                created.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                created.onInteraction = { interaction() }
                created.onActivityChanged = { activity(it) }
                created.backdrop = argb
                created.dots = grid
                view = created
            } },
            // Only an item's close-up turns and zooms by touch; a room takes taps and lets drags scroll the page.
            update = {
                if (it.backdrop != argb) it.backdrop = argb
                if (!(it.dots contentEquals grid)) it.dots = grid
                it.inspectable = preview != null; it.configure(equipped, animated, working, preview, stage)
            },
            modifier = Modifier.matchParentSize(),
        )
    }
}

/**
 * The chick's room as it is now: only the room, to look at and play with. On mint dot paper,
 * or on a flat `paper` colour as the usage guide's panels are on iPhone.
 */
@Composable
internal fun ShopRoom(ui: UiState, modifier: Modifier = Modifier, paper: Color? = null, radius: Dp = 28.dp) {
    val data = ui.data ?: return
    var room by remember { mutableStateOf<PiyakRoomView?>(null) }
    val worn = rememberWorn(data)
    val working = data.active?.tracking?.working == true
    val stage = PiyakRoomView.Stage(place = Places.all[0].id, layouts = ui.settings.layouts, onBreak = data.active != null && !working)
    Box(modifier.stickerPanel(radius).then(if (paper == null) Modifier.dotPaper() else Modifier.background(paper))) {
        // The SurfaceView ignores the rounded clip, so it keeps clear of the corners above and below.
        RoomScene(
            ui, worn, stage, preview = null, animated = ui.settings.animationEnabled, working = working, backdrop = paper ?: Mint,
            dotsAt = if (paper == null) DpOffset(0.dp, radius) else null,
            modifier = Modifier.fillMaxSize().padding(vertical = radius).semantics(mergeDescendants = true) {
                contentDescription = "삐약이와 지금 꾸민 방"
                onClick(label = "함께 놀기") { room?.playInteraction(); true }
            },
            onView = { room = it }, onActivity = {}, onInteraction = {},
        )
    }
}

/** The two quests side by side, as on iPhone at every size. */
@Composable
private fun QuestCards(insights: PayInsights, stats: WorkStats, onHistory: () -> Unit, onCollection: () -> Unit) {
    val week = remember(insights) { Quests.week(insights) }
    val badge = remember(stats) { Quests.badge(stats) }
    val surface = MaterialTheme.colorScheme.surface
    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        QuestCard(week, Lavender, WarmInk, Modifier.weight(1f).fillMaxHeight(), "기록 탭에서 자세히 봐요", onHistory)
        QuestCard(badge, surface, Peach, Modifier.weight(1f).fillMaxHeight(), "도감과 배지를 열어요", onCollection)
    }
}

@Composable
private fun QuestCard(card: Quests.Card, color: Color, bar: Color, modifier: Modifier, hint: String, onClick: () -> Unit) {
    StickerBox(modifier, color = color, inner = Modifier.clickable(interactionSource = null, indication = null, onClickLabel = hint, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = card.description }) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(card.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.weight(.001f))
                // iOS: one line, shrinking to 70 % before it would wrap.
                BasicText(card.value, style = MaterialTheme.typography.labelMedium.copy(color = LocalContentColor.current), maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 13.sp, stepSize = .5.sp))
            }
            StickerProgress(card.ratio, fill = bar, height = 10.dp, track = if (color == MaterialTheme.colorScheme.surface) LocalSticker.current.track else Color.White)
            Text(card.detail, style = TextStyle(fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold))
        }
    }
}

/** The same facts as one row of small stickers, for the tall view (iOS StickerChip). */
@Composable
private fun QuestChips(insights: PayInsights, stats: WorkStats, onHistory: () -> Unit, onCollection: () -> Unit) {
    val chips = remember(insights, stats) { Quests.chips(insights, stats) }
    val surface = MaterialTheme.colorScheme.surface
    // Room for the hard shadows of the chips.
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp).padding(end = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        chips.forEach { chip ->
            val color = when (chip.kind) { Quests.Kind.WEEK -> Lavender; Quests.Kind.BADGE -> surface; Quests.Kind.PAYDAY -> Peach }
            Box(
                Modifier.sticker(color, radius = 999.dp, depth = 2.dp, width = 2.dp).clip(RoundedCornerShape(50))
                    .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = if (chip.kind == Quests.Kind.BADGE) onCollection else onHistory)
                    .heightIn(min = 32.dp).padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(chip.text, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold), color = inkOn(color), maxLines = 1)
            }
        }
    }
}

/** The payday as a tilted peach sticker on the place: a plain button on iOS. */
@Composable
private fun PaydaySticker(count: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.rotate(-4f).sticker(Peach, radius = 14.dp, depth = 3.dp).clip(RoundedCornerShape(14.dp))
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }.padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("월급날", fontFamily = Jua, fontSize = 11.sp, lineHeight = 13.sp, color = WarmInk, modifier = Modifier.clearAndSetSemantics {})
            Text(count, fontFamily = Jua, fontSize = 20.sp, lineHeight = 22.sp, color = WarmInk, modifier = Modifier.clearAndSetSemantics {})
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

/** The mint card to the decorate tab: a plain button on iOS, so it does not sink. */
@Composable
private fun ShopLink(onClick: () -> Unit) {
    val line = LocalSticker.current.line
    StickerBox(Modifier.fillMaxWidth(), color = Mint, radius = 22.dp, depth = 4.dp,
        inner = Modifier.clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick)) {
        Row(Modifier.padding(18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).stickerShape(Color.White, line, 16.dp, 0.dp, 2.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Redeem, null, Modifier.size(24.dp), tint = WarmInk)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("작은 방, 커다란 취향", style = TextStyle(fontFamily = Jua, fontSize = 17.sp, lineHeight = 21.sp), color = WarmInk)
                Text("모은 포인트로 삐약이의 방을 꾸며요", style = FormCaption, color = WarmInk)
            }
            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = WarmInk)
        }
    }
}
