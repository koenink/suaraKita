# suaraKita v0.2.0

Aplikasi Personal TTS Android, dirancang untuk penggunaan tablet dan pemrosesan lokal.

## Yang berubah dari v0.1.0

- Mempertahankan Android `TextToSpeech` sebagai engine yang masih bisa digunakan.
- Menambahkan pemilihan voice Bahasa Indonesia yang terdeteksi pada engine Android. Label offline/online mengikuti metadata voice dari Android.
- Menambahkan pengaturan kecepatan dan pitch.
- Menambahkan ONNX Runtime Android (`com.microsoft.onnxruntime:onnxruntime-android:1.32.0`).
- Menambahkan impor file ONNX lokal dan pemeriksaan apakah runtime Android dapat membuka model, termasuk nama input dan output.
- Menyediakan workflow GitHub Actions untuk menghasilkan APK debug.

## Status penting: ArboTTS belum menghasilkan suara di versi ini

Bagian Lab ArboTTS pada versi ini baru melakukan **uji pembukaan model ONNX**. Ini belum merupakan integrasi TTS lengkap. Untuk menghasilkan suara ArboTTS masih dibutuhkan:

1. Model Omar dan Nina beserta file konfigurasi tier yang cocok.
2. Port frontend ArboTTS: normalisasi teks Indonesia, G2P/phonemizer, pemetaan fonem ke ID sesuai JSON konfigurasi model, BOS/EOS/PAD, dan chunking.
3. Adapter inferensi yang mengirim tensor input, panjang input, dan skala ke ONNX Runtime, lalu mengubah output menjadi audio PCM 22.05 kHz.
4. Pengujian kualitas, stabilitas, konsumsi RAM, dan kecepatan pada perangkat Android target.

Jangan menganggap file `arbo_paradee_8m.onnx` sebagai pengganti Omar/Nina. ZIP ArboTTS 2.7.2 yang diteliti memuat model Paradee tersebut dan file konfigurasi Omar/Nina, tetapi tidak memuat bobot ONNX Omar/Nina. Downloader ArboTTS mengarahkan tier Nina ke release `v2.6.0` dan tier Omar ke `v2.7.0`.

## Privasi dan offline

- Aplikasi tidak meminta permission INTERNET.
- File ONNX yang diimpor disalin ke direktori privat aplikasi: `files/models/`.
- Android TTS dapat memakai voice online jika pengguna memilih voice yang ditandai online. Pilih voice berlabel `offline` untuk menghindari ketergantungan jaringan pada engine sistem.
- Pemeriksaan ONNX berlangsung di perangkat.

## Build APK melalui GitHub Actions

1. Ekstrak ZIP ini.
2. Unggah **isi folder** `suaraKita-v0.2.0` ke root repo `koenink/suaraKita`, bukan folder pembungkusnya.
3. Commit ke branch `main` atau buka tab **Actions** lalu jalankan workflow **Build Android APK**.
4. Setelah workflow berhasil, unduh artifact `suaraKita-v0.2.0-debug-apk`.
5. Ekstrak artifact dan instal APK di POCO Pad M1.

Build membutuhkan koneksi internet di GitHub Actions untuk mengambil dependensi Gradle, termasuk ONNX Runtime Android. Setelah APK terpasang, fitur aplikasi yang tersedia tidak membutuhkan koneksi internet; ketersediaan voice Android tetap mengikuti paket suara di perangkat.

## Versi teknis

- Android Gradle Plugin 8.9.2
- Gradle 8.11.1
- Kotlin 2.0.21
- JDK 17
- compileSdk / targetSdk 35
- minSdk 26
- ONNX Runtime Android 1.32.0

## Sumber penelitian ArboTTS

Implementasi ArboTTS belum disalin ke aplikasi ini. ZIP sumber ArboTTS yang digunakan sebagai bahan pemeriksaan adalah versi 2.7.2. Dokumentasi dan source upstream: <https://github.com/ARBO-TEAM/arboTTS>. Periksa lisensi upstream dan ketentuan distribusi bobot model sebelum memasukkan source atau model ArboTTS ke dalam APK.
