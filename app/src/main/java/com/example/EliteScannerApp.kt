package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesManager
import com.example.data.repository.NetworkRepository
import com.example.network.LanScannerEngine
import com.example.network.NetworkInfoProvider
import com.example.network.NetworkToolsEngine
import com.example.network.SecurityAuditEngine
import com.example.reports.ReportGenerator

class AppContainer(application: Application) {
    val database: AppDatabase = AppDatabase.getInstance(application)
    val preferencesManager: PreferencesManager = PreferencesManager(application)
    val networkInfoProvider: NetworkInfoProvider = NetworkInfoProvider(application)
    val lanScannerEngine: LanScannerEngine = LanScannerEngine(application, networkInfoProvider)
    val networkToolsEngine: NetworkToolsEngine = NetworkToolsEngine(networkInfoProvider)
    val securityAuditEngine: SecurityAuditEngine = SecurityAuditEngine()
    val reportGenerator: ReportGenerator = ReportGenerator(application)
    val repository: NetworkRepository = NetworkRepository(
        database = database,
        networkInfoProvider = networkInfoProvider,
        lanScannerEngine = lanScannerEngine,
        securityAuditEngine = securityAuditEngine,
    )
}

class EliteScannerApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val alertsChannel = NotificationChannel(
            CHANNEL_ALERTS,
            "Network Security Alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Alerts for newly discovered or unknown devices on your local network."
        }
        manager.createNotificationChannel(alertsChannel)
    }

    companion object {
        const val CHANNEL_ALERTS = "network_alerts_channel"
    }
}
