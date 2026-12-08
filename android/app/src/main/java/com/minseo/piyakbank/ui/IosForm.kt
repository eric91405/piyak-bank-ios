package com.minseo.piyakbank.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * The iPhone's settings pages are SwiftUI Forms on the cream page (`stickerFormBackground`):
 * Jua section titles over rounded groups of rows on the card colour, with no outline or shadow,
 * 52-point rows, hairlines inset on both sides and a footnote under the group. These draw the same.
 */

/** iOS body text: 17 points, as the rows of a Form. */
internal val FormBody = TextStyle(fontSize = 17.sp, lineHeight = 22.sp)
/** iOS footnote: 13 points, as the note under a Form section. */
internal val FormFootnote = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
/** iOS caption: 12 points. */
internal val FormCaption = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
/** iOS subheadline: 15 points. */
internal val FormSubheadline = TextStyle(fontSize = 15.sp, lineHeight = 20.sp)

/** PB.C.accent: the purple of links and switches, lighter in the dark. */
@Composable
internal fun accent(): Color = MaterialTheme.colorScheme.primary

/** A page of grouped settings under a title bar that stays put, with back on the left as on iPhone. */
@Composable
internal fun FormPage(title: String, onBack: (() -> Unit)?, trailing: (@Composable RowScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        // The Form runs on under the bar (EdgeTitleBar).
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            CompositionLocalProvider(LocalLeadTop provides 10.dp) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(top = LocalPageTop.current + TitleBarHeight + 8.dp, bottom = 32.dp), content = content)
            }
        }
        EdgeTitleBar(title, leading = if (onBack == null) null else ({ BackButton(onBack) }), trailing = trailing)
    }
}

/** The space above a lead FormSection's header: 4 under a sheet's bar, 10 under a page's (FormPage). */
internal val LocalLeadTop = staticCompositionLocalOf { 4.dp }

/** A section of a Form: the Jua title, the rounded group, and an optional footnote. */
@Composable
internal fun FormSection(header: String? = null, footer: String? = null, lead: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    // iOS 26 leaves about 26 points from a card to the next header (16 after a footer), and 35 from a
    // card to the next card when that section has no header (measured in the record editor).
    // The first section under a bar (lead) is measured from the bar's title instead: in a sheet its
    // header starts 49 points below the title's top and its card 76, with or without a header; on a
    // pushed page, under the lower bar, 51 (see LocalLeadTop).
    val top = when {
        lead && header == null -> LocalLeadTop.current + 30.dp
        lead -> LocalLeadTop.current
        header == null -> 35.dp
        else -> 26.dp
    }
    Column(Modifier.fillMaxWidth().padding(top = top)) {
        if (header != null) Text(header, style = TextStyle(fontFamily = Jua, fontSize = 16.sp, lineHeight = 21.sp), color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 9.dp).semantics { heading() })
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surface)) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) { content() }
        }
        if (footer != null) Text(footer, style = FormFootnote, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp)
                // The next section's own top space is for a card: after a footer it stands 10 closer.
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, (placeable.height - 10.dp.roundToPx()).coerceAtLeast(0)) { placeable.place(0, 0) }
                })
    }
}

/** The hairline between two rows, inset on both sides as in an iOS 26 Form. */
@Composable
internal fun FormDivider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .35f))

/** A plain row of a Form: 52 high, 16 in from each side. */
@Composable
internal fun FormRow(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), content = content,
    )
}

/** A title with its value on the right in the secondary colour (LabeledContent). */
@Composable
internal fun FormValue(title: String, value: String) {
    FormRow(Modifier.semantics(mergeDescendants = true) {}) {
        Text(title, style = FormBody, modifier = Modifier.weight(1f))
        Text(value, style = FormBody, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
    }
}

/** A row that opens a page: title, optional value, and the chevron of a NavigationLink. */
@Composable
internal fun FormLink(title: String, value: String? = null, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    FormRow(onClick = onClick, enabled = enabled) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = if (enabled) accent() else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, style = FormBody, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        if (value != null) Text(value, style = FormBody, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .7f))
    }
}

/** A row that acts at once, in the accent colour (a Form's Button). */
@Composable
internal fun FormButton(title: String, enabled: Boolean = true, color: Color? = null, onClick: () -> Unit) {
    FormRow(onClick = onClick, enabled = enabled) {
        Text(title, style = FormBody, color = if (!enabled) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f) else color ?: accent())
    }
}

/** A Toggle row: the title on the left, the iOS switch on the right. */
@Composable
internal fun FormToggle(title: String, checked: Boolean, enabled: Boolean = true, detail: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = FormBody, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            if (detail != null) Text(detail, style = FormFootnote, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IosSwitch(checked, enabled)
    }
}

/**
 * The iOS 26 switch: a 62 × 28 track, grey when off and the accent when on, with a white pill
 * that slides across. It draws only; the row it sits in takes the touch.
 */
@Composable
internal fun IosSwitch(checked: Boolean, enabled: Boolean = true, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background == Color(0xFF20212D)
    val off = if (dark) Color(0xFF5B5B66) else Color(0xFFE5E5EA)
    val track by animateColorAsState(if (checked) accent() else off, tween(200), label = "track")
    val offset by animateDpAsState(if (checked) 23.dp else 2.dp, tween(200), label = "knob")
    Box(modifier.size(62.dp, 28.dp).alpha(if (enabled) 1f else .5f).background(track, RoundedCornerShape(14.dp))) {
        Box(Modifier.offset(x = offset, y = 2.dp).size(37.dp, 24.dp).shadow(2.dp, RoundedCornerShape(12.dp)).background(Color.White, RoundedCornerShape(12.dp)))
    }
}
