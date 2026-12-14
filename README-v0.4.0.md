# suaraKita v0.4.0 — Personal Voice Engine (Sample Preparation)

## Isi pembaruan

- Mempertahankan perekaman profil suara pribadi dari v0.3.0.
- Menyimpan rekaman asli M4A/AAC secara lokal di direktori privat aplikasi.
- Menambahkan persiapan sampel offline: decode M4A/AAC, downmix ke mono, resampling ke 22.05 kHz, lalu ekspor WAV PCM 16-bit.
- Menampilkan durasi, ukuran WAV, peak, RMS, dan panduan kualitas dasar.
- Menghapus WAV turunan saat profil suara asli dihapus.
- Versi aplikasi dinaikkan menjadi `0.4.0` (`versionCode 4`).

## Yang belum diaktifkan

v0.4.0 **belum melakukan voice cloning** dan belum mengubah rekaman menjadi suara TTS. WAV yang dibuat adalah format sampel referensi standar untuk evaluasi/integrasi engine berikutnya.

Riset arsip ArboTTS 2.7.1 menunjukkan bahwa `StudioClone` memanggil KittenTTS 2 melalui Python/PyTorch dan dapat memuat komponen tambahan ToneColorConverter. Kode tersebut bukan implementasi Android/ONNX siap pakai. Karena itu, aplikasi tidak menampilkan tombol “gunakan suara saya untuk TTS” yang seolah-olah sudah bekerja. Integrasi cloning harus menunggu engine yang benar-benar kompatibel dengan Android offline dan diuji pada perangkat sasaran.

## Cara menerapkan

1. Buka repository `suaraKita`.
2. Unggah ZIP ini melalui `gitUploader.html` dengan opsi ekstrak/merge ke root repository, bukan membuat folder ZIP tambahan.
3. Pastikan file berikut tertimpa/ditambahkan:
   - `app/build.gradle.kts`
   - `app/src/main/java/id/suarakita/personaltts/MainActivity.kt`
   - `app/src/main/java/id/suarakita/personaltts/VoiceSamplePreparer.kt`
   - `README-v0.4.0.md`
4. Commit perubahan, lalu jalankan GitHub Actions Android Build.
5. Instal APK hasil build dan uji rekam → dengarkan → siapkan sampel WAV.

## Uji yang perlu dilakukan di tablet

- Berikan izin mikrofon dan rekam sampel bersuara jelas.
- Siapkan sampel WAV; pastikan file ditampilkan sebagai mono PCM 16-bit 22.05 kHz.
- Dengarkan file M4A asli untuk memastikan rekaman tidak rusak.
- Jika proses gagal pada codec tertentu, simpan pesan error untuk perbaikan kompatibilitas.

## Privasi

Semua proses pada versi ini berjalan di perangkat. Tidak ada unggahan audio ke server atau layanan cloud. Gunakan hanya rekaman suara sendiri atau suara yang penggunaannya telah mendapat izin.
