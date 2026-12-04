package com.postpole.wheelfile.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.collectAsState
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.R
import com.postpole.wheelfile.ads.AdsPolicy
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.VehicleRepository
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.ui.entry.EntryFormScreen
import com.postpole.wheelfile.ui.entry.EntryFormViewModel
import com.postpole.wheelfile.ui.entry.toActions
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
class FormKeyboardTest {
    @get:Rule val rule = createComposeRule()

    private lateinit var db: AppDatabase
    private lateinit var repo: VehicleRepository
    private val now = 1_700_000_000_000L + 10L * 24 * 60 * 60 * 1000
    private val events = CopyOnWriteArrayList<String>()
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val analytics = object : Analytics {
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name
        }

        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) = Unit
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = VehicleRepository(db.vehicleDao(), db.energyLogDao(), db.serviceRecordDao(), db.expenseDao())
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun inserts(vehicleId: Long) = runBlocking { db.energyLogDao().getAll(vehicleId) }

    private fun poll(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition() && System.currentTimeMillis() < deadline) {
            rule.waitForIdle()
            Thread.sleep(10)
        }
        assertTrue("condition not met in time", condition())
    }

    private fun showForm(fontScale: Float = 1f): Long {
        val vehicleId = runBlocking {
            db.vehicleDao().insert(
                Vehicle(
                    name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
                    volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR",
                    createdAt = 1, updatedAt = 1,
                ),
            )
        }
        val vm = EntryFormViewModel(
            repo = repo,
            adsPolicy = AdsPolicy(clock = { now }, installTimeMs = now - 10L * 24 * 60 * 60 * 1000, isFirstSession = false),
            analytics = analytics, vehicleId = vehicleId, isCharge = false, clock = { now },
        )
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = fontScale)) {
                WheelfileTheme {
                    val state by vm.state.collectAsState()
                    Column { EntryFormScreen(state, SnackbarHostState(), vm.toActions {}) }
                }
            }
        }
        return vehicleId
    }

    private fun field(labelRes: Int, vararg args: Any): SemanticsNodeInteraction =
        rule.onNode(hasSetTextAction() and hasText(context.getString(labelRes, *args)))

    private val odometer get() = field(R.string.form_odometer, context.getString(R.string.unit_km))
    private val volume get() = field(R.string.form_volume, context.getString(R.string.unit_l))
    private val unitPrice get() = field(R.string.form_unit_price, context.getString(R.string.unit_l))
    private val total get() = field(R.string.form_total_field, "EUR")
    private val station get() = field(R.string.form_station)
    private val note get() = field(R.string.form_note)

    private fun fillValid() {
        odometer.performTextInput("10000")
        volume.performTextInput("40")
        total.performTextInput("74.36")
    }

    private fun ime(node: SemanticsNodeInteraction) = node.fetchSemanticsNode().config[SemanticsProperties.ImeAction]

    @Test fun entryForm_singleLineFieldsUseNext_lastUsesDone() {
        showForm()
        assertEquals(ImeAction.Next, ime(odometer))
        assertEquals(ImeAction.Next, ime(volume))
        assertEquals(ImeAction.Next, ime(unitPrice))
        assertEquals(ImeAction.Next, ime(total))
        assertEquals(ImeAction.Done, ime(station))
    }

    @Test fun entryForm_doneOnLastFieldSaves_once() {
        val id = showForm()
        fillValid()
        station.performImeAction()
        poll { inserts(id).size == 1 && events.count { it == AnalyticsEvents.FILLUP_SAVED } == 1 }
        rule.waitForIdle()
        assertEquals(1, inserts(id).size)
        assertEquals(1, events.count { it == AnalyticsEvents.FILLUP_SAVED })
    }

    @Test fun entryForm_ctrlEnterSaves_fromNoteField() {
        val id = showForm()
        fillValid()
        note.performScrollTo().requestFocus()
        note.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Enter) } }
        poll { inserts(id).size == 1 }
        assertEquals(1, inserts(id).size)
    }

    @Test fun entryForm_plainEnterInNoteInsertsNewLine_doesNotSave() {
        val id = showForm()
        fillValid()
        note.performScrollTo().requestFocus()
        note.performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertTrue(note.fetchSemanticsNode().config[SemanticsProperties.EditableText].text.contains("\n"))
        assertEquals(0, inserts(id).size)
    }

    @Test fun entryForm_tabInNoteMovesFocus_noTabCharacter() {
        showForm()
        note.performScrollTo().requestFocus()
        note.performKeyInput { pressKey(Key.Tab) }
        rule.waitForIdle()
        assertFalse(note.fetchSemanticsNode().config[SemanticsProperties.EditableText].text.contains("\t"))
        // The note is the last focusable text field, so focus has left it.
        assertFalse(note.fetchSemanticsNode().config[SemanticsProperties.Focused])
    }

    @Test fun entryForm_shiftTabInNoteMovesFocusToPreviousField() {
        showForm()
        note.performScrollTo().requestFocus()
        note.performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }
        rule.waitForIdle()
        station.assertIsFocused()
    }

    @Test fun entryForm_ctrlEnterTwiceWhileSaving_savesOnce() {
        val id = showForm()
        fillValid()
        station.requestFocus()
        station.performKeyInput {
            withKeyDown(Key.CtrlLeft) {
                pressKey(Key.Enter)
                pressKey(Key.Enter)
            }
        }
        poll { inserts(id).isNotEmpty() }
        rule.waitForIdle()
        assertEquals(1, inserts(id).size)
        assertEquals(1, events.count { it == AnalyticsEvents.FILLUP_SAVED })
    }

    @Test fun entryForm_ctrlEnterWithErrors_showsErrors_noSave() {
        val id = showForm()
        station.requestFocus()
        station.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Enter) } }
        rule.waitForIdle()
        rule.onAllNodesWithText(context.getString(R.string.form_error_required), substring = true, useUnmergedTree = true)
            .onFirst().performScrollTo().assertIsDisplayed()
        assertEquals(0, inserts(id).size)
    }

    @Test fun entryForm_at200PercentFont_lastFieldReachable() {
        showForm(fontScale = 2f)
        station.performScrollTo().assertIsDisplayed()
        assertEquals(ImeAction.Done, ime(station))
    }
}
