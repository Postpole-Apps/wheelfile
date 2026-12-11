package com.postpole.wheelfile.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.postpole.wheelfile.data.db.CustomCategory
import com.postpole.wheelfile.ui.settings.CustomCategoriesScreen
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CustomCategoriesScreenTest {
    @get:Rule val rule = createComposeRule()

    private val added = mutableListOf<String>()
    private val deleted = mutableListOf<Long>()

    private fun cat(id: Long, name: String) = CustomCategory(id = id, name = name, kind = "expense")

    private fun show(categories: List<CustomCategory>, fontScale: Float = 1f) {
        rule.setContent {
            WheelfileTheme {
                val base = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                    CustomCategoriesScreen(
                        categories = categories, onBack = {}, onAdd = { added += it }, onRename = { _, _ -> },
                        onDelete = { deleted += it },
                    )
                }
            }
        }
    }

    private val nameField get() = hasSetTextAction() and hasText("Category name", substring = true)

    /** The button's label sits inside a merged clickable, so look it up in the unmerged tree. */
    private fun newCategoryButton() = rule.onNodeWithText("New category", useUnmergedTree = true)

    @Test
    fun emptyStateShown() {
        show(emptyList())
        rule.onNodeWithText("No custom categories yet. Add one to use it when you log an expense.").assertExists()
        newCategoryButton().assertExists()
    }

    @Test
    fun addDialogShowsTheExistsError() {
        show(listOf(cat(1, "Fuel plan")))
        newCategoryButton().performClick()
        rule.onNode(nameField).performTextInput("fuel PLAN ")
        rule.onNodeWithText("A category with this name already exists.").assertExists()
        rule.onNodeWithText("Save").performClick()
        assertTrue("an invalid name is never saved", added.isEmpty())
        // The dialog stays open with the error.
        rule.onNodeWithText("A category with this name already exists.").assertExists()
    }

    @Test
    fun aValidNameIsSavedNormalised() {
        show(emptyList())
        newCategoryButton().performClick()
        rule.onNode(nameField).performTextInput("  Car   wash ")
        rule.onNodeWithText("Save").performClick()
        assertEquals(listOf("Car wash"), added)
    }

    @Test
    fun deleteDialogMessageMentionsOther() {
        show(listOf(cat(5, "Car wash")))
        rule.onNodeWithContentDescription("Delete Car wash").performClick()
        rule.onNodeWithText("Delete \"Car wash\"?").assertExists()
        rule.onNodeWithText("Entries that use it will show as Other. Nothing else is deleted.").assertExists()
        rule.onNodeWithText("Delete").performClick()
        assertEquals(listOf(5L), deleted)
    }

    @Test
    fun editAndDeleteButtonsAre48dpAt200PercentFont() {
        show(listOf(cat(1, "A fairly long category name that wraps")), fontScale = 2f)
        listOf("Rename A fairly long category name that wraps", "Delete A fairly long category name that wraps").forEach {
            rule.onNodeWithContentDescription(it).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
    }

    @Test
    fun dialogTextSurvivesRotation() {
        val tester = StateRestorationTester(rule)
        tester.setContent {
            WheelfileTheme {
                CustomCategoriesScreen(
                    categories = emptyList(), onBack = {}, onAdd = {}, onRename = { _, _ -> }, onDelete = {},
                )
            }
        }
        newCategoryButton().performClick()
        rule.onNode(nameField).performTextInput("Tyres")
        tester.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Tyres").assertExists()
    }

    @Test
    fun theAddButtonIsHiddenAtFiftyCategoriesWithNoMessage() {
        show((1L..50L).map { cat(it, "Category $it") })
        rule.onNodeWithText("New category").assertDoesNotExist()
        rule.onNodeWithText("No custom categories yet. Add one to use it when you log an expense.").assertDoesNotExist()
    }
}
