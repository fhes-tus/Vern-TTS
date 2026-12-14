package com.veritas.reader

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veritas.reader.ui.screens.VernCard
import com.veritas.reader.ui.screens.menuString
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.vernTextFieldColors

@Composable
internal fun CustomAiHandoffCard(onSend: (String, String) -> Unit) {
    var instructions by rememberSaveable { mutableStateOf("") }
    var passage by rememberSaveable { mutableStateOf("") }
    val fill = VernCard.color(MaterialTheme.colorScheme.background)
    Card(shape = VeritasPackStyle.cardShape(), colors = CardDefaults.cardColors(containerColor = fill), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(menuString(R.string.ui_your_own_prompt), style = MaterialTheme.typography.titleLarge)
            Text(menuString(R.string.ui_write_what_you_want_to_ask_add_a_passage_if_your_question_needs_o),
                style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(instructions, { instructions = it.take(5000) }, label = { Text(menuString(R.string.ui_instructions)) },
                placeholder = { Text(menuString(R.string.ui_for_example_compare_these_characters_motivations)) },
                minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth(),
                colors = vernTextFieldColors(fill))
            OutlinedTextField(passage, { passage = it.take(12000) },
                label = { Text(menuString(R.string.ui_passage_or_context_optional)) }, minLines = 2, maxLines = 6,
                modifier = Modifier.fillMaxWidth(), colors = vernTextFieldColors(fill))
            Button(onClick = { onSend(instructions.trim(), passage.trim()) }, enabled = instructions.isNotBlank(),
                modifier = Modifier.fillMaxWidth()) {
                Text(menuString(R.string.ui_send_to_assistant))
            }
            Text(menuString(R.string.ui_opens_your_chosen_assistant_or_the_share_menu_your_draft_stays_he),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
