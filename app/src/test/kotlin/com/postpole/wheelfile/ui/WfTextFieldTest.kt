package com.postpole.wheelfile.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.input.ImeAction
import com.postpole.wheelfile.ui.common.WfTextField
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WfTextFieldTest {
    @get:Rule val rule = createComposeRule()

    private fun hasIme(action: ImeAction) = SemanticsMatcher.expectValue(SemanticsProperties.ImeAction, action)

    @Test fun defaultImeIsNextForSingleLine_defaultForMultiLine() {
        rule.setContent {
            WheelfileTheme {
                WfTextField("Single", "", {})
                WfTextField("Multi", "", {}, singleLine = false)
            }
        }
        rule.onNodeWithText("Single").assert(hasIme(ImeAction.Next))
        rule.onNodeWithText("Multi").assert(hasIme(ImeAction.Default))
    }

    @Test fun doneWithoutCallbackClearsFocus() {
        rule.setContent {
            WheelfileTheme {
                var text by remember { mutableStateOf("") }
                // In a non-touch window Android hands default focus back to the first field after a
                // clear, so the field under test is not the first one.
                WfTextField("Other", "", {})
                WfTextField("Only", text, { text = it }, imeAction = ImeAction.Done)
            }
        }
        rule.onNodeWithText("Only").performTextInput("x")
        rule.onNodeWithText("Only").assertIsFocused()
        rule.onNodeWithText("Only").performImeAction()
        rule.waitForIdle()
        rule.onNodeWithText("Only").assertIsNotFocused()
    }

    @Test fun doneWithCallbackInvokesItOnce() {
        var calls = 0
        rule.setContent {
            WheelfileTheme {
                WfTextField("Only", "", {}, imeAction = ImeAction.Done, onDone = { calls++ })
            }
        }
        rule.onNodeWithText("Only").performClick()
        rule.onNodeWithText("Only").performImeAction()
        assertEquals(1, calls)
    }
}
