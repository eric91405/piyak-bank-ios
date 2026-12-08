package com.minseo.piyakbank.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minseo.piyakbank.core.PayEstimates
import com.minseo.piyakbank.core.PayInsights
import com.minseo.piyakbank.core.PayText
import com.minseo.piyakbank.platform.PiyakViewModel
import com.minseo.piyakbank.platform.UiState
import kotlinx.coroutines.delay

/*
 * iOS PayInsightCards and PaySettingsView. The cards use the system text styles of the iPhone
 * (caption 12, caption2 11, subheadline 15) beside the Jua figures, all in ink on the bright fills.
 */

/** Jua at an iOS size: PB.F.display(n). */
private fun display(size: Int, line: Int) = TextStyle(fontFamily = Jua, fontSize = size.sp, lineHeight = line.sp)
/** `.caption.weight(.medium)`. */
private val CaptionMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
/** `.caption.bold()`. */
private val CaptionBold = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold)
/** `.caption`. */
private val Caption = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
/** `.caption2`. */
private val Caption2 = TextStyle(fontSize = 11.sp, lineHeight = 13.sp)
/** `.caption2.weight(.medium)`. */
private val Caption2Medium = Caption2.copy(fontWeight = FontWeight.Medium)
/** `.subheadline.weight(.medium)`. */
private val SubheadlineMedium = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
/** `.subheadline.bold().monospacedDigit()`. */
private val SubheadlineFigure = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")

/** A Label of a card: the symbol, then the title in Jua 17. */
@Composable
private fun PayCardLabel(title: String, isHeading: Boolean, icon: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        icon()
        Text(title, style = display(17, 22), modifier = if (isHeading) Modifier.semantics { heading() } else Modifier)
    }
}

/** calendar.badge.clock: a calendar with a small filled clock on its corner, cut out of the card. */
@Composable
private fun WeekSymbol(card: Color) {
    Box(Modifier.size(22.dp)) {
        Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(22.dp))
        Box(Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp).size(13.dp).background(card, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.AccessTimeFilled, null, Modifier.size(11.dp))
        }
    }
}

/** wonsign.circle.fill: a filled circle with the won sign cut out of it. Material has no won symbol. */
@Composable
private fun WonSymbol(size: Dp, fill: Color, mark: Color) {
    // Sized with the circle, not the font scale, so the sign never spills out of it.
    val glyph = with(LocalDensity.current) { (size * .62f).toSp() }
    Box(Modifier.size(size).background(fill, CircleShape), contentAlignment = Alignment.Center) {
        Text("₩", color = mark, fontSize = glyph, lineHeight = glyph, fontWeight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center)
    }
}

/** This week's work, with the weekly holiday allowance estimate when it is switched on. Lilac; the text is ink. */
@Composable
internal fun WeekPayCard(insights: PayInsights, modifier: Modifier = Modifier) {
    val week = insights.week
    // Read as one item, as iOS combines it, so its title is not a heading of its own.
    GameCard(modifier.semantics(mergeDescendants = true) {}, color = Lavender, spacing = 10.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PayCardLabel("이번 주", isHeading = false) { WeekSymbol(Lavender) }
            Spacer(Modifier.weight(1f).widthIn(min = 8.dp))
            Text(PayText.range(week.range), style = CaptionMedium, textAlign = TextAlign.End)
        }
        Text(PayText.week(insights), style = display(19, 24).copy(fontFeatureSettings = "tnum"))
        if (insights.settings.allowanceEnabled) {
            if (week.qualifies) Row(Modifier.fillMaxWidth()) {
                Text("예상 주휴수당", style = SubheadlineMedium, modifier = Modifier.alignByBaseline())
                Spacer(Modifier.weight(1f).widthIn(min = 8.dp))
                Text(PayText.won(week.allowance), style = display(28, 34).copy(fontFeatureSettings = "tnum"), modifier = Modifier.alignByBaseline())
            } else {
                StickerProgress(insights.thresholdRatio, fill = WarmInk, track = Color.White)
                Text(PayText.threshold(insights), style = CaptionMedium)
            }
            Text(PayText.allowanceNote, style = Caption2)
        }
    }
}

