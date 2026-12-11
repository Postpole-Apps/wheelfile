package com.postpole.wheelfile.ui

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.ads.AdsPolicy
import com.postpole.wheelfile.ads.InMemoryProPromptStateStore
import com.postpole.wheelfile.ads.ProAccess
import com.postpole.wheelfile.ads.ProPromptConfig
import com.postpole.wheelfile.ads.ProPromptCoordinator
import com.postpole.wheelfile.ads.ProPromptPolicy
import com.postpole.wheelfile.ads.ProPromptSessionGate
import com.postpole.wheelfile.ads.SaveKind
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.RecordDeleter
import com.postpole.wheelfile.data.RoomTransactor
import com.postpole.wheelfile.data.Transactor
import com.postpole.wheelfile.data.VehicleRepository
import com.postpole.wheelfile.data.attachments.AttachmentStore
import com.postpole.wheelfile.data.attachments.SourceOpener
import com.postpole.wheelfile.data.attachments.StageResult
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.EnergyLog
import com.postpole.wheelfile.data.db.EnergyStream
import com.postpole.wheelfile.data.db.Expense
import com.postpole.wheelfile.data.db.ExpenseCategory
import com.postpole.wheelfile.data.db.OwnerType
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.ServiceRecord
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.data.deleter
import com.postpole.wheelfile.domain.history.HistoryBuilder
import com.postpole.wheelfile.domain.history.HistoryFilter
import com.postpole.wheelfile.domain.history.HistoryKind
import com.postpole.wheelfile.ui.vehicle.VehicleDetailEvent
import com.postpole.wheelfile.ui.vehicle.VehicleDetailUiState
import com.postpole.wheelfile.ui.vehicle.VehicleDetailViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import com.postpole.wheelfile.CloseAfter
import com.postpole.wheelfile.DB_RULE_ORDER
import com.postpole.wheelfile.INNER_RULE_ORDER
import com.postpole.wheelfile.MAIN_RULE_ORDER
import com.postpole.wheelfile.MainDispatcherRule
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

