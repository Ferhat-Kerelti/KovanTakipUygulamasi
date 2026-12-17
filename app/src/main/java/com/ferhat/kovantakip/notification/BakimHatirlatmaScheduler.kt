package com.ferhat.kovantakip.notification

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.ferhat.kovantakip.data.local.KovanTakipDatabase
import com.ferhat.kovantakip.model.KovanEntity
import java.util.Calendar

/**
 * Tamamen çevrimdışı (internetsiz) çalışan AlarmManager tabanlı bakım hatırlatma zamanlayıcısı.
 * Her kovan için kendi periyoduna göre tekil PendingIntent kurar, günceller veya iptal eder.
 */
object BakimHatirlatmaScheduler {

    const val CHANNEL_ID = "bakim_hatirlatma_kanali"
    const val EXTRA_KOVAN_ID = "extra_hatirlatma_kovan_id"
    const val EXTRA_KOVAN_ADI = "extra_hatirlatma_kovan_adi"
    const val EXTRA_PERIYOT_GUN = "extra_hatirlatma_periyot_gun"
    const val EXTRA_IS_TEST = "extra_hatirlatma_is_test"

    private const val GUN_MILLIS = 24L * 60L * 60L * 1000L

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Kovan Bakım Hatırlatmaları",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "İnternetsiz zamanlanmış periyodik kovan kontrol bildirimleri"
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    /**
     * Bir sonraki bakım hatırlatma zamanını hesaplar (verilen günden +periyotGun gün sonra sabah 09:00;
     * eğer o saat geçmişse mevcut zamandan +periyotGun gün sonrası).
     */
    fun sonrakiZamaniHesapla(
        periyotGun: Int,
        baslangicMillis: Long = System.currentTimeMillis()
    ): Long {
        val guvenliGun = periyotGun.coerceAtLeast(1)
        val cal = Calendar.getInstance().apply {
            timeInMillis = baslangicMillis + guvenliGun * GUN_MILLIS
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val simdi = System.currentTimeMillis()
        return if (cal.timeInMillis > simdi + 60_000L) {
            cal.timeInMillis
        } else {
            simdi + guvenliGun * GUN_MILLIS
        }
    }

    fun planla(context: Context, kovan: KovanEntity) {
        if (kovan.hatirlatmaPeriyotGun <= 0) {
            iptalEt(context, kovan.kovanId)
            return
        }

        createNotificationChannel(context)

        val simdi = System.currentTimeMillis()
        val hedefZaman = kovan.sonrakiHatirlatmaTarihi
            ?.takeIf { it > simdi + 5_000L }
            ?: sonrakiZamaniHesapla(kovan.hatirlatmaPeriyotGun, simdi)

        val pendingIntent = buildPendingIntent(
            context = context,
            kovanId = kovan.kovanId,
            kovanAdi = kovan.kovanNoAdi,
            periyotGun = kovan.hatirlatmaPeriyotGun,
            isTest = false
        )

        scheduleAlarmSafely(context, hedefZaman, pendingIntent)
    }

    /**
     * Canlı demo ve test için AlarmManager üzerinden saniyeler içinde düşen çevrimdışı bildirim planlar.
     */
    fun planlaTestBildirimi(context: Context, kovan: KovanEntity, gecikmeSaniye: Int = 10) {
        createNotificationChannel(context)
        val hedefZaman = System.currentTimeMillis() + gecikmeSaniye.coerceAtLeast(3) * 1000L
        val pendingIntent = buildPendingIntent(
            context = context,
            kovanId = kovan.kovanId,
            kovanAdi = kovan.kovanNoAdi,
            periyotGun = kovan.hatirlatmaPeriyotGun.takeIf { it > 0 } ?: 7,
            isTest = true
        )
        scheduleAlarmSafely(context, hedefZaman, pendingIntent)
    }

    fun iptalEt(context: Context, kovanId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCodeFor(kovanId, isTest = false),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    suspend fun tumAktifAlarmlariYenidenKur(context: Context) {
        val dao = KovanTakipDatabase.getInstance(context).kovanDao()
        val kovanlar = dao.hatirlatmaliKovanlariGetir()
        val simdi = System.currentTimeMillis()
        for (kovan in kovanlar) {
            val hedef = kovan.sonrakiHatirlatmaTarihi
            val guncelKovan = if (hedef == null || hedef <= simdi) {
                val yeniTarih = sonrakiZamaniHesapla(kovan.hatirlatmaPeriyotGun, simdi)
                dao.sonrakiHatirlatmaGuncelle(kovan.kovanId, yeniTarih)
                kovan.copy(sonrakiHatirlatmaTarihi = yeniTarih)
            } else {
                kovan
            }
            planla(context, guncelKovan)
        }
    }

    private fun scheduleAlarmSafely(
        context: Context,
        triggerAtMillis: Long,
        pendingIntent: PendingIntent
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

        try {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        }
    }

    private fun buildPendingIntent(
        context: Context,
        kovanId: String,
        kovanAdi: String,
        periyotGun: Int,
        isTest: Boolean
    ): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_KOVAN_ID, kovanId)
            putExtra(EXTRA_KOVAN_ADI, kovanAdi)
            putExtra(EXTRA_PERIYOT_GUN, periyotGun)
            putExtra(EXTRA_IS_TEST, isTest)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCodeFor(kovanId, isTest),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun requestCodeFor(kovanId: String, isTest: Boolean): Int {
        val base = kovanId.hashCode() and 0x3FFFFFFF
        return if (isTest) base or 0x40000000 else base
    }
}
