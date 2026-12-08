package com.minseo.piyakbank.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.minseo.piyakbank.R
import com.minseo.piyakbank.core.DomainEngine
import com.minseo.piyakbank.core.EarningsCalculator
import com.minseo.piyakbank.platform.PiyakViewModel
import com.minseo.piyakbank.platform.ReminderScheduler
import com.minseo.piyakbank.platform.UiState
import com.minseo.piyakbank.platform.WorkProgressNotifier

private const val SUPPORT_EMAIL = "eric91405@gmail.com"
private const val SUPPORT_URL = "https://eric91405.github.io/piyak-bank-ios/support/"
private const val PRIVACY_URL = "https://eric91405.github.io/piyak-bank-ios/privacy-android/"

/** The minutes a reminder can wait, as on iPhone. A stored 120 from an earlier version still shows. */
private val ReminderChoices = listOf(15, 30, 60)

/** A Form's first section without a title sits this far under the bar, as the profile and guide cards do on iPhone. */
private val CardTopGap = 38.dp
/** From such a card to the next section title, less the section's own gap (26): iOS puts the title 28 below the card. */
private val CardSectionGap = 2.dp

/**
 * A NavigationLink push: the new page slides in from the right over the old one, which drifts a
 * third to the left; back runs the other way with the leaving page on top.
 */
internal fun pushTransition(forward: Boolean): ContentTransform {
    val spec = tween<IntOffset>(350, easing = FastOutSlowInEasing)
    return if (forward) ContentTransform(slideInHorizontally(spec) { it }, slideOutHorizontally(spec) { -it / 3 }, targetContentZIndex = 1f)
    else ContentTransform(slideInHorizontally(spec) { -it / 3 }, slideOutHorizontally(spec) { it }, targetContentZIndex = -1f)
}

private fun pageDepth(path: String) = if (path.isEmpty()) 0 else path.count { it == '/' } + 1

/**
 * 설정, laid out as the iPhone's Form: the profile sticker, then two menus whose rows push a page
 * of their own. The page is a path such as "work/widget", so back returns to the page it came from.
 */
@Composable
internal fun SettingsScreen(ui: UiState, viewModel: PiyakViewModel, onExport: (String) -> Unit, onRequestNotifications: () -> Unit, onRequestProgress: () -> Unit = {}) {
    val data = ui.data ?: return
    val context = LocalContext.current
    var wage by rememberSaveable { mutableStateOf(false) }
    var resetting by rememberSaveable { mutableStateOf(false) }
    var guide by rememberSaveable { mutableStateOf(false) }
    var mailFailed by rememberSaveable { mutableStateOf(false) }
    var linkFailed by rememberSaveable { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    // Each page keeps its scroll while a deeper page is open; a page left by back starts fresh next time.
    val pages = rememberSaveableStateHolder()
    fun back() {
        val current = page ?: return
        pages.removeState(current)
        page = current.substringBeforeLast('/', "").ifEmpty { null }
    }
    fun openPage(name: String) { page = page?.let { "$it/$name" } ?: name }
    BackHandler(page != null) { back() }
    fun launch(intent: Intent): Boolean = runCatching { context.startActivity(intent) }.isSuccess
    fun openLink(url: String) { if (!launch(Intent(Intent.ACTION_VIEW, Uri.parse(url)))) linkFailed = true }
    fun mail() {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$SUPPORT_EMAIL?subject=${Uri.encode("PiyakBank Support")}"))
        if (!launch(intent)) mailFailed = true
    }
    val version = remember(context) { appVersion(context) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // A medium-height sheet only where half the screen holds the whole editor.
        val halfSheet = maxHeight >= 560.dp && LocalDensity.current.fontScale < 1.3f
        AnimatedContent(
            targetState = page ?: "",
            modifier = Modifier.fillMaxSize(),
            transitionSpec = { pushTransition(pageDepth(targetState) > pageDepth(initialState)) },
            label = "settings page",
        ) { path ->
            pages.SaveableStateProvider(path) {
                // Opaque, so the page underneath never shows through while one slides over it.
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    when (val name = path.substringAfterLast('/')) {
                        "work" -> WorkPage(ui, viewModel, onBack = ::back, onWage = { wage = true }, onPage = ::openPage,
                            onRequestNotifications = onRequestNotifications, onRequestProgress = onRequestProgress,
                            openSystem = { if (!launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))) linkFailed = true })
                        "pay" -> FormPage("급여 계산", ::back) { PaySettingsForm(ui, viewModel, lead = true) }
                        "reward" -> RewardPage(onBack = ::back)
                        "data" -> DataPage(ui, viewModel, resetting, onBack = ::back, onExport = onExport, onReset = { resetting = it })
                        "help" -> HelpPage(onBack = ::back, onGuide = { guide = true })
                        "support" -> SupportPage(version, onBack = ::back, onPage = ::openPage, onMail = ::mail, onLink = ::openLink)
                        "privacy" -> PrivacyPolicyPage(onBack = ::back)
                        "widget", "watch", "font" -> ReadingPage(name, onBack = ::back)
                        else -> FormPage("설정", onBack = null) {
                            Spacer(Modifier.height(CardTopGap))
                            ProfileCard(DomainEngine.level(data), data.records.size)
                            Spacer(Modifier.height(CardSectionGap))
                            FormSection("나의 설정") {
                                MenuRow("근무 설정", "시급 · 알림 · 잠금화면", Sunflower, { MenuIcon(Icons.Outlined.Schedule) }) { openPage("work") }
                                MenuDivider()
                                MenuRow("급여 계산", "주휴수당 · 월급날 · 목표", Peach, { WonSymbol() }) { openPage("pay") }
                                MenuDivider()
                                MenuRow("꾸미기 보상", "적립 기준 · 레벨", Mint, { MenuIcon(Icons.Outlined.AutoAwesome) }) { openPage("reward") }
                                MenuDivider()
                                MenuRow("내 데이터", "내보내기 · 초기화", Lavender, { MenuIcon(Icons.Outlined.Inbox) }) { openPage("data") }
                            }
                            FormSection("도움말 및 정보") {
                                MenuRow("이용 안내", "주요 기능 사용법", Mint, { MenuIcon(Icons.AutoMirrored.Outlined.HelpOutline) }) { openPage("help") }
                                MenuDivider()
                                MenuRow("문의하기", "지원 연락처 · 앱 정보", Sunflower, { MenuIcon(Icons.Outlined.Email) }) { openPage("support") }
                                MenuDivider()
                                MenuRow("개인정보 처리방침", "정보 보관 · 삭제", Lavender, { MenuIcon(Icons.Outlined.PanTool) }) { openPage("privacy") }
                            }
                        }
                    }
                }
            }
        }
        if (wage) WageSheet(ui, viewModel, halfSheet, onDismiss = { wage = false })
    }
    // The tour again, over the whole screen as the iPhone's full-screen cover.
    if (guide) DensityAwareDialog(
        onDismissRequest = { guide = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) { UsageGuide(ui, replay = true, onFinish = { guide = false }) }
    if (mailFailed) IosAlert("메일 앱을 열 수 없어요", "‘이메일 주소 복사’를 눌러 사용 중인 메일 앱이나 웹메일에서 문의해 주세요.",
        listOf(IosAction("확인", bold = true) {}), onDismiss = { mailFailed = false })
    if (linkFailed) IosAlert("연결 앱을 확인해 주세요", "이 링크를 열 수 있는 앱이 없어요.",
        listOf(IosAction("확인", bold = true) {}), onDismiss = { linkFailed = false })
}

