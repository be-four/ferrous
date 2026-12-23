# Release source status

This directory contains the exact native Smali delta and restoration/packaging scripts used to produce the signed 1.32.7 APK from 1.32.6 using the original 1.30.1 engine. The historical Gradle tree in `app/` remains an older source baseline; it is not a complete Kotlin source snapshot or a clean Gradle rebuild of 1.32.7.

Reconstruction: obtain the matching input APKs (hashes in README-1.32.7.md), decode both APKs with apktool without resource decoding into `old/` and `latest/`, then run `python restore-engine.py` from their common parent. Assemble the modified classes3 DEX from the latest smali_classes3 directory, extract the old assets/chaquopy/app.imy and build.json, then use package-1.32.7.py with the documented CLI arguments. Align and sign using your own appropriate release signing configuration. No signing key is included.

The verified developer-provided APK is published as the release asset. Runtime playback and installation must still be tested on the target Android device.
