package com.veritas.reader.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.ui.ReaderPersona
import com.veritas.reader.ui.ReaderPersonas

/** Asks what kind of reader someone is. */
@Composable
fun OnboardingPersonaSelectionScreen(
    selectedPersona: String,
    onSelectPersona: (ReaderPersona) -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        OnboardingHeading(menuString(R.string.vern_setup_reading), menuString(R.string.vern_setup_reading_body))
        SheetGroup {
            ReaderPersonas.forEach { persona ->
                ChoiceItem(persona.title, persona.subtitle, persona.id == selectedPersona) { onSelectPersona(persona) }
            }
        }
    }
}

@Composable
internal fun OnboardingHeading(title: String, detail: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
        Text(detail, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
