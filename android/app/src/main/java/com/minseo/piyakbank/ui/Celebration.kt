package com.minseo.piyakbank.ui

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import com.minseo.piyakbank.core.AchievementWatch
import com.minseo.piyakbank.core.Achievements
import com.minseo.piyakbank.core.Celebration
import com.minseo.piyakbank.core.CelebrationQueue
import com.minseo.piyakbank.core.OwnedItem
import com.minseo.piyakbank.platform.UiState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * The line of small celebrations. It lives with the activity's view models, so one that is
 * waiting for a sheet to close is still there after the screen turns.
 */
class CelebrationCenter : ViewModel() {
    private val queue = CelebrationQueue()
    private val watch = AchievementWatch(queue)
    var current by mutableStateOf<Celebration?>(null)
        private set
    /** Changes whenever the line may have moved, so the host looks again. */
    var pulse by mutableIntStateOf(0)
        private set
    /** iOS waits 0.45 s after a card closes before the next one, and 0.7 s otherwise. */
    val waitMillis: Long get() = if (afterCard) 450L else 700L
    private var afterCard = false

    fun items(owned: List<OwnedItem>) { watch.items(owned); moved() }
    fun badges(stored: Set<String>?) { watch.badges(stored); moved() }
    fun hold(reason: Any, held: Boolean) { queue.hold(reason, held); moved() }
    fun showNext() { queue.showNext(); current = queue.current }
    fun dismiss() { queue.dismiss(); moved(afterCard = true) }
    private fun moved(afterCard: Boolean = false) { this.afterCard = afterCard; current = queue.current; pulse++ }
}

internal val LocalCelebrations = staticCompositionLocalOf<CelebrationCenter?> { null }

/** A dialog or a sheet covers the main window, so celebrations wait until it closes. */
@Composable
internal fun HoldCelebrations() {
    val center = LocalCelebrations.current ?: return
    DisposableEffect(center) {
        val token = Any()
        center.hold(token, true)
        onDispose { center.hold(token, false) }
    }
}

/**
 * Watches what the bank has: a new item goes straight into the line, a new badge is first
 * written down and joins the line only once that record is saved. What was already there when
 * the app opened is the starting point, not something to celebrate.
 */
@Composable
internal fun AchievementWatcher(ui: UiState, center: CelebrationCenter, record: (Set<String>) -> Unit) {
    val data = ui.data ?: return
    val stats = rememberWorkStats(ui) ?: return
    val stored = remember(ui.settings.seenBadges) { ui.settings.seenBadges?.toSet() }
    LaunchedEffect(data.owned) { center.items(data.owned) }
    LaunchedEffect(stored) { center.badges(stored) }
    val pending = remember(stats, stored) { Achievements.badgesToRecord(stats, stored) }
    // Keyed on what is to be written: a write that failed is not repeated until something changes.
    LaunchedEffect(pending) { pending?.let(record) }
}

private const val BACKGROUND = "background"
private const val CONFETTI_SECONDS = 2.6f

