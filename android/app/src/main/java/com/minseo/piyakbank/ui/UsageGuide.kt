package com.minseo.piyakbank.ui

import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PhonelinkRing
import androidx.compose.material.icons.rounded.WatchLater
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.minseo.piyakbank.R
import com.minseo.piyakbank.core.Catalog
import com.minseo.piyakbank.core.OwnedItem
import com.minseo.piyakbank.platform.UiState
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** The four pages of the guide, word for word as the iPhone's UsageGuideView; the watch page speaks of Wear OS. */
internal enum class GuidePage(
    val eyebrow: String, val title: String, val detail: String,
    /** The label on the 3D panel, and its symbol. */
    val stage: String, val symbol: ImageVector,
    val tint: Color,
) {
    WELCOME(
        "반가워요, 우리는 삐약뱅크예요", "일하는 나에게,\n작은 친구 하나.",
        "근무 시간을 기록하고 예상 수익을 확인하며, 삐약이의 작은 세상을 꾸미는 앱이에요.",
        "삐약이와 함께", Icons.Rounded.Favorite, Lavender,
    ),
    WORK(
        "나의 시간을 소중하게", "일한 시간을\n차곡차곡 기록해요",
        "근무를 시작하고, 쉴 때는 잠깐 휴식. 마친 근무와 예상 수익은 기록 탭에서 확인해요.",
        "삐약이와 함께", Icons.Rounded.WatchLater, Mint,
    ),
    WATCH(
        "손목 위에서도 함께", "Wear OS 시계에서도\n삐약이와 함께해요",
        "손목에서 예상 수익을 확인하고, 근무 시작·휴식·재개·마침까지 할 수 있어요.",
        "휴대폰 + Wear OS", Icons.Rounded.Watch, Lavender,
    ),
    DECORATE(
        "일하는 하루에 작은 즐거움", "차곡차곡 모아서,\n나만의 작은 방으로",
        "타이머로 일한 만큼 꾸미기 포인트를 모아요. 마음에 드는 옷과 가구로 삐약이의 방을 채워요.",
        "삐약이와 함께", Icons.Rounded.AutoAwesome, Mint,
    ),
}

private val ExampleAmounts = listOf(0L, 1_250L, 1_250L, 1_250L, 2_500L, 2_500L)
private val ExampleStates = listOf("근무 시작", "일하는 중", "잠깐 휴식", "계속 일하기", "일하는 중", "근무 마침")

/** The stage plays this long, then rests in its last pose, as the iPhone's 5.6-second scene. */
private const val SETTLED = 5.6f

/**
 * The first-run tour, also opened again from 이용 안내 (`replay`, with an X and 가이드 마치기).
 * It only shows; nothing here is saved.
 */
