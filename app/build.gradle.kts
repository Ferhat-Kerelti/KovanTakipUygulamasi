import java.util.Properties

plugins {
    id("com.android.application")
    id("com.google.devtools.ksp")
}

// google-services.json eklendiğinde Google Services eklentisi otomatik devreye girer.
// Dosya henüz eklenmediyse proje yine de çevrimdışı (offline) modda hatasız derlenir.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

val localProps = Properties().apply {
    val lpFile = rootProject.file("local.properties")
    if (lpFile.exists()) {
        lpFile.inputStream().use { load(it) }
    }
}
val mapsApiKey: String = localProps.getProperty("MAPS_API_KEY", "").trim()

android {
    namespace = "com.ferhat.kovantakip"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.ferhat.kovantakip"
        minSdk = 24
        targetSdk = 36
        versionCode = 8
        versionName = "1.6"

        manifestPlaceholders["MAPS_API_KEY"] = mapsApiKey
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        viewBinding = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.constraintlayout:constraintlayout:2.2.1")
    implementation("androidx.recyclerview:recyclerview:1.3.2")

    // MVVM: ViewModel & LiveData
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-livedata-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")

    // Coroutines & Google Play Services Tasks await()
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    // Arka Plan Otomatik Senkronizasyon: WorkManager
    implementation("androidx.work:work-runtime-ktx:2.9.0")

    // Yerel Veritabanı: Room (SQLite) + SQLCipher (AES-256 tam veritabanı şifreleme)
    val roomVersion = "2.7.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")
    implementation("net.zetetic:sqlcipher-android:4.6.1@aar")
    implementation("androidx.sqlite:sqlite:2.5.0")

    // Yetkili CSV Dışa Aktarma Doğrulaması (Parmak İzi / Yüz / Cihaz Kilidi)
    implementation("androidx.biometric:biometric:1.1.0")

    // Bulut Servisleri: Firebase Auth & Cloud Firestore
    implementation(platform("com.google.firebase:firebase-bom:33.12.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")

    // Google Play Uygulama İçi Güncelleme (In-App Updates - Flexible)
    implementation("com.google.android.play:app-update:2.1.0")
    implementation("com.google.android.play:app-update-ktx:2.1.0")

    // Modern Vektör Harita (60 FPS + Uydu / Hibrit / Arazi): Google Maps SDK for Android
    implementation("com.google.android.gms:play-services-maps:19.1.0")

    // Birim Testleri (Güvenlik / Şifreleme / CSV Gizlilik Doğrulaması)
    testImplementation("junit:junit:4.13.2")
}
