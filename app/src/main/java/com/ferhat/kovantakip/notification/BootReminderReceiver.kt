package com.ferhat.kovantakip.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Cihaz yeniden başlatıldığında veya uygulama güncellendiğinde yerel AlarmManager
 * hatırlatmalarını otomatik olarak yeniden kurar.
 */
class BootReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    BakimHatirlatmaScheduler.tumAktifAlarmlariYenidenKur(context.applicationContext)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
