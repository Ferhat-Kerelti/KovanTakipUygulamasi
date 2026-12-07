package com.ferhat.kovantakip.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ferhat.kovantakip.KovanTakipApp

/**
 * Uygulama kapalıyken bile internet bağlantısı geldiği anda devreye girerek
 * Room veritabanında bekleyen (senkronize_edildi_mi = false) kayıtları
 * tek seferde Firebase Firestore'a yedekleyen WorkManager işçisi.
 */
class KovanSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as KovanTakipApp
        val repository = app.repository

        if (!repository.isLoggedIn() || repository.isGuest() || !repository.isCloudConfigured()) {
            return Result.success()
        }

        val syncResult = repository.bulutaYedekle()
        return when {
            syncResult.success -> Result.success()
            !repository.isOnline() -> Result.retry()
            runAttemptCount < 3 -> Result.retry()
            else -> Result.failure()
        }
    }
}
