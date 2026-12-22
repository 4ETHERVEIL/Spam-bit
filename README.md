# TG Sender — Spam Bot Telegram & Chat (Android)

Aplikasi Android native (**Kotlin + Jetpack Compose**) untuk mengirim pesan teks dan gambar berulang (spam/broadcast) lewat Bot Telegram **atau lewat API feedback upload** (gambar base64 + caption HTML), dilengkapi layar chat untuk menerima balasan. APK di-build otomatis lewat **GitHub Actions** — tidak perlu Android Studio.

## Fitur

- **Pengaturan bot**: simpan Bot Token & Chat ID secara lokal di perangkat.
- **Tes koneksi token** (`getMe`) dan **Deteksi Chat ID** otomatis dari pesan terakhir yang masuk ke bot (`getUpdates`).
- **Kirim teks**, **kirim gambar** (hingga 10 gambar sekaligus, `sendPhoto` multipart), atau **gambar + caption**.
- **Mode spam / kirim berulang**: jumlah putaran 1–999, jeda antar-putaran (minimal 1 detik, bisa desimal), tombol Stop, progress bar, dan log realtime berwarna.
- **Spam via API (tab API)**: kirim gambar (otomatis dikonversi ke JPEG) + caption HTML berulang ke endpoint feedback upload. Format body mengikuti file referensi `07_valkyrie_feedback_upload_clean.lua`:
  - Mode **AutoFeedback**: `base64_image`, `caption`, `bot_token=<UploadKey>`.
  - Mode **MXP Feedback**: `base64_image`, `caption`, `vip_key`, `hwid`, `brand`, `brand_token=<UploadKey>`.
  - Endpoint default `https://mandau-xp.click/api/feedback.php`; URL endpoint, Upload Key, mode, brand, VIP key, dan HWID bisa diubah di tab **Pengaturan**. Respons dianggap sukses bila JSON memuat `"status": true`; pesan error worker (mis. `Invalid upload key`, `chat not found`, `bot is not a member`) ditampilkan di log.
- **Anti rate-limit**: bila Telegram/API membalas `429 Too Many Requests`, aplikasi otomatis menunggu sesuai `retry_after` lalu mencoba lagi.
- **Konversi gambar otomatis**: gambar besar (> 9 MB) atau format selain JPG/PNG/WebP (mis. HEIC) dikonversi ke JPEG agar diterima Telegram; mode API selalu mengirim JPEG.
- **Layar Chat**: gelembung pesan keluar & masuk, penerimaan balasan via long polling `getUpdates` (bisa dinyalakan/dimatikan), riwayat 200 pesan terakhir tersimpan lokal.
- **Tema terang/gelap** mengikuti sistem.

## Peringatan penting

> Gunakan aplikasi ini **hanya untuk chat milikmu sendiri atau penerima yang memberi izin**.
> Spam/pengiriman massal tanpa izin melanggar Ketentuan Layanan Telegram dan dapat menyebabkan bot dibatasi (`429`) atau diblokir. Aplikasi ini membatasi jeda minimal 1 detik antar-putaran dan menghormati `retry_after` dari Telegram.

## Struktur proyek

```
tg-sender/
├── .github/workflows/build-apk.yml   # CI: build APK otomatis di GitHub Actions
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/tgsender/app/
│       │   ├── MainActivity.kt       # Navigation + lifecycle polling
│       │   ├── MainViewModel.kt      # Logika kirim, spam loop, API, chat, polling
│       │   ├── TelegramApi.kt        # Klien Telegram Bot API (OkHttp)
│       │   ├── FeedbackApi.kt        # Klien API feedback upload (base64_image + caption)
│       │   ├── ImageUtils.kt         # Kompresi/konversi gambar (termasuk JPEG untuk API)
│       │   ├── Models.kt             # Model data & format waktu
│       │   └── ui/                   # Theme, SendScreen, ApiScreen, ChatScreen, SettingsScreen
│       └── res/                      # Tema XML, ikon adaptif, string
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
├── gradlew / gradlew.bat / gradle/wrapper/
└── README.md
```

## Build APK di GitHub (tanpa Android Studio)

1. Buat repository baru di GitHub (public atau private).
2. Upload **seluruh isi folder `tg-sender`** ke root repository, termasuk folder tersembunyi `.github`. Lewat terminal:

   ```bash
   cd tg-sender
   git init
   git add .
   git commit -m "Initial commit"
   git branch -M main
   git remote add origin https://github.com/USERNAME/NAMA_REPO.git
   git push -u origin main
   ```

3. Workflow **Build APK** otomatis berjalan setiap push ke `main`/`master`.
   Buka tab **Actions** → pilih run terbaru → unduh artifact **`tg-sender-apk`** (zip berisi `tg-sender-debug.apk` dan `tg-sender-release.apk`).
