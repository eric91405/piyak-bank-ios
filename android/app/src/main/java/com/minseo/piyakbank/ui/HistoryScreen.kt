package com.minseo.piyakbank.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minseo.piyakbank.core.*
import com.minseo.piyakbank.platform.PiyakViewModel
import com.minseo.piyakbank.platform.UiState
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/*
 * iOS HistoryView, EarningsCalendar and WorkRecordEditor: the month total, the pay cards, the
 * calendar, the chosen day's records, and the editor sheet of a record.
 */

/** `.caption`: 12 points. */
private val RecordCaption = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
/** `.caption.weight(.medium)`. */
private val RecordCaptionMedium = RecordCaption.copy(fontWeight = FontWeight.Medium)
private val DayHeading = TextStyle(fontFamily = Jua, fontSize = 19.sp, lineHeight = 24.sp)
private val DayNumber = TextStyle(fontFamily = Jua, fontSize = 15.sp, lineHeight = 18.sp)
/** `.system(.caption2, design: .rounded, weight: .semibold)`. */
private val DayAmount = TextStyle(fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold)
private val Weekday = TextStyle(fontFamily = Jua, fontSize = 12.sp, lineHeight = 15.sp)

private const val DeleteMessage = "이 근무의 시간과 예상 수익을 삭제해요. 이미 받은 포인트와 레벨은 유지되며, 기록을 다시 추가해도 포인트는 늘지 않아요. 삭제는 되돌릴 수 없어요."
/** iOS EconomyStore.StoreError.invalidRecord. */
private const val InvalidRecordMessage = "시간과 시급을 확인해 주세요. 구간은 겹칠 수 없고, 시급은 0~1,000,000원까지 입력할 수 있어요."

@Composable
internal fun HistoryScreen(ui: UiState, viewModel: PiyakViewModel) {
    val data = ui.data ?: return
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(ui.now).atZone(zone).toLocalDate()
    var selectedDay by rememberSaveable { mutableStateOf(today.toString()) }
    val day = LocalDate.parse(selectedDay)
    val month = YearMonth.from(day)
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    // The record a delete question is about, as it was when 기록 삭제 was chosen: a later change makes the delete fail, not hit a newer record.
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var paySettings by rememberSaveable { mutableStateOf(false) }
    val pendingDelete = remember(deleting) { deleting?.let(::recordFromSnapshot) }
    // Pre-tax estimates for this week and the settlement periods; a minute is fine enough for a running shift.
    val insights = remember(data.records, data.active?.segments, ui.settings.pay, ui.now / 60_000, zone) { PayInsights.of(data, ui.settings.pay, ui.now, zone) }
    val completedAmounts = remember(data.records, month, today, zone) { monthAmounts(data.records.map { it.segments }, month, ui.now, zone) }
    val amounts = completedAmounts.toMutableMap()
    data.active?.let { monthAmounts(listOf(it.segments), month, ui.now, zone).forEach { (date, amount) -> amounts[date] = (amounts[date] ?: 0L) + amount } }
    val monthAmount = amounts.values.sum()
    val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
    val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val dayRecords = remember(data.records, day, zone) { data.records.filter { record -> record.segments.any { it.startMillis < end && (it.endMillis ?: ui.now) > start } }.sortedByDescending { it.segments.firstOrNull()?.startMillis } }
    val active = data.active?.takeIf { it.segments.any { segment -> segment.startMillis < end && (segment.endMillis ?: ui.now) > start } }
    // The box is the whole screen: iOS attaches the delete question to it, so it rises along the bottom.
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            // iOS pads the stack by 20 under a 54-point iOS 26 bar; the bar here is 48, so the first card starts 26 below it.
            // The list runs on under the bar (EdgeTitleBar).
            LazyColumn(
                Modifier.widthIn(max = 700.dp).fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = LocalPageTop.current + TitleBarHeight + 26.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                item(key = "month") { MonthCard(month, monthAmount) }
                item(key = "pay") {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        WeekPayCard(insights)
                        PaydayCard(insights, onSettings = { paySettings = true })
                    }
                }
                item(key = "calendar") { EarningsCalendar(day, today, amounts, onSelect = { selectedDay = it.toString() }) }
                item(key = "day") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(day.format(DayTitle), style = DayHeading, modifier = Modifier.weight(1f).semantics { heading() })
                        Text("${dayRecords.size + if (active != null) 1 else 0}개의 근무", style = RecordCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (active != null) item(key = "active") {
                    RecordCard(WorkRecord(active.id, active.segments), day, zone, ui.now, active = true)
                }
                items(dayRecords, key = { it.id }) { record ->
                    RecordCard(record, day, zone, ui.now, active = false, onEdit = { editor = record.snapshot() }, onDelete = { deleting = record.snapshot() })
                }
                if (dayRecords.isEmpty() && active == null) item(key = "empty") { QuietDay() }
            }
        }
        EdgeTitleBar("차곡차곡 기록") {
            // The iPhone's plus is 18 points across in its 44-point glass circle; Material's plus fills 14/24 of the icon.
            GlassIconButton(Icons.Rounded.Add, "근무 추가", enabled = !ui.busy, iconSize = 30.dp) { editor = "new:${UUID.randomUUID()}" }
        }
        pendingDelete?.let { record ->
            IosConfirm(
                "이 기록을 삭제할까요?", DeleteMessage,
                listOf(IosAction("근무 기록 삭제", destructive = true, enabled = !ui.busy) { viewModel.deleteRecord(record.id, record.revision) }),
                onDismiss = { deleting = null },
            )
        }
    }
    if (paySettings) PaySettingsSheet(ui, viewModel, onDismiss = { paySettings = false })
    editor?.let { payload ->
        key(payload) { RecordEditor(if (payload.startsWith("new:")) null else recordFromSnapshot(payload), ui, viewModel, onDismiss = { editor = null }) }
    }
}

