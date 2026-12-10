package com.hadaf.app

import android.app.Application
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.core.security.AirGapSecurityAuditor
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class HadafApplication : Application() {

    @Inject
    lateinit var repository: HadafRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Enforce Runtime Air-Gap Security Gate on startup
        val audit = AirGapSecurityAuditor.auditInstalledContext(this)
        check(audit.internetPermissionAbsent && audit.networkStatePermissionAbsent) {
            "HADAF Security Gate Violation: Forbidden permissions detected: ${audit.detectedForbiddenPermissions}"
        }

        // Pre-populate all 19 relational tables deterministically on first launch
        appScope.launch {
            repository.ensureInitialized()
        }
    }
}
