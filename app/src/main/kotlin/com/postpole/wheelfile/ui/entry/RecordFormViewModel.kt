package com.postpole.wheelfile.ui.entry

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.wheelfile.ads.AdsPolicy
import com.postpole.wheelfile.ads.ProPromptCoordinator
import com.postpole.wheelfile.ads.SaveKind
import com.postpole.wheelfile.review.ReviewPromptCoordinator
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.data.CustomCategoryRepository
import com.postpole.wheelfile.data.db.CustomCategory
import com.postpole.wheelfile.billing.BillingRepository
import com.postpole.wheelfile.data.ReminderRepository
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.data.Transactor
import com.postpole.wheelfile.data.attachments.AttachmentLimit
import com.postpole.wheelfile.data.attachments.AttachmentProblem
import com.postpole.wheelfile.data.attachments.AttachmentWhere
import com.postpole.wheelfile.data.attachments.AttachmentStore
import com.postpole.wheelfile.data.attachments.StageResult
import com.postpole.wheelfile.data.attachments.StagedAttachment
import com.postpole.wheelfile.data.db.AttachmentDao
import com.postpole.wheelfile.data.db.Expense
import com.postpole.wheelfile.data.db.ExpenseCategory
import com.postpole.wheelfile.data.db.ServiceRecord
import com.postpole.wheelfile.data.db.ExpenseDao
import com.postpole.wheelfile.data.db.OwnerType
import com.postpole.wheelfile.data.db.Recurrence
import com.postpole.wheelfile.data.db.ServiceRecordDao
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleDao
import com.postpole.wheelfile.domain.entry.RecordForm
import com.postpole.wheelfile.domain.entry.RecordFormState
import com.postpole.wheelfile.domain.entry.RecordKind
import com.postpole.wheelfile.domain.entry.RecordValidation
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RecordUiState(
    val vehicle: Vehicle? = null,
    val form: RecordFormState,
    val validation: RecordValidation = RecordValidation(emptyMap()),
    val showErrors: Boolean = false,
    val attachments: List<StagedAttachment> = emptyList(),
    /** True when the next attachment would be the 31st on the free tier: the picker buttons open the Pro gate. */
    val attachmentCapReached: Boolean = false,
    val saving: Boolean = false,
    /** True when an existing service or expense is being edited. */
    val editing: Boolean = false,
) {
    val isService: Boolean get() = form.kind == RecordKind.SERVICE
}

sealed interface RecordEvent {
    /** [promptNotifications] is true when the first reminder was just saved (ask for the notification permission). */
    data class Saved(val promptNotifications: Boolean) : RecordEvent
    data object SaveFailed : RecordEvent
    data object AttachmentFailed : RecordEvent
    data object AttachmentTooLarge : RecordEvent
    data object OpenProGate : RecordEvent

    /** The row being edited is missing or belongs to another vehicle: the screen closes, nothing is written. */
    data object NotFound : RecordEvent

    /** Creating a custom category needs Pro: the UI opens the Pro screen with the custom_categories trigger. */
    data object CustomCategoriesProRequired : RecordEvent
}

