package com.postpole.wheelfile.ui

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.R
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.ReminderItem
import com.postpole.wheelfile.data.ReminderRepository
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Reminder
import com.postpole.wheelfile.data.db.ReminderKind
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.entry.RecordForm
import com.postpole.wheelfile.ui.reminder.RemindersEvent
import com.postpole.wheelfile.ui.reminder.RemindersScreen
import com.postpole.wheelfile.ui.reminder.RemindersUiState
import com.postpole.wheelfile.ui.reminder.RemindersViewModel
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.CopyOnWriteArrayList

private class LogServiceAnalytics : Analytics {
    val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
    override fun logEvent(name: String, params: Map<String, Any>) {
        events += name to params
    }
    override fun setUserProperty(name: String, value: String?) = Unit
    override fun logScreenView(screenName: String) = Unit
    override fun recordNonFatal(throwable: Throwable) = Unit
}

@RunWith(RobolectricTestRunner::class)
class RemindersLogServiceTest {
    @get:Rule val rule = createComposeRule()

    private val analytics = LogServiceAnalytics()
    private lateinit var db: AppDatabase

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() = db.close()

    private val vehicle = Vehicle(
        id = 1, name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", year = 2021, createdAt = 1, updatedAt = 1,
    )

    private fun reminder(id: Long, title: String, documentId: Long? = null) = Reminder(
        id = id, vehicleId = 1, title = title, kind = ReminderKind.DATE, dueDate = 1_800_000_000_000, linkedDocumentId = documentId,
    )

    private fun item(r: Reminder) = ReminderItem(r, vehicle, null)

    private fun viewModel() =
        RemindersViewModel(SavedStateHandle(), ReminderRepository(db.reminderDao(), db.vehicleDao()), db.vehicleDao(), analytics)

    private fun seed(vararg reminders: Reminder) = runBlocking {
        db.vehicleDao().insert(vehicle)
        reminders.forEach { db.reminderDao().insert(it) }
    }

    /** Collects [n] events while pumping the main looper (the view model scope runs on Main). */
    private fun awaitEvents(vm: RemindersViewModel, n: Int): List<RemindersEvent> {
        val got = CopyOnWriteArrayList<RemindersEvent>()
        val job = CoroutineScope(Dispatchers.Default).launch { vm.events.collect { got += it } }
        val deadline = System.nanoTime() + 10_000_000_000L
        while (got.size < n && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        job.cancel()
        return got.toList()
    }

    // --- RemindersViewModel event ---

    @Test fun markDone_offersLogServiceOncePerMark_noneForDocuments_noneOnSecondTap() {
        val oil = reminder(1, "Oil change")
        val doc = reminder(2, "Insurance", documentId = 7)
        val sentinel = reminder(3, "Tyres")
        seed(oil, doc, sentinel)
        val vm = viewModel()
        vm.markDone(item(oil))
        vm.markDone(item(oil)) // second tap
        vm.markDone(item(doc)) // document expiry: no offer
        vm.markDone(item(sentinel))
        val events = awaitEvents(vm, 2)
        // Each markDone runs its Room write on the IO executor, so the two offers can arrive in either order.
        assertEquals(
            setOf(RemindersEvent.OfferLogService(1, "Oil change"), RemindersEvent.OfferLogService(1, "Tyres")),
            events.toSet(),
        )
        assertEquals(2, events.size)
    }

    @Test fun analytics_shownAndOpened_haveActionOnly() {
        val oil = reminder(1, "Oil change")
        seed(oil)
        val vm = viewModel()
        vm.markDone(item(oil))
        awaitEvents(vm, 1)
        vm.onLogServiceOpened()
        val logged = analytics.events.filter { it.first == AnalyticsEvents.REMINDER_LOG_SERVICE }
        assertEquals(listOf("shown", "opened"), logged.map { it.second[AnalyticsParams.ACTION] })
        assertEquals(listOf(setOf(AnalyticsParams.ACTION), setOf(AnalyticsParams.ACTION)), logged.map { it.second.keys })
    }

    // --- navigation argument ---

    @Test fun route_carriesTitle_encoded() {
        val route = Routes.record(1, expense = false, title = "Oil & filter?")
        assertEquals("Oil & filter?", Uri.parse("app://x/$route").getQueryParameter("title"))
        assertEquals("record/1/service?recordId=-1", Routes.record(1, expense = false))
    }

    @Test fun title_isCappedToTheFormItemLimit() {
        val long = "x".repeat(100)
        assertEquals(40, RecordForm.prefillItem(long)?.length)
        assertEquals(RecordForm.MAX_ITEM_LENGTH, Uri.parse("app://x/" + Routes.record(1, false, title = long)).getQueryParameter("title")?.length)
        assertEquals("Oil change", RecordForm.prefillItem("  Oil change "))
        assertNull(RecordForm.prefillItem("   "))
        assertNull(RecordForm.prefillItem(null))
    }

    // --- Reminders UI ---

    @Test fun snackbar_actionOpensLogService() {
        var opened: Pair<Long, String>? = null
        val state = RemindersUiState(loaded = true, items = emptyList(), vehicles = listOf(vehicle))
        val context = ApplicationProvider.getApplicationContext<Context>()
        rule.setContent {
            WheelfileTheme(darkTheme = false) {
                RemindersScreen(
                    state, {}, {}, {}, {},
                    events = flowOf(RemindersEvent.OfferLogService(1, "Oil change")),
                    onLogService = { id, title -> opened = id to title },
                )
            }
        }
        rule.onNodeWithText(context.getString(R.string.reminder_marked_done)).assertExists()
        rule.onNodeWithText(context.getString(R.string.reminder_log_service)).performClick()
        rule.waitForIdle()
        assertEquals(1L to "Oil change", opened)
    }
}
