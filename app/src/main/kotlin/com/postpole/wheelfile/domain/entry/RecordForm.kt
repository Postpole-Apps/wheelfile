package com.postpole.wheelfile.domain.entry

import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.Expense
import com.postpole.wheelfile.data.db.ExpenseCategory
import com.postpole.wheelfile.data.db.Recurrence
import com.postpole.wheelfile.data.db.Reminder
import com.postpole.wheelfile.data.db.ReminderKind
import com.postpole.wheelfile.data.db.ServiceRecord
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.ui.common.plainNumber
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId

enum class RecordKind { SERVICE, EXPENSE }

/** Text-field state shared by the Service and Expense forms. */
data class RecordFormState(
    val kind: RecordKind,
    val dateTime: Long,
    val odometer: String = "",
    /** Selected service items (preset labels and custom text), in the order picked. */
    val items: List<String> = emptyList(),
    val customItem: String = "",
    /** Service cost or expense amount. */
    val cost: String = "",
    val workshop: String = "",
    val category: ExpenseCategory? = null,
    /** Set when a custom category is picked; [category] is then OTHER. */
    val customCategoryId: Long? = null,
    val recurring: Recurrence? = null,
    val note: String = "",
    /** "Create next reminder from this" (service only). */
    val createReminder: Boolean = false,
    val reminderMonths: String = DEFAULT_REMINDER_MONTHS,
    val reminderDistance: String = "",
) {
    companion object {
        const val DEFAULT_REMINDER_MONTHS = "12"
        const val DEFAULT_REMINDER_KM = "10000"
        const val DEFAULT_REMINDER_MI = "6000"
    }
}

enum class RecordField { ITEMS, CATEGORY, COST, ODOMETER, REMINDER_MONTHS, REMINDER_DISTANCE }

data class RecordValidation(val errors: Map<RecordField, FieldError>) {
    val isValid: Boolean get() = errors.isEmpty()
}

object RecordForm {
    /** Preset categories shown on the Expense form. */
    val EXPENSE_CATEGORIES: List<ExpenseCategory> = ExpenseCategory.entries

    private val MAX_ODOMETER = BigDecimal("9999999")
    private val MAX_MONEY = BigDecimal("9999999999")
    private const val MAX_REMINDER_MONTHS = 120

    fun defaultReminderDistance(unit: DistanceUnit): String =
        if (unit == DistanceUnit.MI) RecordFormState.DEFAULT_REMINDER_MI else RecordFormState.DEFAULT_REMINDER_KM

    fun toggleItem(state: RecordFormState, item: String): RecordFormState =
        state.copy(items = if (item in state.items) state.items - item else state.items + item)

    /** Longest service item the form accepts. */
    const val MAX_ITEM_LENGTH = 40

    /** The pre-filled service item from a navigation title (a reminder title), trimmed and capped. Null when blank. */
    fun prefillItem(title: String?): String? = title?.trim()?.take(MAX_ITEM_LENGTH)?.trim()?.ifEmpty { null }

    /** Adds the typed custom item (trimmed, de-duplicated ignoring case). */
    fun addCustomItem(state: RecordFormState): RecordFormState {
        val text = state.customItem.trim().take(MAX_ITEM_LENGTH)
        if (text.isEmpty()) return state.copy(customItem = "")
        val items = if (state.items.any { it.equals(text, ignoreCase = true) }) state.items else state.items + text
        return state.copy(items = items, customItem = "")
    }

    private fun money(text: String, digits: Int): Long? = EntryForm.parseDecimal(text)?.let { PriceMath.toMinor(it, digits) }