@Composable
internal fun UsageGuide(ui: UiState, replay: Boolean, initialPage: Int = 0, onFinish: () -> Unit) {
    val pages = GuidePage.entries
    var index by rememberSaveable { mutableIntStateOf(initialPage.coerceIn(0, pages.lastIndex)) }
    val page = pages[index]
    val motion = rememberGuideMotion(ui.settings.animationEnabled)
    val large = LocalDensity.current.fontScale >= 1.5f
    val scroll = rememberScrollState()
    fun move(by: Int) { index = (index + by).coerceIn(0, pages.lastIndex) }
    val turn by rememberUpdatedState<(Int) -> Unit>(::move)
    // The example card counts through a shift every 0.9 seconds; with motion off it shows the last beat.
    var beat by remember(index) { mutableIntStateOf(if (motion) 0 else 5) }
    LaunchedEffect(index, motion) {
        if (page != GuidePage.WORK || !motion) { beat = 5; return@LaunchedEffect }
        beat = 0
        for (next in 1..5) { delay(900); beat = next }
    }
    LaunchedEffect(index) { scroll.scrollTo(0) }
    BackHandler(!replay && index > 0) { move(-1) }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val heroHeight = if (large) 210.dp else (maxHeight * .43f).coerceIn(235.dp, 380.dp)
            Column(Modifier.fillMaxSize()) {
                GuideHeader(index, pages.size, large, replay, onFinish)
                Column(
                    Modifier.weight(1f).fillMaxWidth()
                        // A sideways swipe of 35 points turns the page, alongside the scrolling (simultaneousGesture).
                        .pointerInput(Unit) {
                            val threshold = 35.dp.toPx()
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                var end = down.position
                                while (true) {
                                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                                    end = change.position
                                    if (!change.pressed) break
                                }
                                val dx = end.x - down.position.x
                                val dy = end.y - down.position.y
                                if (abs(dx) > threshold && abs(dx) > abs(dy) * 1.5f) turn(if (dx < 0) 1 else -1)
                            }
                        }
                        .verticalScroll(scroll),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        GuideHero(ui, page, heroHeight, motion, large, beat)
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            // The eyebrow as a small sticker in the page colour.
                            Text(page.eyebrow, style = TextStyle(fontFamily = Jua, fontSize = 15.sp, lineHeight = 20.sp), color = WarmInk, textAlign = TextAlign.Center,
                                modifier = Modifier.sticker(page.tint, radius = 12.dp, depth = 2.dp, width = 2.dp).padding(horizontal = 12.dp, vertical = 5.dp))
                            // Read out when the page changes, as the iPhone moves VoiceOver to the title.
                            Text(page.title, style = TextStyle(fontFamily = Jua, fontSize = 34.sp, lineHeight = 41.sp), color = MaterialTheme.colorScheme.onBackground,
                                textAlign = TextAlign.Center, modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite })
                            Text(page.detail, style = FormBody, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        }
                        GuideNotes(page, large, beat)
                    }
                }
                GuideFooter(index, index == pages.lastIndex, replay, onBack = { move(-1) }, onNext = { if (index == pages.lastIndex) onFinish() else move(1) })
            }
        }
    }
}

/** Whether the stage may move: the app's own setting, and not with animations off, in battery saver or when the phone is hot. */
@Composable
private fun rememberGuideMotion(enabled: Boolean): Boolean {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    fun allowed(): Boolean {
        val scale = runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f)
        val power = context.getSystemService(PowerManager::class.java)
        val saving = power?.isPowerSaveMode == true
        val hot = Build.VERSION.SDK_INT >= 29 && power != null && power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
        return scale > 0f && !saving && !hot
    }
    var system by remember { mutableStateOf(allowed()) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) system = allowed() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return enabled && system
}

/** 삐약뱅크 사용 가이드, the page dots and "1 / 4"; the X only when the guide is opened again. */
@Composable
private fun GuideHeader(index: Int, count: Int, large: Boolean, replay: Boolean, onClose: () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (large) GuidePosition(index, count)
                else Text("삐약뱅크 사용 가이드", style = FormCaption.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurfaceVariant)
                // The current page is an outlined yellow pill.
                val line = LocalSticker.current.line
                Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(count) { dot ->
                        if (dot == index) Box(Modifier.size(28.dp, 10.dp).background(Sunflower, CircleShape).border(2.dp, line, CircleShape))
                        else Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .3f), CircleShape))
                    }
                }
            }
            if (!large) GuidePosition(index, count)
            if (replay) Box(
                Modifier.size(44.dp).sticker(MaterialTheme.colorScheme.surface, radius = 22.dp, depth = 2.dp).clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Close, "가이드 닫기", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onBackground) }
        }
    }
}

@Composable
private fun GuidePosition(index: Int, count: Int) {
    Text("${index + 1} / $count", style = FormSubheadline.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onBackground, maxLines = 1, softWrap = false,
        modifier = Modifier.clearAndSetSemantics { contentDescription = "전체 ${count}장 중 ${index + 1}번째 안내" })
}

