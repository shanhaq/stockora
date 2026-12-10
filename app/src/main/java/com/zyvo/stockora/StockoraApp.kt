package com.zyvo.stockora

import android.app.Application
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.zyvo.stockora.sync.AlertWorker
import com.zyvo.stockora.util.Notifier
import java.util.concurrent.TimeUnit

class StockoraApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier(this).ensureChannel()
        val request = PeriodicWorkRequestBuilder<AlertWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(2, TimeUnit.HOURS)
            .build()
        runCatching {
            WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                "stockora_alerts", ExistingPeriodicWorkPolicy.KEEP, request
            )
        }
    }
}
