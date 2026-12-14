package com.veritas.reader

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import com.veritas.reader.ui.screens.NoteBlock
import com.veritas.reader.ui.screens.NoteTextBlockItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class NoteBlockTypingUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    /** Adding a picture changes the paragraph before it and then replaces it with an equal one. */
    @Test fun typingAfterAParagraphIsSplitReachesTheNote() {
        val blocks = mutableStateListOf<NoteBlock>(NoteBlock.Text(TextFieldValue("Before after")))
        rule.setContent {
            Column {
                blocks.forEachIndexed { index, block ->
                    if (block is NoteBlock.Text) NoteTextBlockItem(
                        block = block, onValueChange = { block.value = it }, onFocus = {}, onBackspaceAtStart = { false },
                        visualTransformation = VisualTransformation.None, onCardColor = Color.Black, isOnlyBlock = false,
                        modifier = Modifier.testTag("block$index"))
                }
            }
        }
        rule.runOnIdle {
            val before = TextFieldValue("Before", TextRange(6))
            (blocks[0] as NoteBlock.Text).value = before
            blocks[0] = NoteBlock.Text(before)
            blocks.add(NoteBlock.Image("picture"))
            blocks.add(NoteBlock.Text(TextFieldValue("after")))
        }
        rule.onNodeWithTag("block0").performTextInput("!")
        rule.runOnIdle { assertEquals(7, (blocks[0] as NoteBlock.Text).value.text.length) }
    }
}
