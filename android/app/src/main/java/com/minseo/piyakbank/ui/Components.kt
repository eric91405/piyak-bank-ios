package com.minseo.piyakbank.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.minseo.piyakbank.core.*
import com.minseo.piyakbank.platform.UiState
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.traversalIndex

internal fun Long.commas(): String = NumberFormat.getIntegerInstance(Locale.KOREA).format(this)
internal fun Int.commas(): String = toLong().commas()
internal fun Long.won(): String = "${commas()}원"
internal fun Long.points(): String = "${commas()} P"
internal val KoreanDate: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN)

/** Work is bounded by the visible month, even for a timer left running for years. */
internal fun monthAmounts(records: List<List<Segment>>, month: YearMonth, now: Long, zone: ZoneId): Map<LocalDate, Long> {
    val result = mutableMapOf<LocalDate, Long>()
    val start = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val end = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    records.filter { segments -> segments.any { it.hourlyWage > 0 && it.startMillis < end && minOf(it.endMillis ?: now, now) > start } }.forEach { segments ->
        // Round each record independently and preserve its fractional carry from earlier days.
        for (dayNumber in 1..month.lengthOfMonth()) {
            val day = month.atDay(dayNumber)
            val amount = EarningsCalculator.earnedOn(segments, day, now, zone)
            if (amount != 0L) result[day] = (result[day] ?: 0L) + amount
        }
    }
    return result
}

@Composable
internal fun GameCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surface,
    padding: androidx.compose.ui.unit.Dp = 18.dp,
    spacing: androidx.compose.ui.unit.Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    // The hard shadow falls outside the card's bounds; lists leave it room with their spacing.
    Column(modifier.fillMaxWidth().sticker(color, radius = 22.dp, depth = 4.dp).padding(padding), verticalArrangement = Arrangement.spacedBy(spacing)) {
        OnSticker(color) { content() }
    }
}

@Composable
internal fun ScreenHeading(title: String, subtitle: String? = null, trailing: (@Composable () -> Unit)? = null) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 380.dp && fontScale > 1.2f) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                trailing?.invoke()
            }
        } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            }
            trailing?.invoke()
        }
    }
}

/** The page's title in the middle of a bar that stays put, as on iPhone, with back on the left and the page's buttons on the right. */
@Composable
internal fun TitleBar(title: String, leading: (@Composable RowScope.() -> Unit)? = null, trailing: (@Composable RowScope.() -> Unit)? = null) {
    // 14 from the sides, so a 48 touch target's 44 glass circle sits 16 in as on iOS.
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text(title, style = BarTitle, color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 56.dp).semantics { heading() })
        if (leading != null) Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = leading)
        if (trailing != null) Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = trailing)
    }
}

/** How far the page runs up under the status bar: the status bar's height on a phone, 0 where the window keeps clear of it. */
internal val LocalPageTop = staticCompositionLocalOf { 0.dp }

/** The title bar's height; a page that scrolls under it starts its content this far below `LocalPageTop`. */
internal val TitleBarHeight = 48.dp

/**
 * A title bar with iOS 26's scroll edge, laid over the page it titles: the page scrolls on under the
 * bar and the status bar, veiled there to about 40 % and clear again 22 points below the bar
 * (measured on the iPhone's 기록 tab: the veil lets 39 % through and fades over the last 40 points).
 * Put it last in the page's Box; the scrolling content starts `LocalPageTop + TitleBarHeight` down.
 * Touches pass through the veil to the page, as only the bar's buttons take them.
 */
@Composable
internal fun BoxScope.EdgeTitleBar(title: String, leading: (@Composable RowScope.() -> Unit)? = null, trailing: (@Composable RowScope.() -> Unit)? = null) {
    val veil = MaterialTheme.colorScheme.background
    Column(
        Modifier.align(Alignment.TopCenter).fillMaxWidth()
            .drawBehind {
                val clear = size.height
                val solid = (clear - 40.dp.toPx()).coerceAtLeast(0f)
                drawRect(veil.copy(alpha = .61f), size = Size(size.width, solid))
                drawRect(
                    Brush.verticalGradient(listOf(veil.copy(alpha = .61f), veil.copy(alpha = 0f)), startY = solid, endY = clear),
                    topLeft = Offset(0f, solid), size = Size(size.width, clear - solid),
                )
            }
            // Read before the page it titles.
            .semantics { isTraversalGroup = true; traversalIndex = -1f },
    ) {
        Spacer(Modifier.height(LocalPageTop.current))
        TitleBar(title, leading, trailing)
        Spacer(Modifier.height(22.dp))
    }
}

