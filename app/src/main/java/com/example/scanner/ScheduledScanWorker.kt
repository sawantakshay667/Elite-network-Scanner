package com.example.scanner

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.EliteScannerApp
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class ScheduledScanWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? EliteScannerApp ?: return Result.failure()
        val prefs = app.container.preferencesManager.preferencesFlow.first()
        var succeeded = false
        try {
            app.container.repository.performLanScan(
                timeoutMs = prefs.scanTimeoutMs,
                concurrency = prefs.scanConcurrency,
                triggerSource = "Scheduled",
                onNewDevicesFound = { newDevices ->
                    if (prefs.notifyNewDevices) {
                        DeviceNotifier.notifyNewDevices(applicationContext, newDevices)
                    }
                }
            ).collect { progress ->
                if (progress.completed) succeeded = true
            }
        } catch (_: Throwable) {
            return Result.retry()
        }
        return if (succeeded) Result.success() else Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "elite_periodic_lan_scan"

        fun schedule(context: Context, intervalMinutes: Int) {
            val wm = WorkManager.getInstance(context)
            if (intervalMinutes <= 0) {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }
            val safeMinutes = intervalMinutes.coerceAtLeast(15).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<ScheduledScanWorker>(safeMinutes, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
