# Endoscope

Endoscope is an Android application for USB endoscopes and other UVC-compatible cameras. Version **0.14.0** provides a focused portrait interface for inspection work while keeping the existing application ID, `com.alyx.endoscope`, so installed versions can be upgraded without losing user settings.

## Features

- Live preview from a USB UVC endoscope or camera.
- Photo capture and video recording without audio.
- Support for compatible physical capture buttons on endoscope handles.
- Four output formats: **16:9**, **3:2**, **4:3**, and **1:1**.
- High-quality 1280 × 720 camera input with centered, distortion-free cropping for narrower formats.
- Manual real-time radial distortion correction for reducing the fisheye effect.
- Two selectable interfaces: **Atelier** and **Workshop**.
- Yellow comments, date, and time embedded directly into photos and videos.
- A dedicated Endoscope gallery with editable comments.
- Sharing of photos and videos through the Android share menu.
- Deletion of photos and videos from the gallery, with confirmation.
- A user-selectable destination folder for captured media.
- Persistent user preferences across application restarts and upgrades.
- Automatic maximum screen brightness while the application is open, followed by restoration of the previous brightness.
- French and English interface, following the system language (English for any other language), or the per-app language on Android 13 and later.
- Light and dark system theme support.
- Portrait orientation lock.
- Support for `armeabi-v7a` and `arm64-v8a` devices.

## Requirements

- Android 9 (API 28) or later.
- A phone or tablet with USB OTG support.
- A UVC-compatible USB endoscope or camera.

## Build

The project requires Android Studio, JDK 17, and Android SDK 36.

Build a debug APK on Windows:

```powershell
.\gradlew.bat :app:assembleGithubDebug
```

Build a release APK:

```powershell
.\gradlew.bat :app:assembleGithubRelease
```

Generated APK files are placed under `app/build/outputs/apk/github/`.

Run the unit tests:

```powershell
.\gradlew.bat :app:testGithubDebugUnitTest
```

The native libraries are compiled from source by Gradle with the NDK version set in `build.gradle` (`versionNdk`) and CMake 3.22.1. If they are missing, Gradle downloads them when the Android SDK licenses are accepted. NDK r28 or later is required: it aligns libraries on 16 KB memory pages, which `.github/scripts/check-16kb.sh` checks on every CI build.

A GitHub Actions workflow (`.github/workflows/android.yml`) runs `clean`, the unit tests, a debug build, and the Google Play bundle build on every push to `main` and on every pull request.

## Automatic updates

This applies to the GitHub variant only. The app checks the latest GitHub Release of `Alfly-Alyx/Alyx-Endoscope` at startup (at most once per hour) and offers to download and install it when its tag is newer than the installed version. Android always asks the user to confirm the installation, and the app must be allowed to install unknown apps.

To publish an update:

1. Increase `versionCode` and `versionNameString` in `build.gradle`, and add a `## X.Y.Z` section to `VERSION.md` (used as release notes).
2. Push a matching tag, without or with a `v` prefix: `git tag X.Y.Z && git push origin X.Y.Z`.
3. The `Release` workflow builds the release APK, signs it and publishes it as a GitHub Release.

Android only accepts an update signed with the same key as the installed app. The workflow therefore restores the debug keystore that signed the existing installs from the `DEBUG_KEYSTORE_BASE64` repository secret (base64 of `~/.android/debug.keystore`). It points `signingConfigs.debug` to it through the `ENDOSCOPE_DEBUG_KEYSTORE` environment variable, and fails if the APK certificate SHA-256 differs from `12:85:1E:A0:…:15:CB:9E`. Without that secret, the tagged release fails instead of publishing an APK that could not update existing installs.

## Google Play variant

The app has two build variants with the same application ID:

| | `github` | `play` |
|---|---|---|
| Output | APK, GitHub Releases | App Bundle (`.aab`), Google Play |
| Updates | From GitHub Releases | From the Play Store only |
| Internet and app-install permissions | Yes | No |
| Signature | Debug keystore | Upload key, then Play App Signing |

Build the bundle, written to `app/build/outputs/bundle/playRelease/`:

```powershell
.\gradlew.bat :app:bundlePlayRelease
```

Google Play does not accept the debug keystore. The bundle is signed when these environment variables are set, and left unsigned otherwise: `ENDOSCOPE_PLAY_KEYSTORE` (path), `ENDOSCOPE_PLAY_STORE_PASSWORD`, `ENDOSCOPE_PLAY_KEY_ALIAS`, `ENDOSCOPE_PLAY_KEY_PASSWORD`.

The two variants are signed with different keys, so Android cannot replace one with the other: uninstall the first one before installing the second.

Settings survive this: the app keeps a copy of the settings and gallery comments in the chosen save folder (`Endoscope_settings.json`). After reinstalling, choose the same folder to restore them. The copy is written when the app goes to the background, so the version being removed must include this feature, must have been opened once, and must have a save folder selected.

Every bundle sent to Google Play needs a higher `versionCode`.

The store listing texts and images are in `fastlane/metadata/android/`. The privacy policy is in [PRIVACY.md](PRIVACY.md) and is also shown in the app (gallery menu) in the `play` variant.

## Project origin

Endoscope is based on the open-source [AndroidUSBCamera](https://github.com/jiangdongguo/AndroidUSBCamera) project by [jiangdongguo](https://github.com/jiangdongguo). This application retains and adapts part of its USB/UVC camera foundation for a dedicated endoscope workflow.

Thanks to the original author and contributors for their work.

## License

This project is licensed under the Apache License 2.0. See [LICENSE](LICENSE) for details.
