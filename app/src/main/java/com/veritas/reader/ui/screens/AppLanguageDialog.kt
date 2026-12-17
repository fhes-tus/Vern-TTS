package com.veritas.reader.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.veritas.reader.AppLanguageCatalog
import com.veritas.reader.AppLanguages
import com.veritas.reader.R
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.VernMaterial

@Composable
fun AppLanguageDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val current = rememberAppLanguageSelection()
    var selected by rememberSaveable(current) { mutableStateOf(current) }
    PagedSheet("app-language-sheet", Unit, onBack = null, onDismiss = onDismiss, footer = {
        Button(
            onClick = {
                onDismiss()
                if (selected.isEmpty() || selected != current) AppLanguages.select(context, selected)
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        ) { Text(menuString(R.string.ui_save_changes)) }
    }) {
        SheetHeader(menuString(R.string.app_language), menuString(R.string.language_explanation))
        Column(Modifier.selectableGroup()) {
            SheetGroup {
                LanguageChoice("", deviceLanguageChoiceLabel(), selected) { selected = it }
                AppLanguageCatalog.choices.forEach { choice -> LanguageChoice(choice.tag, choice.nativeName, selected) { selected = it } }
            }
        }
        if (selected.isEmpty()) LocalSettingsTranslation.current?.let { translation ->
            SettingsTranslationStatus()
            SettingsTranslationControls(translation, current.isEmpty()) {
                translation.enable()
                if (current.isNotEmpty()) AppLanguages.select(context, "")
            }
        }
        SheetNote(menuString(R.string.language_device_behavior))
        SheetNote(menuString(R.string.language_preview_notice))
    }
}

@Composable
private fun LanguageChoice(tag: String, name: String, selected: String, onSelect: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().sheetRow().selectable(selected == tag, role = Role.RadioButton, onClick = { onSelect(tag) })
            .heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically
    ) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
        if (selected == tag) Icon(Icons.Default.Check, null, Modifier.size(22.dp), tint = VernMaterial.ink())
    }
}
