package com.sukoon.dhikr

import android.app.Application
import com.sukoon.dhikr.data.AppContainer
import com.sukoon.dhikr.notifications.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SukoonApp : Application() {

    lateinit var container: AppContainer
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ReminderScheduler.ensureChannel(this)
        // Seed the curated library on first launch (idempotent).
        appScope.launch { container.dhikrRepository.seedIfEmpty() }
    }
}