/** The next payday with the two settlement periods, or an invitation to set one. Peach; the text is ink. */
@Composable
internal fun PaydayCard(insights: PayInsights, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val payday = insights.payday
    val days = insights.daysUntilPayday
    if (payday == null || days == null) {
        // A plain button on iOS: the card stays where it is when pressed, without sinking into its shadow.
        val shape = RoundedCornerShape(22.dp)
        OnSticker(Peach) {
            Row(
                modifier.fillMaxWidth().sticker(Peach, radius = 22.dp, depth = 4.dp).clip(shape)
                    .clickable(role = Role.Button, onClick = onSettings).padding(18.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(48.dp).stickerShape(Color.White, LocalSticker.current.line, 16.dp, 0.dp, 2.dp), contentAlignment = Alignment.Center) {
                    WonSymbol(24.dp, WarmInk, Color.White)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("월급날을 정해 보세요", style = display(18, 22))
                    Text("D-day와 정산 기간별 예상 수익을 보여 드려요", style = Caption)
                }
                Icon(Icons.Rounded.ChevronRight, null, Modifier.size(24.dp))
            }
        }
        return
    }
    GameCard(modifier, color = Peach, spacing = 10.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PayCardLabel("월급날", isHeading = true) { WonSymbol(18.dp, WarmInk, Peach) }
            Spacer(Modifier.weight(1f))
            SettingsChip(onSettings)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(PayText.dDay(days), style = display(32, 38), modifier = Modifier.alignByBaseline())
            Text(PayText.day(payday), style = SubheadlineMedium, modifier = Modifier.alignByBaseline())
        }
        PeriodRow("지난 정산 기간", insights.previous, running = false)
        PeriodRow("이번 정산 기간", insights.current, running = true)
        if (insights.hasGoal) {
            StickerProgress(insights.goalRatio, fill = WarmInk, track = Color.White)
            Text(PayText.goal(insights), style = CaptionMedium)
        }
        Text(PayText.periodNote, style = Caption2)
    }
}

/** The card's 설정: a small white capsule sticker, a plain button that does not sink when pressed. */
@Composable
private fun SettingsChip(onClick: () -> Unit) {
    Box(
        Modifier.sticker(Color.White, radius = 999.dp, depth = 2.dp, width = 2.dp).clip(RoundedCornerShape(50))
            // The tab bar already has a 설정; this one says what it sets.
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = "급여 계산 설정" }
            .heightIn(min = 32.dp).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("설정", style = display(14, 18), color = WarmInk, modifier = Modifier.clearAndSetSemantics {})
    }
}

/**
 * A settlement period: its title and dates on the left and the figure on the right, or, when that
 * does not fit (iOS ViewThatFits), "title · dates" over the figure.
 */
@Composable
private fun PeriodRow(title: String, period: PayEstimates.PeriodSummary, running: Boolean) {
    val range = PayText.range(period.range)
    val amount = PayText.period(period, running)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        val gap = with(LocalDensity.current) { 8.dp.roundToPx() }
        val width = constraints.maxWidth
        val wide = remember(title, range, amount, width, measurer) {
            val left = maxOf(measurer.measure(title, CaptionBold).size.width, measurer.measure(range, Caption2Medium).size.width)
            left + gap + measurer.measure(amount, SubheadlineFigure).size.width <= width
        }
        if (wide) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = CaptionBold)
                Text(range, style = Caption2Medium)
            }
            Spacer(Modifier.weight(1f).widthIn(min = 8.dp))
            Text(amount, style = SubheadlineFigure)
        } else Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("$title · $range", style = CaptionBold)
            Text(amount, style = SubheadlineFigure)
        }
    }
}

/**
 * 급여 계산 as a sheet from the record tab: the same Form as the settings page, with 완료 on the
 * right as on iPhone. Each control saves its own field; the goal is saved as it is typed.
 */
@Composable
internal fun PaySettingsSheet(ui: UiState, viewModel: PiyakViewModel, onDismiss: () -> Unit) {
    IosSheet("급여 계산", onDismiss = onDismiss, trailing = SheetAction("완료", bold = true, plain = true) { onDismiss() }) {
        PaySettingsForm(ui, viewModel, lead = true)
    }
}

