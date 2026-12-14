package com.veritas.reader.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.ModalBottomSheet
import com.veritas.reader.ui.kit.Switch
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.kit.inkOn

/*
 * A tool that lives in one bottom sheet and changes page inside it, instead of stacking sheets and
 * dialogs. Back goes to the previous page, and leaves the sheet only from the first one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PagedSheet(
    tag: String, page: Any, onBack: (() -> Unit)?, onDismiss: () -> Unit, scrolls: Boolean = true,
    footer: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = onBack == null)
    ) {
        BackHandler(onBack != null) { onBack?.invoke() }
        Column(Modifier.fillMaxWidth().imePadding().testTag(tag)) {
            // Each page starts at its own top.
            key(page) {
                Column(
                    Modifier.weight(1f, fill = false)
                        .then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                        .padding(horizontal = 24.dp).padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp), content = content
                )
            }
            if (footer != null) Column(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp), content = footer
            )
        }
    }
}

@Composable
internal fun SheetHeader(title: String, detail: String? = null, onBack: (() -> Unit)? = null, trailing: (@Composable RowScope.() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.testTag("sheet-back")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, menuString(R.string.ui_back))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() })
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke(this)
    }
}

@Composable
internal fun SheetHeading(text: String) = Text(text, style = MaterialTheme.typography.titleSmall,
    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).semantics { heading() })

@Composable
internal fun SheetNote(text: String, error: Boolean = false) = Text(text, style = MaterialTheme.typography.bodyMedium,
    color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)

/** A row of a [SheetGroup]: what it is, what it is set to, and something on the right. */
@Composable
internal fun SheetItem(
    title: String, detail: String? = null, modifier: Modifier = Modifier, enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = { SheetChevron() }
) = SheetItemRow(modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick), title, detail, enabled, leading, trailing)

/** The whole row is the switch, so it is one large target and one stop for a screen reader. */
@Composable
internal fun SheetSwitchItem(title: String, detail: String?, checked: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    SheetItemRow(modifier.toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange), title, detail, enabled, null) { Switch(checked, null) }

@Composable
private fun SheetItemRow(
    action: Modifier, title: String, detail: String?, enabled: Boolean,
    leading: (@Composable () -> Unit)?, trailing: (@Composable () -> Unit)?
) {
    Row(
        Modifier.fillMaxWidth().sheetRow().then(action).heightIn(min = 60.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp).graphicsLayer { alpha = if (enabled) 1f else .45f },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
            if (!detail.isNullOrBlank()) Text(detail, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

@Composable
internal fun SliderItem(title: String, value: String, position: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().sheetRow().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        VeritasRoundSlider(position, onChange, valueRange = range)
    }
}

/** The sheet's main action when that action is hearing something. */
@Composable
internal fun PlayButton(playing: Boolean, label: String, modifier: Modifier = Modifier.fillMaxWidth(), enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 52.dp).testTag("sheet-listen")) {
        Icon(if (playing) Icons.Filled.Stop else Icons.AutoMirrored.Outlined.VolumeUp, null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (playing) menuString(R.string.ui_stop_preview) else label)
    }
}

/** A person's initial on their own colour, so one voice is easy to follow between the list and the passage. */
@Composable
internal fun PersonBadge(name: String, color: Color) {
    Box(Modifier.size(36.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).uppercase(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = inkOn(color))
    }
}

/** Text in one of those colours, readable on the card it sits on. */
@Composable
internal fun inkOnCard(color: Color): Color = VernMaterial.ink(color, VernCard.color())
