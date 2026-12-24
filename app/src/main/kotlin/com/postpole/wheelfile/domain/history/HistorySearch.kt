package com.postpole.wheelfile.domain.history

import com.postpole.wheelfile.data.db.ExpenseCategory
import java.text.Normalizer
import java.util.Locale

/** History search over rows already in memory: case- and accent-insensitive, trimmed, O(n). */
object HistorySearch {

    private val marks = Regex("\\p{M}+")

    /** Lower-cases, trims and strips accents, so "Révision" matches "revision". */
    fun normalize(text: String): String =
        marks.replace(Normalizer.normalize(text.trim(), Normalizer.Form.NFD), "").lowercase(Locale.ROOT)

    /**
     * True when [query] is blank, or when it is contained in the note, a service item, the category label, the
     * workshop or the custom category name of [row]. [categoryLabel] gives the localized built-in category label.
     */
    fun matches(row: HistoryRow, query: String, categoryLabel: (ExpenseCategory) -> String): Boolean {
        val q = normalize(query)
        if (q.isEmpty()) return true
        val fields = buildList {
            add(row.note)
            addAll(row.serviceItems)
            add(row.workshop)
            add(row.customCategoryName)
            row.expenseCategory?.let { add(categoryLabel(it)) }
        }
        return fields.any { it != null && normalize(it).contains(q) }
    }

    /** The predicate for [HistoryBuilder.build], or null when [query] is blank. */
    fun predicate(query: String, categoryLabel: (ExpenseCategory) -> String): ((HistoryRow) -> Boolean)? {
        val q = normalize(query)
        if (q.isEmpty()) return null
        return { row -> matches(row, q, categoryLabel) }
    }
}
