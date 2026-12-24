# Kovan Takip — Çevrimdışı Öncelikli (Offline-First) Arıcılık Yönetim Uygulaması

![Platform](https://img.shields.io/badge/Platform-Android%207.0%2B-3DDC84?logo=android&logoColor=white)
![Language](https://img.shields.io/badge/Language-Kotlin-7F52FF?logo=kotlin&logoColor=white)
![Architecture](https://img.shields.io/badge/Architecture-MVVM%20%2B%20Offline--First-D97706)
![Database](https://img.shields.io/badge/Database-Room%20v6%20%2B%20Firestore-16A34A)
![Release](https://img.shields.io/badge/Version-1.6%20(Code%208)%20Production--Ready-B45309)

> **Gezginci, profesyonel ve hobi arıcılar için her yerde kesintisiz çalışan; bulut yedekleme, canlı hava/harita ve şebekesiz arazide dahi tam çevrimdışı (Offline-First) destek sunan reklamsız ve güvenli Android arılık yönetim platformu.**
>
> **Paket Kimliği:** `com.ferhat.kovantakip` &nbsp;|&nbsp; **Sürüm:** `1.6` (`versionCode = 8`, Room `v6`) &nbsp;|&nbsp; **Geliştirici:** Ferhat Kerelti

---

## 1. Proje Özeti ve Amaç

Modern arıcılık işletmeleri, gezginci üreticiler ve hobi arıcıları; onlarca kovanın koloni sağlığı, kraliçe arı durumu, hastalık/tedavi geçmişi, oğul takibi, bakım takvimi ve arılık konumlarını düzenli biçimde tek merkezden yönetmeye ihtiyaç duyar. Üstelik saha çalışmaları sırasında koruyucu ekipman kullanımı ekran etkileşimini zorlaştırabilir ve kırsal bölgelerde şebeke erişimi zaman zaman kesilebilir.

**Kovan Takip**, tüm bu arıcılık süreçlerini **her ortamda** çalışan tek bir modern Android uygulamasında birleştirir:
- **Her Yerde Kesintisiz Kullanım (Çevrimiçi + Çevrimdışı):** İnternet varken otomatik bulut yedekleme, 81 il canlı hava/sezon önerisi ve harita desteği sunar; şebekenin çekmediği dağ ve yayla arazilerinde de çevrimdışı öncelikli (Offline-First) mimarisiyle tek bir özelliğini aksatmadan çalışmaya devam eder.
- **Saha Ergonomisi (Eldiven Modu):** Yüksek kontrastlı, geniş dokunma hedefli kontrol arayüzüyle koruyucu eldivenle dahi hızlı ve hatasız veri girişi sağlar.
- **Ücretsiz ve Reklamsız Deneyim:** Dikkat dağıtan reklamlar veya ek donanım maliyetleri olmadan her ölçekteki üretici için erişilebilir ve güvenilir bir dijital arılık sicili sunar.

---

## 2. Temel Mimari İlke: Offline-First (Çevrimdışı Öncelikli Yaklaşım)

Uygulamanın tüm veri akışı **Offline-First (Single Source of Truth)** mimarisi üzerine inşa edilmiştir:

- **Yerel Birincil Depolama (`Room v6` / SQLite):** Tüm okuma ve yazma işlemleri doğrudan cihaz içi ilişkisel veritabanı üzerinden yürütülür; şebeke kesintilerinde gecikme, veri kaybı veya çökme yaşanmaz.
- **Hesapsız Kullanım (Misafir Modu):** Kullanıcı dilerse hesap oluşturmadan yalnızca cihaz içi depolamayla uygulamanın tüm çekirdek özelliklerini kullanabilir.
- **Çift Kayıtsız Akıllı Eşitleme (`Mutex` + `WorkManager`):** Oturum açılmışsa `NetworkSyncMonitor` ve `KovanSyncWorker`, bağlantı geri geldiğinde `KovanRepository` içindeki **`Mutex` kilidi** ve zaman damgası/fark kontrolüyle yalnızca eşitlenmemiş kayıtları (`senkronize_edildi_mi = 0`) tekil olarak **Cloud Firestore**'a yedekler.
- **Sunucusuz Yerel Bildirimler:** Periyodik bakım hatırlatmaları (`Kapalı / 3g / 7g / 14g / Özel 1–90g`) Android `AlarmManager`, `ReminderReceiver` ve `BootReminderReceiver` ile internet gerekmeden çalışır; cihaz yeniden başlatıldığında alarmlar otomatik geri yüklenir.
- **Önbellekli Harita ve GPS'siz Konumlandırma:** API anahtarı gerektirmeyen **OpenStreetMap (`osmdroid`)** kareleri uygulama içi özel alanda önbelleklenir. Uydu GPS'inin kapalı veya izinsiz olduğu durumlarda dahi **Haritadan Elle Pinle** akışıyla kovan konumu kaydedilebilir.
- **Kısıtı Bozmayan İsteğe Bağlı Hava Rehberi:** Ana sayfadaki **Saha Hava & Sezon Rehberi**, internet bağlantısı yokken sıfır ağ isteği yapar ve yerel önbellek / çevrimdışı bölgesel takvim gösterir; yalnızca internet mevcutken Open-Meteo üzerinden anlık hava verisi çeker.
- **Çevrimdışı Raporlama:** Kovan özeti ve bakım geçmişi kayıtları internet bağlantısı olmadan Türkçe Excel uyumlu **UTF-8 BOM CSV** olarak dışa aktarılır.

---

## 3. Öne Çıkan Özellikler (`v1.6`)

| Alan | Yetenekler |
| :--- | :--- |
| **Eldiven Modu Bakım & Sesli Not** | Büyük butonlu oğul takibi, yapılan işlemler (*Besleme, İlaçlama, Kat İşlemi*, özel işlem), yazılı gözlem ve yerel `.m4a` sesli not kaydı / doğrudan karttan oynatma ve silme |
| **Kapsamlı Kovan Sicili** | 10'un katları şeklinde sınırsız çerçeve kapasitesi, Kraliçe Arı durumu, hastalık/zararlı türü (*Varroa, Nosema, Kireç* vb.), koloni gücü, bal/polen stoğu ve kronolojik bakım geçmişi |
| **Akıllı Listeleme & Sıralama** | Kovan adı/not/hastalık araması, tek dokunuşla **Uyarı Olan** kovan filtresi ve `ItemTouchHelper` ile kalıcı sürükle-bırak sıralama |
| **GPS Konumu & Arılık Haritası** | Sağlıklı (yeşil) / Uyarı (kırmızı) numaralı harita pinleri, özet karttan detay ve `geo:` yol tarifi, GPS kapalıyken **Haritadan Elle Pinle** yedeği |
| **İnternetsiz Hatırlatıcı** | Kovan bazlı periyodik `AlarmManager` bildirimleri, cihaz açılışında otomatik yeniden kurulum ve hızlı doğrulama için `Test (10 sn)` tetikleyicisi |
| **81 İl Hava & Sezon Rehberi** | Türkiye'nin 81 ili veya kovan GPS koordinatına en yakın il üzerinden anlık hava koşulları, kovan açma uygunluk uyarısı ve 7 arıcılık bölgesine göre aylık bal mevsimi / Varroa ilaçlama rehberi |
| **Çevrimdışı CSV / Excel Raporu** | UTF-8 BOM + `;` ayırıcılı **Kovan Özeti** ve **Bakım Geçmişi** `.csv` üretimi; `FileProvider` ile paylaşım veya SAF ile cihaza doğrudan kaydetme |
| **Hesap, Tema & Güncelleme** | Sekmeli Giriş/Kayıt (*Ad Soyad*), Şifremi Unuttum, yerel profil fotoğrafı, **Açık / Koyu Tema**, uygulama içi kalıcı **Hesap Silme** ve **Google Play In-App Flexible Update** (`onResume` + manuel kontrol) |

---

## 4. Sistem Mimarisi ve Veri Modeli

![Kovan Takip v1.6 Sistem Mimarisi](docs/mimari_diyagram_v16.png)

### Katman Sorumlulukları

| Katman | Bileşenler | Sorumluluk |
| :--- | :--- | :--- |
| **Sunum (`ui/`)** | `HomeActivity`, `AddHiveActivity`, `HiveDetailActivity`, `AddInspectionActivity`, `InspectionHistoryActivity`, `ApiaryMapActivity`, `ProfileActivity`, `AuthActivity`, `PlayUpdateHelper` | ViewBinding tabanlı Material 3 arayüz, Eldiven Modu, Açık/Koyu Tema, harita etkileşimleri ve uygulama içi güncelleme akışı |
| **Durum Yönetimi (`viewmodel/`)** | `KovanViewModel`, `BakimViewModel`, `AuthViewModel` | Yaşam döngüsüne duyarlı `LiveData` akışları, coroutine yönetimi ve UI durum koordinasyonu |
| **Veri Karar Merkezi (`data/`)** | `KovanRepository` | Offline-first orkestrasyon, `Mutex` kilitli bulut eşitleme ve atomik hesap/veri silme |
| **Yerel Katman (`data/local/`)** | `KovanTakipDatabase` (Room `v6`), `KovanDao`, `BakimKaydiDao`, `KullaniciDao`, `SessionManager`, `SesliNotManager`, `CsvExportHelper` | SQLite kalıcılığı (`MIGRATION_1..6`), yerel `.m4a` ses yönetimi, `PBKDF2` yerel doğrulama ve çevrimdışı CSV üretimi |
| **Bildirim (`notification/`)** | `BakimHatirlatmaScheduler`, `ReminderReceiver`, `BootReminderReceiver` | İnternetsiz `AlarmManager` zamanlaması ve yeniden başlatma koruması |
| **Bulut & Uzak (`data/remote/`, `data/sync/`)** | `FirebaseCloudService`, `NetworkHelper`, `NetworkSyncMonitor`, `KovanSyncWorker`, `WeatherSeasonHelper` | İsteğe bağlı Firebase Auth/Firestore yedekleme (`WorkManager`) ve 81 il Open-Meteo hava sorgusu |

### Yerel Veritabanı Şeması (`Room v6`)
- **`kullanicilar`:** `user_id` *(PK)*, `email`, `olusturma_tarihi`, `son_senkronizasyon`
- **`kovanlar`:** `kovan_id` *(PK)*, `user_id` *(FK, CASCADE)*, `kovan_no_adi`, `cerceve_sayisi`, `maks_cerceve`, `ana_ari_var_mi`, `hastalik_var_mi`, `hastalik_turu`, `koloni_gucu`, `bal_polen_durumu`, `son_ogul_tarihi`, `son_bakim_tarihi`, `sira_no`, `son_sesli_not_yolu`, `son_bakim_notu`, `son_yapilan_islemler`, `enlem`, `boylam`, `hatirlatma_periyot_gun`, `sonraki_hatirlatma_tarihi`, `senkronize_edildi_mi`
- **`bakim_kayitlari`:** `kayit_id` *(PK)*, `kovan_id` *(FK, CASCADE)*, `user_id` *(FK, CASCADE)*, `bakim_tarihi`, `cerceve_sayisi`, `ana_ari_durumu`, `hastalik_durumu`, `hastalik_turu`, `ogul_durumu`, `koloni_gucu`, `bal_polen_durumu`, `besleme_yapildi_mi`, `ilaclama_yapildi_mi`, `kat_islemi_yapildi_mi`, `diger_islem`, `bakim_notu`, `sesli_not_yolu`, `senkronize_edildi_mi`

---

## 5. Güvenlik, Gizlilik ve KVKK Uyumu (Üretim Standartları)

- **Owner-Only Bulut Erişim Kontrolü ([`firestore.rules`](firestore.rules)):** `request.auth.uid == userId` kuralı, alan tipi/sınır şema doğrulaması ve tanımsız tüm yollara varsayılan erişim reddi (`allow read, write: if false`).
- **Uygulama İçi ve Web Üzerinden Kalıcı Hesap Silme:** Google Play Hesap Silme Politikası ve 6698 sayılı KVKK uyarınca *Profil ve Ayarlar → Hesabımı ve Tüm Verilerimi Kalıcı Olarak Sil* ile Firebase Auth hesabı, Cloud Firestore yedekleri, yerel Room veritabanı (`CASCADE`), sesli notlar, profil fotoğrafı ve alarmlar tek adımda silinir (gerekirse şifre yeniden doğrulamasıyla).
- **Ağ ve Cihaz Sertleştirmesi:** `android:usesCleartextTraffic="false"` (yalnızca şifreli HTTPS), `android:allowBackup="false"` (yedek sızıntı koruması), çevrimdışı giriş doğrulamasında 120.000 turlu tuzlu **`PBKDF2WithHmacSHA256`** + sabit zamanlı karşılaştırma.
- **Release Kod Koruma (R8 / ProGuard):** `isMinifyEnabled = true` ve `isShrinkResources = true` ile optimize edilmiş üretim çıktısı ([`app/proguard-rules.pro`](app/proguard-rules.pro)) ve Play Console çökme analizi için `mapping.txt` desteği.
- **Yerel Gizlilik Garantisi:** Sesli notlar (`.m4a`), profil fotoğrafı ve CSV dışa aktarımları yalnızca cihaz içi korumalı alanda tutulur; reklam veya izleme SDK'sı içermez.
- **Gizlilik Politikası & KVKK Aydınlatma Metni:** [privacy-policy.html](https://ferhat-kerelti.github.io/KovanTakipUygulamasi/privacy-policy.html) &nbsp;|&nbsp; [Hesap Silme Yönergesi](https://ferhat-kerelti.github.io/KovanTakipUygulamasi/privacy-policy.html#hesap-silme)

---

## 6. Kurulum ve Derleme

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
2. *(İsteğe bağlı — Bulut Yedekleme)* Firebase projenizden aldığınız `google-services.json` dosyasını `app/` dizinine yerleştirin ve [`firestore.rules`](firestore.rules) kurallarını yayınlayın (ayrıntılar: [`docs/FIREBASE_KURULUM.md`](docs/FIREBASE_KURULUM.md)).
   - *Not:* `google-services.json` olmadan da proje sıfır hatayla derlenir ve tam çevrimdışı (Misafir/Yerel) modda çalışır.
3. Debug veya R8 korumalı Release derlemesi alın:
   ```bash
   ./gradlew assembleDebug
   ./gradlew assembleRelease
   ```
4. Google Play için imzalı **AAB** ve cihaz demosu için imzalı **APK** üretimi için Android Studio'da `Build > Generate Signed App Bundle / APK` menüsünü kullanın. *(Keystore dosyaları `.gitignore` ile sürüm kontrolü dışında tutulur.)*

---

## 7. Sürüm Geçmişi ve Dokümantasyon

- **`v1.6` (`versionCode = 8`, Üretim Hazır):** Uygulama içi kalıcı Hesap Silme (Firebase Auth + Firestore + Room + yerel dosyalar/alarmlar), `allowBackup="false"`, `usesCleartextTraffic="false"`, tuzlu `PBKDF2WithHmacSHA256`, R8/ProGuard kod koruma ve KVKK uyumlu gizlilik politikası.
- **`v1.5` (`versionCode = 7`, Room `v6`):** Kovan GPS Konumu & OpenStreetMap Arılık Haritası (GPS'siz **Haritadan Elle Pinle**), internetsiz `AlarmManager` hatırlatmaları (`Test 10 sn`), 81 il destekli Saha Hava & Bölgesel Sezon Rehberi, çevrimdışı CSV/Excel raporlama ve gelişmiş `onResume` / manuel Play güncelleme kontrolü.
- **`v1.2 – v1.4` (`versionCode = 3–5`):** Sekmeli Giriş/Kayıt + Şifremi Unuttum, arama ve Uyarı Olan filtresi, sürükle-bırak sıralama, Kraliçe Arı terminolojisi, hastalık türü, sınırsız 10'ar çerçeve, Açık/Koyu Tema, Play In-App Flexible Update ve ayrıştırılmış Kovan/Bakım formları.
- **`v1.0 – v1.1` (`versionCode = 1–2`):** Offline-First Room mimarisi, Eldiven Modu bakım, sesli not, Firebase Auth/Firestore `Mutex` eşitleme ve Google Play Dahili / Kapalı Test yayınları.

**Ek Belgeler:** [`docs/FIREBASE_KURULUM.md`](docs/FIREBASE_KURULUM.md) &nbsp;|&nbsp; [`docs/AI_GUNLUGU_VE_HATALAR.md`](docs/AI_GUNLUGU_VE_HATALAR.md) &nbsp;|&nbsp; [`docs/privacy-policy.html`](docs/privacy-policy.html)
