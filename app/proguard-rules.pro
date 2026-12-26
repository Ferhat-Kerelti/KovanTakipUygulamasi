# ==============================================================================
# Kovan Takip (com.ferhat.kovantakip) — R8 / ProGuard Üretim Kuralları
# ==============================================================================

# Anlaşılır çökme izleri (Play Console Android Vitals / mapping.txt uyumu)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Room Veritabanı, Entity, TypeConverter ve DAO sınıfları
-keep class * extends androidx.room.RoomDatabase
-keep class com.ferhat.kovantakip.model.** { *; }
-keep class com.ferhat.kovantakip.data.local.EncryptedCoord { *; }
-keep class com.ferhat.kovantakip.data.local.GeoCryptoConverters { *; }
-keep interface com.ferhat.kovantakip.data.local.** { *; }

# SQLCipher (AES-256 Şifreli SQLite JNI köprüleri)
-keep class net.zetetic.** { *; }
-dontwarn net.zetetic.**

# AndroidX Biometric (Yetkili CSV Dışa Aktarma Doğrulaması)
-keep class androidx.biometric.** { *; }
-dontwarn androidx.biometric.**

# WorkManager ve BroadcastReceiver bileşenleri
-keep class com.ferhat.kovantakip.data.sync.KovanSyncWorker { *; }
-keep class com.ferhat.kovantakip.notification.** { *; }

# OpenStreetMap (osmdroid) harita motoru
-keep class org.osmdroid.** { *; }
-dontwarn org.osmdroid.**
-dontwarn org.slf4j.**
-dontwarn org.apache.http.**

# Google Play Core (Uygulama İçi Esnek Güncelleme)
-keep class com.google.android.play.core.** { *; }
-dontwarn com.google.android.play.core.**
