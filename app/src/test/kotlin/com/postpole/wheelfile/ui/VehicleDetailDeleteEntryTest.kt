package com.postpole.wheelfile.ui

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.ads.AdsPolicy
import com.postpole.wheelfile.ads.ProPromptConfig
import com.postpole.wheelfile.ads.ProPromptCoordinator
import com.postpole.wheelfile.ads.ProPromptPolicy
import com.postpole.wheelfile.ads.ProPromptSessionGate
import com.postpole.wheelfile.ads.InMemoryProPromptStateStore
import com.postpole.wheelfile.ads.ProAccess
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
import com.postpole.wheelfile.data.db.Attachment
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
import com.postpole.wheelfile.domain.history.HistoryBuilder
import com.postpole.wheelfile.domain.history.HistoryFilter
import com.postpole.wheelfile.domain.history.HistoryKind
import com.postpole.wheelfile.ui.vehicle.VehicleDetailEvent
import com.postpole.wheelfile.ui.vehicle.VehicleDetailViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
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

/** Deleting a History entry: the view model, a real in-memory Room and the real [RecordDeleter]. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class VehicleDetailDeleteEntryTest {
    @get:Rule val temp = TemporaryFolder()
    private lateinit var db: AppDatabase
    private lateinit var repo: VehicleRepository
    private lateinit var store: AttachmentStore
    private lateinit var deleter: RecordDeleter
    private val now = 1_700_000_000_000L
    private var vehicleId = 0L

    private class RecordingAnalytics : Analytics {
        val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
        val nonFatals = CopyOnWriteArrayList<Throwable>()
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name to params
        }
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) {
            nonFatals += throwable
        }

        fun deleted() = events.filter { it.first == AnalyticsEvents.ENTRY_DELETED }
    }

    private val analytics = RecordingAnalytics()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = VehicleRepository(db.vehicleDao(), db.energyLogDao(), db.serviceRecordDao(), db.expenseDao())
        val dir = File(temp.newFolder("files"), "attachments")
        store = AttachmentStore(
            dir = dir, dao = db.attachmentDao(),
            opener = SourceOpener { ByteArrayInputStream("bytes".toByteArray()) },
            mimeOf = { "image/jpeg" }, isPro = { false }, clock = { now },
        )
        deleter = deleterWith(RoomTransactor(db))
        vehicleId = runBlocking { db.vehicleDao().insert(vehicle()) }
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    private fun deleterWith(transactor: Transactor) = RecordDeleter(
        transactor, db.attachmentDao(), db.vehicleDao(), db.energyLogDao(), db.serviceRecordDao(),
        db.expenseDao(), db.vehicleDocumentDao(), db.reminderDao(), store,
    )

    private fun vehicle(archived: Boolean = false) = Vehicle(
        name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR",
        archived = archived, createdAt = 1, updatedAt = 1,
    )

    private fun vm(d: RecordDeleter? = deleter) = VehicleDetailViewModel(
        repo, vehicleId, { false }, { now },
        analytics = analytics,
        attachmentsFor = { type, id -> db.attachmentDao().getForOwner(type, id).size },
        deleter = d,
    )

    private fun fill(odometer: Double, quantity: Double, stream: EnergyStream = EnergyStream.LIQUID, day: Int = 0) = runBlocking {
        db.energyLogDao().insert(
            EnergyLog(
                vehicleId = vehicleId, stream = stream, dateTime = now + day * 86_400_000L, odometer = odometer,
                quantity = quantity, totalMinor = 5_000, isFull = true, createdAt = 1, updatedAt = 1,
            ),
        )
    }

    private fun service() = runBlocking {
        db.serviceRecordDao().insert(
            ServiceRecord(vehicleId = vehicleId, dateTime = now, items = listOf("Oil"), totalMinor = 9_000, createdAt = 1, updatedAt = 1),
        )
    }

    private fun expense() = runBlocking {
        db.expenseDao().insert(
            Expense(vehicleId = vehicleId, dateTime = now, category = ExpenseCategory.PARKING, amountMinor = 700, createdAt = 1, updatedAt = 1),
        )
    }

    private fun attach(type: OwnerType, ownerId: Long, count: Int): List<Attachment> = runBlocking {
        (1..count).map { i ->
            val name = "${type.name}-$ownerId-$i.jpg"
            store.fileFor(name).apply { parentFile!!.mkdirs(); writeText("x") }
            val row = Attachment(
                ownerType = type, ownerId = ownerId, fileName = name, mimeType = "image/jpeg", sizeBytes = 1, createdAt = 1,
            )
            row.copy(id = db.attachmentDao().insert(row))
        }
    }

    private fun data() = runBlocking { repo.observeData(repo.vehicles.get(vehicleId)!!).first() }

    private fun until(what: String, check: () -> Boolean) = runBlocking {
        withTimeout(10_000) { while (!check()) delay(20) }
    }.also { assertTrue(what, check()) }

    private fun VehicleDetailViewModel.request(kind: HistoryKind, id: Long) {
        onDeleteRequested(kind, id)
        until("pending delete shown") { state.value.pendingDelete != null }
    }

    private fun VehicleDetailViewModel.deleteAndWait(kind: HistoryKind, id: Long, gone: () -> Boolean) {
        request(kind, id)
        confirmDelete()
        until("entry removed") { gone() }
        until("dialog closed") { state.value.pendingDelete == null }
    }

    /** Lets a request that should do nothing run to completion before the assertion. */
    private fun settle() = runBlocking { delay(300) }

    private val logs get() = data().logs
    private val scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())

    /** Keeps `state` hot, as the screen does, so `state.value` follows the database. */
    private fun VehicleDetailViewModel.watch() = apply { scope.launch { state.collect {} } }

    // ---- deleting each kind ----

    @Test fun deleteFillUp_removesRowAndEnergyLog() {
        val id = fill(1000.0, 40.0)
        vm().watch().deleteAndWait(HistoryKind.FILL_UP, id) { logs.none { it.id == id } }
        assertEquals(0, runBlocking { db.energyLogDao().countAll() })
    }

    @Test fun deleteCharge_removesRowAndEnergyLog() {
        val id = fill(1000.0, 30.0, EnergyStream.ELECTRIC)
        vm().watch().deleteAndWait(HistoryKind.CHARGE, id) { logs.none { it.id == id } }
        assertEquals(0, runBlocking { db.energyLogDao().countAll() })
    }

    @Test fun deleteService_removesRowAndItsAttachmentRows() {
        val id = service()
        val rows = attach(OwnerType.SERVICE, id, 2)
        vm().watch().deleteAndWait(HistoryKind.SERVICE, id) { data().services.none { it.id == id } }
        assertEquals(0, runBlocking { db.attachmentDao().count() })
        rows.forEach { assertFalse(store.fileFor(it.fileName).exists()) }
    }

    @Test fun deleteExpense_removesRowAndItsAttachmentRows() {
        val id = expense()
        val rows = attach(OwnerType.EXPENSE, id, 2)
        vm().watch().deleteAndWait(HistoryKind.EXPENSE, id) { data().expenses.none { it.id == id } }
        assertEquals(0, runBlocking { db.attachmentDao().count() })
        rows.forEach { assertFalse(store.fileFor(it.fileName).exists()) }
    }

    // ---- the dialog body choice ----

    @Test fun deleteService_withAttachments_pendingDeleteHasAttachmentsTrue() {
        val id = service()
        attach(OwnerType.SERVICE, id, 1)
        val vm = vm().watch()
        vm.request(HistoryKind.SERVICE, id)
        assertTrue(vm.state.value.pendingDelete!!.hasAttachments)
    }

    @Test fun deleteService_withZeroAttachments_pendingDeleteHasAttachmentsFalse() {
        val id = service()
        val vm = vm().watch()
        vm.request(HistoryKind.SERVICE, id)
        assertFalse(vm.state.value.pendingDelete!!.hasAttachments)
    }

    @Test fun deleteFillUp_pendingDeleteHasAttachmentsFalse() {
        val id = fill(1000.0, 40.0)
        val vm = vm().watch()
        vm.request(HistoryKind.FILL_UP, id)
        assertFalse(vm.state.value.pendingDelete!!.hasAttachments)
    }

    // ---- derived figures ----

    @Test fun deleteFillUp_recomputesEconomyOfTheNextEntry() {
        fill(1000.0, 40.0, day = 0)
        val middle = fill(1500.0, 30.0, day = 1)
        val last = fill(2000.0, 40.0, day = 2)
        fun economyOfLast() = HistoryBuilder.build(data(), HistoryFilter.ALL).flatMap { it.rows }.first { it.id == last }.economy
        assertEquals(8.0, economyOfLast()!!, 0.05)

        vm().watch().deleteAndWait(HistoryKind.FILL_UP, middle) { logs.none { it.id == middle } }

        // 40 L over the remaining 1000 km window.
        assertEquals(4.0, economyOfLast()!!, 0.05)
    }

    // ---- what a delete must not do ----

    @Test fun delete_doesNotCallAdsPolicyOrProPromptSaveHooks() {
        val saves = CopyOnWriteArrayList<SaveKind>()
        val gate = object : ProPromptSessionGate {
            override val proPromptShownThisSession = false
            override fun onInterstitialShown() = Unit
            override fun onSaved(kind: SaveKind) {
                saves += kind
            }
        }
        val ads = AdsPolicy(clock = { now }, installTimeMs = now, isFirstSession = false, proPrompts = gate)
        val promptPolicy = ProPromptPolicy({ now }, InMemoryProPromptStateStore())
        var counted = 0
        val coordinator = ProPromptCoordinator(promptPolicy, { ProPromptConfig() }, { ProAccess.FREE }, { counted++; 0 }, analytics)
        val id = fill(1000.0, 40.0)
        val vm = VehicleDetailViewModel(
            repo, vehicleId, { false }, { now }, adsPolicy = ads, proPrompts = coordinator,
            analytics = analytics, deleter = deleter,
        ).watch()

        vm.deleteAndWait(HistoryKind.FILL_UP, id) { logs.none { it.id == id } }

        assertTrue("AdsPolicy.onSaved was called", saves.isEmpty())
        assertEquals("onEntrySaved counted entries", 0, counted)
        assertFalse("markSaveCompleted was called", coordinator.consumeSaveCompleted())
        assertTrue(promptPolicy.current.pending.isEmpty())
    }

    @Test fun delete_lowersTotalEntryCountAndLeavesPendingPromptsAlone() {
        val a = fill(1000.0, 40.0)
        fill(1500.0, 30.0, day = 1)
        service()
        val promptPolicy = ProPromptPolicy({ now }, InMemoryProPromptStateStore())
        val pendingBefore = promptPolicy.current.pending
        val coordinator = ProPromptCoordinator(promptPolicy, { ProPromptConfig() }, { ProAccess.FREE }, { 0 }, analytics)
        assertEquals(3, runBlocking { repo.totalEntryCount() })

        VehicleDetailViewModel(repo, vehicleId, { false }, { now }, proPrompts = coordinator, analytics = analytics, deleter = deleter)
            .watch().deleteAndWait(HistoryKind.FILL_UP, a) { logs.none { it.id == a } }

        assertEquals(2, runBlocking { repo.totalEntryCount() })
        assertEquals(pendingBefore, promptPolicy.current.pending)
    }

    // ---- guards ----

    @Test fun delete_archivedVehicle_isIgnored() {
        val id = fill(1000.0, 40.0)
        runBlocking { db.vehicleDao().update(db.vehicleDao().get(vehicleId)!!.copy(archived = true)) }
        val vm = vm().watch()

        vm.onDeleteRequested(HistoryKind.FILL_UP, id)
        settle()

        assertNull(vm.state.value.pendingDelete)
        vm.confirmDelete()
        settle()
        assertEquals(1, logs.size)
        assertTrue(analytics.deleted().isEmpty())
    }

    @Test fun delete_missingRow_isNoOpAndClosesDialog() {
        val id = fill(1000.0, 40.0)
        val vm = vm().watch()
        vm.request(HistoryKind.FILL_UP, id)
        // The row disappears behind the open dialog (a restore, or a second tap).
        runBlocking { db.energyLogDao().delete(logs.first { it.id == id }) }

        vm.confirmDelete()
        until("dialog closed") { vm.state.value.pendingDelete == null }

        assertTrue(analytics.deleted().isEmpty())
        assertTrue(analytics.nonFatals.isEmpty())

        vm.onDeleteRequested(HistoryKind.FILL_UP, id)
        settle()
        assertNull(vm.state.value.pendingDelete)
    }

    @Test fun confirmDelete_twiceQuickly_deletesOnceAndLogsOnce() {
        val id = fill(1000.0, 40.0)
        val vm = vm().watch()
        vm.request(HistoryKind.FILL_UP, id)

        vm.confirmDelete()
        vm.confirmDelete()
        until("entry removed") { logs.isEmpty() }
        settle()

        assertEquals(1, analytics.deleted().size)
        assertTrue(analytics.nonFatals.isEmpty())
    }

    @Test fun delete_failure_emitsDeleteFailedRecordsNonFatalAndKeepsRow() {
        val id = fill(1000.0, 40.0)
        val failing = deleterWith(object : Transactor {
            override suspend fun <T> run(block: suspend () -> T): T = error("boom")
        })
        val vm = vm(failing).watch()
        vm.request(HistoryKind.FILL_UP, id)

        vm.confirmDelete()
        val event = runBlocking { withTimeout(10_000) { vm.events.first() } }

        assertEquals(VehicleDetailEvent.DeleteFailed, event)
        until("non-fatal recorded") { analytics.nonFatals.size == 1 }
        assertEquals(1, logs.size)
        assertTrue(analytics.deleted().isEmpty())
        until("dialog closed") { vm.state.value.pendingDelete == null }

        // The button works again: a retry with the real deleter succeeds.
        val retry = vm().watch()
        retry.deleteAndWait(HistoryKind.FILL_UP, id) { logs.isEmpty() }
        assertEquals(1, analytics.deleted().size)
    }

    @Test fun dismissDelete_clearsPendingAndDeletesNothing() {
        val id = fill(1000.0, 40.0)
        val vm = vm().watch()
        vm.request(HistoryKind.FILL_UP, id)

        vm.dismissDelete()
        until("dialog closed") { vm.state.value.pendingDelete == null }
        vm.confirmDelete()
        settle()

        assertEquals(1, logs.size)
        assertTrue(analytics.deleted().isEmpty())
    }

    // ---- analytics ----

    @Test fun entryDeleted_logsKindOnly_forEachKind() {
        val fillUp = fill(1000.0, 40.0)
        val charge = fill(1100.0, 20.0, EnergyStream.ELECTRIC, day = 1)
        val service = service()
        val expense = expense()
        val vm = vm().watch()

        vm.deleteAndWait(HistoryKind.FILL_UP, fillUp) { logs.none { it.id == fillUp } }
        vm.deleteAndWait(HistoryKind.CHARGE, charge) { logs.none { it.id == charge } }
        vm.deleteAndWait(HistoryKind.SERVICE, service) { data().services.isEmpty() }
        vm.deleteAndWait(HistoryKind.EXPENSE, expense) { data().expenses.isEmpty() }
        until("four events") { analytics.deleted().size == 4 }

        assertEquals(
            listOf("fill_up", "charge", "service", "expense"),
            analytics.deleted().map { it.second[AnalyticsParams.KIND] },
        )
    }

    @Test fun entryDeleted_notLoggedOnCancelOrFailure() {
        val id = fill(1000.0, 40.0)
        val failing = deleterWith(object : Transactor {
            override suspend fun <T> run(block: suspend () -> T): T = error("boom")
        })
        val cancelled = vm().watch()
        cancelled.request(HistoryKind.FILL_UP, id)
        cancelled.dismissDelete()

        val failed = vm(failing).watch()
        failed.request(HistoryKind.FILL_UP, id)
        failed.confirmDelete()
        until("failure recorded") { analytics.nonFatals.size == 1 }
        settle()

        assertTrue(analytics.deleted().isEmpty())
    }

    @Test fun entryDeleted_hasNoOtherParams() {
        val id = fill(1000.0, 40.0)
        vm().watch().deleteAndWait(HistoryKind.FILL_UP, id) { logs.isEmpty() }
        until("event logged") { analytics.deleted().size == 1 }

        val params = analytics.deleted().single().second
        assertEquals(setOf(AnalyticsParams.KIND), params.keys)
        assertNotNull(params[AnalyticsParams.KIND])
    }
}
