package com.postpole.wheelfile.ui.settings

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.CustomCategoryRepository
import com.postpole.wheelfile.data.RoomTransactor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import com.postpole.wheelfile.CloseAfter
import com.postpole.wheelfile.DB_RULE_ORDER
import com.postpole.wheelfile.MAIN_RULE_ORDER
import com.postpole.wheelfile.MainDispatcherRule
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CustomCategoriesViewModelTest {
    @get:Rule(order = MAIN_RULE_ORDER) val mainRule = MainDispatcherRule()
    @get:Rule(order = DB_RULE_ORDER) val dbRule = CloseAfter { if (::db.isInitialized) db.close() }

    private lateinit var db: AppDatabase
    private lateinit var repo: CustomCategoryRepository
    private val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
    private val analytics = object : Analytics {
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name to params
        }
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) = throw throwable
    }
    private var pro = true

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = CustomCategoryRepository(db.customCategoryDao(), db.expenseDao(), RoomTransactor(db))
    }

    private fun vm() = CustomCategoriesViewModel(repo, analytics) { pro }

    private fun names() = runBlocking { repo.observeAll().first().map { it.name } }

    /** Room writes run on its own executor, so poll (with a timeout) until [condition] holds. */
    private fun await(condition: () -> Boolean) = runBlocking {
        withTimeout(10_000) { while (!condition()) delay(10) }
    }

    @Test
    fun freeUserWriteEmitsProRequiredAndWritesNothing() = runBlocking {
        pro = true
        val seedId = repo.add("Existing")!!
        pro = false
        val vm = vm()
        assertEquals("opening the screen as a free user asks for Pro", CustomCategoryEvent.ProRequired, vm.events.first())

        vm.add("New")
        assertEquals(CustomCategoryEvent.ProRequired, vm.events.first())
        vm.rename(seedId, "Renamed")
        assertEquals(CustomCategoryEvent.ProRequired, vm.events.first())
        vm.delete(seedId)
        assertEquals(CustomCategoryEvent.ProRequired, vm.events.first())

        assertEquals(listOf("Existing"), names())
        assertTrue(events.none { it.first == AnalyticsEvents.CUSTOM_CATEGORY_CREATED })
    }

    @Test
    fun proUserAddLogsCustomCategoryCreatedWithTheCount() {
        val vm = vm()
        vm.add("Car wash")
        await { events.size == 1 }
        vm.add("Detailing")
        await { events.size == 2 }
        assertEquals(listOf("Car wash", "Detailing"), names())
        val created = events.filter { it.first == AnalyticsEvents.CUSTOM_CATEGORY_CREATED }
        assertEquals(listOf(1, 2), created.map { it.second["item_count"] })
        created.forEach { assertEquals(setOf("item_count"), it.second.keys) }
    }

    @Test
    fun entitlementLostWhileOpenStopsCreateRenameAndDeleteButStillAllowsPick() = runBlocking {
        val vm = vm()
        vm.add("Car wash")
        await { events.size == 1 }
        val id = repo.observeAll().first().single().id

        pro = false // refund while the screen is open
        vm.add("Second")
        vm.rename(id, "Renamed")
        vm.delete(id)

        assertEquals(listOf("Car wash"), names())
        assertEquals(CustomCategoryEvent.ProRequired, vm.events.first())
        // Picking only references existing data and is not a ViewModel write here: the category is still listed.
        assertEquals(listOf("Car wash"), vm.categories.first { it.isNotEmpty() }.map { it.name })
    }

    @Test
    fun analyticsNeverContainTheName() {
        val vm = vm()
        vm.add("Secret garage")
        await { events.size == 1 }
        val id = runBlocking { repo.observeAll().first().single().id }
        vm.rename(id, "Secret garage 2")
        await { names() == listOf("Secret garage 2") }
        vm.delete(id)
        await { names().isEmpty() }
        assertTrue(events.isNotEmpty())
        events.forEach { (name, params) ->
            assertFalse(name, name.contains("secret", ignoreCase = true))
            params.values.forEach { assertFalse(it.toString().contains("secret", ignoreCase = true)) }
        }
        // No event on rename or delete: only the create.
        assertEquals(listOf(AnalyticsEvents.CUSTOM_CATEGORY_CREATED), events.map { it.first })
    }
}