    fun validate(state: RecordFormState, vehicle: Vehicle): RecordValidation {
        val errors = linkedMapOf<RecordField, FieldError>()
        val service = state.kind == RecordKind.SERVICE

        if (service && state.items.isEmpty() && state.customItem.isBlank()) errors[RecordField.ITEMS] = FieldError.REQUIRED
        if (!service && state.category == null) errors[RecordField.CATEGORY] = FieldError.REQUIRED

        val cost = EntryForm.parseDecimal(state.cost)
        when {
            state.cost.isBlank() -> if (!service) errors[RecordField.COST] = FieldError.REQUIRED
            cost == null || (!service && cost.signum() == 0) -> errors[RecordField.COST] = FieldError.INVALID
            cost > MAX_MONEY -> errors[RecordField.COST] = FieldError.TOO_LARGE
        }

        val odometer = EntryForm.parseDecimal(state.odometer)
        when {
            state.odometer.isBlank() -> Unit
            odometer == null || odometer.signum() == 0 -> errors[RecordField.ODOMETER] = FieldError.INVALID
            odometer > MAX_ODOMETER -> errors[RecordField.ODOMETER] = FieldError.TOO_LARGE
        }

        if (service && state.createReminder) {
            val months = state.reminderMonths.toIntOrNull()
            val distance = EntryForm.parseDecimal(state.reminderDistance)
            if (state.reminderMonths.isNotBlank() && (months == null || months !in 1..MAX_REMINDER_MONTHS)) {
                errors[RecordField.REMINDER_MONTHS] = FieldError.INVALID
            }
            if (state.reminderDistance.isNotBlank() && (distance == null || distance.signum() == 0)) {
                errors[RecordField.REMINDER_DISTANCE] = FieldError.INVALID
            } else if (distance != null && state.odometer.isBlank()) {
                // A distance interval needs a starting odometer reading.
                errors[RecordField.ODOMETER] = FieldError.REQUIRED
            }
            if (state.reminderMonths.isBlank() && state.reminderDistance.isBlank()) {
                errors[RecordField.REMINDER_MONTHS] = FieldError.REQUIRED
            }
        }
        return RecordValidation(errors)
    }

    /** Builds the entity. Call only when [validate] returned no errors. */
    fun toServiceRecord(state: RecordFormState, vehicle: Vehicle, now: Long): ServiceRecord {
        val digits = EntryForm.fractionDigits(vehicle.currency)
        val items = addCustomItem(state).items
        return ServiceRecord(
            vehicleId = vehicle.id,
            dateTime = state.dateTime,
            odometer = EntryForm.parseDecimal(state.odometer)?.toDouble(),
            items = items,
            totalMinor = money(state.cost, digits),
            workshop = state.workshop.trim().ifEmpty { null },
            note = state.note.trim().ifEmpty { null },
            createdAt = now,
            updatedAt = now,
        )
    }

    fun toExpense(state: RecordFormState, vehicle: Vehicle, now: Long): Expense {
        val digits = EntryForm.fractionDigits(vehicle.currency)
        return Expense(
            vehicleId = vehicle.id,
            dateTime = state.dateTime,
            odometer = EntryForm.parseDecimal(state.odometer)?.toDouble(),
            category = state.category!!,
            customCategoryId = state.customCategoryId,
            amountMinor = money(state.cost, digits)!!,
            recurring = state.recurring,
            note = state.note.trim().ifEmpty { null },
            createdAt = now,
            updatedAt = now,
        )
    }

    private fun costText(minor: Long?, vehicle: Vehicle): String =
        minor?.let { plainNumber(PriceMath.fromMinor(it, EntryForm.fractionDigits(vehicle.currency))) } ?: ""

    /** Pre-fills the form for editing a stored service. The "next reminder" switch stays off: an edit never creates one. */
    fun fromServiceRecord(record: ServiceRecord, vehicle: Vehicle): RecordFormState = RecordFormState(
        kind = RecordKind.SERVICE,
        dateTime = record.dateTime,
        odometer = record.odometer?.let { plainNumber(BigDecimal.valueOf(it)) } ?: "",
        items = record.items,
        cost = costText(record.totalMinor, vehicle),
        workshop = record.workshop.orEmpty(),
        note = record.note.orEmpty(),
        reminderDistance = defaultReminderDistance(vehicle.distanceUnit),
    )

