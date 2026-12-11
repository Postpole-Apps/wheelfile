package com.postpole.wheelfile.domain.category

import com.postpole.wheelfile.data.db.CustomCategory

/** Stored value of [CustomCategory.kind]. Only expense categories are written or read for now. */
object CustomCategoryKind {
    const val KIND_EXPENSE = "expense"
}

/** Name rules for custom expense categories: a pure function, so the dialogs and the tests share it. */
object CustomCategoryRules {
    const val MAX_NAME = 30

    /** Silent technical ceiling. Never shown in the UI; enforced only by the repository and by hiding the add controls. */
    const val MAX_COUNT = 50

    sealed interface Result {
        data object Ok : Result
        data class Invalid(val error: Error) : Result
    }

    enum class Error { EMPTY, EXISTS }

    /**
     * [builtInLabels] are the built-in labels in the current locale. [editingId] is the row being renamed, or null.
     * [raw] is normalised first, so "Fuel" and "fuel " are the same name.
     */
    fun validate(raw: String, existing: List<CustomCategory>, builtInLabels: List<String>, editingId: Long?): Result {
        val name = normalize(raw)
        if (name.isEmpty()) return Result.Invalid(Error.EMPTY)
        val clash = existing.any { it.id != editingId && it.name.equals(name, ignoreCase = true) } ||
            builtInLabels.any { it.equals(name, ignoreCase = true) }
        return if (clash) Result.Invalid(Error.EXISTS) else Result.Ok
    }

    /** Trims, collapses inner whitespace and cuts to [MAX_NAME] code points (never inside a surrogate pair). */
    fun normalize(raw: String): String {
        val collapsed = raw.trim().replace(WHITESPACE, " ")
        if (collapsed.codePointCount(0, collapsed.length) <= MAX_NAME) return collapsed
        return collapsed.substring(0, collapsed.offsetByCodePoints(0, MAX_NAME)).trimEnd()
    }

    /** Cuts typed or pasted text to [MAX_NAME] code points without touching its spaces (the field keeps what is typed). */
    fun capInput(raw: String): String {
        if (raw.codePointCount(0, raw.length) <= MAX_NAME) return raw
        return raw.substring(0, raw.offsetByCodePoints(0, MAX_NAME))
    }

    private val WHITESPACE = Regex("\\s+")
}