/** The 3D panel: the chick's room on the first and last page, a drawn stand-in for the clock and the devices between. */
@Composable
private fun GuideHero(ui: UiState, page: GuidePage, height: Dp, motion: Boolean, large: Boolean, beat: Int) {
    val time = rememberStageTime(page, motion)
    Box(Modifier.fillMaxWidth().height(height)) {
        Box(Modifier.matchParentSize().clearAndSetSemantics {}) {
            when (page) {
                GuidePage.WELCOME, GuidePage.DECORATE -> GuideRoom(ui, page == GuidePage.DECORATE, motion, page.tint, Modifier.matchParentSize())
                else -> Box(Modifier.matchParentSize().stickerPanel(36.dp).background(page.tint)) {
                    if (page == GuidePage.WORK) ClockStage(time) else DeviceStage(time)
                }
            }
            // Only to look at, as on iPhone: a touch here scrolls or turns the page instead of reaching the room.
            Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } })
            if (!large) GuideChip(page, Modifier.align(Alignment.TopStart).padding(16.dp))
        }
        if (page == GuidePage.WORK && !large) WorkExample(beat, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(14.dp))
    }
}

/** The guide's own room: the starter items, and on the decorate page the sofa, beret and frame, as on iPhone. Nothing is saved. */
@Composable
private fun GuideRoom(ui: UiState, decorate: Boolean, motion: Boolean, tint: Color, modifier: Modifier) {
    val data = ui.data ?: return
    val owned = remember(decorate) {
        Catalog.items.filter { it.defaultOwned }.map { OwnedItem(it.id, 0L, true) } +
            (if (decorate) listOf("bigFurniture.sofa", "headTop.beret", "wallDeco.frame").map { OwnedItem(it, 0L, true) } else emptyList())
    }
    // A flat panel of the page's colour, as the other pages and the iPhone guide.
    ShopRoom(ui.copy(data = data.copy(owned = owned, active = null), settings = ui.settings.copy(animationEnabled = motion, layouts = "")), modifier, paper = tint, radius = 36.dp)
}

