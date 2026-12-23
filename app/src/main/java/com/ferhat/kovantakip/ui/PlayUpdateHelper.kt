package com.ferhat.kovantakip.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.data.remote.NetworkHelper
import com.google.android.material.snackbar.Snackbar
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability

/**
 * Google Play Uygulama İçi Güncelleme (In-App Updates - Esnek / Flexible Mod) yöneticisi.
 *
 * - Yalnızca internet bağlantısı varken sessizce yeni sürüm kontrolü yapar.
 * - Hem açılışta (onCreate) hem de uygulama arka plandan döndüğünde (onResume, 6 saatte bir)
 *   yeni sürüm kontrolü yaparak bellekte açık kalan oturumlarda da güncellemeyi yakalar.
 * - İnternetsiz (arazi / offline) kullanımda hiçbir ağ isteği veya hata uyarısı üretmez.
 * - Yeni sürüm arka planda indiğinde kullanıcıya yeniden başlatıp kurma çubuğu (Snackbar) gösterir.
 */
class PlayUpdateHelper(
    private val activity: ComponentActivity,
    private val rootView: View
) {

    private val appUpdateManager: AppUpdateManager = AppUpdateManagerFactory.create(activity)
    private var updateSnackbarShown = false
    private var lastAutoCheckAtMillis = 0L
    private var promptedInCurrentCycle = false

    private val updateLauncher = activity.registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) {
        // Kullanıcı güncellemeyi ertelediyse uygulamayı normal kullanmaya devam eder.
    }

    private val installStateListener = InstallStateUpdatedListener { state ->
        if (state.installStatus() == InstallStatus.DOWNLOADED) {
            showRestartToUpdateSnackbar()
        }
    }

    init {
        appUpdateManager.registerListener(installStateListener)
    }

    fun checkForFlexibleUpdate(force: Boolean = false) {
        if (!NetworkHelper.isOnline(activity)) return

        val now = System.currentTimeMillis()
        if (!force && promptedInCurrentCycle && (now - lastAutoCheckAtMillis) < AUTO_RECHECK_INTERVAL_MS) {
            return
        }
        lastAutoCheckAtMillis = now

        runCatching {
            appUpdateManager.appUpdateInfo
                .addOnSuccessListener { info ->
                    if (info.installStatus() == InstallStatus.DOWNLOADED) {
                        showRestartToUpdateSnackbar()
                    } else if (
                        info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                        info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
                    ) {
                        promptedInCurrentCycle = true
                        runCatching {
                            appUpdateManager.startUpdateFlowForResult(
                                info,
                                updateLauncher,
                                AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build()
                            )
                        }
                    }
                }
                .addOnFailureListener {
                    // Emülatör veya Play Store dışı kurulumlarda sessizce yoksayılır.
                }
        }
    }

    /**
     * Profil ekranındaki "Güncellemeleri Denetle" butonu için anlık manuel kontrol.
     * Play Store önbelleği henüz yenilenmemişse kullanıcıya tek tıkla mağaza sayfasını açma imkânı verir.
     */
    fun checkManually(onResult: (updateStarted: Boolean, message: String, offerStoreFallback: Boolean) -> Unit) {
        if (!NetworkHelper.isOnline(activity)) {
            onResult(false, "İnternet bağlantısı yok. Çevrimdışı modda çalışıyorsunuz.", false)
            return
        }

        runCatching {
            appUpdateManager.appUpdateInfo
                .addOnSuccessListener { info ->
                    when {
                        info.installStatus() == InstallStatus.DOWNLOADED -> {
                            showRestartToUpdateSnackbar()
                            onResult(true, "Yeni sürüm zaten indirildi. Alttaki 'Yükle' butonuna dokunun.", false)
                        }
                        info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                            info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> {
                            val launched = runCatching {
                                appUpdateManager.startUpdateFlowForResult(
                                    info,
                                    updateLauncher,
                                    AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build()
                                )
                            }.isSuccess
                            if (launched) {
                                onResult(true, "Yeni sürüm bulundu, güncelleme penceresi açılıyor...", false)
                            } else {
                                onResult(false, "Güncelleme penceresi başlatılamadı. Play Store'dan güncelleyebilirsiniz.", true)
                            }
                        }
                        else -> {
                            onResult(
                                false,
                                "Google Play'de şu an bekleyen yeni sürüm görünmüyor. Yeni bir test sürümü yayınlandıysa Play Store sayfasını açarak önbelleği hemen yenileyebilirsiniz.",
                                true
                            )
                        }
                    }
                }
                .addOnFailureListener {
                    onResult(
                        false,
                        "Play Store güncelleme servisi şu an yanıt vermedi. Doğrudan Google Play sayfasını açıp kontrol edebilirsiniz.",
                        true
                    )
                }
        }.onFailure {
            onResult(false, "Güncelleme denetimi başlatılamadı.", true)
        }
    }

    fun onResume() {
        if (!NetworkHelper.isOnline(activity)) return
        val now = System.currentTimeMillis()
        val shouldRecheckAvailability =
            !promptedInCurrentCycle || (now - lastAutoCheckAtMillis) >= AUTO_RECHECK_INTERVAL_MS

        runCatching {
            appUpdateManager.appUpdateInfo.addOnSuccessListener { info ->
                if (info.installStatus() == InstallStatus.DOWNLOADED) {
                    showRestartToUpdateSnackbar()
                } else if (
                    shouldRecheckAvailability &&
                    info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                    info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
                ) {
                    lastAutoCheckAtMillis = now
                    promptedInCurrentCycle = true
                    runCatching {
                        appUpdateManager.startUpdateFlowForResult(
                            info,
                            updateLauncher,
                            AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build()
                        )
                    }
                }
            }
        }
    }

    fun onDestroy() {
        runCatching {
            appUpdateManager.unregisterListener(installStateListener)
        }
    }

    private fun showRestartToUpdateSnackbar() {
        if (updateSnackbarShown) return
        updateSnackbarShown = true

        Snackbar.make(
            rootView,
            "Yeni sürüm indirildi. Güncellemeyi tamamlamak için yeniden başlatın.",
            Snackbar.LENGTH_INDEFINITE
        ).apply {
            setAction("Yükle") {
                appUpdateManager.completeUpdate()
            }
            setActionTextColor(ContextCompat.getColor(activity, R.color.amber_primary_dark))
            show()
        }
    }

    companion object {
        private const val AUTO_RECHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L // 6 saat

        fun openPlayStoreListing(context: Context) {
            val pkg = context.packageName
            val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(marketIntent)
            } catch (_: ActivityNotFoundException) {
                val webIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=$pkg")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(webIntent) }
            }
        }
    }
}
