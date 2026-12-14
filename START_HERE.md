# suaraKita — Personal TTS (Android)

Starter project Android untuk Personal TTS, disiapkan agar dapat diunggah dari tablet ke repository GitHub lalu dibangun menjadi APK melalui GitHub Actions.

## Isi starter
- Kotlin + Jetpack Compose (UI hybrid sederhana: dashboard dan area generate).
- Input teks, tombol bicara, dan hentikan suara.
- Menggunakan Android `TextToSpeech` sebagai adapter awal.
- Workflow GitHub Actions untuk build APK debug dan menyimpan APK sebagai artifact.
- Struktur awal untuk pengembangan voice manager, project history, audio workspace, dan engine ONNX berikutnya.

## Catatan penting tentang offline
Starter ini **belum membawa model suara Indonesia sendiri**. Pemutaran offline hanya tersedia jika perangkat memiliki engine TTS dan data suara Indonesia yang dapat digunakan secara offline. Periksa pengaturan Android: Text-to-speech output / Mesin teks-ke-ucapan, lalu unduh data suara Indonesia jika tersedia.

Tahap berikutnya adalah mengintegrasikan model TTS Indonesia mandiri (misalnya model ONNX yang lisensinya dan kompatibilitas Android-nya sudah diverifikasi), agar aplikasi tidak bergantung pada paket suara sistem.

## Build APK
1. Upload seluruh isi ZIP ini ke root repository `koenink/suaraKita` (jangan upload folder pembungkus ZIP-nya).
2. Buka tab **Actions** di GitHub.
3. Jalankan workflow **Build Android APK** melalui tombol **Run workflow**, atau lakukan commit/push ke branch `main`.
4. Setelah selesai, buka workflow run yang sukses.
5. Di bagian **Artifacts**, unduh `suaraKita-debug-apk`.
6. Ekstrak ZIP artifact dan instal APK di POCO Pad M1. Jika Android memblokir instalasi, izinkan instalasi dari sumber yang digunakan.

## Versi teknis starter
- Android Gradle Plugin 8.9.2
- Gradle 8.11.1
- Kotlin 2.0.21
- JDK 17
- compileSdk / targetSdk 35
- minSdk 26

## Struktur
```text
suaraKita/
├── .github/workflows/android-build.yml
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       └── java/id/suarakita/person altts/MainActivity.kt
├── build.gradle.kts
├── gradle.properties
└── settings.gradle.kts
```

## Keamanan
Tidak perlu memasukkan Personal Access Token (PAT) ke source code atau file ZIP. Saat menggunakan uploader, masukkan token hanya pada kolom token di perangkat pribadi dan jangan membagikannya.