/** A round glass button in the title bar, as iOS 26 draws a toolbar button. */
@Composable
internal fun TitleBarButton(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) =
    GlassIconButton(icon, label, enabled, onClick = onClick)

/** The back button of a pushed page: the chevron in the text colour, in a glass circle. */
@Composable
internal fun BackButton(onClick: () -> Unit) =
    GlassIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "뒤로 가기", tint = MaterialTheme.colorScheme.onBackground, iconSize = 34.dp, onClick = onClick)

/** The point balance: a yellow sticker put on a little crooked, with a white coin. */
@Composable
internal fun PointBadge(balance: Long) {
    val line = LocalSticker.current.line
    Row(
        Modifier.graphicsLayer { rotationZ = 3f }.sticker(Sunflower, radius = 14.dp, depth = 3.dp)
            .semantics(mergeDescendants = true) { contentDescription = "사용 가능한 포인트 ${balance.points()}" }
            .heightIn(min = 40.dp).padding(start = 8.dp, end = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Box(Modifier.size(22.dp).stickerShape(Color.White, line, 11.dp, 0.dp, 2.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
            Text("P", fontFamily = Jua, fontSize = 12.sp, lineHeight = 14.sp, color = WarmInk, modifier = Modifier.clearAndSetSemantics {})
        }
        Text(balance.commas(), fontFamily = Jua, fontSize = 18.sp, lineHeight = 22.sp, color = WarmInk, maxLines = 1, modifier = Modifier.clearAndSetSemantics {})
    }
}

@Composable
internal fun InfoText(text: String, icon: ImageVector = Icons.Rounded.Info) {
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = androidx.compose.ui.Alignment.Top) {
        Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun ErrorText(text: String?) {
    if (text != null) Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().semantics { contentDescription = "오류: $text"; liveRegion = LiveRegionMode.Polite })
}

/**
 * Compose 1.9.4 remembers DialogWrapper by (view, density), but shows it in LaunchedEffect(Unit).
 * A live density/font change otherwise dismisses the old window without showing its replacement.
 * Key only the window: callers keep editable drafts and confirmation state outside this scope.
 */
@Composable
internal fun DensityAwareDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    HoldCelebrations()
    key(density.density, density.fontScale) {
        Dialog(onDismissRequest = onDismissRequest, properties = properties, content = content)
    }
}

@Composable
internal fun DensityAwareAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    val density = LocalDensity.current
    HoldCelebrations()
    key(density.density, density.fontScale) {
        AlertDialog(onDismissRequest = onDismissRequest, confirmButton = confirmButton,
            dismissButton = dismissButton, icon = icon, title = title, text = text)
    }
}

@Composable
internal fun ActionCompletion(ui: UiState, submittedAt: Long?, onComplete: () -> Unit) {
    LaunchedEffect(ui.actionRevision, submittedAt) {
        if (submittedAt != null && ui.actionRevision > submittedAt) onComplete()
    }
}

@Composable
internal fun ItemThumbnail(id: String, name: String, modifier: Modifier = Modifier, /** No tile of its own: the caller draws the frame. */ plain: Boolean = false) {
    val context = LocalContext.current
    val bitmap: ImageBitmap? = remember(id) {
        runCatching {
            context.assets.open("thumbs/${id.replace('.', '_')}.png").use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
        }.getOrNull()
    }
    Box(if (plain) modifier else modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(18.dp)), contentAlignment = androidx.compose.ui.Alignment.Center) {
        if (bitmap != null) Image(bitmap, contentDescription = name, modifier = Modifier.fillMaxSize().padding(if (plain) 4.dp else 8.dp), contentScale = ContentScale.Fit)
        else Icon(Icons.Rounded.AutoAwesome, name, Modifier.size(42.dp), tint = MaterialTheme.colorScheme.secondary)
    }
}
