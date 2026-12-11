package com.postpole.wheelfile

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.data.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Pairs `Dispatchers.setMain` with `resetMain`, so Main is restored even when a test or another rule's teardown throws. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(val dispatcher: TestDispatcher = UnconfinedTestDispatcher()) : ExternalResource() {
    override fun before() = Dispatchers.setMain(dispatcher)
    override fun after() = Dispatchers.resetMain()
}

/**
 * Owns the test's Room database: closes it once, and only if the test created one. Use as a property delegate
 * (`private var db: AppDatabase by dbRule`) so a test body assigns it as before. Put it in a chain *outside* the Compose
 * rule so the composition (and its Room collectors) is disposed before the database closes.
 */
class DbRule : ExternalResource(), ReadWriteProperty<Any?, AppDatabase> {
    private var db: AppDatabase? = null

    fun inMemory(): AppDatabase =
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build().also { db = it }

    override fun getValue(thisRef: Any?, property: KProperty<*>): AppDatabase = checkNotNull(db) { "db not created" }

    override fun setValue(thisRef: Any?, property: KProperty<*>, value: AppDatabase) {
        db = value
    }

    override fun after() {
        db?.close()
        db = null
    }
}

/** Outermost first: Main dispatcher, then the others in the order given. Teardown runs in reverse (last rule first). */
fun mainAndRules(main: MainDispatcherRule, vararg rules: TestRule): RuleChain =
    rules.fold(RuleChain.outerRule(main)) { chain, rule -> chain.around(rule) }
