# suaraKita – Gradle Fix 2

1. Ganti `app/build.gradle.kts` di repo dengan file dari folder `app/`.
2. Commit perubahan.
3. Jalankan ulang GitHub Actions.

Perubahan inti: task `packageEspeakNgData` didaftarkan sebelum blok `android`, lalu Android assets menerima Provider yang berasal langsung dari output task (`archiveFile`), bukan path direktori mentah. Ini memungkinkan Gradle melacak task produsen secara implisit. Wiring `dependsOn` manual ke `mergeDebugAssets` dan `mapDebugSourceSetPaths` dihapus.

Patch ini hanya mengubah konfigurasi build; belum membuktikan runtime eSpeak/ONNX berjalan di perangkat.
