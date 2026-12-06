# Firebase (Auth + Cloud Firestore) Kurulum Rehberi

Bu proje **Offline-First (Önce Çevrimdışı)** mimariyle çalışır:
- Ana veri deposu cihazdaki yerel **Room (SQLite — `kovan_takip.db`)** veritabanıdır.
- İnternet bağlantısı bulunduğunda kayıtlı kullanıcıların verileri **Firebase Auth** kimliğiyle **Cloud Firestore** bulutuna yedeklenir.
- **Misafir / Offline Modu** (`local_guest`) kullanan arıcıların verileri buluta hiç gönderilmez.

## 1. Firebase Projesi Oluşturma
1. [Firebase Console](https://console.firebase.google.com/) adresine girip yeni bir proje oluşturun (örn. `KovanTakipUygulamasi`).
2. Proje ana ekranında **Android** simgesine tıklayın.
3. **Android package name** alanına tam olarak şunu yazın:
   ```text
   com.ferhat.kovantakip
   ```
4. **Register app** butonuna basıp indirilen **`google-services.json`** dosyasını proje içindeki şu konuma kopyalayın:
   ```text
   app/google-services.json
   ```
   > **Güvenlik Notu:** `google-services.json` dosyası `.gitignore` içinde tanımlıdır; böylece proje anahtarları herkese açık GitHub deposuna sızmaz.

## 2. Firebase Authentication (E-posta / Şifre) Açma
1. Sol menüden **Build → Authentication → Get started** tıklayın.
2. **Sign-in method** sekmesinde **Email/Password** seçeneğini etkinleştirip kaydedin.

## 3. Cloud Firestore Veritabanı ve Güvenlik Kuralları
1. Sol menüden **Build → Firestore Database → Create database** tıklayın (ör. `eur3` veya `europe-west3` bölgesi, **Production mode**).
2. Veritabanı açılınca üstteki **Rules** sekmesine geçin.
3. Bu depodaki `firestore.rules` dosyasının içeriğini kopyalayıp yapıştırın ve **Publish** butonuna basın.

## 4. Veri Hiyerarşisi
- `/users/{userId}` — Kullanıcı profili ve son senkronizasyon zamanı
- `/users/{userId}/kovanlar/{kovanId}` — Arıcıya ait kovan belgeleri
- `/users/{userId}/kovanlar/{kovanId}/bakim_kayitlari/{kayitId}` — Kovan bakım geçmişi kayıtları

`app/google-services.json` dosyası eklendikten sonra Android Studio'da **Sync Project with Gradle Files** → **Run** yapıldığında Firebase Auth ve Firestore senkronizasyonu otomatik olarak aktif olur.