/** The card over the main window: one celebration at a time, a moment after the way is clear. */
@Composable
internal fun CelebrationHost(center: CelebrationCenter, lively: Boolean, modifier: Modifier = Modifier) {
    LifecycleStartEffect(center) {
        center.hold(BACKGROUND, false)
        onStopOrDispose { center.hold(BACKGROUND, true) }
    }
    val shown = center.current
    val pulse = center.pulse
    LaunchedEffect(pulse, shown == null) {
        if (shown == null) { delay(center.waitMillis); center.showNext() }
    }
    val context = LocalContext.current
    val accessibility = LocalAccessibilityManager.current
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(shown) {
        if (shown == null) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        // A screen reader needs time to read the card before it leaves.
        val reader = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)?.isTouchExplorationEnabled == true
        val base = if (reader) 7_000L else 3_400L
        val asked = accessibility?.calculateRecommendedTimeoutMillis(base, containsIcons = true, containsText = true, containsControls = false) ?: base
        delay(maxOf(base, asked))
        center.dismiss()
    }
    // The system's "remove animations" setting counts as well as the app's own.
    val moving = lively && remember(shown) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    var last by remember { mutableStateOf(shown) }
    if (shown != null) last = shown
    BoxWithConstraints(modifier.fillMaxSize().safeDrawingPadding()) {
        val short = maxHeight < 480.dp
        val top = if (short) 8.dp else maxHeight * .2f
        // The burst starts from behind the emblem, 90 below the card's top, as on iPhone.
        if (moving && shown != null) Confetti(shown, maxWidth / 2, top + 90.dp, Modifier.fillMaxSize())
        AnimatedVisibility(
            visible = shown != null,
            modifier = Modifier.align(Alignment.TopCenter).padding(start = 32.dp, end = 32.dp, top = top),
            // iOS: scale from half size with opacity on spring(response 0.42, damping 0.6), the same both
            // ways; with reduced motion only the opacity on easeInOut 0.2. The fade does not bounce.
            enter = if (moving) fadeIn(spring(stiffness = CARD_STIFFNESS)) + scaleIn(spring(dampingRatio = .6f, stiffness = CARD_STIFFNESS), initialScale = .5f)
                else fadeIn(tween(200, easing = EaseInOut)),
            exit = if (moving) fadeOut(spring(stiffness = CARD_STIFFNESS)) + scaleOut(spring(dampingRatio = .6f, stiffness = CARD_STIFFNESS), targetScale = .5f)
                else fadeOut(tween(200, easing = EaseInOut)),
        ) {
            last?.let { CelebrationCard(it, compact = short, center::dismiss) }
        }
    }
}

/** A spring with iOS `response` 0.42: (2π / 0.42)². */
private const val CARD_STIFFNESS = 224f

/**
 * iOS CelebrationOverlay.card: a plain button, so a touch shows no ripple. `compact` shrinks the
 * emblem in a short window (landscape phone), where the card would not fit otherwise.
 */