/** "1.1.0 (8)": the version name and its build number, as on iPhone. */
private fun appVersion(context: Context): String = runCatching {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    @Suppress("DEPRECATION")
    val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    "${info.versionName ?: "1.0"} ($code)"
}.getOrDefault("1.0")

/** 나와 삐약이: a yellow sticker on the page, a little narrower than the sections so its shadow ends at their edge. */
@Composable
private fun ProfileCard(level: Int, done: Int) {
    StickerBox(Modifier.fillMaxWidth().padding(end = 4.dp, bottom = 4.dp), color = Sunflower, radius = 22.dp, depth = 4.dp) {
        Row(Modifier.semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.app_mascot), null, Modifier.size(60.dp), contentScale = ContentScale.Fit)
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("나와 삐약이", style = TextStyle(fontFamily = Jua, fontSize = 22.sp, lineHeight = 28.sp), color = WarmInk)
                Text("Lv. $level · 완료한 근무 ${done}회", style = FormCaption.copy(fontWeight = FontWeight.Medium), color = WarmInk)
            }
        }
    }
}

/** A menu row: a small outlined sticker icon, the Jua title over a caption, and the chevron of a NavigationLink. */
@Composable
private fun MenuRow(title: String, detail: String, color: Color, icon: @Composable () -> Unit, onClick: () -> Unit) {
    val line = LocalSticker.current.line
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).stickerShape(color, line, 10.dp, 0.dp, 2.dp), contentAlignment = Alignment.Center) { icon() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = TextStyle(fontFamily = Jua, fontSize = 17.sp, lineHeight = 22.sp), color = MaterialTheme.colorScheme.onSurface)
            Text(detail, style = FormCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .7f))
    }
}

@Composable
private fun MenuIcon(icon: ImageVector) = Icon(icon, null, Modifier.size(19.dp), tint = WarmInk)

/** SF Symbols' wonsign.circle: ₩ in a ring, which Material has no icon for. */
@Composable
private fun WonSymbol() {
    // A fixed size, as the 34-point tile around it does not grow with the font either.
    val size = with(LocalDensity.current) { 11.dp.toSp() }
    Box(Modifier.size(19.dp).border(1.7.dp, WarmInk, CircleShape), contentAlignment = Alignment.Center) {
        Text("₩", style = TextStyle(fontSize = size, lineHeight = size, fontWeight = FontWeight.Bold), color = WarmInk)
    }
}

