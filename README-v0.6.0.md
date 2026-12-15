# suaraKita v0.6.0

- Data eSpeak NG sekarang terpasang di `filesDir/espeak-ng-data/` (tidak lagi bertumpuk). Folder `lang/` ikut dibawa; dibutuhkan untuk voice `id`.
- Tanda baca dipertahankan sampai ke fonem.
- Buat Suara: Sistem Android, Omar, Nina. Hasil neural bisa diputar dan disimpan sebagai WAV.
- Voice cloning: pilihan ada, belum berfungsi (belum ada model cloning offline).
- CI: unit test + `tools/test_fonem.py`.

## Uji di perangkat (arm64)
1. Pasang APK, impor model Omar dan Nina.
2. Buat suara: "Halo, apa kabar? Saya sedang membeli kelapa."
3. Putar, simpan WAV, buka file hasil di pemutar lain.
