package com.postpole.wheelfile

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.ExternalResource
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Rule order for tests that use the main dispatcher, an in-memory DB and a Compose rule / TemporaryFolder:
 * `@get:Rule(order = MAIN_RULE_ORDER)` main dispatcher, `@get:Rule(order = DB_RULE_ORDER)` [CloseAfter] for the DB,
 * `@get:Rule(order = INNER_RULE_ORDER)` for everything else. Lower order is outer, so the Compose rule has disposed the
 * composition (and its Room collectors) before the DB closes, and the main dispatcher is reset last.
 */
const val MAIN_RULE_ORDER = 0
const val DB_RULE_ORDER = 1
const val INNER_RULE_ORDER = 2

/** Pairs `setMain` with `resetMain` so a failing teardown elsewhere can never leak (or double-reset) the dispatcher. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    private val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)

    override fun finished(description: Description) = Dispatchers.resetMain()
}

/**
 * Runs [block] once after the test (after any inner rule has finished). Use it to close a `lateinit` DB guarded with
 * `if (::db.isInitialized)`, so a failed `@Before` never turns into an UninitializedPropertyAccessException.
 */
class CloseAfter(private val block: () -> Unit) : ExternalResource() {
    override fun after() = block()
}