/** The month total as a yellow sticker, like the home work card. */
@Composable
private fun MonthCard(month: YearMonth, amount: Long) {
    StickerBox(Modifier.fillMaxWidth(), color = Sunflower, radius = 24.dp, depth = 5.dp, inner = Modifier.semantics(mergeDescendants = true) {}) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${month.year}년 ${month.monthValue}월", style = TextStyle(fontFamily = Jua, fontSize = 14.sp, lineHeight = 17.sp), color = Sunflower,
                modifier = Modifier.background(WarmInk, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
            // monospacedDigit, one line, shrinking to 60 % at most as iOS minimumScaleFactor(0.6).
            BasicText(
                amount.won(), style = TextStyle(color = LocalContentColor.current, fontFamily = Jua, fontSize = 44.sp, fontFeatureSettings = "tnum"), maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = (44f * .6f).sp, maxFontSize = 44.sp, stepSize = 1.sp),
            )
            Text("이번에 선택한 달의 예상 수익 · 진행 중인 근무 포함", style = RecordCaptionMedium)
        }
    }
}

/** No work on the chosen day. */
@Composable
private fun QuietDay() {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.fillMaxWidth().padding(vertical = 24.dp).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // calendar.badge.plus: Material has none, so a plus sits on the calendar's corner, cut out of the page.
        Box(Modifier.padding(bottom = 4.dp).size(40.dp)) {
            Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(40.dp), tint = secondary)
            Box(Modifier.align(Alignment.BottomEnd).offset(x = 5.dp, y = 5.dp).size(22.dp).background(MaterialTheme.colorScheme.background, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Add, null, Modifier.size(22.dp), tint = secondary)
            }
        }
        // iOS writes this title in the fixed ink, which nearly disappears on the dark page; the page's text colour reads in both.
        Text("아직 조용한 하루예요", style = TextStyle(fontFamily = Jua, fontSize = 20.sp, lineHeight = 25.sp), textAlign = TextAlign.Center)
        Text("놓친 근무가 있다면 오른쪽 위 +로 추가해 주세요.", style = FormSubheadline, color = secondary, textAlign = TextAlign.Center)
    }
}

