# Kovan Takip Uygulaması (`v1.6`)

> **Arıcılar için internetsiz (Offline-First), eldiven dostu saha kovan ve bakım takip uygulaması.**
>
> **Geliştirici:** Ferhat Kerelti (`231903025`) &nbsp;|&nbsp; **Paket Adı:** `com.ferhat.kovantakip` &nbsp;|&nbsp; **Sürüm:** `1.6` (`versionCode = 8`, Room `v6`, Üretim Hazır)

---

## 1. Problem ve Amaç

Gezginci ve hobi arıcılar, mobil şebekenin çekmediği dağ ve yayla arazilerinde kalın koruyucu eldivenler ve propolis bulaşığı nedeniyle kâğıt-kalem kullanarak kovan bakım, hastalık, kraliçe arı ve oğul kayıtlarını tutmakta zorlanmaktadır. **Kovan Takip**, bu problemi tamamen Türkçe, reklamsız, büyük dokunma alanlı (**Eldiven Modu**) ve **internetsiz (Offline-First)** çalışan bir Android uygulamasıyla çözer.

---

## 2. Kişisel Teknik Kısıt: Offline-First (İnternetsiz Çalışma)

Projenin 1. haftada atanan kişisel teknik kısıtı **çevrimdışı (Offline-First) çalışma**dır. Uygulamadaki her katman bu kısıta göre tasarlanmıştır:

- **Tek Doğru Kaynak (Single Source of Truth):** Tüm kovan, bakım, hastalık, GPS ve hatırlatma kayıtları önce milisaniyeler içinde cihazdaki yerel **Room (`SQLite`, şema `v6`)** veritabanına yazılır ve okunur.
- **Misafir / Tam Çevrimdışı Mod:** Hesap oluşturmadan da tüm temel saha özellikleri (kovan ekleme, Eldiven Modu bakım, sesli not, haritada elle pinleme, yerel hatırlatma, CSV dışa aktarım) internetsiz çalışır.
- **Çift Kayıtsız Otomatik Bulut Eşitleme:** Oturum açılmışsa `NetworkSyncMonitor` ve `WorkManager` (`KovanSyncWorker`), internet geldiğinde `KovanRepository` içindeki **`Mutex` kilidi** ve akıllı fark kontrolüyle yalnızca eşitlenmemiş kayıtları (`senkronize_edildi_mi = 0`) tekil olarak **Cloud Firestore**'a yedekler.
- **İnternetsiz Yerel Bildirimler:** Periyodik bakım hatırlatmaları (`Kapalı / 3g / 7g / 14g / Özel 1–90g`) sunucu gerektirmeden Android `AlarmManager` + `ReminderReceiver` + `BootReminderReceiver` ile çalışır ve cihaz yeniden başlasa bile geri kurulur.
- **Çevrimdışı Önbellekli Harita & GPS'siz Elle Pinleme:** API anahtarı gerektirmeyen **OpenStreetMap (`osmdroid`)** harita karelerini uygulamaya özel önbellekte saklar; uydu GPS'i kapalı veya izinsiz olsa bile **Haritadan Elle Pinle** akışıyla konum kaydedilebilir.
- **İsteğe Bağlı Hava Koşulları (Kısıtı Bozmayan Tasarım):** Ana sayfadaki **Saha Hava & Sezon Rehberi**, yalnızca internet varken Open-Meteo'dan seçilen şehrin (81 il / kovan GPS) anlık havasını çeker; internet yokken sıfır ağ çağrısı yaparak önbellek veya tamamen çevrimdışı bölgesel arıcılık takvimini gösterir.
- **Çevrimdışı CSV / Excel Dışa Aktarımı:** Kovan özeti ve bakım geçmişi raporları internet gerektirmeden UTF-8 BOM + `;` formatında cihazda üretilir ve `FileProvider` / SAF ile paylaşılır veya kaydedilir.

---

## 3. Uygulama Özellikleri (`v1.5`)

