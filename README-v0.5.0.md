# suaraKita v0.5.0 — Fondasi model ArboTTS

## Perubahan
- Model Omar dan Nina memiliki slot pemasangan terpisah.
- Konfigurasi fonem Indonesia (`.onnx.json`) yang cocok dibundel sebagai asset aplikasi.
- Model disalin ke penyimpanan privat aplikasi, lalu divalidasi dengan ONNX Runtime.
- Validasi memeriksa metadata konfigurasi serta nama input/output yang dibutuhkan oleh ArboTTS v2.
- Impor WAV dan rekaman pribadi dari v0.4.2 dipertahankan.

## Cara uji
1. Gabungkan isi ZIP ke root repository.
2. Jalankan GitHub Actions dan instal APK v0.5.0.
3. Buka `Suara bawaan ArboTTS`.
4. Pasang `arbotts_v2_omar_fp32.onnx` pada slot Omar.
5. Pasang `arbotts_v2_nina_fp32.onnx` pada slot Nina.
6. Pastikan keduanya menunjukkan status berhasil dipasang dan divalidasi.

## Batas tahap ini
Ini adalah fondasi pemasangan model, bukan sintesis suara. Frontend fonem Indonesia offline belum ditanamkan, sehingga tombol pembuatan audio Omar/Nina belum diaktifkan. Profil rekaman/WAV juga belum menjadi suara cloning sampai engine cloning Android offline selesai diintegrasikan.

Model ONNX tidak dibundel ke APK; pengguna memasangnya dari file lokal agar ukuran APK tidak membengkak sekitar 120 MB.