@Composable
private fun CelebrationCard(celebration: Celebration, compact: Boolean, onDismiss: () -> Unit) {
    val line = LocalSticker.current.line
    Column(
        // The 5-point shadow falls outside the 320 card, as on iPhone.
        Modifier.widthIn(max = 320.dp).fillMaxWidth()
            .sticker(MaterialTheme.colorScheme.surface, radius = 28.dp, depth = 5.dp)
            .clip(RoundedCornerShape(28.dp))
            .clickable(interactionSource = null, indication = null, onClickLabel = "닫기", role = Role.Button, onClick = onDismiss)
            .semantics { liveRegion = LiveRegionMode.Polite; contentDescription = celebration.announcement }
            .padding(horizontal = 22.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Jua 13 on an ink tag with corners of 8, tilted.
        Text(celebration.tag, style = MaterialTheme.typography.labelMedium, color = Sunflower,
            modifier = Modifier.rotate(-3f).background(WarmInk, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp))
        when (celebration) {
            // An 88 yellow coin with a 3-point outline and shadow; the symbol is 38-point bold.
            is Celebration.Badge -> {
                val emblem = if (compact) 60.dp else 88.dp
                Box(Modifier.size(emblem).stickerShape(Sunflower, line, emblem / 2, depth = 3.dp, width = 3.dp), contentAlignment = Alignment.Center) {
                    Icon(milestoneIcon(celebration.milestone), null, Modifier.size(emblem * .48f), tint = WarmInk)
                }
            }
            // The 92 picture with 6 around it on a lilac circle, outlined and without a shadow.
            is Celebration.Item -> {
                val emblem = if (compact) 70.dp else 104.dp
                Box(Modifier.size(emblem).stickerShape(Lavender, line, emblem / 2, depth = 0.dp, width = 3.dp), contentAlignment = Alignment.Center) {
                    AssetPicture(celebration.id.replace('.', '_'), Modifier.fillMaxSize().padding(emblem * 6f / 104f))
                }
            }
        }
        // Two lines at most, shrinking to 70 % before a cut, as iOS minimumScaleFactor(0.7).
        BasicText(
            celebration.title, Modifier.fillMaxWidth(),
            style = TextStyle(fontFamily = Jua, fontSize = 24.sp, lineHeight = 1.25.em, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface),
            maxLines = 2, autoSize = TextAutoSize.StepBased(minFontSize = 16.8.sp, maxFontSize = 24.sp, stepSize = .2.sp),
        )
        Text(celebration.detail, style = FormSubheadline, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

private val ConfettiColors = listOf(Sunflower, Peach, Mint, Lavender, Color(0xFFFF8FB1), Color(0xFF7FB2EC))

/** One paper bit, in iOS points and radians: its throw, spin, starting angle, size and colour. */
private class Piece(val dx: Float, val dy: Float, val spin: Float, val angle: Float, val width: Float, val height: Float, val color: Color, val round: Boolean)

/** iOS ConfettiBurst's pieces from the same seed, so the burst spreads exactly as on iPhone. */
private val Pieces: List<Piece> by lazy {
    val random = SplitMix(0x9E3779B9uL)
    List(56) { i ->
        val heading = i / 56.0 * 2 * PI + random.next(-.12, .12)
        val speed = random.next(260.0, 620.0)
        // Thrown out and a little up: gravity brings them down past the card.
        val dx = cos(heading) * speed
        val dy = sin(heading) * speed * .8 - 260
        val round = i % 4 == 0
        val width = if (round) 9.0 else random.next(8.0, 12.0)
        val height = if (round) 9.0 else random.next(12.0, 18.0)
        Piece(dx.toFloat(), dy.toFloat(), spin = random.next(-7.0, 7.0).toFloat(), angle = random.next(0.0, PI).toFloat(),
            width = width.toFloat(), height = height.toFloat(), color = ConfettiColors[i % ConfettiColors.size], round = round)
    }
}

/** iOS SplitMix: a tiny repeatable random source. */
private class SplitMix(private var state: ULong) {
    fun next(low: Double, high: Double): Double {
        state += 0x9E3779B97F4A7C15uL
        var z = state
        z = (z xor (z shr 30)) * 0xBF58476D1CE4E5B9uL
        z = (z xor (z shr 27)) * 0x94D049BB133111EBuL
        z = z xor (z shr 31)
        return low + (z shr 11).toDouble() / (1uL shl 53).toDouble() * (high - low)
    }
}

/**
 * Sticker-coloured paper bits that pop out from (`originX`, `originY`) and fall, as iOS
 * ConfettiBurst: air slows the throw, gravity keeps pulling, each bit turns over as it falls,
 * and all fade from 1.7 s to 2.6 s. Drawn only; a touch goes through to what is underneath.
 */
@Composable
private fun Confetti(seed: Any, originX: Dp, originY: Dp, modifier: Modifier = Modifier) {
    var seconds by remember(seed) { mutableFloatStateOf(0f) }
    LaunchedEffect(seed) {
        val start = withFrameNanos { it }
        while (seconds < CONFETTI_SECONDS) seconds = (withFrameNanos { it } - start) / 1_000_000_000f
    }
    Canvas(modifier) {
        val t = seconds
        if (t >= CONFETTI_SECONDS) return@Canvas
        val drag = (1 - exp(-2.2f * t)) / 2.2f
        val fade = if (t < 1.7f) 1f else max(0f, 1 - (t - 1.7f) / (CONFETTI_SECONDS - 1.7f))
        val point = 1.dp.toPx()
        val outline = Stroke(1.5f * point)
        val ox = originX.toPx(); val oy = originY.toPx()
        Pieces.forEach { piece ->
            val x = ox + piece.dx * drag * point
            val y = oy + (piece.dy * drag + 520 * t * t / 2) * point
            val w = piece.width * point; val h = piece.height * point
            val topLeft = Offset(-w / 2, -h / 2); val extent = Size(w, h)
            val turn = if (piece.round) 1f else abs(cos(piece.spin * t * .7f)) * .85f + .15f
            withTransform({
                translate(x, y)
                rotate(Math.toDegrees((piece.angle + piece.spin * t).toDouble()).toFloat(), pivot = Offset.Zero)
                scale(1f, turn, pivot = Offset.Zero)
            }) {
                if (piece.round) {
                    drawOval(piece.color, topLeft, extent, alpha = fade)
                    drawOval(WarmInk, topLeft, extent, alpha = fade, style = outline)
                } else {
                    val corner = CornerRadius(2.5f * point)
                    drawRoundRect(piece.color, topLeft, extent, corner, alpha = fade)
                    drawRoundRect(WarmInk, topLeft, extent, corner, alpha = fade, style = outline)
                }
            }
        }
    }
}