/**
 * The Form of 급여 계산 (iOS PaySettingsView), only its sections: the settings tab shows it in a
 * pushed page and the record tab in a sheet. Each control saves only its own field.
 */
@Composable
internal fun ColumnScope.PaySettingsForm(ui: UiState, viewModel: PiyakViewModel, lead: Boolean = false) {
    val pay = ui.settings.pay
    var goalText by rememberSaveable { mutableStateOf(if (pay.goal > 0) pay.goal.toString() else "") }
    val typed = PayText.goalInput(goalText)
    val latest by rememberUpdatedState(typed)
    // iOS saves each keystroke; here typing saves after a short pause, and leaving saves what is there.
    LaunchedEffect(typed) { delay(700); if (typed != viewModel.ui.value.settings.pay.goal) viewModel.updateGoal(typed) }
    DisposableEffect(viewModel) { onDispose { if (latest != viewModel.ui.value.settings.pay.goal) viewModel.updateGoal(latest) } }
    FormSection("주휴수당", PayText.allowanceRule + PayText.allowanceNote, lead = lead) {
        FormToggle("주휴수당 예상 보기", pay.allowanceEnabled, enabled = !ui.busy) { viewModel.updateAllowance(it) }
        FormDivider()
        PayPicker("한 주의 시작", PayText.weekday(pay.firstWeekday), !ui.busy, (1..7).map { it to PayText.weekday(it) }, pay.firstWeekday) { viewModel.updateFirstWeekday(it) }
    }
    FormSection("월급날", PayText.paydayExample) {
        PayPicker("월급날", PayText.payday(pay.payday), !ui.busy, (0..31).map { it to PayText.payday(it) }, pay.payday) { viewModel.updatePayday(it) }
        FormDivider()
        PayPicker("정산 시작일", PayText.periodStart(pay.periodStart), !ui.busy, (1..28).map { it to PayText.periodStart(it) }, pay.periodStart) { viewModel.updatePeriodStart(it) }
    }
    FormSection("목표 수익", PayText.goalNote) {
        // A borderless field filling the row, its hint 목표 없음, and 원 on the right.
        val ink = MaterialTheme.colorScheme.onSurface
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicTextField(
                goalText, { goalText = it.filter { c -> c in '0'..'9' }.take(9) }, singleLine = true, textStyle = FormBody.copy(color = ink),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                cursorBrush = SolidColor(accent()),
                modifier = Modifier.weight(1f).heightIn(min = 52.dp).semantics { contentDescription = "정산 기간 목표 수익, 원" },
                decorationBox = { field ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                        if (goalText.isEmpty()) Text("목표 없음", style = FormBody, color = iosSecondary().copy(alpha = .5f), modifier = Modifier.clearAndSetSemantics {})
                        field()
                    }
                },
            )
            Text("원", style = FormBody, color = iosSecondary(), modifier = Modifier.clearAndSetSemantics {})
        }
    }
}

/**
 * A menu Picker row: the title on the left, the chosen value in the accent with the up-down
 * chevron on the right. It opens the iOS menu of the choices with a check on the current one.
 */
@Composable
private fun PayPicker(title: String, value: String, enabled: Boolean, options: List<Pair<Int, String>>, selected: Int, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val tint = if (enabled) accent() else iosSecondary()
    Box {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.DropdownList, onClickLabel = "고르기") { open = true }
                .heightIn(min = 52.dp).padding(start = 16.dp, end = 12.dp, top = 11.dp, bottom = 11.dp)
                .semantics { stateDescription = value },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = FormBody, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Text(value, style = FormBody, color = tint, modifier = Modifier.clearAndSetSemantics {})
            Icon(Icons.Rounded.UnfoldMore, null, Modifier.padding(start = 1.dp).size(19.dp), tint = tint)
        }
        if (open) IosMenu(
            options.map { (id, name) -> IosAction(name) { if (id != selected) onSelect(id) } },
            onDismiss = { open = false },
            selected = options.indexOfFirst { it.first == selected }.takeIf { it >= 0 },
        )
    }
}
