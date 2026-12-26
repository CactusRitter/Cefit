package com.cefit.app.share

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.cefit.app.CefitApp
import java.util.concurrent.TimeUnit

/** On the device that writes: reads what the watch and the scale have noted down and sends it, also with Cefit closed. */
class ShareWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as CefitApp
        if (app.share.state.value.role != Role.WRITES) return Result.success()
        app.read(closed = true)
        return if (app.share.sync()) Result.success() else Result.retry()
    }

    companion object {
        private const val EVERY = "share_every"
        private const val SOON = "share_soon"
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun plan(context: Context, on: Boolean) {
            val work = WorkManager.getInstance(context)
            if (on) work.enqueueUniquePeriodicWork(EVERY, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<ShareWorker>(1, TimeUnit.HOURS).setConstraints(online).build())
            else { work.cancelUniqueWork(EVERY); work.cancelUniqueWork(SOON) }
        }

        /** When Cefit is left: what was just written goes even if Android closes it at once. */
        fun soon(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(SOON, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<ShareWorker>().setConstraints(online).build())
        }
    }
}