@Composable
private fun EarningsCalendar(day: LocalDate, today: LocalDate, amounts: Map<LocalDate, Long>, onSelect: (LocalDate) -> Unit) {
    val month = YearMonth.from(day)
    val offset = month.atDay(1).dayOfWeek.value % 7
    val rows = (offset + month.lengthOfMonth() + 6) / 7
    val fontScale = LocalDensity.current.fontScale
    GameCard(padding = 16.dp, spacing = 14.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RoundStickerButton(Icons.Rounded.ChevronLeft, "이전 달") { onSelect(month.minusMonths(1).atDay(1)) }
            Text("${month.year}년 ${month.monthValue}월", modifier = Modifier.weight(1f), textAlign = TextAlign.Center, style = DayHeading)
            RoundStickerButton(Icons.Rounded.ChevronRight, "다음 달") { onSelect(month.plusMonths(1).atDay(1)) }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Seven flexible columns 8 apart, as LazyVGrid. A larger font widens each day; once the
            // month no longer fits the card it scrolls sideways rather than cutting the figures.
            val width = maxOf(maxWidth, (20f * maxOf(1f, fontScale) * 7 + 8 * 6).dp)
            Column(Modifier.horizontalScroll(rememberScrollState()).width(width), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("일", "월", "화", "수", "목", "금", "토").forEach {
                        Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = Weekday, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(rows) { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            repeat(7) { column ->
                                val value = row * 7 + column - offset + 1
                                if (value !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f).height(46.dp))
                                else {
                                    val date = month.atDay(value)
                                    DayCell(date, date == day, date == today, amounts[date] ?: 0L, Modifier.weight(1f)) { onSelect(date) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A day of the calendar: its number and, when there was work, the rounded figure in the accent. */
@Composable
private fun DayCell(date: LocalDate, selected: Boolean, today: Boolean, amount: Long, modifier: Modifier, onClick: () -> Unit) {
    val line = LocalSticker.current.line
    val shape = RoundedCornerShape(12.dp)
    // The chosen day fades into a yellow sticker and the last one out of it, as iOS animates the selection.
    val picked by animateFloatAsState(if (selected) 1f else 0f, tween(250), label = "day")
    val rest = 1f - picked
    Column(
        modifier
            // Today: a light yellow tint with a thin outline.
            .then(if (today && rest > 0f) Modifier.background(Sunflower.copy(alpha = .18f * rest), shape).border(1.5.dp, line.copy(alpha = .5f * rest), shape) else Modifier)
            .then(if (picked > 0f) Modifier.stickerShape(Sunflower.copy(alpha = picked), line.copy(alpha = picked), 12.dp, 0.dp, 2.dp) else Modifier)
            .clip(shape).selectable(selected = selected, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "${date.year}년 ${date.format(KoreanDate)}, 예상 수익 ${amount.won()}, 진행 중인 근무 포함" }
            .heightIn(min = 46.dp).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Text("${date.dayOfMonth}", style = DayNumber, color = lerp(MaterialTheme.colorScheme.onSurface, WarmInk, picked), maxLines = 1)
        if (amount > 0) BasicText(
            shortWon(amount), style = DayAmount.copy(color = lerp(MaterialTheme.colorScheme.primary, WarmInk, picked), textAlign = TextAlign.Center), maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 7.5.sp, maxFontSize = 11.sp, stepSize = 0.5.sp),
        ) else Text(" ", style = TextStyle(fontSize = 8.sp, lineHeight = 10.sp))
    }
}

/** A small round sticker inside a 44dp touch area: the month arrows and a record's menu. */
@Composable
private fun RoundStickerButton(icon: ImageVector, label: String, iconSize: Dp = 24.dp, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(34.dp).sticker(MaterialTheme.colorScheme.surface, radius = 17.dp, depth = 2.dp, width = 2.dp), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(iconSize))
        }
    }
}

private val DayTitle: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN)
/** iOS `formatted(date: .abbreviated, time: .shortened)` in Korean: "2026년 12월 9일 오후 2:30". */
private val RecordTime12: DateTimeFormatter = DateTimeFormatter.ofPattern("y년 M월 d일 a h:mm", Locale.KOREAN)
private val RecordTime24: DateTimeFormatter = DateTimeFormatter.ofPattern("y년 M월 d일 HH:mm", Locale.KOREAN)
/** The compact DatePicker's two parts: "2026. 12. 9." and "오후 2:30". */
private val PillDate: DateTimeFormatter = DateTimeFormatter.ofPattern("y. M. d.", Locale.KOREAN)
private val PillTime12: DateTimeFormatter = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN)
private val PillTime24: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.KOREAN)

