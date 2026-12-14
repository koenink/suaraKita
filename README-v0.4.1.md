# suaraKita v0.4.1 — Long Text Queue & ONNX Diagnostics

## Perubahan
- Versi aplikasi dinaikkan ke `0.4.1` (`versionCode 5`).
- Teks panjang dipecah menjadi bagian sekitar 1.800 karakter, dengan pemisahan yang mengutamakan batas kalimat.
- Bagian pertama memakai `QUEUE_FLUSH`, bagian berikutnya `QUEUE_ADD`, sehingga engine Android membacakan teks secara berurutan.
- Pemeriksaan model menolak file yang bukan `.onnx`, mempertahankan nama file model, dan menampilkan rantai pesan error ONNX Runtime yang lebih berguna.
- Nama artifact GitHub Actions diperbaiki menjadi `suaraKita-v0.4.1-debug-apk`.

## Batasan yang masih ada
- Pembacaan teks panjang tetap bergantung pada kualitas dan kestabilan engine TTS Android yang terpasang. Pemecahan teks mengatasi batas panjang permintaan, bukan meningkatkan kualitas suara engine.
- Pemeriksaan ONNX hanya membuka graph. Ini belum menjalankan inferensi TTS. ArboTTS membutuhkan pipeline fonem Indonesia, konfigurasi, vocabulary, dan model yang cocok. Belum ada voice cloning di versi ini.
- Jangan menganggap model ONNX apa pun kompatibel hanya karena ekstensinya `.onnx`.

## Cara menerapkan
1. Ekstrak/merge ZIP ke root repository `suaraKita` menggunakan `gitUploader.html`.
2. Pastikan `app/build.gradle.kts`, `MainActivity.kt`, dan `.github/workflows/android-build.yml` tertimpa.
3. Commit, lalu jalankan GitHub Actions.
4. Instal APK artifact v0.4.1 dan uji teks panjang.

## Uji yang diminta
- Uji teks sekitar 500 kata terlebih dahulu, lalu 1.000 kata.
- Pastikan status menyebut jumlah bagian yang diantrekan dan audio selesai dibacakan.
- Coba impor file model `.onnx` utama. Jika gagal, salin teks pada bagian `Detail diagnostik` agar penyebabnya dapat ditelusuri.