/** The hairline of a menu, from where the titles start. */
@Composable
private fun MenuDivider() = HorizontalDivider(Modifier.padding(start = 64.dp, end = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .35f))

/** A Form button with a symbol (Button(_:systemImage:)): icon and words in the accent, or red when it deletes. */
@Composable
private fun IconRow(icon: ImageVector, title: String, enabled: Boolean = true, color: Color? = null, onClick: () -> Unit) {
    val tint = if (!enabled) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f) else color ?: accent()
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(24.dp), tint = tint) }
        Text(title, style = FormBody, color = tint, modifier = Modifier.weight(1f))
    }
}

/** The hairline under an [IconRow], from where its words start. */
@Composable
private fun IconDivider() = HorizontalDivider(Modifier.padding(start = 56.dp, end = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .35f))

/** A row of plain words: body text by default, or a caption in the secondary colour. */
@Composable
private fun NoteRow(text: String, style: TextStyle = FormCaption, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    FormRow { Text(text, style = style, color = color, modifier = Modifier.weight(1f)) }
}

@Composable
private fun TextRow(text: String) = NoteRow(text, FormBody, MaterialTheme.colorScheme.onSurface)

/** A menu Picker: the title, then the value and the up-and-down chevrons in the secondary colour. */
@Composable
private fun PickerRow(title: String, value: String, enabled: Boolean, onClick: () -> Unit) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else .5f)
    FormRow(onClick = onClick, enabled = enabled) {
        Text(title, style = FormBody, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        Text(value, style = FormBody, color = tint)
        Icon(Icons.Rounded.UnfoldMore, null, Modifier.size(17.dp), tint = tint)
    }
}

