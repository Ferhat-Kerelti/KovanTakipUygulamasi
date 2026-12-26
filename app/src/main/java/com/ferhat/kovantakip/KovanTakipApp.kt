package com.ferhat.kovantakip

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.ferhat.kovantakip.data.KovanRepository
import com.ferhat.kovantakip.data.local.KovanTakipDatabase
import com.ferhat.kovantakip.data.local.SessionManager
import com.ferhat.kovantakip.data.remote.FirebaseCloudService
import com.ferhat.kovantakip.data.sync.NetworkSyncMonitor
import com.ferhat.kovantakip.data.sync.SyncScheduler
import com.ferhat.kovantakip.notification.BakimHatirlatmaScheduler
import com.google.android.gms.maps.MapsInitializer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class KovanTakipApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: KovanTakipDatabase by lazy {
        KovanTakipDatabase.getInstance(this)
    }

    val sessionManager: SessionManager by lazy {
        SessionManager(this)
    }

    val syncScheduler: SyncScheduler by lazy {
        SyncScheduler(this)
    }

    val repository: KovanRepository by lazy {
        KovanRepository(
            appContext = this.applicationContext,
            kullaniciDao = database.kullaniciDao(),
            kovanDao = database.kovanDao(),
            bakimKaydiDao = database.bakimKaydiDao(),
            sessionManager = sessionManager,
            cloudSyncService = FirebaseCloudService(this),
            syncScheduler = syncScheduler
        )
    }

    private lateinit var networkSyncMonitor: NetworkSyncMonitor

    override fun onCreate() {
        super.onCreate()
        if (AppCompatDelegate.getApplicationLocales().isEmpty) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("tr"))
        }
        sessionManager.applySavedTheme()

        // Google Maps yeni nesil vektör işleyiciyi önceden ısıt (harita açılışında sıfır donma)
        runCatching {
            MapsInitializer.initialize(applicationContext, MapsInitializer.Renderer.LATEST, null)
        }

        // Çevrimdışı bakım hatırlatma kanalı ve aktif alarmları doğrula
        BakimHatirlatmaScheduler.createNotificationChannel(this)
        appScope.launch {
            runCatching { BakimHatirlatmaScheduler.tumAktifAlarmlariYenidenKur(this@KovanTakipApp) }
        }

        networkSyncMonitor = NetworkSyncMonitor(
            context = this,
            scope = appScope,
            onInternetRestored = {
                if (repository.otomatikYedeklemeAcik &&
                    repository.isLoggedIn() &&
                    !repository.isGuest() &&
                    repository.isCloudConfigured()
                ) {
                    repository.bulutaYedekle()
                }
            }
        )
        networkSyncMonitor.start()
    }
}
