# BlurCam

**BlurCam is an on-device Android camera that detects faces in captured photos and blurs them before saving a protected copy.** It defaults to blurring every detected face. The review screen lets the user tap a detected face to exempt it, or draw a manual mask over a missed face or other sensitive area.

> This is a first source release, not a claim of perfect face detection. No detector can guarantee detection of every tiny, heavily occluded, out-of-focus, profile, or partially visible face in every image. BlurCam therefore requires a visual review and supports manual masks.

## What's implemented

- CameraX camera preview, full-quality still capture, front/back switching and torch control.
- Image import through Android's system document picker; no broad photo-library permission.
- Two independent on-device face detectors: bundled Google ML Kit and OpenCV YuNet. ML Kit's model ships with the app. The 233 KB YuNet ONNX model is fetched from a pinned OpenCV Zoo revision at build time and SHA-256 verified before it is placed in the APK assets. Neither detector needs a runtime model download.
- Accuracy-oriented still-image scan: one whole-frame pass, a dual-detector overlapping tile pass, and a third small-face pass. The detail image is capped at 3072 pixels on its long edge; primary tiles are 1280 px with 320 px overlap. A second YuNet-only pass uses 640 px crops enlarged 2×, with 192 px overlap, to make distant faces larger in detector input. The last row/column is edge-anchored so no strips are left uncovered.
- Low ML Kit minimum-face-size preference (0.008) and a low YuNet score threshold (0.35) to favor recall over speed. This increases processing cost and can increase false positives; it does not remove the detectors' real-world limits.
- Conservative cross-model and cross-tile duplicate suppression. It requires strong box overlap and close centers so adjacent faces in dense crowds are less likely to be merged accidentally.
- Review overlay: all detected faces are selected for blur by default; tap a face to keep it clear; drag a rectangle to add a manual mask.
- Strong local blur patches with extra margin around each detected face to cover hairline and ears.
- Private app-only photo library. Captured/imported originals are temporary and are deleted after the protected JPEG is saved or when the review is cancelled. Old interrupted temporary files are cleaned on next launch after 24 hours.
- Re-encoding the protected image into a fresh JPEG drops source EXIF/XMP metadata, including GPS fields. The app does not write photos to the public MediaStore or DCIM folder.
- No accounts, analytics SDKs, upload service, or `INTERNET` permission.
- Cloud backup and device-transfer backup are disabled for app data.

## Face-detection strategy

ML Kit exposes face bounding boxes and configurable performance/minimum-face-size settings, but its own guidance notes that faces are best represented by at least roughly 100 × 100 input pixels for optimal accuracy. Setting a smaller minimum face size is a performance/accuracy trade-off, not a guarantee. YuNet is a genuinely separate detector from OpenCV Zoo; its published model card describes a training scheme for faces around 10 × 10 to 300 × 300 pixels and reports WIDER FACE evaluation results. BlurCam runs both detectors on the whole frame and the overlapping detail tiles, then runs YuNet once more on overlapping 640 px crops enlarged 2×. All boxes are mapped back to the source photo before conservative duplicate suppression.

This is an ensemble for recall, not a claim that the two models are statistically independent or that two detections prove a face exists. The lower thresholds may add false positives; users can inspect every box and manually add masks. A real consented benchmark set covering tiny faces, profiles, partial occlusion, crowd scenes, varied skin tones, diverse lighting and edge-of-frame faces is still required before claiming a measured recall rate.

### Current limitations

- Partial faces may be missed if too little facial structure is visible.
- Very small faces, motion blur, low light, masks, hands, hair, reflections and extreme angles reduce recall.
- ML Kit does not expose a calibrated face confidence score through this API. YuNet provides a model score, but its output is not a calibrated probability. A box is not proof that every face was found.
- License-plate detection is not implemented in this first source release.
- The app does not record video or monitor the camera in the background.
- Android vendor camera processing may have device-specific behavior. The app only controls its own capture/import and storage pipeline.
- A rooted/compromised device, screenshots, or another app receiving an explicitly shared copy can bypass app-private storage protections.

## Build

Requirements:

- JDK 17
- Android SDK Platform 36 and Build Tools 36.0.0
- Gradle 8.13 (the included `gradlew` launcher downloads this pinned distribution on first run)
- Network access on the first build: Gradle dependencies and the pinned 233 KB YuNet model are downloaded from their declared sources. The model's SHA-256 is verified before packaging.

From the project root:

```sh
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

APK output:

```text
app/build/outputs/apk/debug/app-debug.apk
```

The GitHub Actions workflow in `.github/workflows/android.yml` runs the unit tests and assembles the debug APK, then uploads it as a build artifact.

## Android behavior and privacy

- Minimum Android version: Android 8.0 (API 26).
- Target SDK: 36.
- Camera permission is requested only for camera capture. Import uses the system document picker.
- Images are processed locally. The manifest deliberately does not request the `INTERNET` permission.
- Original files are kept temporarily in app cache while the user reviews them; saving creates a clean JPEG in `files/photos/` and then deletes the temporary original.
- Protected photos remain in the app's private files area until shared or deleted in the in-app album. Sharing creates a read-only `FileProvider` URI for the selected protected copy.

## Test checklist for real devices

Before treating BlurCam as reliable, test at minimum:

1. A single large frontal face.
2. Several faces at different distances.
3. Small faces near all four image corners and edges.
4. Half-visible faces, profiles and faces partly covered by hair/hands.
5. Dense crowds where face boxes overlap.
6. Portrait and landscape captures, front and rear cameras.
7. Low light, motion blur and backlighting.
8. Import images with all EXIF orientation values.
9. Verify the saved JPEG has no GPS, camera serial, original timestamp, thumbnail or XMP metadata.
10. Verify no image appears in the public gallery unless the user explicitly shares/exports it.

Use only images of people who have consented to testing. The app's visual review and manual-mask path are part of the privacy design, not optional decoration.

## Dependencies

- AndroidX Activity 1.13.0
- CameraX 1.6.2
- Google ML Kit bundled face detection 16.1.7
- OpenCV Android 4.14.0
- YuNet ONNX model from a pinned OpenCV Zoo revision (MIT; SHA-256 verified by Gradle)
- AndroidX Core 1.19.1
- AndroidX ExifInterface 1.4.2
- Kotlin coroutines Android 1.10.2

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for model provenance and license notices.

## License

MIT. See [LICENSE](LICENSE).
