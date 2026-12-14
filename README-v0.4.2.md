# suaraKita v0.4.2

## Perubahan
- Impor file WAV sebagai sumber profil suara pribadi, selain rekaman mikrofon M4A.
- WAV PCM 16-bit RIFF mono/stereo dapat diperiksa dan disiapkan secara offline.
- Audio hasil persiapan dikonversi menjadi WAV mono PCM 16-bit 22.05 kHz.
- Daftar profil menampilkan sumber M4A atau WAV.

## Cara uji
1. Unggah dan gabungkan ZIP ini ke root repository.
2. Jalankan GitHub Actions dan instal APK v0.4.2.
3. Buka Suara Pribadi → masukkan nama profil → Impor file WAV.
4. Pilih WAV PCM 16-bit, dengarkan, lalu tekan Siapkan sampel untuk cloning.
5. Periksa durasi, peak, RMS, dan status WAV hasil persiapan.

Catatan: impor WAV ini hanya menyiapkan sampel audio. Voice cloning ArboTTS belum terhubung. WAV yang didukung untuk normalisasi adalah RIFF PCM 16-bit, mono/stereo.
