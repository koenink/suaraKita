# Catatan integrasi ArboTTS ke Android

## Yang diketahui dari source ArboTTS 2.7.2

- Tier yang didaftarkan downloader: `nina`, `nina-int8`, `omar`, `omar-int8`.
- Tier Nina diarahkan ke GitHub Release `v2.6.0`.
- Tier Omar diarahkan ke GitHub Release `v2.7.0`.
- Setiap tier memiliki pasangan file model `.onnx` dan konfigurasi `.onnx.json`.
- Konfigurasi tier menunjukkan sample rate 22,050 Hz, phoneme type `espeak`, dan `num_speakers: 1`.
- Source Python menyiapkan input phoneme IDs, input lengths, dan scales; implementasi Android perlu mereplikasi persis aturan preprocessing dan tensor yang digunakan source.
- ZIP 2.7.2 yang diperiksa tidak menyertakan bobot ONNX Omar/Nina. ZIP tersebut menyertakan `arbo_paradee_8m.onnx` sekitar 9 MB, yang merupakan aset berbeda.

## Strategi implementasi Android

1. Pertahankan source ArboTTS sebagai referensi perilaku, bukan menyalin kode secara otomatis.
2. Verifikasi pasangan model + konfigurasi Omar INT8 dan Nina INT8 dari release yang ditunjuk downloader.
3. Uji model di ONNX Runtime Android. Catat nama dan tipe input/output aktual.
4. Port normalisasi dan fonemizer ke Kotlin atau native library yang dapat dipaketkan offline.
5. Buat adapter inferensi berdasarkan signature model yang telah diverifikasi.
6. Uji satu model terlebih dahulu, lalu model kedua.
7. Setelah hasil audio lolos uji, baru jadikan ArboTTS engine utama. Android TTS tetap sebagai fallback.

## Hal yang belum boleh diasumsikan

- Bahwa seluruh persona ArboTTS tersedia offline.
- Bahwa model Paradee dapat menggantikan Omar/Nina.
- Bahwa file config saja cukup untuk melakukan inferensi.
- Bahwa berhasil membuka ONNX berarti input tensor dan hasil audionya sudah benar.
