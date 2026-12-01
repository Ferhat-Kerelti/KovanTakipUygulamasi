package com.ferhat.kovantakip

import android.app.Application
import com.ferhat.kovantakip.data.KovanRepository
import com.ferhat.kovantakip.data.local.KovanTakipDatabase
import com.ferhat.kovantakip.data.local.SessionManager
import com.ferhat.kovantakip.data.remote.OfflineOnlyCloudSyncService

class KovanTakipApp : Application() {

    val database: KovanTakipDatabase by lazy {
        KovanTakipDatabase.getInstance(this)
    }

    val sessionManager: SessionManager by lazy {
        SessionManager(this)
    }

    val repository: KovanRepository by lazy {
        KovanRepository(
            kullaniciDao = database.kullaniciDao(),
            kovanDao = database.kovanDao(),
            bakimKaydiDao = database.bakimKaydiDao(),
            sessionManager = sessionManager,
            cloudSyncService = OfflineOnlyCloudSyncService()
        )
    }
}
