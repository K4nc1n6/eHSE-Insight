# Panduan Build APK e-HSE INSIGHT V2

## Opsi A: Build Langsung dari Browser Tablet / HP (GitHub Actions — Gratis)

1. Ekstrak `eHSE_Insight_Android.zip` di tablet/HP Anda.
2. Buka [github.com](https://github.com) → login (atau daftar gratis).
3. Buat **Repository baru** (misal nama: `ehse-insight-apk`, pilih **Private** atau **Public**).
4. Klik **uploading an existing file**, lalu unggah **seluruh isi folder** `eHSE_Insight_Android` (pastikan folder tersembunyi `.github/workflows/build-apk.yml` ikut terunggah—atau buat manual file `.github/workflows/build-apk.yml` lewat menu **Add file → Create new file** di GitHub).
5. Sebelum menjalankan build, buka file `app/src/main/java/com/brantasabipraya/ehseinsight/MainActivity.kt` langsung di GitHub → klik ikon **Edit (pensil)** → ganti baris:
   ```kotlin
   private const val APP_URL = "https://script.google.com/macros/s/GANTI_DENGAN_ID_DEPLOYMENT_ANDA/exec"
   ```
   dengan URL Web App `/exec` Anda → klik **Commit changes**.
6. Buka tab **Actions** → pilih workflow **Build APK e-HSE INSIGHT** → klik **Run workflow** (jika belum berjalan otomatis) dan tunggu ±3–5 menit sampai centang hijau.
7. Ketuk hasil run tersebut → gulir ke bagian **Artifacts** → unduh **e-HSE-INSIGHT-APK**, ekstrak, lalu instal `app-debug.apk` di HP/tablet Anda.

## Opsi B: Build di Laptop (Android Studio)

1. Install **Android Studio** dari [developer.android.com/studio](https://developer.android.com/studio).
2. Ekstrak `eHSE_Insight_Android.zip` → buka di Android Studio → tunggu Gradle Sync.
3. Ganti `APP_URL` di `MainActivity.kt` dengan URL `/exec` Anda.
4. (Opsional) Ganti ikon lewat klik kanan `app/src/main/res` → **New → Image Asset**.
5. Klik **Build → Build Bundle(s) / APK(s) → Build APK(s)**.

## Catatan Penting
- Deployment Web App GAS harus disetel ke akses **Siapa saja**.
- Setiap kali `Code.gs` / `Index.html` / modul diperbarui di Apps Script, **tidak perlu build ulang APK**—cukup deploy **Versi baru** di GAS.