private fun recordTime(millis: Long, zone: ZoneId, hour24: Boolean): String =
    Instant.ofEpochMilli(millis).atZone(zone).format(if (hour24) RecordTime24 else RecordTime12)

/** A day's figure in its calendar cell, as iOS shortWon: "4만+", "1천+", "624". */
private fun shortWon(amount: Long): String = when {
    amount >= 10_000 -> "${amount / 10_000}만+"
    amount >= 1_000 -> "${amount / 1_000}천+"
    else -> "$amount"
}

@Composable
private fun RecordCard(record: WorkRecord, day: LocalDate, zone: ZoneId, now: Long, active: Boolean, onEdit: () -> Unit = {}, onDelete: () -> Unit = {}) {
    var menu by remember { mutableStateOf(false) }
    val amount = EarningsCalculator.earnedOn(record.segments, day, now, zone)
    val hour24 = DateFormat.is24HourFormat(LocalContext.current)
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    GameCard(spacing = 12.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            StickerTag(if (active) "진행 중인 근무" else "마친 근무", if (active) Sunflower else Mint, if (active) Icons.Rounded.AccessTimeFilled else Icons.Rounded.Verified)
            Spacer(Modifier.weight(1f))
            if (!active) Box {
                RoundStickerButton(Icons.Rounded.MoreHoriz, "근무 기록 수정 또는 삭제", iconSize = 22.dp) { menu = true }
                if (menu) IosMenu(
                    listOf(
                        IosAction("기록 수정", icon = Icons.Rounded.Edit) { onEdit() },
                        IosAction("기록 삭제", destructive = true, icon = Icons.Rounded.DeleteOutline) { onDelete() },
                    ),
                    onDismiss = { menu = false },
                )
            }
        }
        Text(amount.won(), style = TextStyle(fontFamily = Jua, fontSize = 28.sp, lineHeight = 34.sp, fontFeatureSettings = "tnum"))
        Text("선택한 날짜에 해당하는 예상 수익", style = RecordCaption, color = secondary)
        record.segments.firstOrNull()?.let { first ->
            Text("${recordTime(first.startMillis, zone, hour24)} → ${record.segments.last().endMillis?.let { recordTime(it, zone, hour24) } ?: "지금"}", style = RecordCaption, color = secondary)
        }
        val seconds = EarningsCalculator.workingMillis(record.segments, now) / 1000
        Text("유급 근무 ${seconds / 3600}시간 ${seconds % 3600 / 60}분 · 휴식 제외", style = RecordCaption, color = secondary)
    }
}

private data class SegmentDraft(val start: Long, val end: Long, val wage: String)
private val DraftSaver = listSaver<List<SegmentDraft>, String>(save = { drafts -> drafts.map { "${it.start}|${it.end}|${it.wage}" } }, restore = { values -> values.map { val parts = it.split('|'); SegmentDraft(parts[0].toLong(), parts[1].toLong(), parts.getOrElse(2) { "" }) } })

