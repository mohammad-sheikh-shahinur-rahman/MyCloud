<div align="center">

<img src="docs/img/logo.png" width="180" alt="MyCloud logo">

# MyCloud for Android

### Your private cloud. Your Telegram account. Your control.

[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)](https://developer.android.com/jetpack/compose)
[![TDLib](https://img.shields.io/badge/Telegram-TDLib-26A5E4?logo=telegram&logoColor=white)](https://core.telegram.org/tdlib)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

**MyCloud** is a secure personal cloud app for Android. Connect your real Telegram account for private cloud storage, or use on-device mode without any Telegram account.

[Build Android](#build-the-app) · [Features](#key-features) · [Security](#security) · [Documentation](#documentation)

</div>

---

## ✨ Key features

| Personal Telegram cloud | On-device vault |
|---|---|
| Real TDLib phone, OTP, 2FA and email authentication | No Telegram account required |
| One account-scoped private storage channel | AES-256-GCM sealed local files |
| Reinstall recovery and duplicate prevention | App-private encrypted storage |
| Independent cloud and offline copies | Works with no network |

### Core experience

- **Seven polished sections:** Home, Photos, Videos, Music, Files, Folder Sync and Settings
- **Real media playback:** Media3 audio/video playback, queues, resume position and offline cache
- **Secure upload pipeline:** FastCDC chunking, optional zstd compression, AES-256-GCM encryption and BLAKE3 verification
- **Folder backup:** Android SAF permissions, persistent WorkManager sync, incremental fingerprints and retry handling
- **Privacy controls:** Biometric lock, offline storage controls and local-copy removal that never deletes Telegram originals
- **Account switching:** Secure logout and personal-account session restoration

> MyCloud stores content in a private Telegram channel owned by the signed-in Telegram user. It does not use bots or a centralized MyCloud file backend.

## 🔐 Security

- Vault content is encrypted locally before Telegram upload
- Android Keystore protects local cryptographic keys
- TDLib session and Telegram database stay inside app-private storage
- Offline media is BLAKE3-verified in the app-private cache
- Local deletion never silently deletes Telegram cloud data
- Telegram API identifiers are developer build configuration; normal users never enter API ID or API Hash

See [`docs/android/SECURITY.md`](docs/android/SECURITY.md) for the complete threat and trust model.

## 📱 Android app

The Android application is located in [`android/`](android/) and uses:

- Kotlin + Jetpack Compose + Material 3
- TDLib personal-account authentication
- Room + DataStore + WorkManager
- Media3 + Android Storage Access Framework
- Android Keystore
- JNI integration with the original TeleVault C++ cryptographic and chunking core

The desktop sources remain in [`src/`](src/) and are preserved under the MIT license.

## 🚀 Build the app

### Requirements

- JDK 17
- Android SDK Platform 36
- Android NDK `27.0.12077973`
- CMake `3.22.1`

### Developer Telegram configuration

Create developer credentials in `android/local.properties` or your user Gradle properties:

```properties
PTV_TELEGRAM_API_ID=123456
PTV_TELEGRAM_API_HASH=0123456789abcdef0123456789abcdef
```

Do not commit these values. `android/local.properties` is ignored by Git. API ID and API Hash are application identifiers—not OTPs, passwords or user session secrets.

### Build

```bat
cd android
gradlew.bat assembleDebug
gradlew.bat testDebugUnitTest
gradlew.bat connectedDebugAndroidTest
gradlew.bat assembleRelease
gradlew.bat bundleRelease
```

Build artifacts:

```text
android/app/build/outputs/apk/debug/app-debug.apk
android/app/build/outputs/apk/release/app-release.apk
android/app/build/outputs/bundle/release/app-release.aab
```

Full setup: [`docs/android/BUILD_ANDROID.md`](docs/android/BUILD_ANDROID.md)

## 🧪 Testing

The Android suite covers native crypto and chunk behavior, on-device vault import/download/verify/delete, and connected Android instrumentation.

Live Telegram authentication and private-channel operations require a real Telegram account and developer API configuration.

## ⚠️ Current limitations

- Two-way local/cloud deletion sync is intentionally not exposed
- Named playlists and queue editing persistence are not complete
- General MediaStore audio ingestion is not implemented
- On-device mode is single-device storage; uninstall or app-data removal deletes the local vault
- Telegram folder recovery depends on messages remaining in the account's private channel
- Telegram cloud storage is not equivalent to Telegram Secret Chats

## 📚 Documentation

- [Android build guide](docs/android/BUILD_ANDROID.md)
- [Media and folder sync](docs/android/MEDIA_FOLDER_SYNC.md)
- [Security model](docs/android/SECURITY.md)
- [Architecture](ARCHITECTURE.md)
- [Contributing](CONTRIBUTING.md)

## 📦 Repository

```text
android/          MyCloud Android app
src/              Original TeleVault C++ sources
include/          C++ public headers
tests/            Desktop/native tests
docs/android/     Android documentation
```

## 📄 License

MyCloud retains the original TeleVault MIT license. See [`LICENSE`](LICENSE).

<div align="center">

**Built for privacy, ownership and real-world personal cloud storage.**

</div>
