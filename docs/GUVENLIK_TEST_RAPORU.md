# Kovan Takip (`v1.6` / `versionCode 8`) — Güvenlik Sertleştirme ve Doğrulama Raporu

**Öğrenci:** Ferhat Kerelti (231903025) &nbsp;|&nbsp; **Paket:** `com.ferhat.kovantakip` &nbsp;|&nbsp; **Tarih:** 26 Aralık 2026 &nbsp;|&nbsp; **Veritabanı:** SQLCipher Room `v7`

Bu belge, öğretim üyesinin güvenlik değerlendirmesinde belirttiği **3 kritik güvenlik başlığının** uygulama içinde nasıl uygulandığını ve **gerçek Android emülatör, JUnit birim testleri ve canlı Cloud Firestore testleriyle** nasıl doğrulandığını özetler.

---

## 1. Kovan GPS Konum Bilgilerinin Korunması

### 1.1 Cihazda Çift Katmanlı Konum Şifreleme
Kovanların fiziksel güvenliğini (kovan hırsızlığı riskini) korumak amacıyla GPS koordinatları cihazda **iki bağımsız kriptografik katman** altında tutulur:
1. **Tam Veritabanı Şifreleme (Katman 1):** Tüm yerel SQLite veritabanı (`kovan_takip.db` ve `-wal`) **SQLCipher AES-256** ile şifrelenir.
2. **Alan Bazlı GPS Koordinat Şifreleme (Katman 2 — [`CoordinateCrypto.kt`](../app/src/main/java/com/ferhat/kovantakip/data/local/CoordinateCrypto.kt)):** `KovanEntity` içindeki `enlem_sifreli` ve `boylam_sifreli` alanları (`EncryptedCoord` + `GeoCryptoConverters`), Android Keystore'da saklanan ayrı bir **AES-256-GCM** anahtarıyla (`alias = kovan_takip_geo_key`) her kayıt için benzersiz 12-bayt rastgele IV kullanılarak `enc:v1:<iv_hex>:<ciphertext_tag_hex>` biçiminde şifrelenir.
   - `MIGRATION_6_7` ile eski sürümden (`Room v6`) gelen düz metin `enlem` / `boylam` verileri veri kaybı olmadan şifrelenir ve eski düz metin sütunları şemadan kaldırılır (`ALTER TABLE kovanlar DROP COLUMN ...`).
   - İsteğe bağlı Open-Meteo hava sorgularında dahi tam koordinat yerine `%.2f` (~1.1 km) yuvarlanmış yaklaşık konum kullanılır ([`WeatherSeasonHelper.kt`](../app/src/main/java/com/ferhat/kovantakip/data/remote/WeatherSeasonHelper.kt)).

### 1.2 Yetkili ve Konum Gizliliği Korumalı CSV Dışa Aktarım
([`CsvExportHelper.kt`](../app/src/main/java/com/ferhat/kovantakip/data/local/CsvExportHelper.kt), [`ProfileActivity.kt`](../app/src/main/java/com/ferhat/kovantakip/ui/ProfileActivity.kt), [`KovanViewModel.kt`](../app/src/main/java/com/ferhat/kovantakip/viewmodel/KovanViewModel.kt))

- **Yalnızca Yetkili Kullanıcılar:** Misafir Modunda CSV dışa aktarma hem UI hem de `KovanViewModel` iş mantığı katmanında engellenir (`SecurityException` + *"Yetkili Hesap Gerekli"* uyarısı).
- **Dışa Aktarma Öncesi Kimlik Doğrulama:** Oturum açmış kullanıcıdan her dışa aktarma öncesinde **`BiometricPrompt`** (parmak izi / yüz / cihaz ekran kilidi) veya cihaz kilidi yoksa 120.000 turlu tuzlu **`PBKDF2WithHmacSHA256`** ile çevrimdışı hesap şifresi doğrulaması istenir.
- **3 Kademeli Konum Gizliliği ve Paylaşım Kontrolü (`CsvLocationPrivacyMode`):**