/** iOS WorkRecordEditor: a full-height sheet of Form sections, 취소 and a bold 저장 in its toolbar. */
@Composable
private fun RecordEditor(record: WorkRecord?, ui: UiState, viewModel: PiyakViewModel, onDismiss: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val hour24 = DateFormat.is24HourFormat(LocalContext.current)
    var drafts by rememberSaveable(stateSaver = DraftSaver) { mutableStateOf(record?.segments?.map { SegmentDraft(it.startMillis, it.endMillis ?: ui.now, it.hourlyWage.toString()) } ?: listOf(SegmentDraft(ui.now - 3_600_000, ui.now, ui.settings.wage.toString()))) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    var submittedAt by rememberSaveable { mutableStateOf<Long?>(null) }
    // Closes once the save is committed. A failed save keeps the sheet and its drafts; the app's alert says why.
    ActionCompletion(ui, submittedAt) { onDismiss() }
    LaunchedEffect(ui.error) { if (ui.error != null) submittedAt = null }
    fun update(index: Int, value: SegmentDraft) { drafts = drafts.toMutableList().also { it[index] = value } }
    fun save() {
        // As iOS: a wage that is not a number stops here; the store checks everything else.
        if (drafts.any { it.wage.toIntOrNull() == null }) { invalid = true; return }
        submittedAt = ui.actionRevision
        val segments = drafts.map { Segment(it.start, it.end, it.wage.toInt()) }.sortedBy { it.startMillis }
        // The revision from when the sheet opened: an edit made elsewhere in the meantime fails instead of being overwritten.
        if (record == null) viewModel.addRecord(segments) else viewModel.editRecord(record.id, record.revision, segments)
    }
    val enabled = !ui.busy
    IosSheet(
        if (record == null) "놓친 근무 추가" else "근무 기록 수정", onDismiss = onDismiss,
        leading = SheetAction("취소", enabled = enabled) { onDismiss() },
        trailing = SheetAction("저장", bold = true, enabled = enabled) { confirm = true },
        dismissible = enabled,
        // iOS attaches the save confirmation to the whole editor: it sits at the bottom, arrow in the middle.
        overlay = {
            if (confirm) IosConfirm(
                "근무 기록을 저장할까요?", "근무 시간과 예상 수익에 반영돼요. 적립 포인트와 레벨은 바뀌지 않아요.",
                listOf(IosAction("기록 저장", enabled = enabled) { save() }),
                onDismiss = { confirm = false },
            )
        },
    ) {
        FormSection(lead = true) {
            Text("근무와 휴식을 시간 구간으로 나눠 입력해요. 휴식 구간의 시급은 0원이에요. 날짜가 바뀌어도 자동으로 나눠 계산해요.",
                style = FormFootnote, color = iosSecondary(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp))
            FormDivider()
            Text("직접 추가하거나 수정한 기록은 예상 수익에만 반영돼요. 추가 포인트는 없으며, 타이머로 이미 받은 포인트와 레벨은 유지돼요.",
                style = FormFootnote, color = iosSecondary(), modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp))
        }
        drafts.forEachIndexed { index, draft ->
            FormSection(if (draft.wage == "0") "휴식 구간" else "근무 구간") {
                TimeRow("시작", draft.start, zone, hour24, enabled) { update(index, draft.copy(start = it)) }
                FormDivider()
                TimeRow("종료", draft.end, zone, hour24, enabled) { update(index, draft.copy(end = it)) }
                FormDivider()
                WageRow(draft.wage, enabled) { update(index, draft.copy(wage = it)) }
                if (drafts.size > 1) {
                    FormDivider()
                    FormButton("이 구간 삭제", enabled = enabled, color = iosRed()) { drafts = drafts.filterIndexed { position, _ -> position != index } }
                }
            }
        }
        FormSection(footer = "구간은 겹칠 수 없고 한 기록은 최대 7일이에요. 수동 기록은 꾸미기 포인트를 적립하지 않아요.") {
            val canAdd = enabled && drafts.size < 100
            val tint = if (canAdd) accent() else iosSecondary()
            FormRow(onClick = { val previous = drafts.last().end; drafts = drafts + SegmentDraft(previous, maxOf(previous, System.currentTimeMillis()), "0") }, enabled = canAdd) {
                Icon(Icons.Rounded.Add, null, Modifier.size(24.dp), tint = tint)
                Text("구간 추가", style = FormBody, color = tint)
            }
        }
    }
    if (invalid) IosAlert("기록을 저장하지 못했어요", InvalidRecordMessage, listOf(IosAction("확인", bold = true) {}), onDismiss = { invalid = false })
}

