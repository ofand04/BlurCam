# Build and verification status

This source package was statically reviewed in the authoring environment. The following checks were run:

- `TilePlanner.kt` compiled with the locally installed Kotlin compiler and its edge/overlap invariants were exercised.
- Android XML resources and the manifest were parsed for well-formed XML.
- The manifest was checked to confirm it requests camera access only, has no `INTERNET` permission, and disables cloud/device-transfer backup.
- The YuNet model URL and SHA-256 are pinned in Gradle; the build task verifies the downloaded file before packaging it.

**An Android APK build and device test were not run here.** This environment does not contain the Android SDK or Gradle distribution, and it cannot fetch the Android toolchain. The first build must run in Android Studio, Termux with the Android SDK configured, or the included GitHub Actions workflow. Detector recall, memory use, camera compatibility, and actual blur quality still require testing on physical devices with consented sample images.