| Mod | CSV Konum İçeriği | 3. Parti Paylaşım (`ACTION_SEND`) | Cihaza Kaydet (SAF) |
| :--- | :--- | :---: | :---: |
| **Konumu Gizle** *(Varsayılan)* | Koordinat sütunu yok; yalnızca `Kayıtlı (Gizlendi)` | Açık | Açık |
| **Yaklaşık Konum (~1.1 km)** | 2 ondalığa yuvarlanmış koordinat (`39.93, 32.87`) + en yakın İl/Bölge | Açık | Açık |
| **Tam GPS (Kişisel Yedek)** | Tam 6 ondalıklı GPS koordinatı | **KAPALI (Engelli)** | Açık (Kaydetme sonrası önbellek silinir) |

- Ayrıca Excel formül enjeksiyonuna (`=`, `+`, `-`, `@`, `\t`, `\r`) karşı tüm hücreler temizlenir ve geçici önbellek dosyaları kaydetme veya çıkış anında silinir.

---

## 2. Room Veritabanı Şifrelemesi ve Android Keystore Anahtar Yönetimi

- **Kütüphane & Standart:** `net.zetetic:sqlcipher-android:4.6.1` (16 KB sayfa boyutu destekli) + `SupportOpenHelperFactory`.
- **Anahtar Koruması ([`DatabaseKeyManager.kt`](../app/src/main/java/com/ferhat/kovantakip/data/local/DatabaseKeyManager.kt)):**
  - İlk kurulumda `SecureRandom` ile 256-bit (64 hex karakter) kriptografik veritabanı parolası üretilir.
  - Bu parola **`AndroidKeyStore`** içinde oluşturulan donanım destekli **AES-256-GCM** ana anahtarıyla (`alias = kovan_takip_db_master_key`) sarılarak (`iv:ciphertext`) yalnızca özel `kovan_takip_keystore_vault.xml` alanında tutulur; düz metin anahtar asla diske yazılmaz.
- **Kesintisiz Yükseltme Göçü (`v1.5 → v1.6`):** Eski sürümden yükselten mevcut kullanıcıların düz metin `kovan_takip.db` dosyası ilk açılışta `SQLite format 3\0` başlığıyla tespit edilir; parametreli `ATTACH DATABASE ? AS encrypted KEY ?;` + `SELECT sqlcipher_export('encrypted');` + `PRAGMA encrypted.user_version` ile sıfır veri kaybıyla SQLCipher formatına geçirilir.

### Gerçek Android Emülatör (`Pixel_9_Pro`, API 36) Doğrulama Kanıtı

| Kontrol | Yükseltme Öncesi (`v1.5`, Düz SQLite) | Yükseltme Sonrası (`v1.6`, SQLCipher + Keystore) |
| :--- | :--- | :--- |
| **İlk 16 Bayt (Hex)** | `53 51 4c 69 74 65 20 66 6f 72 6d 61 74 20 33 00` (`SQLite format 3`) | `9f a9 7f 00 3a 35 55 d0 8c 55 89 d6 e9 bf e3 e3` (Şifreli rastgele baytlar) |
| **`strings kovan_takip.db` Düz Metin Eşleşmesi** | Tablo şemaları (`CREATE TABLE kovanlar...`), kayıtlar okunabilir | **`0` eşleşme (`PLAINTEXT_MATCHES=[]`)** |
| **`strings kovan_takip.db-wal` Düz Metin Eşleşmesi** | Kayıtlar düz metin | **`0` eşleşme (`WAL_PLAINTEXT_MATCHES=[]`)** |
| **`kovan_takip_keystore_vault.xml`** | Yok | Yalnızca AES-GCM zarfı (`<iv_b64>:<ciphertext_b64>`) |
| **Mevcut `Kovan #1` (GPS Konumlu) Göçü** | 1 kovan (20.12.2026) | **Sıfır çökme, 1/1 kovan ve GPS konumu eksiksiz korundu** |

---

## 3. Birim Test Sonuçları (`SecurityHardeningTest` — 6/6 BAŞARILI)

Komut: `.\gradlew.bat testDebugUnitTest assembleRelease` (**`BUILD SUCCESSFUL`**, R8 + `lintVitalRelease` geçti)

