# suaraKita — eSpeak NG + ArboTTS ONNX Dev 2

Patch ini menyatukan frontend fonem eSpeak NG dengan runner ONNX ArboTTS v2 Omar/Nina.

## Alur yang ditambahkan

1. `EspeakNgFrontend` mengekstrak data eSpeak NG yang sudah dibundel di APK ke penyimpanan privat aplikasi.
2. JNI memanggil eSpeak NG C API dengan voice `id` dan mode IPA.
3. Kotlin menerapkan koreksi leksikal Bahasa Indonesia Arbo (e-pepet/e-taling), normalisasi NFD, lalu memetakan setiap simbol menggunakan `phoneme_id_map` dari konfigurasi persona yang dipilih.
4. `ArboTtsEngine.synthesize()` meneruskan token ke `ArboOnnxSynthesizer` untuk menghasilkan WAV PCM16 mono.

Contoh pemanggilan dari coroutine/background thread:

```kotlin
val wav = withContext(Dispatchers.IO) {
    ArboTtsEngine.synthesize(
        context = applicationContext,
        persona = ArboModelManager.Persona.OMAR, // atau NINA
        text = "Selamat pagi. Ini uji suara Arbo.",
        destination = File(cacheDir, "arbo-preview.wav")
    )
}
```

Jalankan pada worker thread, bukan main/UI thread. Model ONNX persona terkait harus sudah dipasang melalui `ArboModelManager`.

## Perubahan build

- GitHub Actions mengambil eSpeak NG dari commit tetap `d16b1fcc1c24b4dfaed552605d64c4c5d393f64b`.
- CMake membangun library JNI untuk `arm64-v8a`.
- Data eSpeak NG dibangun saat CI dan dikemas sebagai `espeak-ng-data.zip` di assets APK. Pemakaian runtime tidak memerlukan internet.
- Build membutuhkan Android NDK `29.0.14206865` dan CMake `3.22.1`.

## Batasan dan status pengujian

- Ini adalah integrasi kode frontend + ONNX, belum berarti audio Omar/Nina sudah tervalidasi di perangkat.
- Arsip source suaraKita yang tersedia pada sesi ini tidak memuat seluruh root Gradle project, `settings.gradle`, wrapper, dan manifest. Karena itu patch ini belum dapat dibangun penuh di lingkungan ini.
- UI utama belum dialihkan dari Android System TTS ke Arbo. Integrasi UI dan uji dengar perangkat menjadi langkah berikutnya setelah build native berhasil.
- eSpeak NG menghasilkan IPA; koreksi e-pepet/e-taling diambil dari frontend ArboTTS v2.7.2. Token yang tidak ada di peta fonem akan menghasilkan error eksplisit, bukan diam-diam diabaikan.

## Lisensi

- eSpeak NG: GNU GPL-3.0. Source upstream dipin pada commit di atas; file `COPYING` upstream ikut dimasukkan ke paket data APK. Jika mendistribusikan APK yang menggabungkan eSpeak NG, tinjau kewajiban GPL-3.0, termasuk penyediaan corresponding source dan lisensi untuk penerima.
- ArboTTS frontend/model configuration: MIT, dengan teks lisensi disertakan di `app/src/main/assets/licenses/ArboTTS-MIT.txt`.
- Jangan menganggap kombinasi ini otomatis cocok untuk distribusi proprietary. Minta tinjauan lisensi sebelum produk komersial dirilis.

## Cara memasang patch

Gabungkan isi ZIP ke root repository suaraKita dengan mempertahankan struktur folder. Pastikan `app/build.gradle.kts` dan `.github/workflows/android-build.yml` diperbarui. GitHub Actions akan mengambil source eSpeak NG saat build; source upstream tidak perlu disalin manual ke repo.
