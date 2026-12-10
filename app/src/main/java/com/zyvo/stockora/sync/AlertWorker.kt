package com.zyvo.stockora.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.zyvo.stockora.data.Prefs
import com.zyvo.stockora.data.StockoraDb
import com.zyvo.stockora.data.StockoraRepo
import com.zyvo.stockora.util.Notifier
import kotlinx.coroutines.flow.first

class AlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        val p = prefs.data.first()
        if (!p.isLoggedIn) return Result.success()
        return runCatching {
            val db = StockoraDb.get(applicationContext)
            val repo = StockoraRepo(db)
            repo.refreshAlertNotifications(p.shopId, p.alertDays)
            val expiring = db.batchDao().expiringCount(
                p.shopId, System.currentTimeMillis(),
                System.currentTimeMillis() + p.alertDays * 86_400_000L
            )
            val expired = db.batchDao().expiredCount(p.shopId, System.currentTimeMillis())
            val lowStock = db.productDao().lowStockCount(p.shopId)
            if (expiring + expired + lowStock > 0) {
                Notifier(applicationContext).ensureChannel()
                Notifier(applicationContext).post(
                    9100, "Stock needs attention",
                    "$lowStock low stock · $expiring expiring soon · $expired expired batches"
                )
            }
            Result.success()
        }.getOrDefault(Result.retry())
    }
}