- **Eldiven Modu Bakım Girişi:** Kalın eldivenle hatasız dokunulabilen büyük butonlarla oğul takibi, yapılan işlemler (Besleme, İlaçlama, Kat İşlemi, özel işlem), yazılı not ve tek dokunuşla **sesli not** (`.m4a`) kaydı.
- **Kapsamlı Kovan Yönetimi:** 10 ve 10'un katları şeklinde sınırsız çerçeve kapasitesi, Kraliçe Arı (Var/Yok), Hastalık Durumu + Hastalık Türü (Varroa, Nosema, Kireç vb.), Koloni Gücü, Bal/Polen Stoğu ve tıklanabilir geçmiş sicil defteri.
- **Hızlı Arama, Filtreleme ve Sıralama:** Kovan adı/not/hastalık araması, tek tıkla **Uyarı Olan** filtresi ve `ItemTouchHelper` ile basılı tutup sürükle-bırak kalıcı sıralama.
- **Kovan GPS Konumu & Arılık Haritası:** Sağlıklı (yeşil) / Uyarı (kırmızı) renkli numaralı pinler, özet karttan `Kovan Detayı` ve `geo:` yol tarifi, GPS kapalı/izinsizken **Haritadan Elle Pinle** yedeği.
- **İnternetsiz Bakım Hatırlatma Bildirimi:** Kovan bazlı periyodik `AlarmManager` hatırlatması + canlı sunum/test için `Test (10 sn)` tetikleyicisi.
- **Şehre Göre Hava Koşulları & Bölgesel Bal/İlaçlama Önerisi:** 81 il destekli aramalı şehir seçici + kovan GPS'inden otomatik en yakın il eşleştirme; sıcaklığa/rüzgara/yağışa göre kovan açma uyarısı ve aylık bölgesel bal mevsimi / Varroa ilaçlama rehberi.
- **Çevrimdışı CSV / Excel Raporu:** Türkçe karakter uyumlu (UTF-8 BOM, `;`) **Kovan Özeti** ve **Bakım Geçmişi** dışa aktarımı (`Paylaş` ve `Telefona Kaydet`).
- **Modern Hesap, Profil & Tema:** Sekmeli Giriş/Kayıt (Ad Soyad), Şifremi Unuttum, yerel profil fotoğrafı, **Açık / Koyu Tema** geçişi ve Google Play **Uygulama İçi Esnek Güncelleme** (`AppUpdateManager`).

---

## 4. Sistem Mimarisi (MVVM + Offline-First)

![Kovan Takip v1.5 Mimari Diyagramı](docs/mimari_diyagram_v15.png)

### Katman Yapısı

| Katman | Sınıflar / Bileşenler | Sorumluluk |
| :--- | :--- | :--- |
| **UI (`ui/`)** | `HomeActivity`, `AddHiveActivity`, `HiveDetailActivity`, `AddInspectionActivity`, `InspectionHistoryActivity`, `ApiaryMapActivity`, `ProfileActivity`, `AuthActivity` | ViewBinding tabanlı Material 3 arayüz, Eldiven Modu, Açık/Koyu Tema, harita ve etkileşimler |
| **ViewModel (`viewmodel/`)** | `KovanViewModel`, `BakimViewModel`, `AuthViewModel` | Yaşam döngüsüne duyarlı `LiveData` akışları ve coroutine yönetimi |
| **Repository (`data/`)** | `KovanRepository` | Offline-first karar merkezi, `Mutex` kilidiyle çift kayıtsız akıllı bulut eşitleme |
| **Yerel Katman (`data/local/`)** | `KovanTakipDatabase` (Room `v6`), `KovanDao`, `BakimKaydiDao`, `KullaniciDao`, `SessionManager`, `SesliNotManager`, `CsvExportHelper` | SQLite kalıcılığı, yerel `.m4a` ses dosyaları, tercihler ve çevrimdışı CSV üretimi |
| **Bildirim (`notification/`)** | `BakimHatirlatmaScheduler`, `ReminderReceiver`, `BootReminderReceiver` | İnternetsiz `AlarmManager` zamanlayıcıları ve cihaz açılışında alarm geri yükleme |
| **Uzak & Senkron (`data/remote/`, `data/sync/`)** | `FirebaseCloudService`, `NetworkHelper`, `NetworkSyncMonitor`, `KovanSyncWorker`, `WeatherSeasonHelper` | İsteğe bağlı Firebase Auth/Firestore yedekleme (`WorkManager`) ve çevrimiçi Open-Meteo hava sorgusu |

### Yerel Veritabanı Şeması (Room `v6`)
- **`kullanicilar`:** `user_id`, `email`, `olusturma_tarihi`, `son_senkronizasyon`
- **`kovanlar`:** `kovan_id`, `user_id`, `kovan_no_adi`, `cerceve_sayisi`, `maks_cerceve`, `ana_ari_var_mi`, `hastalik_var_mi`, `hastalik_turu`, `koloni_gucu`, `bal_polen_durumu`, `son_ogul_tarihi`, `son_bakim_tarihi`, `sira_no`, `son_sesli_not_yolu`, `son_bakim_notu`, `son_yapilan_islemler`, `enlem`, `boylam`, `hatirlatma_periyot_gun`, `sonraki_hatirlatma_tarihi`, `senkronize_edildi_mi`
- **`bakim_kayitlari`:** `kayit_id`, `kovan_id`, `user_id`, `bakim_tarihi`, `cerceve_sayisi`, `ana_ari_durumu`, `hastalik_durumu`, `hastalik_turu`, `ogul_durumu`, `koloni_gucu`, `bal_polen_durumu`, `besleme_yapildi_mi`, `ilaclama_yapildi_mi`, `kat_islemi_yapildi_mi`, `diger_islem`, `bakim_notu`, `sesli_not_yolu`, `senkronize_edildi_mi`

---

## 5. Kurulum ve Çalıştırma

### Gereksinimler
- **Android Studio** (Ladybug / Meerkat veya üzeri)
- **JDK 17** (`compileSdk = 36`, `minSdk = 24`, `targetSdk = 36`)
- Android 7.0+ (API 24+) gerçek cihaz veya emülatör