@Composable
private fun GuideChip(page: GuidePage, modifier: Modifier) {
    Row(
        modifier.sticker(Color.White, radius = 999.dp, depth = 2.dp, width = 2.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(page.symbol, null, Modifier.size(15.dp), tint = WarmInk)
        Text(page.stage, style = TextStyle(fontFamily = Jua, fontSize = 13.sp, lineHeight = 16.sp), color = WarmInk)
    }
}

/** A small copy of the yellow work card, counting through an example shift. */
@Composable
private fun WorkExample(beat: Int, modifier: Modifier = Modifier) {
    Row(
        modifier.sticker(Sunflower, radius = 20.dp, depth = 3.dp).padding(14.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("예상 수익 · 사용 예시", style = FormCaption.copy(fontWeight = FontWeight.Medium), color = WarmInk)
            Text(ExampleAmounts[beat].won(), style = TextStyle(fontFamily = Jua, fontSize = 28.sp, lineHeight = 34.sp), color = WarmInk)
        }
        // The state as the dark tag of the home work card.
        Text(ExampleStates[beat], style = TextStyle(fontFamily = Jua, fontSize = 15.sp, lineHeight = 20.sp), color = Sunflower,
            modifier = Modifier.background(WarmInk, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

@Composable
private fun GuideLabel(icon: ImageVector, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = FormFootnote, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What each page adds under its words. */
@Composable
private fun GuideNotes(page: GuidePage, large: Boolean, beat: Int) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    when (page) {
        GuidePage.WELCOME -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Verified, null, Modifier.size(17.dp), tint = secondary)
            Text("회원가입 없이 · 광고 없이", style = FormSubheadline, color = secondary)
        }
        GuidePage.WORK -> Column(verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // With very large text the example leaves the panel for the page.
            if (large) WorkExample(beat, Modifier.fillMaxWidth())
            Text("입력한 시급 × 휴식을 뺀 근무 시간으로 계산해요.\n예상 수익에는 세금·수당이 반영되지 않아요.", style = FormFootnote, color = secondary, textAlign = TextAlign.Center)
        }
        GuidePage.WATCH -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GuideLabel(Icons.Rounded.PhonelinkRing, "근무 제어는 휴대폰 연결이 필요해요")
            GuideLabel(Icons.Outlined.CheckCircle, "휴대폰만으로도 사용할 수 있어요")
        }
        GuidePage.DECORATE -> Column(
            Modifier.fillMaxWidth().sticker(MaterialTheme.colorScheme.surface, radius = 22.dp, depth = 4.dp).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("타이머 근무 10분에 100P", style = TextStyle(fontFamily = Jua, fontSize = 19.sp, lineHeight = 24.sp), color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
            Text("휴식 제외 · 시급과 무관 · 근무를 마칠 때 적립\n한국 시간 날짜별 최대 4,800P", style = FormFootnote, color = secondary, textAlign = TextAlign.Center)
            Text("포인트는 현금 가치가 없는 꾸미기 전용 보상이에요.", style = FormCaption, color = secondary, textAlign = TextAlign.Center)
        }
    }
}

/** 이전 as a white sticker only as wide as its word, then the yellow 다음 or the last page's button. */
@Composable
private fun GuideFooter(index: Int, last: Boolean, replay: Boolean, onBack: () -> Unit, onNext: () -> Unit) {
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (index > 0) GameButton(onClick = onBack, color = Color.White) { Text("이전", Modifier.padding(horizontal = 8.dp)) }
            GameButton(onClick = onNext, modifier = Modifier.weight(1f)) {
                Text(if (!last) "다음" else if (replay) "가이드 마치기" else "기본 시급 설정하기")
            }
        }
    }
}

/*
 * The work and watch pages. On iPhone they are SceneKit scenes made only for the guide (a clock,
 * a phone and a watch); the Android scene has no such meshes, so these draw the same shapes flat,
 * placed in the iPhone camera's units and timed as its actions.
 */

/** Seconds into the stage's play, from 0 up to [SETTLED]; at once [SETTLED] when nothing may move. */
@Composable
private fun rememberStageTime(page: GuidePage, motion: Boolean): () -> Float {
    val staged = page == GuidePage.WORK || page == GuidePage.WATCH
    val time = remember(page) { Animatable(if (motion && staged) 0f else SETTLED) }
    LaunchedEffect(page, motion) {
        if (motion && staged) {
            time.snapTo(0f)
            time.animateTo(SETTLED, tween((SETTLED * 1000).toInt(), easing = LinearEasing))
        } else time.snapTo(SETTLED)
    }
    return { time.value }
}

/** The panel shows 4.3 scene units from top to bottom, centred on the point the iPhone camera looks at. */
private class GuideStage(val unit: Dp, val width: Dp, val height: Dp, val look: Float)

/** A part of the stage `w` × `h` units around the scene point (`x`, `y`), turned by `turn` radians as SceneKit turns about z. */
@Composable
private fun GuideStage.Part(
    x: Float, y: Float, w: Float, h: Float, turn: Float = 0f, scale: Float = 1f, opacity: Float = 1f,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        Modifier.offset(x = width / 2 + unit * (x - w / 2), y = height / 2 - unit * (y - look + h / 2)).size(unit * w, unit * h)
            .graphicsLayer {
                rotationZ = -turn * 57.29578f
                scaleX = scale.coerceAtLeast(.01f)
                scaleY = scale.coerceAtLeast(.01f)
                alpha = opacity
            },
        content = content,
    )
}

/** The lilac stand everything stands on. */
@Composable
private fun GuideStage.Plinth() = Part(0f, -.15f, 3.4f, .56f) {
    Canvas(Modifier.fillMaxSize()) {
        val top = size.height * .75f
        drawOval(Color(0xFFC9BEE6), topLeft = Offset(0f, size.height - top), size = Size(size.width, top))
        drawOval(Color(0xFFE4DCF7), size = Size(size.width, top))
    }
}

@Composable
private fun GuideMascot() = Image(painterResource(R.drawable.app_mascot), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)

/** SCNAction-style grow-in: a cubic ease-out over 0.65 s after `delay`. */
private fun appearAt(t: Float, delay: Float): Float {
    val p = ((t - delay) / .65f).coerceIn(0f, 1f)
    return 1f - (1f - p).pow(3)
}
private fun fadeAt(t: Float, delay: Float) = ((t - delay) / .4f).coerceIn(0f, 1f)

/** The clock's long hand, in radians clockwise from twelve: two turns of 2 with a pause, resting at 4. */
private fun handAngle(t: Float) = when {
    t < 1.8f -> 2f * t / 1.8f
    t < 2.7f -> 2f
    t < 4.5f -> 2f + 2f * (t - 2.7f) / 1.8f
    else -> 4f
}