/** 근무 설정: the wage, reminders, the lock screen notification, widgets and the watch, and the chick's motion. */
@Composable
private fun WorkPage(
    ui: UiState, viewModel: PiyakViewModel, onBack: () -> Unit, onWage: () -> Unit, onPage: (String) -> Unit,
    onRequestNotifications: () -> Unit, onRequestProgress: () -> Unit, openSystem: () -> Unit,
) {
    val data = ui.data ?: return
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var intervalMenu by remember { mutableStateOf(false) }
    var systemNotifications by remember { mutableStateOf(ReminderScheduler.notificationsAvailable(context)) }
    var progressAllowed by remember { mutableStateOf(WorkProgressNotifier.available(context)) }
    // The system settings can change while the app is away; read them again on return.
    DisposableEffect(owner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                systemNotifications = ReminderScheduler.notificationsAvailable(context)
                progressAllowed = WorkProgressNotifier.available(context)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(ui.settings.notificationsEnabled, ui.settings.progressNotification) {
        systemNotifications = ReminderScheduler.notificationsAvailable(context)
        progressAllowed = WorkProgressNotifier.available(context)
    }
    val running = data.active != null
    FormPage("근무 설정", onBack) {
        FormSection("근무", lead = true) {
            // The running shift keeps its wage; the ViewModel checks again before saving.
            FormRow(onClick = onWage, enabled = !ui.busy && !running) {
                Text("기본 시급", style = FormBody, color = if (running) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                Text(ui.settings.wage.toLong().won(), style = FormBody, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FormDivider()
            NoteRow("진행 중인 근무의 시급은 바뀌지 않아요. 종료 후 기록에서 수정할 수 있어요.")
        }
        FormSection("알림", "배터리 절약, 방해 금지, 제조사 설정에 따라 알림이 늦거나 표시되지 않을 수 있어요. 알림 도착 여부와 관계없이 근무 기록은 유지돼요.") {
            // On only once the permission is confirmed; off needs no permission.
            FormToggle("근무 중 알림", ui.settings.notificationsEnabled, enabled = !ui.busy) {
                if (it) onRequestNotifications() else viewModel.updateNotifications(false)
            }
            FormDivider()
            Box {
                PickerRow("알림 간격", "${ui.settings.reminderMinutes}분", enabled = ui.settings.notificationsEnabled && !ui.busy) { intervalMenu = true }
                if (intervalMenu) IosMenu(
                    ReminderChoices.map { minutes ->
                        IosAction("${minutes}분") { if (minutes != ui.settings.reminderMinutes) viewModel.updateReminderMinutes(minutes) }
                    },
                    onDismiss = { intervalMenu = false },
                    selected = ReminderChoices.indexOf(ui.settings.reminderMinutes).takeIf { it >= 0 },
                )
            }
            FormDivider()
            FormValue("시스템 권한", if (systemNotifications) "허용됨" else "꺼져 있음")
            FormDivider()
            FormButton("시스템 알림 설정 열기", onClick = openSystem)
        }
        FormSection(
            "잠금화면 · 알림창",
            "근무 중에는 휴식을 뺀 근무 시간과 시급, 잠깐 쉬기·근무 마치기 버튼을 보여 줘요. 근무 마치기는 잠금을 해제해야 실행돼요. 알림을 밀어서 지우면 그 근무가 끝날 때까지 다시 뜨지 않아요.",
        ) {
            FormToggle("잠금화면에 근무 표시", ui.settings.progressNotification, enabled = !ui.busy) {
                if (it) onRequestProgress() else viewModel.updateProgressNotification(false)
            }
            if (ui.settings.progressNotification && !progressAllowed) {
                FormDivider()
                NoteRow("시스템 설정에서 삐약뱅크의 ‘근무 진행 표시’ 알림이 꺼져 있어요.")
            }
        }
        FormSection("위젯과 Wear OS", "앱을 열지 않고 홈 화면, 빠른 설정, 연결된 시계에서 근무를 시작하거나 쉬어요. 시작할 때는 기본 시급을 써요.") {
            FormLink("위젯과 빠른 설정") { onPage("widget") }
            FormDivider()
            FormLink("Wear OS에서 함께하기") { onPage("watch") }
        }
        FormSection("화면", "움직임을 줄이면 배터리 사용도 줄어들어요.") {
            FormToggle("삐약이 움직임", ui.settings.animationEnabled, enabled = !ui.busy) { viewModel.updateAnimation(it) }
        }
    }
}

/** 기본 시급: a medium sheet with the field, its note and 저장, as the iPhone's WagePreferenceView. */
@Composable
private fun WageSheet(ui: UiState, viewModel: PiyakViewModel, half: Boolean, onDismiss: () -> Unit) {
    var value by rememberSaveable { mutableStateOf(ui.settings.wage.toString()) }
    var submittedAt by rememberSaveable { mutableStateOf<Long?>(null) }
    val valid = value.toIntOrNull()?.let { it in 1..EarningsCalculator.maximumWage } == true
    val running = ui.data?.active != null
    val focus = LocalFocusManager.current
    ActionCompletion(ui, submittedAt, onDismiss)
    // A new sheet when the room for a half one comes or goes; the draft lives out here.
    key(half) {
        IosSheet("기본 시급", onDismiss = onDismiss, leading = SheetAction("취소", enabled = !ui.busy) { onDismiss() }, half = half, dismissible = !ui.busy) {
            FormSection(lead = true) {
                FormRow {
                    BasicTextField(
                        value = value, onValueChange = { value = it.filter(Char::isDigit).take(8) },
                        modifier = Modifier.weight(1f).semantics { contentDescription = "시급 (원)" },
                        enabled = !ui.busy, singleLine = true,
                        textStyle = FormBody.copy(color = MaterialTheme.colorScheme.onSurface),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        cursorBrush = SolidColor(accent()),
                        decorationBox = { field ->
                            Box {
                                if (value.isEmpty()) Text("시급 (원)", style = FormBody, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                field()
                            }
                        },
                    )
                }
                FormDivider()
                NoteRow("1~1,000,000원 · 다음 근무의 예상 수익에 적용돼요. 꾸미기 포인트에는 영향을 주지 않아요.", FormFootnote)
                FormDivider()
                FormButton("저장", enabled = valid && !ui.busy && !running) {
                    focus.clearFocus()
                    submittedAt = ui.actionRevision
                    viewModel.updateWage(value.toInt())
                }
            }
        }
    }
}

/** 꾸미기 보상: how points are earned, and how the chick grows. */
@Composable
private fun RewardPage(onBack: () -> Unit) {
    FormPage("꾸미기 보상", onBack) {
        FormSection("꾸미기 보상", lead = true) {
            FormValue("타이머 근무", "10분에 100P")
            FormDivider()
            FormValue("하루 적립 한도", "4,800 P")
            FormDivider()
            FormValue("하루 기준", "한국 시간 00시")
            FormDivider()
            NoteRow("시급과 무관하며 휴식은 제외해요. 기록을 직접 추가·수정해도 보상이 늘지 않고, 이미 받은 포인트와 레벨은 기록을 수정·삭제해도 유지돼요.")
            FormDivider()
            NoteRow("한 타이머의 보상은 누적 유급 근무 24시간까지만 계산해요. 그 뒤에도 예상 수익은 계속 기록되며, 보상을 다시 모으려면 근무를 마치고 새로 시작해 주세요. 새로 시작해도 하루 적립 한도는 유지돼요.")
        }
        FormSection("삐약이의 성장") {
            TextRow("누적 타이머 보상 4,800P마다 한 레벨씩 자라요. 포인트를 사용해도 레벨은 줄지 않아요.")
            FormDivider()
            NoteRow("포인트는 방 꾸미기용이며 현금 가치나 송금·인출 기능이 없어요.", FormFootnote)
        }
    }
}

/** 내 데이터: the two CSV exports and the reset, which asks once before it deletes. */
@Composable
private fun DataPage(ui: UiState, viewModel: PiyakViewModel, resetting: Boolean, onBack: () -> Unit, onExport: (String) -> Unit, onReset: (Boolean) -> Unit) {
    // iOS attaches the confirmationDialog to the whole Form, so the popover is placed against the page.
    Box(Modifier.fillMaxSize()) {
        FormPage("내 데이터", onBack) {
            FormSection("내보내기", lead = true) {
                IconRow(Icons.Rounded.IosShare, "근무 기록 CSV 내보내기", enabled = !ui.busy) { onExport("records") }
                IconDivider()
                IconRow(Icons.AutoMirrored.Rounded.ListAlt, "포인트 원장 CSV 내보내기", enabled = !ui.busy) { onExport("points") }
            }
            FormSection("초기화", "근무 기록, 포인트와 보유 아이템을 모두 삭제해요. CSV는 열람·보관용이며 앱으로 다시 가져올 수 없어요.") {
                IconRow(Icons.Outlined.Delete, "모든 기록 초기화", enabled = !ui.busy, color = iosRed()) { onReset(true) }
            }
        }
        if (resetting) IosConfirm(
            "모든 근무와 포인트를 지울까요?",
            "진행 중인 근무, 기록, 포인트, 구매한 아이템을 삭제하고 기본 방으로 돌아가요. 되돌릴 수 없으니 먼저 CSV로 내보내 주세요.",
            listOf(IosAction("모든 데이터 삭제", destructive = true, enabled = !ui.busy) { viewModel.reset() }),
            onDismiss = { onReset(false) },
        )
    }
}

/** 문의하기: how to reach the operator, and the app's details. */
@Composable
private fun SupportPage(version: String, onBack: () -> Unit, onPage: (String) -> Unit, onMail: () -> Unit, onLink: (String) -> Unit) {
    val context = LocalContext.current
    var copied by rememberSaveable { mutableStateOf(false) }
    FormPage("문의하기", onBack) {
        FormSection("도움이 필요하신가요?", lead = true, footer = "문의할 때 앱 버전과 불편했던 상황을 알려주시면 도움이 돼요. 시급이나 근무 기록을 첨부하지 않아도 돼요.") {
            IconRow(Icons.Outlined.Email, "이메일로 문의하기", onClick = onMail)
            IconDivider()
            IconRow(Icons.Outlined.ContentCopy, if (copied) "이메일 주소를 복사했어요" else "이메일 주소 복사") {
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("삐약뱅크 지원 이메일", SUPPORT_EMAIL))
                copied = true
            }
            IconDivider()
            FormRow { SelectionContainer { Text(SUPPORT_EMAIL, style = FormFootnote, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            FormDivider()
            FormButton("지원 페이지") { onLink(SUPPORT_URL) }
        }
        FormSection("앱 정보") {
            FormValue("앱", "삐약뱅크")
            FormDivider()
            FormValue("버전", version)
            FormDivider()
            FormValue("운영자", "김민서")
            FormDivider()
            FormLink("글꼴 라이선스") { onPage("font") }
        }
    }
}

/** The mint sticker that opens the first-run guide again. */
@Composable
private fun GuideCard(onClick: () -> Unit) {
    val line = LocalSticker.current.line
    StickerBox(Modifier.fillMaxWidth().padding(end = 4.dp, bottom = 4.dp), color = Mint, radius = 22.dp, depth = 4.dp,
        inner = Modifier.clickable(role = Role.Button, onClick = onClick)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).stickerShape(Color.White, line, 16.dp, 0.dp, 2.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.SmartDisplay, null, Modifier.size(26.dp), tint = WarmInk)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("처음 사용 가이드 다시 보기", style = TextStyle(fontFamily = Jua, fontSize = 18.sp, lineHeight = 22.sp), color = WarmInk)
                Text("삐약뱅크와 Wear OS 사용법을 3D로 만나요", style = FormCaption, color = WarmInk)
            }
        }
    }
}

/** 이용 안내, section by section as the iPhone's HelpView, in this phone's terms. */
private val HelpSections = listOf(
    "어떤 앱인가요?" to listOf(
        "근무 시간을 기록하고, 예상 수익을 확인하며 병아리의 방을 꾸미는 앱이에요. 실제 은행이나 급여 지급 서비스가 아니에요.",
    ),
    "예상 수익과 포인트" to listOf(
        "오늘 예상 수익과 보유 포인트는 홈에서 확인해요. 날짜별 근무 기록과 수익은 기록 탭에서 볼 수 있어요.",
        "시급 × 유급 근무 시간을 계산해요. 휴식은 제외하고, 1원 미만은 근무 전체에서 한 번 버림 처리해요. 자정을 넘으면 날짜별로 나누며 나눈 금액의 합계는 전체 금액과 같아요. 세금, 연장·야간 수당 등은 계산하지 않아요.",
        "기록 탭의 예상 주휴수당은 한 주 15시간 이상 근무했을 때 (주 근무시간 ÷ 40, 최대 1) × 8시간 × 그 주 평균 시급으로 계산한 세전 참고치예요. 예상 수익 합계에는 더하지 않으며, 실제 지급은 근로계약과 사업장에 따라 달라요. 월급날·정산 기간·목표 수익은 설정 → 급여 계산에서 정해요.",
        "꾸미기 보상은 시급·예상 수익과 별개예요. 휴식을 뺀 타이머 근무 10분에 100P, 하루 최대 4,800P까지 근무를 마칠 때 적립해요. 한도를 채운 뒤에도 근무 시간과 예상 수익은 계속 기록돼요. P는 방 꾸미기용 가상 포인트이며 현금 가치가 없어요.",
        "한국 시간 00시를 하루의 기준으로 삼고, 같은 날의 타이머 근무 시간을 합쳐 6초당 1P로 계산해요. 짧게 여러 번 근무해도 같은 날짜 안에서는 남은 초가 합산돼요. 날짜가 바뀌면 날짜별로 나눠 각 날짜의 한도를 적용해요.",
        "타이머를 오래 켜 둔 경우를 대비해 한 타이머의 보상 계산은 누적 유급 근무 24시간으로 제한해요. 그 뒤에도 근무 시간과 예상 수익은 계속 기록돼요. 보상을 다시 모으려면 근무를 마친 뒤 새로 시작해 주세요. 새로 시작해도 이미 사용한 하루 적립 한도는 초기화되지 않아요.",
        "직접 추가하거나 수정한 근무는 예상 수익에만 반영돼요. 이미 받은 포인트는 별도 보상 내역으로 남아 기록을 수정·삭제해도 유지되며, 같은 기록을 다시 추가해도 보상이 늘지 않아요.",
        "누적 타이머 보상 4,800P마다 한 레벨씩 자라요. 하루 한도 안에서 인정된 유급 근무 8시간에 해당해요. 포인트를 사용해도 레벨은 줄지 않아요.",
    ),
    "워치와 위젯" to listOf(
        "Wear OS 시계의 시작·휴식·종료는 휴대폰과 연결되어 있어야 해요. 휴대폰에 저장한 시급을 사용하며, 휴대폰의 확인을 받은 뒤 상태가 바뀌어요. 연결이 끊기면 마지막으로 받은 상태를 기준으로 예상치를 표시해요.",
        "휴대폰 홈 화면 위젯은 오늘의 예상 수익과 근무 상태를 표시해요. 실제 갱신 시점은 Android가 정해요. 가장 최신 기록은 앱에서 확인해 주세요. 위젯의 버튼으로 앱을 열지 않고 근무를 시작하거나 쉬고 다시 시작할 수 있어요. Wear OS 타일과 컴플리케이션은 제공하지 않아요.",
        "‘잠금화면에 근무 표시’를 켜 두면 근무 중에는 잠금화면과 알림창에 휴식을 뺀 근무 시간이 흐르고, 잠깐 쉬기·근무 마치기 버튼이 보여요. 근무 마치기는 기기 잠금을 해제해야 실행돼요. 잠금화면에 시급이 보이는 게 싫다면 설정 → 근무 설정에서 끌 수 있어요. 빠른 설정에 ‘삐약이와 근무’ 타일을 넣어 앱을 열지 않고 근무를 시작하거나 마칠 수도 있어요.",
    ),
    "내 기록 보관하기" to listOf(
        "계정을 만들지 않아도 모든 핵심 기능을 사용할 수 있어요. 기록은 기기에 저장되니 앱을 지우기 전 CSV로 내보내 주세요. CSV는 열람·보관용이며 이 버전에서는 가져오기를 지원하지 않아요. 여러 기기 사이의 클라우드 동기화도 제공하지 않아요.",
    ),
    "삐약이와 놀기" to listOf(
        "홈에서 삐약이를 누르면 인사하거나 장착한 가구와 함께 놀아요. 꾸미기에서 장착한 가구에 따라 행동이 달라져요. 오른쪽 핀 버튼(갈 곳)을 누르고 한 곳을 고르면 삐약이가 그 자리로 걸어가고, 거기서 간식이나 소품을 살 수 있어요.",
    ),
)

/** 삐약뱅크 이용 안내: the guide card on the page, then one sentence per row. */
@Composable
private fun HelpPage(onBack: () -> Unit, onGuide: () -> Unit) {
    FormPage("삐약뱅크 이용 안내", onBack) {
        Spacer(Modifier.height(CardTopGap))
        GuideCard(onGuide)
        Spacer(Modifier.height(CardSectionGap))
        HelpSections.forEach { (header, rows) ->
            FormSection(header) {
                rows.forEachIndexed { index, text ->
                    if (index > 0) FormDivider()
                    TextRow(text)
                }
            }
        }
    }
}

/** The Android-only reading pages: the widget and quick settings, the watch, and the font's licence. */
@Composable
private fun ReadingPage(page: String, onBack: () -> Unit) {
    val context = LocalContext.current
    // The licence travels with the font, inside the app.
    val license = remember(page) {
        if (page != "font") "" else runCatching { context.assets.open("licenses/Jua-OFL.txt").bufferedReader().use { it.readText().trim() } }
            .getOrDefault("SIL Open Font License, Version 1.1")
    }
    val (title, sections) = when (page) {
        "widget" -> "위젯과 빠른 설정" to listOf(
            "홈 화면에 놓기" to "휴대폰 홈 화면의 빈 곳을 길게 누르고 위젯에서 삐약뱅크를 찾아 추가해 주세요. 기기나 런처에 따라 메뉴 이름이 다를 수 있어요.",
            "한눈에 보는 오늘" to "오늘의 예상 수익과 최근 근무 상태를 표시해요. 위젯을 누르면 앱에서 최신 정보를 확인할 수 있어요.",
            "위젯에서 바로 출근" to "위젯의 버튼으로 앱을 열지 않고 근무를 시작하거나 잠깐 쉬고 다시 일할 수 있어요. 시작할 때는 기본 시급을 써요. 근무 마치기는 기록을 저장하는 일이라 위젯에는 두지 않았어요.",
            "빠른 설정에 넣기" to "화면 위에서 빠른 설정을 내려 편집을 누르고 ‘삐약이와 근무’를 끌어다 놓아 주세요. 켜면 기본 시급으로 근무를 시작하고, 끄면 근무를 마쳐요. 화면이 잠겨 있으면 잠금을 해제한 뒤에 마쳐요.",
            "갱신 시간" to "위젯은 근무 상태가 바뀔 때와 Android가 허용한 주기에 갱신돼요. 초 단위로 움직이지 않으며, 절전 상태에서는 표시가 늦을 수 있어요. 그 사이 근무가 바뀌었다면 버튼은 아무것도 바꾸지 않고 알려 드려요. 정확한 현재 수익은 앱에서 확인해 주세요.",
        )
        "watch" -> "Wear OS에서 함께하기" to listOf(
            "휴대폰과 연결해 주세요" to "호환되는 Wear OS 시계를 Android 휴대폰과 연결하고 시계에도 삐약뱅크를 설치해 주세요. 휴대폰에서 첫 설정을 끝내면 근무 정보를 확인할 수 있어요.",
            "손목에서 근무 관리" to "연결된 시계에서 현재 근무를 확인하고 시작, 휴식, 재개, 종료를 요청할 수 있어요. 근무와 포인트의 원본은 휴대폰에 보관돼요.",
            "연결이 끊겼을 때" to "연결되지 않았을 때는 표시가 최신이 아닐 수 있어요. 시계에 표시된 갱신 상태를 확인하고, 휴대폰 앱에서 실제 기록을 확인해 주세요. 같은 동작을 반복하지 않고 응답을 기다려 주세요.",
        )
        else -> "글꼴 라이선스" to listOf(
            "Jua 글꼴" to "제목과 버튼에 쓰는 글꼴은 Jua예요. SIL Open Font License 1.1에 따라 앱에 담아 함께 배포해요.",
            "라이선스 전문" to license,
        )
    }
    FormPage(title, onBack) {
        sections.forEachIndexed { index, (header, text) -> FormSection(header, lead = index == 0) { TextRow(text) } }
    }
}

/**
 * 개인정보 처리방침 in the iPhone's six sections, with what the Android app and its watch app do.
 * Also opened from the last onboarding step.
 */
@Composable
internal fun PrivacyPolicyPage(onBack: () -> Unit) {
    val context = LocalContext.current
    var failed by rememberSaveable { mutableStateOf(false) }
    fun open(uri: String, intent: Intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri))) {
        if (runCatching { context.startActivity(intent) }.isFailure) failed = true
    }
    FormPage("개인정보 처리방침", onBack) {
        FormSection("개인정보 처리방침", lead = true) {
            NoteRow("시행일: 2026년 9월 21일 · 운영자: 김민서", color = MaterialTheme.colorScheme.onSurface)
            FormDivider()
            FormButton("웹에서 처리방침 보기") { open(PRIVACY_URL) }
            FormDivider()
            TextRow("삐약뱅크는 회원가입 없이 근무 시간을 기록하고 가상 포인트로 방을 꾸미는 앱입니다. 앱에 광고·분석·추적 SDK와 개발자 서버는 없으며 개발자가 앱의 근무 기록을 수집하지 않습니다. Android 휴대폰·태블릿 앱과 동반 Wear OS 앱에 적용되는 안내입니다.")
        }
        FormSection("기기에 저장하는 정보") {
            TextRow("입력한 시급, 근무·휴식 시각, 예상 수익, 포인트 거래 내역, 보유·장착 아이템, 연 장소와 간식·텃밭 기록, 받은 근무 배지, 설정(월급날·정산 시작일·목표 수익 포함)을 앱 전용 저장소에 보관합니다. 시간 보상과 중복 정산 방지를 위해 측정 시간 구간, 기기 부팅 횟수·경과 시간 기준값, 확정 보상 내역, 처리한 워치 명령 식별자를 저장합니다. 보상 계산에는 시급을 사용하지 않습니다.")
            FormDivider()
            TextRow("홈 화면 위젯은 같은 기기에 저장한 기록에서 계산한 예상 수익·근무 상태·포인트와 갱신 시각을 표시합니다. 위젯의 버튼과 빠른 설정 타일은 같은 기기의 앱에 근무 시작·휴식·재개·종료를 전달할 뿐이며 다른 곳으로 정보를 보내지 않습니다.")
            FormDivider()
            TextRow("‘잠금화면에 근무 표시’는 처음 시작할 때 켜지고(Android 13 이상에서는 알림을 허용한 경우에만) 설정에서 끌 수 있습니다. 켜져 있으면 근무하는 동안 알림에 휴식을 뺀 근무 시간과 시급을, 쉬는 중이거나 근무를 마친 직후에는 그 근무의 예상 수익을 표시합니다. 기기에서 잠금화면의 민감한 알림 내용을 숨기도록 설정했다면 시급과 금액을 뺀 내용만 보입니다. 이 알림은 기기 안에서 만들어지며 개발자에게 전송되지 않습니다.")
        }
        FormSection("선택 기능과 공유") {
            TextRow("워치를 연결해 사용하면 근무 상태와 제어 명령, 오늘의 예상 수익, 기본 시급, 잔액·레벨, 장착 아이템 식별자를 연결된 Android 휴대폰과 Wear OS 워치 사이에 전달합니다. 전체 근무 기록 원문은 워치에 전송하지 않습니다. 워치 화면에는 마지막으로 받은 상태가 앱 실행 중 표시되며, 새로 연결할 때 최신 상태를 요청합니다.")
            FormDivider()
            // The Data Layer may relay through Google's cloud, so the data does not always stay on the devices.
            TextRow("통신은 Google Play services의 Wearable Data Layer를 사용합니다. Bluetooth 연결을 이용할 수 있고, 연결 환경에 따라 Google 서버를 통한 종단간 암호화 중계를 사용할 수 있습니다. 개발자 서버로 보내거나 개발자가 열람하는 방식은 아닙니다. Wear OS 기능은 Android 휴대폰과의 연결이 필요하며 iPhone 앱과 동기화하지 않습니다.")
            FormDivider()
            TextRow("알림은 사용자가 켰을 때만 권한을 요청하며 거부해도 근무 기록과 꾸미기 기능을 사용할 수 있습니다. 정확한 알람·위치·연락처·카메라·마이크·사진 접근 권한은 요청하지 않습니다.")
            FormDivider()
            TextRow("CSV 내보내기를 선택하면 사용자가 지정한 문서 제공자나 저장 위치에 파일을 씁니다. 옥상 정원에서 찍은 삐약이 사진도 저장을 선택했을 때만 사용자가 지정한 위치에 PNG 파일로 쓰며, 앱은 기기의 사진 보관함을 읽지 않습니다. 이후 파일 관리는 선택한 서비스의 정책을 따릅니다. CSV는 보관·열람용이며 가져오기 기능은 제공하지 않습니다. 앱은 Android 자동 클라우드 백업과 앱 데이터의 기기 간 자동 전송에서 자체 저장소를 제외하도록 설정합니다. 별도의 클라우드 동기화나 iOS 데이터 자동 이전은 지원하지 않습니다.")
        }
        FormSection("보관과 삭제") {
            TextRow("개별 근무 기록을 수정·삭제해도 확정 보상과 중복 적립 방지를 위한 보상 내역은 남습니다.")
            FormDivider()
            TextRow("설정 → 내 데이터 → ‘모든 기록 초기화’는 근무 기록·포인트·보상 내역·보유 아이템·사용자 설정을 초기화하고 기본 제공 아이템으로 돌아갑니다. 초기화된 상태는 다음 연결 때 워치에 전달됩니다. 앱을 삭제하면 앱 전용 데이터도 삭제됩니다. 내보낸 CSV는 별도로 삭제해야 합니다.")
        }
        FormSection("지원 문의") {
            TextRow("이메일 문의를 보내면 이메일 주소와 사용자가 작성한 내용을 문의 처리에 사용합니다. 근무 기록이나 시급을 첨부하지 않아도 됩니다. 문의는 처리 완료 후 1년 이내 삭제하며 법령상 보관 의무가 있으면 해당 기간을 따릅니다. 정보 열람·삭제 문의도 아래 주소로 요청할 수 있습니다.")
            FormDivider()
            FormButton(SUPPORT_EMAIL) { open("", Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$SUPPORT_EMAIL"))) }
        }
        FormSection("변경 안내") {
            TextRow("기능·처리 항목이 바뀌면 이 방침과 앱의 안내를 갱신합니다. 유료 기능을 추가하는 경우 결제 관련 안내를 별도로 제공합니다.")
        }
    }
    if (failed) IosAlert("연결 앱을 확인해 주세요", "이 링크를 열 수 있는 앱이 없어요. 지원 이메일은 $SUPPORT_EMAIL 이에요.",
        listOf(IosAction("확인", bold = true) {}), onDismiss = { failed = false })
}
