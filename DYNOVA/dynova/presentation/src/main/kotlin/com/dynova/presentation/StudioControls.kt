package com.dynova.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynova.designsystem.DynovaAngledBrush
import com.dynova.designsystem.DynovaIcon
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.dynovaPressable
import com.dynova.designsystem.ink

/*
 * Flat graphite controls that Home and Activity Hub use in the approved web version. The other
 * routes keep the glass controls from the design system.
 */

@Composable
internal fun StudioHeading(text: String, modifier: Modifier = Modifier) = DynovaText(
    text, modifier.semantics { heading() },
    style = DynovaTheme.typography.title.copy(fontSize = 18.7.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
    color = DynovaTheme.ink.text
)

@Composable
internal fun StudioNote(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) = DynovaText(
    text, modifier, style = DynovaTheme.typography.caption.copy(lineHeight = 18.sp, letterSpacing = 0.sp),
    color = DynovaTheme.ink.textSoft, maxLines = maxLines
)

/** One flat key. Its label starts at the reading edge, as on the web. */
@Composable
internal fun StudioKey(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    enabled: Boolean = true,
    strong: Boolean = false,
    radius: Dp = 8.dp,
    onClick: () -> Unit
) {
    val ink = DynovaTheme.ink
    val shape = RoundedCornerShape(radius)
    val on = selected == true
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.45f)
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(shape)
            .background(if (on) ink.keySelected else ink.key)
            .border(1.dp, if (on) ink.keyBorderSelected else ink.keyBorder, shape)
            .then(if (selected != null) Modifier.semantics { this.selected = selected } else Modifier)
            .dynovaPressable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        DynovaText(text, style = DynovaTheme.typography.label.copy(
            fontWeight = if (strong) FontWeight.Bold else FontWeight.Normal), color = ink.text, maxLines = 2)
    }
}

/** Outlined panel that groups a few keys or fields. */
@Composable
internal fun StudioPanel(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val ink = DynovaTheme.ink
    val shape = RoundedCornerShape(11.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(ink.panel).border(1.dp, ink.panelBorder, shape).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp), content = content)
}

/** Sample scenario on Home: a raised icon above its name. */
@Composable
internal fun StudioSceneTile(icon: ImageVector, label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ink = DynovaTheme.ink
    val shape = RoundedCornerShape(10.dp)
    val body = remember(ink) { DynovaAngledBrush(145f, 0f to ink.tileTop, 1f to ink.tileBottom) }
    val well = remember(ink) { DynovaAngledBrush(145f, 0f to ink.tileIconTop, 1f to ink.tileIconBottom) }
    Column(
        modifier.clip(shape).background(body)
            .border(1.dp, if (selected) Brush.verticalGradient(listOf(ink.keyBorderSelected, ink.keyBorderSelected))
                else Brush.verticalGradient(0f to ink.text.copy(alpha = 0.13f), 0.5f to ink.text.copy(alpha = 0.03f)), shape)
            .semantics { this.selected = selected }
            .dynovaPressable(onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(well), contentAlignment = Alignment.Center) {
            DynovaIcon(icon, contentDescription = null, size = 16.dp, tint = ink.text)
        }
        DynovaText(label, style = DynovaTheme.typography.caption.copy(fontSize = 11.sp, lineHeight = 14.sp,
            letterSpacing = 0.sp, fontWeight = FontWeight.Normal), color = ink.text, maxLines = 1)
    }
}

/** Labelled input with the label above the box. The label is also the accessible name. */
@Composable
internal fun StudioField(
    label: String, value: String, onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier, keyboardOptions: KeyboardOptions = KeyboardOptions.Default
) {
    val ink = DynovaTheme.ink
    val shape = RoundedCornerShape(7.dp)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        StudioNote(label)
        BasicTextField(
            value = value, onValueChange = onValueChange, singleLine = true, keyboardOptions = keyboardOptions,
            textStyle = DynovaTheme.typography.body.copy(color = ink.text), cursorBrush = SolidColor(ink.text),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            decorationBox = { input ->
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).background(ink.field)
                    .border(1.dp, ink.fieldBorder, shape).padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart) { input() }
            }
        )
    }
}

/** Row of keys that wraps instead of scrolling out of sight. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun StudioKeyRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) { content() }
}

/** Equal columns; the last row keeps its column width. */
@Composable
internal fun <T> StudioGrid(items: List<T>, columns: Int, gap: Dp, modifier: Modifier = Modifier,
    cell: @Composable (T, Modifier) -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        items.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { cell(it, Modifier.weight(1f)) }
                repeat(columns - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}