/** The devices float up and down by 0.09 twice, after 0.8 s. */
private fun bob(t: Float): Float {
    if (t < .8f || t >= 4f) return 0f
    val phase = (t - .8f) % 1.6f
    return if (phase < .8f) .09f * phase / .8f else .09f * (1f - (phase - .8f) / .8f)
}

/** The start button on the screens is pressed three times, from 1.1 s. */
private fun pulse(t: Float): Float {
    if (t < 1.1f || t >= 1.1f + 3 * .91f) return 1f
    val phase = (t - 1.1f) % .91f
    return when {
        phase < .18f -> 1f - .09f * phase / .18f
        phase < .36f -> .91f + .09f * (phase - .18f) / .18f
        else -> 1f
    }
}

/** A signal dot fades out and in five times, from `start`. */
private fun blink(t: Float, start: Float): Float {
    if (t < start || t >= start + 2.5f) return 1f
    val phase = (t - start) % .5f
    return if (phase < .25f) 1f - .85f * phase / .25f else .15f + .85f * (phase - .25f) / .25f
}

/** 나의 시간을 소중하게: the chick beside a big wall clock whose long hand goes round. */
@Composable
private fun ClockStage(time: () -> Float) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val stage = GuideStage(maxHeight / 4.3f, maxWidth, maxHeight, look = .7f)
        val t = time()
        stage.Plinth()
        stage.Part(.4f, 1.3f, 2.3f, 2.5f, scale = appearAt(t, 0f), opacity = fadeAt(t, 0f)) {
            val hand = handAngle(t)
            Canvas(Modifier.fillMaxSize()) { drawClock(hand) }
        }
        stage.Part(-1.35f, .55f, 1.3f, 1.3f, scale = appearAt(t, .3f), opacity = fadeAt(t, .3f)) { GuideMascot() }
    }
}

/** The clock, in a box 2.3 × 2.5 units with its dial 1.35 units from the top. */
private fun DrawScope.drawClock(hand: Float) {
    val u = size.height / 2.5f
    val c = Offset(size.width / 2, 1.35f * u)
    // The knob on top, then the rim with its depth, the face and the twelve marks.
    drawRoundRect(Color(0xFFFFDB63), topLeft = Offset(c.x - .19f * u, c.y - 1.18f * u), size = Size(.38f * u, .2f * u), cornerRadius = CornerRadius(.05f * u))
    drawCircle(Color(0xFF9B8AB9), radius = 1.02f * u, center = c + Offset(.03f * u, .06f * u))
    drawCircle(Color(0xFFB7A4E8), radius = 1.02f * u, center = c)
    drawCircle(Color(0xFFFFF9EC), radius = .91f * u, center = c)
    for (i in 0 until 12) {
        val a = i * PI.toFloat() / 6f
        val dir = Offset(sin(a), -cos(a))
        val half = (if (i % 3 == 0) .13f else .07f) / 2f
        drawLine(Color(0xFF9B8AB9), c + dir * ((.75f - half) * u), c + dir * ((.75f + half) * u), strokeWidth = .035f * u)
    }
    val hourHand = Offset(sin(1f), -cos(1f))
    drawLine(Color(0xFFF1A15D), c - hourHand * (.03f * u), c + hourHand * (.37f * u), strokeWidth = .075f * u, cap = StrokeCap.Round)
    val minuteHand = Offset(sin(hand), -cos(hand))
    drawLine(Color(0xFF6653BE), c - minuteHand * (.065f * u), c + minuteHand * (.565f * u), strokeWidth = .055f * u, cap = StrokeCap.Round)
    drawCircle(Color(0xFF6653BE), radius = .09f * u, center = c)
}

