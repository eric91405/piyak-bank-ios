package com.minseo.piyakbank.ui

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import com.minseo.piyakbank.core.AchievementWatch
import com.minseo.piyakbank.core.Achievements
import com.minseo.piyakbank.core.Celebration
import com.minseo.piyakbank.core.CelebrationQueue
import com.minseo.piyakbank.core.OwnedItem
import com.minseo.piyakbank.platform.UiState
import kotlin.math.sin
import kotlin.random.Random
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

    fun items(owned: List<OwnedItem>) { watch.items(owned); moved() }
    fun badges(stored: Set<String>?) { watch.badges(stored); moved() }
    fun hold(reason: Any, held: Boolean) { queue.hold(reason, held); moved() }
    fun showNext() { queue.showNext(); current = queue.current }
    fun dismiss() { queue.dismiss(); moved() }
    private fun moved() { current = queue.current; pulse++ }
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
        if (shown == null) { delay(700); center.showNext() }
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
        if (moving && shown != null) Confetti(shown, Modifier.fillMaxSize())
        AnimatedVisibility(
            visible = shown != null,
            modifier = Modifier.align(Alignment.TopCenter).padding(start = 24.dp, end = 24.dp, top = if (short) 8.dp else maxHeight * .2f),
            enter = if (moving) fadeIn() + scaleIn(initialScale = .82f) else fadeIn(),
            exit = if (moving) fadeOut() + scaleOut(targetScale = .92f) else fadeOut(),
        ) {
            last?.let { CelebrationCard(it, if (short) 60.dp else 90.dp, center::dismiss) }
        }
    }
}

@Composable
private fun CelebrationCard(celebration: Celebration, emblem: Dp, onDismiss: () -> Unit) {
    val line = LocalSticker.current.line
    Column(
        Modifier.widthIn(max = 320.dp).fillMaxWidth()
            // The hard shadow falls outside the card; keep it inside the animated bounds.
            .padding(end = 6.dp, bottom = 6.dp)
            .sticker(MaterialTheme.colorScheme.surface, radius = 28.dp, depth = 5.dp)
            .clip(RoundedCornerShape(28.dp))
            .clickable(onClickLabel = "닫기", role = Role.Button, onClick = onDismiss)
            .semantics { liveRegion = LiveRegionMode.Polite; contentDescription = celebration.announcement }
            .padding(horizontal = 22.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(celebration.tag, style = MaterialTheme.typography.labelLarge, color = Sunflower,
            modifier = Modifier.rotate(-3f).background(WarmInk, RoundedCornerShape(50)).border(2.dp, line, RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 5.dp))
        when (celebration) {
            is Celebration.Badge -> Box(Modifier.size(emblem).stickerShape(Sunflower, line, emblem / 2, 3.dp), contentAlignment = Alignment.Center) {
                Icon(milestoneIcon(celebration.milestone), null, Modifier.size(emblem * .5f), tint = WarmInk)
            }
            is Celebration.Item -> Box(Modifier.size(emblem).stickerShape(Lavender, line, emblem / 2, 3.dp), contentAlignment = Alignment.Center) {
                AssetPicture(celebration.id.replace('.', '_'), Modifier.fillMaxSize().padding(emblem * .12f))
            }
        }
        Text(celebration.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(celebration.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

private val ConfettiColors = listOf(Sunflower, Peach, Mint, Lavender, Color(0xFFFF8FB1), Color(0xFF7FB2EC))

private class Piece(val x: Float, val wait: Float, val fall: Float, val sway: Float, val spin: Float, val turn: Float, val width: Float, val height: Float, val color: Color)

/** Paper pieces falling once from the top. Drawn only; a touch goes through to what is underneath. */
@Composable
private fun Confetti(seed: Any, modifier: Modifier = Modifier) {
    val pieces = remember(seed) {
        val random = Random(seed.hashCode())
        List(56) {
            Piece(x = random.nextFloat(), wait = random.nextFloat() * .5f, fall = .45f + random.nextFloat() * .4f,
                sway = 6f + random.nextFloat() * 16f, spin = 120f + random.nextFloat() * 300f, turn = random.nextFloat() * 360f,
                width = 6f + random.nextFloat() * 5f, height = 9f + random.nextFloat() * 6f, color = ConfettiColors[it % ConfettiColors.size])
        }
    }
    var seconds by remember(seed) { mutableFloatStateOf(0f) }
    LaunchedEffect(seed) {
        val start = withFrameNanos { it }
        while (seconds < CONFETTI_SECONDS) seconds = (withFrameNanos { it } - start) / 1_000_000_000f
    }
    Canvas(modifier) {
        if (seconds >= CONFETTI_SECONDS) return@Canvas
        val fade = ((CONFETTI_SECONDS - seconds) / .6f).coerceIn(0f, 1f)
        pieces.forEach { piece ->
            val t = seconds - piece.wait
            if (t <= 0f) return@forEach
            val x = piece.x * size.width + sin(t * 3f + piece.turn) * piece.sway.dp.toPx()
            val y = -16.dp.toPx() + t * piece.fall * size.height
            val w = piece.width.dp.toPx(); val h = piece.height.dp.toPx()
            rotate(piece.turn + t * piece.spin, Offset(x, y)) {
                drawRect(piece.color.copy(alpha = fade), Offset(x - w / 2, y - h / 2), Size(w, h))
            }
        }
    }
}
