# suaraKita Dev 2 — Gradle asset task fix

This patch fixes the Gradle 8.11.1 validation error where `mergeDebugAssets`
consumes the generated `app/build/generated/espeak-assets` directory without
an explicit dependency on `packageEspeakNgData`.

## Apply

Copy `app/build.gradle.kts` from this patch over the same file in the Dev 2
working tree / repository, commit, then rerun the Android GitHub Actions build.

## Scope

This is a build-order fix only. It does not change eSpeak NG, JNI, phoneme
mapping, ONNX inference, model files, or app UI. A successful build will still
need runtime testing on the tablet before claiming end-to-end TTS works.
