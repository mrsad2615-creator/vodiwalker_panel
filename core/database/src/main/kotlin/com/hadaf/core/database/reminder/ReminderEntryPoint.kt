package com.hadaf.core.database.reminder

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * The narrow door from a broadcast receiver into the graph.
 *
 * Two entry points are needed in this package — the alarm that fires a reminder and the boot that
 * finds every alarm gone — so the interface lives in one file and both use it. A receiver cannot be
 * `@Inject`ed without being a component itself, and making it one just to reach two singletons would
 * add a lifecycle nobody asked for.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderEntryPoint {
    fun decisionSource(): ReminderDecisionSource
    fun scheduler(): ReminderScheduler
}