/** Service and Expense forms share this view model, the field components and the attachments. No pump-session rule. */
@HiltViewModel
class RecordFormViewModel internal constructor(
    private val vehicles: VehicleDao,
    private val services: ServiceRecordDao,
    private val expenses: ExpenseDao,
    private val reminders: ReminderRepository,
    private val attachmentStore: AttachmentStore,
    attachmentDao: AttachmentDao,
    private val transactor: Transactor,
    private val settings: SettingsRepository,
    private val adsPolicy: AdsPolicy,
    private val analytics: Analytics,
    private val isPro: StateFlow<Boolean>,
    private val vehicleId: Long,
    kind: RecordKind,
    private val proPrompts: ProPromptCoordinator? = null,
    private val clock: () -> Long,
    private val reviews: ReviewPromptCoordinator? = null,
    private val categories: CustomCategoryRepository? = null,
    private val recordId: Long? = null,
    /** A new service only: the service item to pre-fill (a reminder title). Nothing is stored until Save. */
    prefillTitle: String? = null,
) : ViewModel() {

    @Inject
    constructor(
        savedState: SavedStateHandle,
        vehicles: VehicleDao,
        services: ServiceRecordDao,
        expenses: ExpenseDao,
        reminders: ReminderRepository,
        attachmentStore: AttachmentStore,
        attachmentDao: AttachmentDao,
        transactor: Transactor,
        settings: SettingsRepository,
        adsPolicy: AdsPolicy,
        analytics: Analytics,
        billing: BillingRepository,
        proPrompts: ProPromptCoordinator,
        reviews: ReviewPromptCoordinator,
        categories: CustomCategoryRepository,
    ) : this(
        vehicles, services, expenses, reminders, attachmentStore, attachmentDao, transactor, settings, adsPolicy, analytics,
        isPro = billing.isPro,
        vehicleId = checkNotNull(savedState.get<Long>("vehicleId")),
        kind = if (savedState.get<String>("kind") == "expense") RecordKind.EXPENSE else RecordKind.SERVICE,
        proPrompts = proPrompts,
        clock = System::currentTimeMillis,
        reviews = reviews,
        categories = categories,
        recordId = savedState.get<Long>("recordId")?.takeIf { it != -1L },
        prefillTitle = savedState.get<String>("title"),
    )

    /** Existing custom expense categories, A to Z. Free users see and pick them too; only creating needs Pro. */
    val customCategories: Flow<List<CustomCategory>> = categories?.observeAll() ?: flowOf(emptyList())

    /** Live Pro flag for the "New category" chip (the lock icon). */
    val pro: StateFlow<Boolean> get() = isPro

    private val _state = MutableStateFlow(
        RecordUiState(
            form = RecordFormState(
                kind = kind,
                dateTime = clock(),
                items = if (kind == RecordKind.SERVICE && recordId == null) listOfNotNull(RecordForm.prefillItem(prefillTitle)) else emptyList(),
            ),
            editing = recordId != null,
        ),
    )
    val state: StateFlow<RecordUiState> = _state.asStateFlow()

    private val _events = Channel<RecordEvent>(Channel.BUFFERED)
    val events: Flow<RecordEvent> = _events.receiveAsFlow()

    private var attachmentCount = 0
    private var saved = false

    /** Edit mode only: the stored row and the form as it was pre-filled. */
    private var originalService: ServiceRecord? = null
    private var originalExpense: Expense? = null
    private var initialForm: RecordFormState? = null

    init {
        viewModelScope.launch {
            val vehicle = vehicles.get(vehicleId) ?: return@launch
            var prefill: RecordFormState? = null
            if (recordId != null) {
                if (kind == RecordKind.SERVICE) {
                    originalService = services.getForVehicle(vehicleId).firstOrNull { it.id == recordId }
                    prefill = originalService?.let { RecordForm.fromServiceRecord(it, vehicle) }
                } else {
                    originalExpense = expenses.getForVehicle(vehicleId).firstOrNull { it.id == recordId }
                    prefill = originalExpense?.let { RecordForm.fromExpense(it, vehicle) }
                }
                if (prefill == null) {
                    _events.send(RecordEvent.NotFound)
                    return@launch
                }
                initialForm = prefill
            }
            _state.update {
                it.copy(
                    vehicle = vehicle,
                    form = prefill ?: it.form.copy(reminderDistance = RecordForm.defaultReminderDistance(vehicle.distanceUnit)),
                )
            }
            recompute()
        }
        viewModelScope.launch {
            attachmentDao.observeCount().collect {
                attachmentCount = it
                refreshCap()
            }
        }
        viewModelScope.launch { isPro.collect { refreshCap() } }
    }

    private fun refreshCap() = _state.update {
        it.copy(attachmentCapReached = !AttachmentLimit.canAdd(attachmentCount + it.attachments.size, isPro.value))
    }

    private fun update(block: (RecordFormState) -> RecordFormState) {
        _state.update { it.copy(form = block(it.form)) }
        recompute()
    }

    private fun recompute() = _state.update { s ->
        val v = s.vehicle ?: return@update s
        s.copy(validation = RecordForm.validate(s.form, v))
    }

    fun setDate(epochMillis: Long) = update { it.copy(dateTime = epochMillis) }
    fun setOdometer(t: String) = update { it.copy(odometer = t.take(12)) }
    fun setCost(t: String) = update { it.copy(cost = t.take(12)) }
    fun setWorkshop(t: String) = update { it.copy(workshop = t.take(80)) }
    fun setNote(t: String) = update { it.copy(note = t.take(500)) }
    fun toggleItem(item: String) = update { RecordForm.toggleItem(it, item) }
    fun setCustomItem(t: String) = update { it.copy(customItem = t.take(40)) }
    fun addCustomItem() = update { RecordForm.addCustomItem(it) }
    fun setCategory(c: ExpenseCategory) = update { it.copy(category = c, customCategoryId = null) }

    /** Picking an existing custom category is free (it only references data): saved as OTHER plus the id. */
    fun setCustomCategory(id: Long) = update { it.copy(category = ExpenseCategory.OTHER, customCategoryId = id) }

    /** A tap on the locked "New category" chip. The check lives here so a stale chip can never open the add dialog. */
    fun requireCustomCategoriesPro() {
        _events.trySend(RecordEvent.CustomCategoriesProRequired)
    }

    /** Creates and selects a category (Pro). [name] was validated by the dialog; the repository normalises it again. */
    fun addCustomCategory(name: String) {
        if (!isPro.value) {
            requireCustomCategoriesPro()
            return
        }
        val repo = categories ?: return
        viewModelScope.launch {
            val id = repo.add(name) ?: return@launch // the silent ceiling: a no-op
            analytics.logEvent(AnalyticsEvents.CUSTOM_CATEGORY_CREATED, mapOf(AnalyticsParams.ITEM_COUNT to repo.count()))
            setCustomCategory(id)
        }
    }
    fun setRecurring(r: Recurrence?) = update { it.copy(recurring = r) }
    fun setCreateReminder(v: Boolean) = update { it.copy(createReminder = v) }
    fun setReminderMonths(t: String) = update { it.copy(reminderMonths = t.filter(Char::isDigit).take(3)) }
    fun setReminderDistance(t: String) = update { it.copy(reminderDistance = t.take(8)) }

    /** A picked photo, captured photo or PDF. At the free cap this opens the Pro gate instead of copying. */
    fun addAttachment(source: String) {
        viewModelScope.launch {
            when (val result = attachmentStore.stage(source, pending = _state.value.attachments.size)) {
                is StageResult.Staged -> {
                    _state.update { it.copy(attachments = it.attachments + result.attachment) }
                    refreshCap()
                }
                StageResult.CapReached -> openProGate()
                StageResult.Failed -> _events.send(RecordEvent.AttachmentFailed)
                StageResult.TooLarge -> _events.send(RecordEvent.AttachmentTooLarge)
            }
        }
    }

    fun removeAttachment(staged: StagedAttachment) {
        _state.update { it.copy(attachments = it.attachments - staged) }
        refreshCap()
        viewModelScope.launch { attachmentStore.discard(staged) }
    }

    fun stagedFile(staged: StagedAttachment) = attachmentStore.fileFor(staged.fileName)

    fun reportStagedProblem(staged: StagedAttachment, problem: AttachmentProblem) =
        attachmentStore.issues.report("staged:${staged.fileName}", problem, AttachmentWhere.ENTRY)

    fun openProGate() {
        analytics.logEvent(AnalyticsEvents.ATTACHMENT_CAP_REACHED)
        _events.trySend(RecordEvent.OpenProGate)
    }

    fun reportAttachmentFailure() {
        _events.trySend(RecordEvent.AttachmentFailed)
    }

    fun save() {
        val s = _state.value
        val vehicle = s.vehicle ?: return
        if (s.saving || vehicle.archived) return
        val validation = RecordForm.validate(s.form, vehicle)
        _state.update { it.copy(validation = validation, showErrors = true) }
        if (!validation.isValid) return
        if (recordId != null && initialForm == null) return // edit mode: still loading, or closed as not found
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                val now = clock()
                val service = s.isService
                if (recordId != null) {
                    saveEdit(s, vehicle, recordId, now)
                    return@launch
                }
                val leadDays = if (s.form.createReminder) settings.defaultReminderLeadDays.first() else RecordForm.DEFAULT_LEAD_DAYS
                val reminder = RecordForm.toNextReminder(s.form, vehicle, leadDays = leadDays)
                val owner = if (service) OwnerType.SERVICE else OwnerType.EXPENSE
                // Record, attachment rows and next reminder commit together: a failure leaves no partial rows, and
                // the staged files stay in place so the user can retry.
                val dropped = transactor.run {
                    val ownerId = if (service) {
                        services.insert(RecordForm.toServiceRecord(s.form, vehicle, now))
                    } else {
                        expenses.insert(RecordForm.toExpense(s.form, vehicle, now))
                    }
                    val over = attachmentStore.commitAll(s.attachments, owner, ownerId)
                    if (reminder != null) reminders.save(reminder)
                    over
                }
                saved = true
                attachmentStore.discardAll(dropped) // files over the free cap, only after the commit
                var prompt = false
                if (reminder != null) {
                    analytics.logEvent(AnalyticsEvents.REMINDER_CREATED, mapOf("source" to "service"))
                    if (!settings.notificationPrompted.first()) {
                        settings.setNotificationPrompted()
                        prompt = true
                    }
                }
                // Service and expense saves are not a pump session: they never block the interstitial rule.
                val saveKind = if (service) SaveKind.SERVICE else SaveKind.EXPENSE
                adsPolicy.onSaved(saveKind)
                // The Nth saved entry earns the entries_milestone sheet (shown on Vehicle detail > Overview).
                proPrompts?.onEntrySaved(saveKind)
                if (service) {
                    proPrompts?.onServiceSaved(now)
                    // The first service ever makes the in-app review request pending (asked at a later rest point).
                    reviews?.onServiceSaved()
                }
                analytics.logEvent(if (service) AnalyticsEvents.SERVICE_SAVED else AnalyticsEvents.EXPENSE_SAVED)
                _events.send(RecordEvent.Saved(prompt))
            } catch (e: Exception) {
                analytics.recordNonFatal(e)
                _state.update { it.copy(saving = false) }
                _events.send(RecordEvent.SaveFailed)
            }
        }
    }

    /**
     * An edit is not a new save: no ads hook, no Pro prompt, no milestone count, no next reminder. The row keeps its id,
     * so its attachment rows stay attached; any newly staged files are committed to the same owner.
     */
    private suspend fun saveEdit(s: RecordUiState, vehicle: Vehicle, id: Long, now: Long) {
        val initial = checkNotNull(initialForm)
        val service = s.isService
        val owner = if (service) OwnerType.SERVICE else OwnerType.EXPENSE
        val dropped = transactor.run {
            if (service) {
                val original = services.getForVehicle(vehicleId).firstOrNull { it.id == id }
                    ?: return@run null
                services.update(RecordForm.toUpdatedServiceRecord(s.form, initial, original, vehicle, now))
            } else {
                val original = expenses.getForVehicle(vehicleId).firstOrNull { it.id == id }
                    ?: return@run null
                expenses.update(RecordForm.toUpdatedExpense(s.form, initial, original, vehicle, now))
            }
            attachmentStore.commitAll(s.attachments, owner, id)
        }
        if (dropped == null) {
            _state.update { it.copy(saving = false) }
            _events.send(RecordEvent.NotFound)
            return
        }
        saved = true
        attachmentStore.discardAll(dropped)
        analytics.logEvent(
            AnalyticsEvents.ENTRY_EDITED,
            mapOf(AnalyticsParams.KIND to if (service) "service" else "expense"),
        )
        _events.send(RecordEvent.Saved(promptNotifications = false))
    }

    override fun onCleared() {
        // Staged copies of a form that was closed without saving are not kept.
        if (!saved) {
            _state.value.attachments.forEach { attachmentStore.discardNow(it) }
        }
    }
}
