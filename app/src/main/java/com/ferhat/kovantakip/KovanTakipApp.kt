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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import java.io.File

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

        // OpenStreetMap (osmdroid) önbelleğini uygulama içi özel alana yönlendir (depolama izni gerekmez)
        val osmConfig = Configuration.getInstance()
        osmConfig.userAgentValue = packageName
        val osmBase = File(cacheDir, "osmdroid")
        osmConfig.osmdroidBasePath = osmBase
        osmConfig.osmdroidTileCache = File(osmBase, "tiles")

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
