package com.ferhat.kovantakip.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object DateFormatUtil {
    private val turkishLocale = Locale.forLanguageTag("tr-TR")
    private val dateFormat = SimpleDateFormat("dd.MM.yyyy", turkishLocale)
    private val dateTimeFormat = SimpleDateFormat("dd.MM.yyyy • HH:mm", turkishLocale)

    fun formatDate(timestampMillis: Long?): String {
        if (timestampMillis == null || timestampMillis <= 0L) return "Kayıt Yok"
        return dateFormat.format(Date(timestampMillis))
    }

    fun formatDateTime(timestampMillis: Long): String {
        return dateTimeFormat.format(Date(timestampMillis))
    }

    fun daysAgoText(timestampMillis: Long): String {
        val diffMillis = (System.currentTimeMillis() - timestampMillis).coerceAtLeast(0L)
        val days = TimeUnit.MILLISECONDS.toDays(diffMillis)
        return when {
            days == 0L -> "Bugün"
            days == 1L -> "Dün"
            else -> "$days gün önce"
        }
    }
}
