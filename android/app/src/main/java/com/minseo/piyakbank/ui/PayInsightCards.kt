package com.minseo.piyakbank.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.minseo.piyakbank.core.PayEstimates
import com.minseo.piyakbank.core.PayInsights
import com.minseo.piyakbank.core.PayText
import com.minseo.piyakbank.platform.PiyakViewModel
import com.minseo.piyakbank.platform.UiState
import kotlinx.coroutines.delay

/** A card's title on the left and a short note on the right; the note drops below when it does not fit. */
@Composable
private fun CardTitle(icon: ImageVector, title: String, heading: Boolean = true, trailing: @Composable () -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(22.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = if (heading) Modifier.semantics { heading() } else Modifier)
        }
        trailing()
    }
}

/** This week's work, with the weekly holiday allowance estimate when it is switched on. Lilac; the text is ink. */
@Composable
internal fun WeekPayCard(insights: PayInsights, modifier: Modifier = Modifier) {
    val week = insights.week
    GameCard(modifier.semantics(mergeDescendants = true) {}, color = Lavender) {
        // Read as one item, so its title is not a heading of its own.
        CardTitle(Icons.Rounded.DateRange, "이번 주", heading = false) { Text(PayText.range(week.range), style = MaterialTheme.typography.bodySmall) }
        Text(PayText.week(insights), style = MaterialTheme.typography.titleLarge)
        if (insights.settings.allowanceEnabled) {
            if (week.qualifies) FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                Text("예상 주휴수당", style = MaterialTheme.typography.bodyMedium)
                Text(PayText.won(week.allowance), style = MaterialTheme.typography.headlineMedium)
            } else {
                StickerProgress(insights.thresholdRatio, fill = WarmInk, track = Color.White)
                Text(PayText.threshold(insights), style = MaterialTheme.typography.labelMedium)
            }
            Text(PayText.allowanceNote, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** The next payday with the two settlement periods, or an invitation to set one. Peach; the text is ink. */
@Composable
internal fun PaydayCard(insights: PayInsights, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val payday = insights.payday
    val days = insights.daysUntilPayday
    if (payday == null || days == null) {
        GameButton(onSettings, modifier.fillMaxWidth(), color = Peach, contentPadding = PaddingValues(18.dp)) {
            Box(Modifier.size(48.dp).stickerShape(Color.White, WarmInk, 16.dp, 0.dp, 2.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Payments, null, tint = WarmInk) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("월급날을 정해 보세요", style = MaterialTheme.typography.titleMedium)
                Text("D-day와 정산 기간별 예상 수익을 보여 드려요", style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Rounded.ChevronRight, null)
        }
        return
    }
    GameCard(modifier, color = Peach) {
        CardTitle(Icons.Rounded.Payments, "월급날") {
            // The tab bar already has a 설정; this one says what it sets.
            GameButton(onSettings, Modifier.semantics { contentDescription = "급여 계산 설정" }, color = Color.White, small = true) { Text("설정", modifier = Modifier.clearAndSetSemantics {}) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(PayText.dDay(days), style = MaterialTheme.typography.headlineLarge)
            Text(PayText.day(payday), style = MaterialTheme.typography.bodyMedium)
        }
        PeriodRow("지난 정산 기간", insights.previous, running = false)
        PeriodRow("이번 정산 기간", insights.current, running = true)
        if (insights.hasGoal) {
            StickerProgress(insights.goalRatio, fill = WarmInk, track = Color.White)
            Text(PayText.goal(insights), style = MaterialTheme.typography.labelMedium)
        }
        Text(PayText.periodNote, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun PeriodRow(title: String, period: PayEstimates.PeriodSummary, running: Boolean) {
    FlowRow(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium)
            Text(PayText.range(period.range), style = MaterialTheme.typography.bodySmall)
        }
        Text(PayText.period(period, running), style = MaterialTheme.typography.titleSmall)
    }
}

/** 급여 계산: the allowance estimate, the payday and the goal. Each control saves its own field. */
@Composable
internal fun PaySettingsSheet(ui: UiState, viewModel: PiyakViewModel, onDismiss: () -> Unit) {
    val pay = ui.settings.pay
    var goalText by rememberSaveable { mutableStateOf(if (pay.goal > 0) pay.goal.toString() else "") }
    val typed = PayText.goalInput(goalText)
    // Typing saves after a pause, and closing saves what is there.
    LaunchedEffect(typed) { delay(700); if (typed != viewModel.ui.value.settings.pay.goal) viewModel.updateGoal(typed) }
    fun close() { if (typed != viewModel.ui.value.settings.pay.goal) viewModel.updateGoal(typed); onDismiss() }
    SheetDialog("급여 계산", onDismiss = ::close) {
        PayGroup("주휴수당", PayText.allowanceRule + PayText.allowanceNote) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("주휴수당 예상 보기", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).clearAndSetSemantics {})
                Switch(pay.allowanceEnabled, { viewModel.updateAllowance(it) }, enabled = !ui.busy, modifier = Modifier.semantics { contentDescription = "주휴수당 예상 보기" })
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PayPicker("한 주의 시작", PayText.weekday(pay.firstWeekday), !ui.busy, (1..7).map { it to PayText.weekday(it) }, pay.firstWeekday) { viewModel.updateFirstWeekday(it) }
        }
        PayGroup("월급날", PayText.paydayExample) {
            PayPicker("월급날", PayText.payday(pay.payday), !ui.busy, (0..31).map { it to PayText.payday(it) }, pay.payday) { viewModel.updatePayday(it) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PayPicker("정산 시작일", PayText.periodStart(pay.periodStart), !ui.busy, (1..28).map { it to PayText.periodStart(it) }, pay.periodStart) { viewModel.updatePeriodStart(it) }
        }
        PayGroup("목표 수익", PayText.goalNote) {
            OutlinedTextField(
                goalText, { goalText = it.filter { c -> c in '0'..'9' }.take(9) }, label = { Text("정산 기간 목표 수익") }, placeholder = { Text("목표 없음") },
                suffix = { Text("원") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                supportingText = { Text(if (typed > 0) "목표 ${PayText.won(typed.toLong())}" else "목표 없음") },
            )
        }
        ErrorText(ui.error)
    }
}

@Composable
private fun PayGroup(title: String, note: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 5.dp).semantics { heading() })
        GameCard(content = content)
        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 5.dp))
    }
}

/** One value picked from a short list: the row shows the saved value and opens the list. */
@Composable
private fun PayPicker(title: String, value: String, enabled: Boolean, options: List<Pair<Int, String>>, selected: Int, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.DropdownList, onClickLabel = "고르기") { open = true }
                .heightIn(min = 52.dp).padding(vertical = 6.dp).semantics { stateDescription = value },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clearAndSetSemantics {})
            Icon(Icons.Rounded.UnfoldMore, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (id, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { open = false; if (id != selected) onSelect(id) }, trailingIcon = if (id == selected) ({ Icon(Icons.Rounded.Check, "선택됨") }) else null)
            }
        }
    }
}
