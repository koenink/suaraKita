# Third-party notices for the eSpeak NG + ArboTTS integration

## eSpeak NG

Copyright and licensing are held by the eSpeak NG contributors. eSpeak NG is distributed under GNU General Public License version 3.0 (GPL-3.0). The exact upstream source revision used by the Android build is:

- Repository: https://github.com/espeak-ng/espeak-ng
- Commit: d16b1fcc1c24b4dfaed552605d64c4c5d393f64b
- License text: `COPYING` in that source revision; copied into the generated APK data archive as `licenses/eSpeak-NG-GPL-3.0.txt`.

## ArboTTS frontend lexicon

The Indonesian lexical correction data in `app/src/main/assets/arbotts/indonesian_lexicon.json` is derived from ArboTTS v2.7.2's `arbotts/frontend/lexicon.py` and is distributed under the MIT License. See `app/src/main/assets/licenses/ArboTTS-MIT.txt`.

## Android JNI bridge

`app/src/main/cpp/espeak_ng_jni.cpp` is new glue code written for suaraKita. It calls the eSpeak NG public C API; it does not include the upstream Android app's JNI service implementation.