/** A compact DatePicker row: the title, then the date and the time as two grey pills that each open their own picker. */
@Composable
private fun TimeRow(label: String, millis: Long, zone: ZoneId, hour24: Boolean, enabled: Boolean, onChange: (Long) -> Unit) {
    val context = LocalContext.current
    val time = Instant.ofEpochMilli(millis).atZone(zone)
    // A large font puts the pills under the title instead of squeezing them.
    FlowRow(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = FormBody, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PickerPill(time.format(PillDate), "$label 날짜", enabled) { pickDate(context, millis, zone, onChange) }
            PickerPill(time.format(if (hour24) PillTime24 else PillTime12), "$label 시간", enabled) { pickTime(context, millis, zone, hour24, onChange) }
        }
    }
}

/** One part of a compact DatePicker: 17-point text on the system's grey fill. */
@Composable
private fun PickerPill(text: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(15.dp)
    val fill = if (darkPage()) Color(0x3D767680) else Color(0x1F767680)
    Box(
        Modifier.clip(shape).background(fill, shape).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "$label, $text" }
            .heightIn(min = 36.dp).padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = FormBody, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** 시급, a borderless number field on the right with its hint, and 원. */
@Composable
private fun WageRow(wage: String, enabled: Boolean, onChange: (String) -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("시급", style = FormBody)
        BasicTextField(
            wage, { onChange(it.filter(Char::isDigit).take(8)) }, enabled = enabled, singleLine = true,
            textStyle = FormBody.copy(color = ink, textAlign = TextAlign.End),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            cursorBrush = SolidColor(accent()),
            modifier = Modifier.weight(1f).heightIn(min = 52.dp).semantics { contentDescription = "이 구간의 시급" },
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    if (wage.isEmpty()) Text("0~1,000,000", style = FormBody, color = iosSecondary().copy(alpha = .5f))
                    field()
                }
            },
        )
        Text("원", style = FormBody, color = iosSecondary())
    }
}

/** iOS limits both pickers to now (`in: ...Date()`): a later choice becomes now. */
private fun notLater(millis: Long): Long = minOf(millis, System.currentTimeMillis())

private fun pickDate(context: Context, millis: Long, zone: ZoneId, onSelected: (Long) -> Unit) {
    val time = Instant.ofEpochMilli(millis).atZone(zone)
    val picker = DatePickerDialog(context, { _, year, month, dayOfMonth ->
        onSelected(notLater(LocalDate.of(year, month + 1, dayOfMonth).atTime(time.toLocalTime()).atZone(zone).toInstant().toEpochMilli()))
    }, time.year, time.monthValue - 1, time.dayOfMonth)
    picker.datePicker.maxDate = System.currentTimeMillis()
    picker.show()
}

private fun pickTime(context: Context, millis: Long, zone: ZoneId, hour24: Boolean, onSelected: (Long) -> Unit) {
    val time = Instant.ofEpochMilli(millis).atZone(zone)
    TimePickerDialog(context, { _, hour, minute ->
        onSelected(notLater(time.toLocalDate().atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()))
    }, time.hour, time.minute, hour24).show()
}

/** The sheet owns a value snapshot, never a live lookup that could silently replace its revision. */
private fun WorkRecord.snapshot(): String = JSONObject().put("id", id).put("revision", revision).put("segments", JSONArray().apply { segments.forEach { put(JSONObject().put("start", it.startMillis).put("end", it.endMillis).put("wage", it.hourlyWage)) } }).toString()
private fun recordFromSnapshot(value: String): WorkRecord = JSONObject(value).let { json ->
    val segments = json.getJSONArray("segments")
    WorkRecord(json.getString("id"), (0 until segments.length()).map { index -> segments.getJSONObject(index).let { Segment(it.getLong("start"), if (it.isNull("end")) null else it.getLong("end"), it.getInt("wage")) } }, json.getLong("revision"))
}
