package com.ferhat.kovantakip.notification

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.TaskStackBuilder
import androidx.core.content.ContextCompat
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.data.local.KovanTakipDatabase
import com.ferhat.kovantakip.ui.HiveDetailActivity
import com.ferhat.kovantakip.ui.HomeActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * AlarmManager tarafından tetiklenen çevrimdışı yerel bakım bildirimi alıcısı.
 * Bildirimi gösterir ve periyodik hatırlatmayı bir sonraki döneme otomatik kurar.
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val kovanId = intent.getStringExtra(BakimHatirlatmaScheduler.EXTRA_KOVAN_ID).orEmpty()
        val kovanAdi = intent.getStringExtra(BakimHatirlatmaScheduler.EXTRA_KOVAN_ADI)
            ?.takeIf { it.isNotBlank() } ?: "Kovan"
        val periyotGun = intent.getIntExtra(BakimHatirlatmaScheduler.EXTRA_PERIYOT_GUN, 7)
        val isTest = intent.getBooleanExtra(BakimHatirlatmaScheduler.EXTRA_IS_TEST, false)

        if (kovanId.isBlank()) return

        BakimHatirlatmaScheduler.createNotificationChannel(context)
        showNotification(context, kovanId, kovanAdi, periyotGun, isTest)

        if (!isTest) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val dao = KovanTakipDatabase.getInstance(context).kovanDao()
                    val kovan = dao.idIleGetir(kovanId)
                    if (kovan != null && kovan.hatirlatmaPeriyotGun > 0) {
                        val yeniTarih = BakimHatirlatmaScheduler.sonrakiZamaniHesapla(
                            periyotGun = kovan.hatirlatmaPeriyotGun,
                            baslangicMillis = System.currentTimeMillis()
                        )
                        dao.sonrakiHatirlatmaGuncelle(kovan.kovanId, yeniTarih)
                        BakimHatirlatmaScheduler.planla(
                            context,
                            kovan.copy(sonrakiHatirlatmaTarihi = yeniTarih)
                        )
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    private fun showNotification(
        context: Context,
        kovanId: String,
        kovanAdi: String,
        periyotGun: Int,
        isTest: Boolean
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val detailIntent = Intent(context, HiveDetailActivity::class.java).apply {
            putExtra(HiveDetailActivity.EXTRA_KOVAN_ID, kovanId)
        }
        val homeIntent = Intent(context, HomeActivity::class.java)

        val contentIntent = TaskStackBuilder.create(context)
            .addNextIntent(homeIntent)
            .addNextIntent(detailIntent)
            .getPendingIntent(
                (kovanId.hashCode() and 0x3FFFFFFF) + if (isTest) 1 else 0,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        val title = if (isTest) {
            "$kovanAdi kontrol zamanı (Test)"
        } else {
            "$kovanAdi kontrol zamanı"
        }
        val body = if (isTest) {
            "İnternetsiz AlarmManager hatırlatması başarıyla çalıştı. Dokunarak kovanı açın."
        } else {
            "$periyotGun günlük periyodik bakım zamanı geldi. Dokunarak kontrol kaydı ekleyin."
        }

        val notification = NotificationCompat.Builder(context, BakimHatirlatmaScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_honeycomb)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        val notifId = (kovanId.hashCode() and 0x0FFFFFFF) + if (isTest) 100000 else 0
        try {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        } catch (_: SecurityException) {
            // İzin reddedilmişse sessizce geç
        }
    }
}