/** Deleting a History entry through the real [VehicleDetailViewModel] and an in-memory Room. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class VehicleDetailDeleteEntryTest {
    @get:Rule(order = MAIN_RULE_ORDER) val mainRule = MainDispatcherRule()
    @get:Rule(order = DB_RULE_ORDER) val dbRule = CloseAfter { if (::db.isInitialized) db.close() }
    @get:Rule(order = INNER_RULE_ORDER) val temp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var repo: VehicleRepository
    private lateinit var store: AttachmentStore
    private val now = 1_700_000_000_000L
    private val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
    private val nonFatals = CopyOnWriteArrayList<Throwable>()
    private val analytics = object : Analytics {
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name to params
        }
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) {
            nonFatals += throwable
        }
    }
    private val scope = CoroutineScope(Dispatchers.Default)
    private val vms = mutableListOf<VehicleDetailViewModel>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = VehicleRepository(db.vehicleDao(), db.energyLogDao(), db.serviceRecordDao(), db.expenseDao())
        store = AttachmentStore(
            dir = File(temp.newFolder("files"), "attachments"), dao = db.attachmentDao(),
            opener = SourceOpener { ByteArrayInputStream("bytes".toByteArray()) },
            mimeOf = { "image/jpeg" }, isPro = { false }, clock = { 1_000L },
        )
    }

    @After
    fun tearDown() {
        // Cancel and wait for every collector first; the rules then close the DB and reset Main, in that order.
        val jobs = listOfNotNull(scope.coroutineContext[Job]) + vms.mapNotNull { it.viewModelScope.coroutineContext[Job] }
        scope.cancel()
        vms.forEach { it.viewModelScope.cancel() }
        vms.clear()
        runBlocking { jobs.joinAll() }
    }

    private fun newVehicle(archived: Boolean = false) = runBlocking {
        db.vehicleDao().insert(
            Vehicle(
                name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
                volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR",
                archived = archived, createdAt = 1, updatedAt = 1,
            ),
        )
    }

    private fun fill(vehicle: Long, odometer: Double, quantity: Double, stream: EnergyStream = EnergyStream.LIQUID) = runBlocking {
        db.energyLogDao().insert(
            EnergyLog(
                vehicleId = vehicle, stream = stream, dateTime = now + odometer.toLong() * 1_000, odometer = odometer,
                quantity = quantity, isFull = true, createdAt = 1, updatedAt = 1,
            ),
        )
    }

    private fun service(vehicle: Long) =
        runBlocking { db.serviceRecordDao().insert(ServiceRecord(vehicleId = vehicle, dateTime = now, createdAt = 1, updatedAt = 1)) }

    private fun expense(vehicle: Long) = runBlocking {
        db.expenseDao().insert(
            Expense(vehicleId = vehicle, dateTime = now, category = ExpenseCategory.OTHER, amountMinor = 100, createdAt = 1, updatedAt = 1),
        )
    }

    private fun attach(type: OwnerType, ownerId: Long, count: Int) = runBlocking {
        repeat(count) { check(store.add("src", type, ownerId) is StageResult.Staged) }
    }

    private fun attachments(type: OwnerType, ownerId: Long) = runBlocking { db.attachmentDao().getForOwner(type, ownerId).size }

    private class Harness(val vm: VehicleDetailViewModel, private val latest: AtomicReference<VehicleDetailUiState>) {
        val state: VehicleDetailUiState get() = latest.get()
    }

    private fun harness(
        vehicle: Long,
        deleter: RecordDeleter? = deleter(db, store),
        adsPolicy: AdsPolicy? = null,
        proPrompts: ProPromptCoordinator? = null,
    ): Harness {
        val vm = VehicleDetailViewModel(
            repo, vehicle, { false }, { now }, adsPolicy = adsPolicy, proPrompts = proPrompts,
            attachmentsFor = { type, id -> db.attachmentDao().getForOwner(type, id).size },
            deleter = deleter, analytics = analytics,
        )
        vms += vm
        val latest = AtomicReference(VehicleDetailUiState())
        scope.launch { vm.state.collect { latest.set(it) } }
        poll { latest.get().data != null }
        return Harness(vm, latest)
    }

    private fun poll(condition: () -> Boolean) = runBlocking {
        withTimeout(10_000) { while (!condition()) delay(20) }
    }

    /** Waits for the one-shot work of a delete: the dialog closes and the row count settles. */
    private fun requestAndConfirm(h: Harness, kind: HistoryKind, id: Long) {
        h.vm.onDeleteRequested(kind, id)
        poll { h.state.pendingDelete != null }
        h.vm.confirmDelete()
        poll { h.state.pendingDelete == null }
    }

    private fun deletedEvents() = events.filter { it.first == AnalyticsEvents.ENTRY_DELETED }

    private fun logs(vehicle: Long) = runBlocking { db.energyLogDao().getAll(vehicle) }

    @Test fun deleteFillUp_removesRowAndEnergyLog() {
        val v = newVehicle()
        val id = fill(v, 1000.0, 40.0)
        val h = harness(v)
        requestAndConfirm(h, HistoryKind.FILL_UP, id)
        poll { h.state.data!!.logs.isEmpty() }
        assertTrue(logs(v).isEmpty())
        assertTrue(HistoryBuilder.build(h.state.data!!, HistoryFilter.ALL).isEmpty())
    }

    @Test fun deleteCharge_removesRowAndEnergyLog() {
        val v = newVehicle()
        val id = fill(v, 1000.0, 30.0, EnergyStream.ELECTRIC)
        val h = harness(v)
        requestAndConfirm(h, HistoryKind.CHARGE, id)
        poll { h.state.data!!.logs.isEmpty() }
        assertTrue(logs(v).isEmpty())
    }

    @Test fun deleteService_removesRowAndItsAttachmentRows() {
        val v = newVehicle()
        val id = service(v)
        val other = service(v)
        attach(OwnerType.SERVICE, id, 2)
        attach(OwnerType.SERVICE, other, 1)
        val h = harness(v)
        requestAndConfirm(h, HistoryKind.SERVICE, id)
        poll { h.state.data!!.services.size == 1 }
        assertEquals(0, attachments(OwnerType.SERVICE, id))
        assertEquals("the other service keeps its attachment", 1, attachments(OwnerType.SERVICE, other))
    }

    @Test fun deleteExpense_removesRowAndItsAttachmentRows() {
        val v = newVehicle()
        val id = expense(v)
        attach(OwnerType.EXPENSE, id, 2)
        val h = harness(v)
        requestAndConfirm(h, HistoryKind.EXPENSE, id)
        poll { h.state.data!!.expenses.isEmpty() }
        assertEquals(0, attachments(OwnerType.EXPENSE, id))
    }

    @Test fun deleteService_withAttachments_pendingDeleteHasAttachmentsTrue() {
        val v = newVehicle()
        val withFiles = service(v)
        val without = service(v)
        attach(OwnerType.SERVICE, withFiles, 2)
        val h = harness(v)
        h.vm.onDeleteRequested(HistoryKind.SERVICE, withFiles)
        poll { h.state.pendingDelete != null }
        assertTrue(h.state.pendingDelete!!.hasAttachments)
        h.vm.dismissDelete()
        h.vm.onDeleteRequested(HistoryKind.SERVICE, without)
        poll { h.state.pendingDelete != null }
        assertFalse("0 attachments", h.state.pendingDelete!!.hasAttachments)
    }

    @Test fun deleteFillUp_pendingDeleteHasAttachmentsFalse() {
        val v = newVehicle()
        val id = fill(v, 1000.0, 40.0)
        val h = harness(v)
        h.vm.onDeleteRequested(HistoryKind.FILL_UP, id)
        poll { h.state.pendingDelete != null }
        assertEquals(HistoryKind.FILL_UP, h.state.pendingDelete!!.kind)
        assertEquals(id, h.state.pendingDelete!!.id)
        assertFalse(h.state.pendingDelete!!.hasAttachments)
    }

    @Test fun deleteFillUp_recomputesEconomyOfTheNextEntry() {
        val v = newVehicle()
        fill(v, 1000.0, 40.0)
        val middle = fill(v, 1500.0, 40.0)
        val last = fill(v, 2000.0, 50.0)
        val h = harness(v)
        fun lastEconomy() = HistoryBuilder.build(h.state.data!!, HistoryFilter.ALL).flatMap { it.rows }
            .first { it.id == last }.economy
        poll { lastEconomy() != null }
        assertEquals(10.0, lastEconomy()!!, 0.01)
        requestAndConfirm(h, HistoryKind.FILL_UP, middle)
        poll { h.state.data!!.logs.size == 2 }
        assertEquals(5.0, lastEconomy()!!, 0.01)
    }

    @Test fun delete_doesNotCallAdsPolicyOrProPromptSaveHooks() {
        val v = newVehicle()
        val id = fill(v, 1000.0, 40.0)
        val saves = CopyOnWriteArrayList<SaveKind>()
        val gate = object : ProPromptSessionGate {
            override val proPromptShownThisSession = false
            override fun onInterstitialShown() = Unit
            override fun onSaved(kind: SaveKind) {
                saves += kind
            }
        }
        val ads = AdsPolicy(clock = { now }, installTimeMs = now, isFirstSession = false, proPrompts = gate)
        val policy = ProPromptPolicy({ now }, InMemoryProPromptStateStore())
        val coordinator = ProPromptCoordinator(policy, { ProPromptConfig() }, { ProAccess.FREE }, { 0 }, analytics)
        val h = harness(v, adsPolicy = ads, proPrompts = coordinator)
        requestAndConfirm(h, HistoryKind.FILL_UP, id)
        poll { h.state.data!!.logs.isEmpty() }
        assertTrue("AdsPolicy.onSaved was not called", saves.isEmpty())
        assertFalse("markSaveCompleted was not called", coordinator.consumeSaveCompleted())
        assertEquals("only entry_deleted was logged", listOf(AnalyticsEvents.ENTRY_DELETED), events.map { it.first })
    }

    @Test fun delete_lowersTotalEntryCountAndLeavesPendingPromptsAlone() {
        val v = newVehicle()
        val id = fill(v, 1000.0, 40.0)
        service(v)
        val policy = ProPromptPolicy({ now }, InMemoryProPromptStateStore())
        val before = policy.current
        val coordinator = ProPromptCoordinator(policy, { ProPromptConfig() }, { ProAccess.FREE }, { repo.totalEntryCount() }, analytics)
        val h = harness(v, proPrompts = coordinator)
        assertEquals(2, runBlocking { repo.totalEntryCount() })
        requestAndConfirm(h, HistoryKind.FILL_UP, id)
        poll { h.state.data!!.logs.isEmpty() }
        assertEquals(1, runBlocking { repo.totalEntryCount() })
        assertEquals("prompt state is untouched", before, policy.current)
    }

    @Test fun delete_archivedVehicle_isIgnored() {
        val v = newVehicle(archived = true)
        val id = fill(v, 1000.0, 40.0)
        val h = harness(v)
        h.vm.onDeleteRequested(HistoryKind.FILL_UP, id)
        h.vm.confirmDelete()
        assertNull(h.state.pendingDelete)
        assertEquals(1, logs(v).size)
        assertTrue(deletedEvents().isEmpty())
    }

    @Test fun delete_missingRow_isNoOpAndClosesDialog() {
        val v = newVehicle()
        val id = fill(v, 1000.0, 40.0)
        val h = harness(v)
        h.vm.onDeleteRequested(HistoryKind.FILL_UP, id)
        poll { h.state.pendingDelete != null }
        runBlocking { db.energyLogDao().delete(logs(v).single()) }
        poll { h.state.data!!.logs.isEmpty() }
        h.vm.confirmDelete()
        poll { h.state.pendingDelete == null }
        assertTrue(nonFatals.isEmpty())
        assertTrue(deletedEvents().isEmpty())
        h.vm.onDeleteRequested(HistoryKind.FILL_UP, id)
        assertNull("a missing row opens no dialog", h.state.pendingDelete)
    }

    @Test fun confirmDelete_twiceQuickly_deletesOnceAndLogsOnce() {
        val v = newVehicle()
        val id = fill(v, 1000.0, 40.0)
        fill(v, 1500.0, 40.0)
        val h = harness(v)
        h.vm.onDeleteRequested(HistoryKind.FILL_UP, id)
        poll { h.state.pendingDelete != null }
        h.vm.confirmDelete()
        h.vm.confirmDelete()
        poll { h.state.data!!.logs.size == 1 }
        poll { deletedEvents().isNotEmpty() }
        runBlocking { delay(200) }
        assertEquals(1, deletedEvents().size)
        assertEquals(1, logs(v).size)
    }

    @Test fun delete_failure_emitsDeleteFailedRecordsNonFatalAndKeepsRow() {
        val v = newVehicle()
        val id = fill(v, 1000.0, 40.0)
        val failing = RecordDeleter(
            object : Transactor {
                override suspend fun <T> run(block: suspend () -> T): T = RoomTransactor(db).run {
                    block()
                    error("boom before commit")
                }
            },
            db.attachmentDao(), db.vehicleDao(), db.energyLogDao(), db.serviceRecordDao(), db.expenseDao(),
            db.vehicleDocumentDao(), db.reminderDao(), store,
        )
        val h = harness(v, deleter = failing)
        val failed = AtomicReference<VehicleDetailEvent?>(null)
        scope.launch { failed.set(h.vm.events.first()) }
        requestAndConfirm(h, HistoryKind.FILL_UP, id)
        poll { failed.get() != null }
        assertEquals(VehicleDetailEvent.DeleteFailed, failed.get())
        assertEquals(1, nonFatals.size)
        assertEquals(1, logs(v).size)
        assertTrue(deletedEvents().isEmpty())
        // The button works again.
        h.vm.onDeleteRequested(HistoryKind.FILL_UP, id)
        poll { h.state.pendingDelete != null }
    }

    @Test fun dismissDelete_clearsPendingAndDeletesNothing() {
        val v = newVehicle()
        val id = fill(v, 1000.0, 40.0)
        val h = harness(v)
        h.vm.onDeleteRequested(HistoryKind.FILL_UP, id)
        poll { h.state.pendingDelete != null }
        h.vm.dismissDelete()
        poll { h.state.pendingDelete == null }
        h.vm.confirmDelete()
        assertEquals(1, logs(v).size)
        assertTrue(deletedEvents().isEmpty())
    }

    // ---- analytics ----

    @Test fun entryDeleted_logsKindOnly_forEachKind() {
        val v = newVehicle()
        val fillUp = fill(v, 1000.0, 40.0)
        val charge = fill(v, 1100.0, 20.0, EnergyStream.ELECTRIC)
        val svc = service(v)
        val exp = expense(v)
        val h = harness(v)
        listOf(HistoryKind.FILL_UP to fillUp, HistoryKind.CHARGE to charge, HistoryKind.SERVICE to svc, HistoryKind.EXPENSE to exp)
            .forEachIndexed { i, (kind, id) ->
                requestAndConfirm(h, kind, id)
                poll { deletedEvents().size == i + 1 }
            }
        assertEquals(
            listOf("fill_up", "charge", "service", "expense"),
            deletedEvents().map { it.second[AnalyticsParams.KIND] },
        )
    }

    @Test fun entryDeleted_notLoggedOnCancelOrFailure() {
        val v = newVehicle()
        val id = fill(v, 1000.0, 40.0)
        val h = harness(v, deleter = null)
        h.vm.onDeleteRequested(HistoryKind.FILL_UP, id)
        poll { h.state.pendingDelete != null }
        h.vm.dismissDelete()
        h.vm.onDeleteRequested(HistoryKind.FILL_UP, id)
        poll { h.state.pendingDelete != null }
        h.vm.confirmDelete()
        runBlocking { delay(200) }
        assertTrue(deletedEvents().isEmpty())
    }

    @Test fun entryDeleted_hasNoOtherParams() {
        val v = newVehicle()
        val id = fill(v, 1000.0, 40.0)
        val h = harness(v)
        requestAndConfirm(h, HistoryKind.FILL_UP, id)
        poll { deletedEvents().isNotEmpty() }
        val event = deletedEvents().single()
        assertEquals("entry_deleted", event.first)
        assertEquals(setOf("kind"), event.second.keys)
        assertNotNull(event.second["kind"])
    }
}
