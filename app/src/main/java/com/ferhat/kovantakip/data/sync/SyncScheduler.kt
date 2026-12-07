package com.ferhat.kovantakip.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Tekil (unique) WorkManager kuyruğu yöneticisi.
 * ExistingWorkPolicy.KEEP sayesinde internet kesikken 10 kayıt eklense bile
 * yalnızca 1 senkronizasyon işi sıraya alınır (çift iş ve çift gönderim önlenir).
 */
class SyncScheduler(private val context: Context) {

    fun scheduleWhenOnline() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<KovanSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(
                UNIQUE_SYNC_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request
            )
    }

    companion object {
        private const val UNIQUE_SYNC_WORK_NAME = "kovan_bulut_sync_unique"
    }
}
