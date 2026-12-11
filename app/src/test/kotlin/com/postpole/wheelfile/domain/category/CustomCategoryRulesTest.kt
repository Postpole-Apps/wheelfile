package com.postpole.wheelfile.domain.category

import com.postpole.wheelfile.data.db.CustomCategory
import com.postpole.wheelfile.domain.category.CustomCategoryRules.Error
import com.postpole.wheelfile.domain.category.CustomCategoryRules.Result
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomCategoryRulesTest {
    private val builtIn = listOf("Insurance", "Parking", "Tolls", "Other")
    private val builtInDe = listOf("Versicherung", "Parken", "Maut", "Sonstiges")

    private fun cat(id: Long, name: String) = CustomCategory(id = id, name = name, kind = CustomCategoryKind.KIND_EXPENSE)

    @Test
    fun normalizeTrimsCollapsesSpacesAndCutsToThirtyCodePoints() {
        assertEquals("Car wash plan", CustomCategoryRules.normalize("  Car \t wash\n plan  "))
        assertEquals(29, CustomCategoryRules.normalize("a".repeat(29)).length)
        assertEquals(30, CustomCategoryRules.normalize("a".repeat(30)).length)
        assertEquals(30, CustomCategoryRules.normalize("a".repeat(31)).length)
        // 31 emoji (2 chars each) are cut by code point, never inside a surrogate pair.
        val emoji = "🚗".repeat(31)
        val cut = CustomCategoryRules.normalize(emoji)
        assertEquals(30, cut.codePointCount(0, cut.length))
        assertTrue(cut.none { Character.isSurrogate(it) && !cut.contains("🚗") })
        assertEquals("🚗".repeat(30), cut)
    }

    @Test
    fun blankIsEmpty() {
        assertEquals(Result.Invalid(Error.EMPTY), CustomCategoryRules.validate("", emptyList(), builtIn, null))
        assertEquals(Result.Invalid(Error.EMPTY), CustomCategoryRules.validate(" ", emptyList(), builtIn, null))
        assertEquals(Result.Invalid(Error.EMPTY), CustomCategoryRules.validate("   \t ", emptyList(), builtIn, null))
    }

    @Test
    fun sameNameIgnoringCaseIsExists() {
        val existing = listOf(cat(1, "Fuel"))
        assertEquals(Result.Invalid(Error.EXISTS), CustomCategoryRules.validate("fuel ", existing, builtIn, null))
        assertEquals(Result.Invalid(Error.EXISTS), CustomCategoryRules.validate("FUEL", existing, builtIn, null))
        assertEquals(Result.Ok, CustomCategoryRules.validate("Fuel card", existing, builtIn, null))
    }

    @Test
    fun builtInLabelInTheCurrentLocaleIsExists() {
        assertEquals(Result.Invalid(Error.EXISTS), CustomCategoryRules.validate("parking", emptyList(), builtIn, null))
        assertEquals(Result.Invalid(Error.EXISTS), CustomCategoryRules.validate("Parken", emptyList(), builtInDe, null))
        assertEquals(Result.Ok, CustomCategoryRules.validate("Parking", emptyList(), builtInDe, null))
    }

    @Test
    fun renameToTheSameNameWithDifferentCaseIsOk() {
        val existing = listOf(cat(1, "Fuel"), cat(2, "Washing plan"))
        assertEquals(Result.Ok, CustomCategoryRules.validate("FUEL", existing, builtIn, editingId = 1))
        assertEquals(Result.Invalid(Error.EXISTS), CustomCategoryRules.validate("washing PLAN", existing, builtIn, editingId = 1))
    }

    @Test
    fun fiftiethCategoryIsAccepted() {
        val existing = (1L..49L).map { cat(it, "Category $it") }
        assertEquals(Result.Ok, CustomCategoryRules.validate("Category 50", existing, builtIn, null))
    }

    @Test
    fun fiftyFirstIsNotAValidationError() {
        // The ceiling is not a dialog error: validate has no LIMIT and a 51st name is judged on its text alone.
        val existing = (1L..50L).map { cat(it, "Category $it") }
        assertEquals(Result.Ok, CustomCategoryRules.validate("Category 51", existing, builtIn, null))
        assertEquals(setOf("EMPTY", "EXISTS"), Error.entries.map { it.name }.toSet())
        assertEquals(50, CustomCategoryRules.MAX_COUNT)
    }

    @Test
    fun capInputKeepsTypedSpacesButCutsAPasteAtThirtyCodePoints() {
        assertEquals("abc ", CustomCategoryRules.capInput("abc "))
        assertEquals("a".repeat(30), CustomCategoryRules.capInput("a".repeat(45)))
    }
}
