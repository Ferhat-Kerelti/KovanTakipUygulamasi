package com.ferhat.kovantakip.ui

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
 * - İnternetsiz (arazi / offline) kullanımda hiçbir ağ isteği veya hata uyarısı üretmez.
 * - Yeni sürüm arka planda indiğinde kullanıcıya yeniden başlatıp kurma çubuğu (Snackbar) gösterir.
 */
class PlayUpdateHelper(
    private val activity: ComponentActivity,
    private val rootView: View
) {

    private val appUpdateManager: AppUpdateManager = AppUpdateManagerFactory.create(activity)
    private var updateSnackbarShown = false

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

    fun checkForFlexibleUpdate() {
        if (!NetworkHelper.isOnline(activity)) return

        runCatching {
            appUpdateManager.appUpdateInfo
                .addOnSuccessListener { info ->
                    if (info.installStatus() == InstallStatus.DOWNLOADED) {
                        showRestartToUpdateSnackbar()
                    } else if (
                        info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                        info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
                    ) {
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

    fun onResume() {
        if (!NetworkHelper.isOnline(activity)) return
        runCatching {
            appUpdateManager.appUpdateInfo.addOnSuccessListener { info ->
                if (info.installStatus() == InstallStatus.DOWNLOADED) {
                    showRestartToUpdateSnackbar()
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
}
