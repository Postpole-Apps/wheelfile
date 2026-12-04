package com.postpole.wheelfile.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.text.input.ImeAction
import com.postpole.wheelfile.ui.common.WfTextField
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
class WfTextFieldTest {
    @get:Rule val rule = createComposeRule()

    @Test fun defaultImeIsNextForSingleLine_defaultForMultiLine() {
        rule.setContent {
            WheelfileTheme {
                WfTextField(label = "Single", value = "", onValueChange = {})
                WfTextField(label = "Multi", value = "", onValueChange = {}, singleLine = false)
            }
        }
        val single = rule.onNodeWithText("Single").fetchSemanticsNode().config[SemanticsProperties.ImeAction]
        val multi = rule.onNodeWithText("Multi").fetchSemanticsNode().config[SemanticsProperties.ImeAction]
        assertEquals(ImeAction.Next, single)
        assertEquals(ImeAction.Default, multi)
    }

    @Test fun doneWithoutCallbackClearsFocus() {
        val requester = FocusRequester()
        val focusEvents = CopyOnWriteArrayList<Boolean>()
        rule.setContent {
            WheelfileTheme {
                var text by remember { mutableStateOf("") }
                WfTextField(
                    label = "Only",
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.focusRequester(requester).onFocusChanged { focusEvents += it.isFocused },
                    imeAction = ImeAction.Done,
                )
            }
        }
        rule.runOnUiThread { requester.requestFocus() }
        rule.onNode(hasSetTextAction()).assertIsFocused()
        focusEvents.clear()
        rule.onNode(hasSetTextAction()).performImeAction()
        rule.waitForIdle()
        // Focus was cleared (the platform may hand it back to the only focusable view afterwards).
        assertTrue("focus was not cleared: $focusEvents", focusEvents.contains(false))
    }
}
