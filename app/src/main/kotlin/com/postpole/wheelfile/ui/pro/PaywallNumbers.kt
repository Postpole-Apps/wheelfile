package com.postpole.wheelfile.ui.pro

import com.postpole.wheelfile.data.VehicleRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * The user's own counts shown on the paywall to people who don't own Pro. Display only: never stored, never sent
 * anywhere and never added to analytics params.
 */
data class PaywallNumbers(val entries: Int = 0, val vehicles: Int = 0, val services: Int = 0) {
    /** "Your logs so far" line: only when there is at least one entry. */
    val showSummary: Boolean get() = entries > 0

    /** "N services ready for your PDF" line: only when there is at least one service. */
    val showServices: Boolean get() = services > 0

    companion object {
        /** Negative inputs (which should not happen) are treated as zero. Vehicles include archived ones. */
        fun build(entries: Int, vehicles: Int, services: Int) =
            PaywallNumbers(entries.coerceAtLeast(0), vehicles.coerceAtLeast(0), services.coerceAtLeast(0))
    }
}

/** Reads the counts once; implementations must not block the main thread. */
fun interface PaywallNumbersSource {
    suspend fun load(): PaywallNumbers
}

/** Counts fill-ups, charges, services and expenses, and all vehicles (archived included), on a background dispatcher. */
class RepositoryPaywallNumbers(
    private val repository: VehicleRepository,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PaywallNumbersSource {
    @Inject constructor(repository: VehicleRepository) : this(repository, Dispatchers.IO)

    override suspend fun load(): PaywallNumbers = withContext(dispatcher) {
        PaywallNumbers.build(
            entries = repository.totalEntryCount(),
            vehicles = repository.vehicles.getAll().size,
            services = repository.serviceCount(),
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PaywallNumbersModule {
    @Binds abstract fun source(impl: RepositoryPaywallNumbers): PaywallNumbersSource
}
