package com.perch.app

import com.perch.core.alarms.AlarmsReader
import com.perch.core.alarms.NextAlarm
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * TEMPORARY no-op bindings for :core interfaces whose real implementation lives in a feature module.
 * When a feature module binds the real one (@Binds in its own Hilt module), delete the matching
 * provider here, otherwise Hilt fails with a duplicate binding.
 *
 * - AlarmsReader: replaced by :feature-timer.
 */
@Module
@InstallIn(SingletonComponent::class)
object PlaceholderBindingsModule {
    @Provides
    fun alarmsReader(): AlarmsReader = object : AlarmsReader {
        override val nextAlarm: Flow<NextAlarm?> = flowOf(null)
    }
}
