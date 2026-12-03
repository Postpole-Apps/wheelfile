package com.postpole.wheelfile.ui

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.ReminderRepository
import com.postpole.wheelfile.ui.reminder.RemindersViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList

private class HintRecordingAnalytics : Analytics {
    val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
    override fun logEvent(name: String, params: Map<String, Any>) {
        events += name to params
    }
    override fun setUserProperty(name: String, value: String?) = Unit
    override fun logScreenView(screenName: String) = Unit
    override fun recordNonFatal(throwable: Throwable) = Unit

    /** Bounded poll: waits up to 2 s for [n] events with [name], then returns how many there are. */
    fun await(name: String, n: Int): Int {
        val deadline = System.nanoTime() + 2_000_000_000L
        while (events.count { it.first == name } < n && System.nanoTime() < deadline) Thread.sleep(10)
        return events.count { it.first == name }
    }
}

@RunWith(RobolectricTestRunner::class)
class RemindersBlockedHintTest {
    private val analytics = HintRecordingAnalytics()
    private lateinit var db: AppDatabase

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun tearDown() = db.close()

    private fun viewModel() =
        RemindersViewModel(SavedStateHandle(), ReminderRepository(db.reminderDao(), db.vehicleDao()), db.vehicleDao(), analytics)

    @Test fun onBlockedHintShown_twice_logsOnce() {
        val vm = viewModel()
        vm.onBlockedHintShown()
        vm.onBlockedHintShown()
        assertEquals(1, analytics.await(AnalyticsEvents.REMINDER_NOTIFICATIONS_BLOCKED_SHOWN, 1))
        Thread.sleep(50)
        assertEquals(1, analytics.events.count { it.first == AnalyticsEvents.REMINDER_NOTIFICATIONS_BLOCKED_SHOWN })
    }

    @Test fun newViewModel_logsAgain() {
        viewModel().onBlockedHintShown()
        viewModel().onBlockedHintShown()
        assertEquals(2, analytics.await(AnalyticsEvents.REMINDER_NOTIFICATIONS_BLOCKED_SHOWN, 2))
    }

    @Test fun onSettingsOpened_logsEveryTap() {
        val vm = viewModel()
        vm.onSettingsOpened()
        vm.onSettingsOpened()
        vm.onSettingsOpened()
        assertEquals(3, analytics.await(AnalyticsEvents.REMINDER_NOTIFICATION_SETTINGS_OPENED, 3))
    }

    @Test fun eventsHaveNoParams() {
        val vm = viewModel()
        vm.onBlockedHintShown()
        vm.onSettingsOpened()
        assertEquals(2, analytics.events.size)
        assertTrue(analytics.events.all { it.second.isEmpty() })
        assertEquals("reminder_notifications_blocked_shown", analytics.events[0].first)
        assertEquals("reminder_notification_settings_opened", analytics.events[1].first)
    }
}