    fun fromExpense(expense: Expense, vehicle: Vehicle): RecordFormState = RecordFormState(
        kind = RecordKind.EXPENSE,
        dateTime = expense.dateTime,
        odometer = expense.odometer?.let { plainNumber(BigDecimal.valueOf(it)) } ?: "",
        cost = costText(expense.amountMinor, vehicle),
        category = expense.category,
        customCategoryId = expense.customCategoryId,
        recurring = expense.recurring,
        note = expense.note.orEmpty(),
        reminderDistance = defaultReminderDistance(vehicle.distanceUnit),
    )

    /** The edited service: same id, vehicle, creation time and import keys; [ServiceRecord.updatedAt] is [now]. Untouched money is kept verbatim. */
    fun toUpdatedServiceRecord(state: RecordFormState, initial: RecordFormState, original: ServiceRecord, vehicle: Vehicle, now: Long): ServiceRecord {
        val built = toServiceRecord(state, vehicle, now).copy(
            id = original.id,
            vehicleId = original.vehicleId,
            importSource = original.importSource,
            importKey = original.importKey,
            createdAt = original.createdAt,
        )
        return if (state.cost == initial.cost) built.copy(totalMinor = original.totalMinor) else built
    }

    fun toUpdatedExpense(state: RecordFormState, initial: RecordFormState, original: Expense, vehicle: Vehicle, now: Long): Expense {
        val built = toExpense(state, vehicle, now).copy(
            id = original.id,
            vehicleId = original.vehicleId,
            importSource = original.importSource,
            importKey = original.importKey,
            createdAt = original.createdAt,
        )
        return if (state.cost == initial.cost) built.copy(amountMinor = original.amountMinor) else built
    }

    /**
     * The "Create next reminder from this" result: due [RecordFormState.reminderMonths] after the service date and/or
     * [RecordFormState.reminderDistance] after its odometer, whichever comes first. Null when the switch is off.
     */
    fun toNextReminder(
        state: RecordFormState,
        vehicle: Vehicle,
        zone: ZoneId = ZoneId.systemDefault(),
        leadDays: Int = DEFAULT_LEAD_DAYS,
    ): Reminder? {
        if (state.kind != RecordKind.SERVICE || !state.createReminder) return null
        val months = state.reminderMonths.toIntOrNull()?.takeIf { it > 0 }
        val distance = EntryForm.parseDecimal(state.reminderDistance)?.toDouble()?.takeIf { it > 0.0 }
        val odometer = EntryForm.parseDecimal(state.odometer)?.toDouble()
        val dueOdometer = if (distance != null && odometer != null) odometer + distance else null
        val dueDate = months?.let {
            Instant.ofEpochMilli(state.dateTime).atZone(zone).toLocalDate().plusMonths(it.toLong())
                .atStartOfDay(zone).toInstant().toEpochMilli()
        }
        if (dueDate == null && dueOdometer == null) return null
        val title = addCustomItem(state).items.joinToString().take(60).ifEmpty { "Service" }
        return Reminder(
            vehicleId = vehicle.id,
            title = title,
            kind = when {
                dueDate != null && dueOdometer != null -> ReminderKind.FIRST_OF
                dueDate != null -> ReminderKind.DATE
                else -> ReminderKind.ODOMETER
            },
            dueDate = dueDate,
            dueOdometer = dueOdometer,
            repeatMonths = months.takeIf { dueDate != null },
            repeatDistance = distance.takeIf { dueOdometer != null },
            leadDays = leadDays,
            leadDistance = defaultLeadDistance(vehicle.distanceUnit),
        )
    }

    const val DEFAULT_LEAD_DAYS = 14

    fun defaultLeadDistance(unit: DistanceUnit): Double = if (unit == DistanceUnit.MI) 300.0 else 500.0
}
