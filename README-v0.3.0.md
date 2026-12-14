# suaraKita v0.3.0

## Perubahan
- Menambahkan menu **Suara Pribadi**.
- Meminta izin mikrofon saat pengguna mulai merekam.
- Merekam audio dari mikrofon ke format M4A/AAC.
- Menyimpan rekaman di penyimpanan internal aplikasi (`filesDir/personal_voices`), tanpa mengunggah ke server.
- Menampilkan daftar profil, memutar ulang, menghentikan pemutaran, dan menghapus rekaman.
- Memperbarui versi Android menjadi 0.3.0 (versionCode 3).

## Batasan yang perlu diketahui
Fitur ini adalah perekam dan pengelola sampel suara. Rekaman belum dapat dipilih sebagai suara TTS dan belum melakukan voice cloning. Integrasi neural voice cloning offline akan menjadi tahap terpisah setelah jalur model dan dependensinya dapat dijalankan di Android.

## Cara memasang perubahan
1. Ekstrak ZIP ini ke direktori kerja proyek suaraKita, pertahankan struktur folder.
2. Unggah/commit file yang ada melalui `gitUploader.html` seperti proses versi sebelumnya.
3. Jalankan GitHub Actions untuk membangun APK.
4. Pasang APK 0.3.0 dan izinkan akses mikrofon ketika diminta.

## Uji manual yang disarankan
1. Buka Suara Pribadi, beri nama profil, lalu tekan Mulai Rekam.
2. Izinkan mikrofon.
3. Ucapkan beberapa kalimat selama 5–10 detik, lalu tekan Selesai & Simpan.
4. Pastikan profil muncul, tekan Dengarkan, lalu Hapus.
5. Tutup dan buka aplikasi lagi untuk memastikan profil yang belum dihapus tetap ada.
