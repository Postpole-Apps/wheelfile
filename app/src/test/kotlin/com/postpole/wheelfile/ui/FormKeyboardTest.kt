package com.postpole.wheelfile.ui

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Density
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
import com.postpole.wheelfile.domain.entry.EntryFormState
import com.postpole.wheelfile.ui.entry.EntryActions
import com.postpole.wheelfile.ui.entry.EntryFormScreen
import com.postpole.wheelfile.ui.entry.EntryFormViewModel
import com.postpole.wheelfile.ui.entry.EntryUiState
import com.postpole.wheelfile.ui.entry.toActions
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList

/** Hardware-keyboard and IME-action behaviour of the fill-up form (spec §3.2). */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
class FormKeyboardTest {
    @get:Rule(order = MAIN_RULE_ORDER) val mainRule = MainDispatcherRule()
    @get:Rule(order = DB_RULE_ORDER) val dbRule = CloseAfter { if (::db.isInitialized) db.close() }
    @get:Rule(order = INNER_RULE_ORDER) val rule = createComposeRule()

    private lateinit var db: AppDatabase
    private lateinit var repo: VehicleRepository
    private val now = 1_700_000_000_000L
    private val events = CopyOnWriteArrayList<String>()
    private val analytics = object : Analytics {
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name
        }

        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) = Unit
    }

    private val vehicle = Vehicle(
        id = 1, name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = VehicleRepository(db.vehicleDao(), db.energyLogDao(), db.serviceRecordDao(), db.expenseDao())
    }

    private fun hasIme(action: ImeAction) = SemanticsMatcher.expectValue(SemanticsProperties.ImeAction, action)

    private fun field(label: String) = rule.onNode(hasText(label, substring = true))
    private fun odometer() = field("Odometer (")
    private fun volume() = field("Volume (")
    private fun unitPrice() = field("Price per")
    private fun total() = field("Total cost")
    private fun station() = field("Station")
    private fun note() = field("Note")

    /** A real view model on an in-memory database, so a keyboard save goes through the real `save()`. */
    private fun showWithViewModel(): EntryFormViewModel {
        runBlocking { db.vehicleDao().insert(vehicle) }
        val vm = EntryFormViewModel(
            repo = repo,
            adsPolicy = AdsPolicy(clock = { now }, installTimeMs = now, isFirstSession = false),
            analytics = analytics,
            vehicleId = 1,
            isCharge = false,
            clock = { now },
        )
        runBlocking { withTimeout(10_000) { vm.state.first { it.vehicle != null && it.validation != null } } }
        rule.setContent {
            val state by vm.state.collectAsState()
            WheelfileTheme { EntryFormScreen(state, SnackbarHostState(), vm.toActions({})) }
        }
        return vm
    }

    /** A fixed state, for the cases that need `saving = true` or a larger font. */
    private fun showStatic(saving: Boolean = false, fontScale: Float = 1f, onSave: () -> Unit = {}) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = fontScale)) {
                WheelfileTheme {
                    EntryFormScreen(
                        state = EntryUiState(vehicle = vehicle, form = EntryFormState(isCharge = false, dateTime = now), saving = saving),
                        snackbar = SnackbarHostState(),
                        actions = EntryActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, onSave),
                    )
                }
            }
        }
    }

    private fun fillValidValues() {
        odometer().performTextInput("10000")
        volume().performTextInput("40")
        total().performTextInput("74.36")
    }

    private fun inserted() = runBlocking { db.energyLogDao().getAll(1).size }

    private fun waitFor(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue("condition not met in time", condition())
    }

    private fun ctrlEnter(node: androidx.compose.ui.test.SemanticsNodeInteraction) {
        node.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Enter) } }
    }

    @Test fun entryForm_singleLineFieldsUseNext_lastUsesDone() {
        showStatic()
        odometer().assert(hasIme(ImeAction.Next))
        volume().assert(hasIme(ImeAction.Next))
        unitPrice().assert(hasIme(ImeAction.Next))
        total().assert(hasIme(ImeAction.Next))
        station().assert(hasIme(ImeAction.Done))
        note().assert(hasIme(ImeAction.Default))
    }

    @Test fun entryForm_doneOnLastFieldSaves_once() {
        showWithViewModel()
        fillValidValues()
        station().performTextInput("Shell")
        station().performImeAction()
        waitFor { events.count { it == AnalyticsEvents.FILLUP_SAVED } == 1 }
        assertEquals(1, inserted())
        assertEquals(1, events.count { it == AnalyticsEvents.FILLUP_SAVED })
    }

    @Test fun entryForm_ctrlEnterSaves_fromNoteField() {
        showWithViewModel()
        fillValidValues()
        note().performTextInput("a")
        ctrlEnter(note())
        waitFor { events.count { it == AnalyticsEvents.FILLUP_SAVED } == 1 }
        assertEquals(1, inserted())
    }

    @Test fun entryForm_plainEnterInNoteInsertsNewLine_doesNotSave() {
        val vm = showWithViewModel()
        fillValidValues()
        note().performTextInput("a")
        note().performKeyInput { pressKey(Key.Enter) }
        assertTrue(vm.state.value.form.note.contains('\n'))
        assertEquals(0, inserted())
        assertTrue(events.isEmpty())
    }

    @Test fun entryForm_tabInNoteMovesFocus_noTabCharacter() {
        val vm = showWithViewModel()
        note().performTextInput("a")
        note().assertIsFocused()
        note().performKeyInput { pressKey(Key.Tab) }
        assertFalse(vm.state.value.form.note.contains('\t'))
        note().assertIsNotFocused()
    }

    @Test fun entryForm_shiftTabInNoteMovesFocusToPreviousField() {
        val vm = showWithViewModel()
        note().performTextInput("a")
        note().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }
        assertFalse(vm.state.value.form.note.contains('\t'))
        station().assertIsFocused()
    }

    @Test fun entryForm_ctrlEnterWhileSaving_isIgnored() {
        var saves = 0
        showStatic(saving = true, onSave = { saves++ })
        note().performTextInput("a")
        ctrlEnter(note())
        ctrlEnter(note())
        assertEquals(0, saves)
    }

    @Test fun entryForm_ctrlEnterCallsSaveOnce_perPress() {
        var saves = 0
        showStatic(onSave = { saves++ })
        note().performTextInput("a")
        ctrlEnter(note())
        assertEquals(1, saves)
    }

    @Test fun entryForm_ctrlEnterWithErrors_showsErrors_noSave() {
        showWithViewModel()
        note().performTextInput("a")
        ctrlEnter(note())
        // Several required fields show the same error text, so count the nodes.
        waitFor { rule.onAllNodes(hasText("Required")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, inserted())
        assertTrue(events.isEmpty())
    }

    @Test fun entryForm_at200PercentFont_lastFieldReachable() {
        showStatic(fontScale = 2f)
        station().performScrollTo().assertIsDisplayed()
        station().assert(hasIme(ImeAction.Done))
    }
}