/** 손목 위에서도 함께: a phone and a watch showing the same chick and amount, with the chick in front. */
@Composable
private fun DeviceStage(time: () -> Float) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val stage = GuideStage(maxHeight / 4.3f, maxWidth, maxHeight, look = 1.2f)
        val t = time()
        val lift = bob(t)
        val press = pulse(t)
        stage.Plinth()
        stage.Part(-.55f, 1.25f + lift, 1.3f, 2.45f, turn = -.12f, scale = appearAt(t, 0f), opacity = fadeAt(t, 0f)) { PhoneMock(stage.unit, press) }
        stage.Part(1f, 1f + lift, 1.4f, 2.45f, turn = .13f, scale = appearAt(t, .4f), opacity = fadeAt(t, .4f)) { WatchMock(stage.unit, press) }
        for (i in 0 until 3) stage.Part(.25f + .17f * i, 2.35f, .11f, .11f, opacity = blink(t, .9f + .16f * i)) {
            Box(Modifier.fillMaxSize().background(Color(0xFFFFDB63), CircleShape))
        }
        stage.Part(-1.35f, .45f, 1.2f, 1.2f, scale = appearAt(t, .3f), opacity = fadeAt(t, .3f)) { GuideMascot() }
    }
}

@Composable
private fun BoxScope.PhoneMock(unit: Dp, press: Float) {
    Box(Modifier.fillMaxSize().background(Color(0xFF70618E), RoundedCornerShape(unit * .17f)))
    Box(Modifier.align(Alignment.Center).size(unit * 1.13f, unit * 2.23f).background(Color(0xFFFFF9EC), RoundedCornerShape(unit * .12f)))
    Box(Modifier.align(Alignment.TopCenter).offset(y = unit * .185f).size(unit * .38f, unit * .08f).background(Color(0xFF34354C), CircleShape))
    ScreenContent(unit, 1f, .12f, dark = false, press = press)
}

@Composable
private fun BoxScope.WatchMock(unit: Dp, press: Float) {
    // The band, its buckle and the crown behind the case, then the case and its dark screen.
    Box(Modifier.align(Alignment.Center).size(unit * .67f, unit * 2.45f).background(Color(0xFFB7A4E8), RoundedCornerShape(unit * .14f)))
    Box(Modifier.align(Alignment.Center).offset(y = -unit * .98f).size(unit * .48f, unit * .3f).background(Color(0xFFD8CEEC), RoundedCornerShape(unit * .04f)))
    Box(Modifier.align(Alignment.Center).offset(x = unit * .58f, y = -unit * .18f).size(unit * .13f, unit * .19f).background(Color(0xFFB9B4CE), RoundedCornerShape(unit * .04f)))
    Box(Modifier.align(Alignment.Center).size(unit * 1.08f, unit * 1.28f).background(Color(0xFFD7D5E3), RoundedCornerShape(unit * .21f)))
    Box(Modifier.align(Alignment.Center).size(unit * .94f, unit * 1.13f).background(Color(0xFF34354C), RoundedCornerShape(unit * .18f)))
    ScreenContent(unit, .68f, 0f, dark = true, press = press)
}

/** What both screens show: the chick, ₩2,500 and a yellow start button, `scale` times the phone's size around `center` units up. */
@Composable
private fun BoxScope.ScreenContent(unit: Dp, scale: Float, center: Float, dark: Boolean, press: Float) {
    // Drawn sizes, not text sizes: the stage stays the same with a large font.
    val density = LocalDensity.current
    val amountSize = with(density) { (unit * (.22f * scale)).toSp() }
    val playSize = with(density) { (unit * (.12f * scale)).toSp() }
    Image(painterResource(R.drawable.app_mascot), null,
        Modifier.align(Alignment.Center).offset(y = -unit * (center + .27f * scale)).size(unit * (.72f * scale)), contentScale = ContentScale.Fit)
    Text("₩2,500", Modifier.align(Alignment.Center).offset(y = -unit * (center - .26f * scale)),
        color = if (dark) Color(0xFFFFDB63) else Color(0xFF6653BE),
        style = TextStyle(fontSize = amountSize, lineHeight = amountSize, fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false)
    Box(
        Modifier.align(Alignment.Center).offset(y = -unit * (center - .55f * scale)).size(unit * (.7f * scale), unit * (.22f * scale))
            .graphicsLayer { scaleX = press; scaleY = press }
            .background(Color(0xFFFFDB63), RoundedCornerShape(unit * (.05f * scale))),
        contentAlignment = Alignment.Center,
    ) {
        Text("▶", color = Color(0xFF34354C), style = TextStyle(fontSize = playSize, lineHeight = playSize), maxLines = 1, softWrap = false)
    }
}
