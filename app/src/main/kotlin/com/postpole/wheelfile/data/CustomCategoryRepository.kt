package com.postpole.wheelfile.data

import com.postpole.wheelfile.data.db.CustomCategory
import com.postpole.wheelfile.data.db.CustomCategoryDao
import com.postpole.wheelfile.data.db.ExpenseDao
import com.postpole.wheelfile.domain.category.CustomCategoryKind
import com.postpole.wheelfile.domain.category.CustomCategoryRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Custom expense categories. There are no Pro checks here (the view models do them), so restore and import can still
 * write rows.
 */
@Singleton
class CustomCategoryRepository @Inject constructor(
    private val categories: CustomCategoryDao,
    private val expenses: ExpenseDao,
    private val transactor: Transactor,
) {
    /** Expense categories, A to Z. */
    fun observeAll(): Flow<List<CustomCategory>> =
        categories.observeAll().map { all -> all.filter { it.kind == CustomCategoryKind.KIND_EXPENSE } }

    suspend fun count(): Int = categories.count()

    /** Inserts the normalised [name] and returns its id, or null when the silent ceiling is reached (nothing is written). */
    suspend fun add(name: String): Long? = transactor.run {
        if (categories.count() >= CustomCategoryRules.MAX_COUNT) {
            null
        } else {
            categories.insert(CustomCategory(name = CustomCategoryRules.normalize(name), kind = CustomCategoryKind.KIND_EXPENSE))
        }
    }

    suspend fun rename(id: Long, name: String) {
        val current = categories.getAll().firstOrNull { it.id == id } ?: return
        categories.update(current.copy(name = CustomCategoryRules.normalize(name)))
    }

    /** Detaches the entries (they already store `OTHER`) and deletes the row together, or neither. */
    suspend fun delete(id: Long) = transactor.run {
        val current = categories.getAll().firstOrNull { it.id == id }
        expenses.clearCustomCategory(id)
        if (current != null) categories.delete(current)
    }
}