| Test Adı | Doğrulanan Güvenlik Özelliği | Sonuç |
| :--- | :--- | :---: |
| `coordinateCrypto_encryptsWithUniqueIvAndDecryptsAccurately` | AES-256-GCM şifreleme, düz koordinat gizliliği, her çağrıda benzersiz IV ve hatasız çözme | **PASS** |
| `coordinateCrypto_rejectsTamperedCiphertext` | Şifreli metinde tek karakter değişikliğinde GCM bütünlük doğrulamasının veriyi reddetmesi | **PASS** |
| `csvHiddenMode_omitsAllGpsCoordinatesAndAllowsShare` | Varsayılan gizli modda hiçbir GPS koordinatının CSV'de bulunmaması | **PASS** |
| `csvApproximateMode_roundsToApproxOneKmAndHidesExactGps` | Yaklaşık modda 2 ondalığa (~1.1 km) yuvarlama ve tam koordinatın gizlenmesi | **PASS** |
| `csvExactMode_blocksExternalSharing` | Tam GPS kişisel yedek modunda `allowExternalShare == false` paylaşım kilidi | **PASS** |
| `csvCell_preventsFormulaInjection` | Excel formül enjeksiyonu (`=`, `+`, `@`) koruması | **PASS** |

---

## 4. Cloud Firestore Güvenlik Kuralları Canlı Test Sonuçları (12/12 BAŞARILI)

**Test Edilen Canlı Proje:** `kovantakipuygulamasi-699fc` &nbsp;|&nbsp; **Kurallar:** [`firestore.rules`](../firestore.rules) (*Owner-Only + Şema Doğrulama + Deny-by-Default*)
**Otomatik Test Betikleri:** [`security-tests/test_firestore_rules.ps1`](../security-tests/test_firestore_rules.ps1) & [`security-tests/test_firestore_rules.py`](../security-tests/test_firestore_rules.py)

İki geçici izole Firebase Auth test hesabı (`Kullanıcı A` ve `Kullanıcı B`) ve oturumsuz isteklerle **canlı Cloud Firestore sunucusuna** karşı koşulan 12 testin tamamı başarılı olmuş, test sonunda geçici hesaplar ve belgeler otomatik olarak temizlenmiştir:

| Kod | Test Senaryosu | Beklenen HTTP | Gerçek HTTP | Durum |
| :---: | :--- | :---: | :---: | :---: |
| **T01** | Oturum açmamış kullanıcı → Kovan okuma (`READ`) | `403` | `403` | **PASS** |
| **T02** | Oturum açmamış kullanıcı → Kovan yazma (`WRITE`) | `403` | `403` | **PASS** |
| **T03** | Sahip (`Kullanıcı A`) → Kendi kovanını oluşturma (`CREATE`) | `200` | `200` | **PASS** |
| **T04** | Sahip (`Kullanıcı A`) → Kendi kovanını okuma (`READ`) | `200` | `200` | **PASS** |
| **T05** | Sahip (`Kullanıcı A`) → Kendi bakım kaydını oluşturma (`CREATE`) | `200` | `200` | **PASS** |
| **T06** | `Kullanıcı B` → `Kullanıcı A`'nın kovanını okuma (`Cross-User READ`) | `403` | `403` | **PASS** |
| **T07** | `Kullanıcı B` → `Kullanıcı A`'nın kovanını değiştirme (`Cross-User UPDATE`) | `403` | `403` | **PASS** |
| **T08** | `Kullanıcı B` → `Kullanıcı A`'nın kovanını silme (`Cross-User DELETE`) | `403` | `403` | **PASS** |
| **T09** | `Kullanıcı B` → `Kullanıcı A`'nın bakım kaydını okuma/yazma/silme | `403` | `403` (3/3) | **PASS** |
| **T10** | Şema doğrulaması — negatif çerçeve sayısı (`cerceve_sayisi = -5`) reddi | `403` | `403` | **PASS** |
| **T11** | **Deny-by-Default** — tanımsız koleksiyona (`/tanimsiz_koleksiyon/...`) okuma/yazma reddi | `403` | `403` (2/2) | **PASS** |
| **T12** | Sahip (`Kullanıcı A`) → Kendi kayıtlarını silme (`DELETE` & temizlik) | `200` | `200` | **PASS** |
