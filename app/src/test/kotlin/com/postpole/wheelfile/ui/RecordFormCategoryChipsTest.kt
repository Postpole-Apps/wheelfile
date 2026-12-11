package com.postpole.wheelfile.ui

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.ads.AdsPolicy
import com.postpole.wheelfile.analytics.NoOpAnalytics
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.CustomCategoryRepository
import com.postpole.wheelfile.data.ReminderRepository
import com.postpole.wheelfile.data.RoomTransactor
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.data.attachments.AttachmentStore
import com.postpole.wheelfile.data.attachments.SourceOpener
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.ExpenseCategory
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.entry.RecordKind
import com.postpole.wheelfile.ui.entry.RecordFormScreen
import com.postpole.wheelfile.ui.entry.RecordFormViewModel
import com.postpole.wheelfile.ui.entry.label
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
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
import java.util.Locale

/** The Expense form's category chips: built-ins, existing custom categories (free and Pro) and the New category chip. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RecordFormCategoryChipsTest {
    @get:Rule(order = MAIN_RULE_ORDER) val mainRule = MainDispatcherRule()
    @get:Rule(order = DB_RULE_ORDER) val dbRule = CloseAfter { if (::db.isInitialized) db.close() }
    @get:Rule(order = INNER_RULE_ORDER) val rule = createComposeRule()
    @get:Rule(order = INNER_RULE_ORDER) val temp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var repo: CustomCategoryRepository
    private val now = 1_700_000_000_000L
    private val pro = MutableStateFlow(false)

    @Before
    fun setUp() {
        Locale.setDefault(Locale.US)
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        dataStore = PreferenceDataStoreFactory.create(scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)) {
            File(temp.root, "settings.preferences_pb")
        }
        repo = CustomCategoryRepository(db.customCategoryDao(), db.expenseDao(), RoomTransactor(db))
        runBlocking {
            db.vehicleDao().insert(
                Vehicle(
                    id = 1, name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
                    volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
                ),
            )
        }
    }

    private fun show(): RecordFormViewModel {
        val store = AttachmentStore(
            dir = File(temp.newFolder("files"), "attachments"), dao = db.attachmentDao(),
            opener = SourceOpener { ByteArrayInputStream(ByteArray(1)) }, mimeOf = { "application/pdf" }, isPro = { false }, clock = { 1L },
        )
        val vm = RecordFormViewModel(
            vehicles = db.vehicleDao(), services = db.serviceRecordDao(), expenses = db.expenseDao(),
            reminders = ReminderRepository(db.reminderDao(), db.vehicleDao()), attachmentStore = store,
            attachmentDao = db.attachmentDao(), transactor = RoomTransactor(db), settings = SettingsRepository(dataStore),
            adsPolicy = AdsPolicy(clock = { now }, installTimeMs = now, isFirstSession = false), analytics = NoOpAnalytics,
            isPro = pro, vehicleId = 1, kind = RecordKind.EXPENSE, clock = { now }, categories = repo,
        )
        runBlocking { withTimeout(10_000) { vm.state.first { it.vehicle != null } } }
        rule.setContent {
            val state by vm.state.collectAsState()
            WheelfileTheme { RecordFormScreen(state, SnackbarHostState(), vm, {}) }
        }
        return vm
    }

    private fun seedCustom(vararg names: String) = runBlocking { names.forEach { repo.add(it) } }

    @Test
    fun freeUserWithNoCustomCategoriesSeesOnlyBuiltInsAndALockedNewChip() {
        show()
        ExpenseCategory.entries.forEach { rule.onNodeWithText(labelOf(it)).performScrollTo().assertExists() }
        rule.onNodeWithContentDescription("New category, part of Pro. Opens the Pro screen.").performScrollTo().assertExists()
    }

    @Test
    fun freeUserWithExistingCategoriesCanPickThemAndSeesALockedNewChip() {
        seedCustom("Car wash")
        val vm = show()
        rule.onNodeWithText("Car wash").performScrollTo().performClick()
        assertEquals(ExpenseCategory.OTHER, vm.state.value.form.category)
        assertTrue(vm.state.value.form.customCategoryId != null)
        rule.onNodeWithContentDescription("New category, part of Pro. Opens the Pro screen.").assertExists()
    }

    @Test
    fun proUserSeesCustomChipsAndThePlusChip() {
        pro.value = true
        seedCustom("Car wash", "Detailing")
        show()
        rule.onNodeWithText("Car wash").performScrollTo().assertExists()
        rule.onNodeWithText("Detailing").performScrollTo().assertExists()
        rule.onNodeWithText("New category").performScrollTo().assertExists()
        rule.onNodeWithContentDescription("New category, part of Pro. Opens the Pro screen.").assertDoesNotExist()
    }

    @Test
    fun otherIsNotSelectedWhenACustomChipIs() {
        seedCustom("Car wash")
        show()
        rule.onNodeWithText("Other").performScrollTo().performClick()
        rule.onNodeWithText("Other").assertIsSelected()
        rule.onNodeWithText("Car wash").performScrollTo().performClick()
        rule.onNodeWithText("Car wash").assertIsSelected()
        rule.onNodeWithText("Other").assertIsNotSelected()
    }

    @Test
    fun creatingFromTheFormSelectsTheNewCategory() {
        pro.value = true
        val vm = show()
        rule.onNodeWithText("New category").performScrollTo().performClick()
        rule.onNode(hasSetTextAction() and hasText("Category name", substring = true)).performTextInput("Car wash plan")
        // Two "Save" buttons exist (the form's and the dialog's); the dialog is the last one.
        rule.onAllNodesWithText("Save").onLast().performClick()
        rule.waitUntil(10_000) { vm.state.value.form.customCategoryId != null }
        rule.waitForIdle()
        rule.onNodeWithText("Car wash plan").performScrollTo().assertIsSelected()
    }

    @Test
    fun tappingTheLockedChipAsksForProWithoutChangingTheForm() {
        val vm = show()
        rule.onNodeWithText("Parking").performScrollTo().performClick()
        rule.onNodeWithContentDescription("New category, part of Pro. Opens the Pro screen.").performScrollTo().performClick()
        // The form keeps its state (the screen is just covered by the Pro screen), and nothing was created.
        assertEquals(ExpenseCategory.PARKING, vm.state.value.form.category)
        assertNull(vm.state.value.form.customCategoryId)
        assertEquals(0, runBlocking { repo.count() })
    }

    @Test
    fun newCategoryChipIsHiddenAtFiftyForPro() {
        pro.value = true
        seedCustom(*(1..50).map { "Category $it" }.toTypedArray())
        show()
        rule.onNodeWithText("Category 1").performScrollTo().assertExists()
        rule.onNodeWithText("New category").assertDoesNotExist()
    }

    private fun labelOf(c: ExpenseCategory): String = ApplicationProvider.getApplicationContext<Context>().getString(c.label())
}
