# Mulai di tablet

## 1. Unggah ke GitHub

- Ekstrak ZIP.
- Pilih semua isi folder hasil ekstrak.
- Unggah ke root repository `koenink/suaraKita` menggunakan uploader yang biasa dipakai.
- Pastikan struktur teratas langsung berisi `app/`, `.github/`, `build.gradle.kts`, `settings.gradle.kts`, dan file lainnya.
- Commit dengan pesan: `suaraKita v0.2.0 - ONNX model inspection`.

## 2. Bangun APK

- Buka repository GitHub → Actions.
- Jalankan workflow **Build Android APK**, atau tunggu workflow otomatis setelah commit.
- Jika sukses, unduh artifact `suaraKita-v0.2.0-debug-apk`.
- Ekstrak artifact lalu instal APK.

## 3. Uji aplikasi

1. Coba Putar dan Hentikan menggunakan engine Android.
2. Buka pilihan suara Indonesia; daftar bergantung pada voice yang terpasang.
3. Coba kecepatan dan pitch.
4. Pada Lab ArboTTS, impor file ONNX yang tersedia. Aplikasi akan menguji apakah ONNX Runtime Android dapat membuka model dan membaca nama input/output.

**Penting:** impor model pada tahap ini belum mengaktifkan sintesis ArboTTS. Jangan menghapus versi APK sebelumnya sampai APK baru berhasil dipasang dan diuji.
