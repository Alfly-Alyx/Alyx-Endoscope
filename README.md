# Endoscope

Endoscope is an Android application for USB endoscopes and other UVC-compatible cameras. Version **0.14.0** provides a focused portrait interface for inspection work.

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

A GitHub Actions workflow (`.github/workflows/android.yml`) runs `clean`, the unit tests, a debug build, and the store bundle and APK builds on every push to `main` and on every pull request.

## Automatic updates

This applies to the GitHub variant only. The app checks the latest GitHub Release of `Alfly-Alyx/Alyx-Endoscope` at startup (at most once per hour) and offers to download and install it when its tag is newer than the installed version. Android always asks the user to confirm the installation, and the app must be allowed to install unknown apps.

To publish an update:

1. Increase `versionCode` and `versionNameString` in `build.gradle`, and add a `## X.Y.Z` section to `VERSION.md` (used as release notes).
2. Push a matching tag, without or with a `v` prefix: `git tag X.Y.Z && git push origin X.Y.Z`.
3. The `Release` workflow builds the release APK, signs it and publishes it as a GitHub Release.

Android only accepts an update signed with the same key as the installed app. The workflow restores the app key from the repository secrets `APP_KEYSTORE_BASE64`, `APP_KEYSTORE_PASSWORD`, `APP_KEY_ALIAS` and `APP_KEY_PASSWORD`, and checks the certificate of both APKs. Without these secrets, a tagged release fails instead of publishing an APK that could not update existing installs.

Up to version 0.14.0, the application ID was `com.alyx.endoscope`. Android treats the new ID as a different app, so those versions cannot update to it: install the new version manually, choose the same save folder to restore settings and gallery comments, then uninstall the old one.

## Store variant

The app has two build variants with the same application ID, `io.github.alfly_alyx.endoscope`. The `store` variant is a single app for Google Play, F-Droid and Orion Store.

| | `github` | `store` |
|---|---|---|
| Output | APK, GitHub Releases | App Bundle for Google Play, APK for Orion Store; F-Droid builds from source |
| Updates | From GitHub Releases, in the app | From the store only |
| Internet and app-install permissions | Yes | No |

Build the bundle and the APK, written to `app/build/outputs/bundle/storeRelease/` and `app/build/outputs/apk/store/release/`:

```powershell
.\gradlew.bat :app:bundleStoreRelease :app:assembleStoreRelease
```

Release builds are signed with the key set in these environment variables: `ENDOSCOPE_KEYSTORE` (path), `ENDOSCOPE_KEYSTORE_PASSWORD`, `ENDOSCOPE_KEY_ALIAS`, `ENDOSCOPE_KEY_PASSWORD`. Use the app key for APKs and the upload key for the Google Play bundle. Without them, `store` is left unsigned and `github` uses the local debug key.

Each GitHub Release holds both APKs. For Orion Store, set the release asset keyword to `store` so that it picks `Endoscope-store-X.Y.Z.apk`.

Only one variant can be installed at a time. One can replace the other when both are signed with the app key, which for Google Play requires giving that key to Play App Signing. F-Droid signs with its own key by default: switching to or from its version requires uninstalling first. Settings survive this: the app keeps a copy of the settings and gallery comments in the chosen save folder (`Endoscope_settings.json`) and restores it when the same folder is chosen after reinstalling.

Every bundle sent to Google Play needs a higher `versionCode`.

The store listing texts and images are in `fastlane/metadata/android/`. The privacy policy is in [PRIVACY.md](PRIVACY.md) and is also shown in the app (gallery menu) in the `store` variant.

## Project origin

Endoscope is based on the open-source [AndroidUSBCamera](https://github.com/jiangdongguo/AndroidUSBCamera) project by [jiangdongguo](https://github.com/jiangdongguo). This application retains and adapts part of its USB/UVC camera foundation for a dedicated endoscope workflow.

Thanks to the original author and contributors for their work.

## License

This project is licensed under the Apache License 2.0. See [LICENSE](LICENSE) for details.