4. **Cara paling mudah dari HP** — buat tag agar APK otomatis dilampirkan ke halaman **Releases**:

   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```

   Workflow akan build lalu membuat GitHub Release berisi kedua APK.
5. Bisa juga menjalankan manual: tab **Actions** → **Build APK** → **Run workflow**.

> Jika mengunggah lewat web GitHub dan folder `.github` tidak ikut terunggah: buat file baru lewat **Add file → Create new file**, isi path `.github/workflows/build-apk.yml`, lalu salin isi file workflow dari repo ini.

**Catatan signing:** APK `release` di-build dengan debug keystore milik runner CI supaya langsung bisa di-install. Untuk publikasi ke Play Store, tambahkan keystore rilis sendiri (mis. lewat GitHub Secrets).

## Cara pakai aplikasi

1. Di Telegram, chat **@BotFather** → kirim `/newbot` → ikuti langkahnya → salin **token** (format `123456789:AAH...`).
2. Kirim `/start` ke bot kamu. Untuk grup/channel: tambahkan bot ke grup/channel tersebut (jadikan admin bila perlu).
3. Buka tab **Pengaturan**:
   - Tempel **Bot Token**.
   - Tekan **Tes Koneksi Token** → harus muncul nama bot.
   - Tekan **Deteksi Chat ID dari Pesan Terakhir** (setelah ada pesan masuk ke bot), lalu tekan **Pakai** pada chat yang diinginkan — atau isi **Chat ID** manual.
     - Chat pribadi: angka positif, mis. `123456789`.
     - Grup/supergrup: diawali `-100...`, mis. `-1001234567890`.
     - Channel/grup publik: bisa `@username`.
4. Buka tab **Kirim**:
   - Tulis **Pesan**.
   - (Opsional) tekan **Pilih** untuk memilih hingga 10 gambar. Jika ada gambar, pesan menjadi *caption* (maks 1024 karakter) dan setiap gambar dikirim berurutan tiap putaran; jika tanpa gambar, pesan dikirim sebagai teks (maks 4096 karakter).
   - Atur **Jumlah kirim** (1–999 putaran) dan **Jeda (detik)** (minimal 1).
   - Tekan **Kirim Sekarang**. Pantau progress & log; tekan **Stop Pengiriman** untuk membatalkan.
5. Buka tab **Chat**:
   - Aktifkan sakelar **Terima pesan** untuk menerima balasan via `getUpdates` (long polling). Polling otomatis berhenti saat aplikasi di background dan lanjut lagi saat dibuka.
   - Tulis pesan di kolom bawah untuk mengirim pesan tunggal. Pesan yang dikirim dari tab Kirim juga tampil di riwayat chat.
6. Buka tab **Pengaturan → Spam via API (feedback upload)**:
   - Isi **URL Endpoint API** (default dari file referensi: `https://mandau-xp.click/api/feedback.php`) dan **Upload Key / bot_token** (minimal 16 karakter; di file referensi berupa token hex 64 karakter).
   - Pilih mode **AutoFeedback** (field `bot_token`) atau **MXP Feedback** (field `brand_token`, `brand`, `vip_key`, `hwid`).
   - Buka tab **API**:
     - Tulis **Caption (HTML)**, mis. `<b>Judul</b>` atau `<blockquote>Isi</blockquote>` (maks 1024 karakter).
     - Tekan **Pilih** untuk memilih gambar (wajib minimal 1; otomatis dikonversi ke JPEG dan dikirim sebagai `base64_image`).
     - Atur **Jumlah kirim** & **Jeda (detik)**, lalu tekan **Kirim via API**. Setiap putaran mengirim satu request berisi satu gambar + caption; error dari server menghentikan batch dan tampil di log.

### Kenapa "Terima pesan" bisa error 409?

`getUpdates` tidak bisa dipakai bila bot memasang **webhook**. Nonaktifkan webhook terlebih dahulu (mis. lewat `deleteWebhook` di Bot API), lalu aktifkan lagi sakelarnya.

## Build lokal (opsional)

Prasyarat: JDK 17, Android SDK Platform 35, Build-Tools 35.0.0, dan `ANDROID_HOME`/`local.properties` mengarah ke SDK.

```bash
./gradlew assembleDebug      # APK debug
./gradlew assembleRelease    # APK release (ditandatangani debug key)
```

Hasil ada di `app/build/outputs/apk/debug/` dan `app/build/outputs/apk/release/`.

## Keamanan & privasi

- Token **tidak di-hardcode** di dalam kode; hanya disimpan di `SharedPreferences` privat aplikasi. Bot Token & Chat ID hanya dikirim ke `https://api.telegram.org`.
- **Upload Key** API juga tidak di-hardcode; disimpan lokal dan hanya dikirim ke URL endpoint API yang kamu isi sendiri (default `https://mandau-xp.click/api/feedback.php`).
- `android:allowBackup="false"` sehingga data token/key tidak ikut backup otomatis.
- Token, Chat ID, dan Upload Key tidak pernah dicetak ke log aplikasi.
- Jangan pernah meng-commit token/chat ID ke repository GitHub.
- Aplikasi hanya meminta izin `INTERNET`; pemilihan gambar memakai Android Photo Picker tanpa izin penyimpanan.

## Teknologi

- Kotlin 2.0.21, Jetpack Compose (BOM 2024.12.01, Material 3), AGP 8.7.3, Gradle 8.9, minSdk 26 / targetSdk 35.
- OkHttp 4.12.0 untuk jaringan, Coil 2.7.0 untuk pratinjau gambar, `org.json` bawaan Android untuk parsing JSON.

## Lisensi

Bebas digunakan dan dimodifikasi untuk keperluan pribadi. Penggunaan sepenuhnya menjadi tanggung jawab pengguna; hormati Ketentuan Layanan Telegram.