### Adımlar
1. Depoyu klonlayın:
   ```bash
   git clone https://github.com/Ferhat-Kerelti/KovanTakipUygulamasi.git
   cd KovanTakipUygulamasi
   ```
2. *(İsteğe bağlı — Bulut Yedekleme için)* Firebase projenizden aldığınız `google-services.json` dosyasını `app/` klasörüne yerleştirin ve [`firestore.rules`](firestore.rules) kurallarını yayınlayın (ayrıntılar için bkz. [`docs/FIREBASE_KURULUM.md`](docs/FIREBASE_KURULUM.md)).
   - **Not:** `google-services.json` olmadan da proje sıfır hata ile derlenir ve tam çevrimdışı (Misafir/Yerel) modda çalışır.
3. Debug APK derlemek için:
   ```bash
   ./gradlew assembleDebug
   ```
4. İmzalı Release **AAB** (Google Play) ve **APK** (canlı demo) üretmek için Android Studio'da:
   - `Build > Generate Signed App Bundle / APK` menüsünden mevcut keystore anahtarınızla `release` çıktısı alın.
   - **Güvenlik:** Keystore dosyası (`.jks`) ve şifreleri hiçbir zaman Git deposuna eklenmez.

---

## 6. Güvenlik ve Gizlilik (Üretim Standartları)

- **Firestore Güvenlik Kuralları ([`firestore.rules`](firestore.rules)):** Owner-Only (`request.auth.uid == userId`) erişim kontrolü ve belge şema doğrulamasıyla her kullanıcı yalnızca kendi verilerine erişebilir.
- **Uygulama İçi Kalıcı Hesap Silme:** Google Play Hesap Silme Politikası ve KVKK gereği *Profil → Hesabımı ve Tüm Verilerimi Kalıcı Olarak Sil* ile Firebase Auth hesabı, Cloud Firestore yedekleri, yerel Room veritabanı, sesli notlar ve alarmlar tek adımda kalıcı olarak silinir.
- **Cihaz ve Ağ Güvenliği:** `usesCleartextTraffic="false"` (yalnızca HTTPS), `allowBackup="false"`, çevrimdışı girişte tuzlu `PBKDF2WithHmacSHA256` özetleme ve release derlemelerinde **R8 / ProGuard** kod koruma ve kaynak küçültme (`isMinifyEnabled = true`, `isShrinkResources = true`).
- **Yerel Veriler:** Sesli notlar (`.m4a`), profil fotoğrafı ve CSV dışa aktarım dosyaları yalnızca cihaz içi korumalı alanda tutulur.
- **Canlı Gizlilik Politikası & KVKK / Hesap Silme:** [https://ferhat-kerelti.github.io/KovanTakipUygulamasi/privacy-policy.html](https://ferhat-kerelti.github.io/KovanTakipUygulamasi/privacy-policy.html) ([Hesap Silme Yönergesi](https://ferhat-kerelti.github.io/KovanTakipUygulamasi/privacy-policy.html#hesap-silme))
- **6 Haftalık Kümülatif AI Günlüğü ve AI Hataları (32 Satır):** [`docs/AI_GUNLUGU_VE_HATALAR.md`](docs/AI_GUNLUGU_VE_HATALAR.md)

---

## 7. Sürüm Özeti

- **`v1.0` (`versionCode = 1`):** Offline-First Room mimarisi, Eldiven Modu bakım, sesli not, Firebase Auth/Firestore eşitleme, ilk imzalı AAB (Play Console İç Test).
- **`v1.1` (`versionCode = 2`):** Hata yönetimi, ekran döndürme koruması, çift kayıt önleyici `Mutex` + `WorkManager` akışı.
- **`v1.2–v1.4` (`versionCode = 3–5`):** Testçi geri bildirimleri — sekmeli Giriş/Kayıt + Şifremi Unuttum, arama & uyarı filtresi, sürükle-bırak sıralama, Kraliçe Arı terminolojisi, hastalık türü, sınırsız 10'ar çerçeve, Açık/Koyu Tema, Play In-App Flexible Update, yenilenen kovan/bakım formları.
- **`v1.5` (`versionCode = 7`, Room `v6`):** Kovan GPS konumu & OpenStreetMap Arılık Haritası (GPS'siz **Haritadan Elle Pinle** yedeğiyle), internetsiz `AlarmManager` bakım hatırlatmaları (`Test 10 sn` dâhil), 81 il destekli isteğe bağlı **Saha Hava & Bölgesel Sezon Rehberi**, çevrimdışı **CSV / Excel** rapor dışa aktarımı ve gelişmiş `onResume` / manuel Play güncelleme kontrolü.
- **`v1.6` (`versionCode = 8`, Üretim Hazır):** Uygulama içi kalıcı **Hesabımı ve Tüm Verilerimi Sil** (Firebase Auth + Firestore + Room + yerel ses/fotoğraf/alarmlar), `allowBackup="false"`, `usesCleartextTraffic="false"`, tuzlu `PBKDF2WithHmacSHA256` çevrimdışı doğrulama, **R8 / ProGuard** kod koruma ve KVKK uyumlu gizlilik politikası.
