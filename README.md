# MyCloud for Android

**MyCloud** is a client-side-encrypted personal file vault. It can store files in a user's own private Telegram channel, or entirely on the device in **on-device mode** for people who do not have or do not want to connect a Telegram account. The Android app is Kotlin + Jetpack Compose and reuses the original TeleVault C++ cryptography, hashing, compression, and chunking code through JNI.

> **Project status:** Android debug builds and native tests are working. This repository does not include Telegram API identifiers, and several requested features remain incomplete (listed below). Do not treat this as a finished production release.

- **App name:** MyCloud
- **Publisher:** IT Amadersomaj Inc.
- **Release package:** `com.itamadersomajinc.mycloud`
- **Debug package:** `com.itamadersomajinc.mycloud.debug`
- **License:** MIT (see [`LICENSE`](LICENSE))

## Android app

The Android project is under [`android/`](android/). It uses Kotlin, Compose Material 3, Room, WorkManager, Android Storage Access Framework, Android Keystore, Media3, TDLib, JNI, and the original C++ core.

### Current capabilities

- **On-device mode without any Telegram account.** The welcome screen offers “Open MyCloud without Telegram”; imported files and camera-roll backup are sealed with the same native AES-256-GCM/BLAKE3 pipeline and kept in app-private storage. No TDLib client, network connection, or account is required in this mode.
- Real Telegram user-account sign-in through TDLib (phone, verification code, 2-step password, and supported e-mail challenges). No Bot API or custom authentication backend.
- Developer-configured Telegram API application identifiers; the app does not ask users to enter `api_id` or `api_hash`.
- Account-scoped private storage-channel detection/initialization and pinned vault index.
- Native AES-256-GCM, BLAKE3, zstd, and chunk pipeline, with file integrity verification.
- Compose screens for Home, Photos, Videos, Music, Files, Folder Sync, and Settings.
- Media3 playback for audio/video files already in the MyCloud vault, with session controls, queue controls, playback history, and resume position.
- WorkManager downloads into an app-private offline cache; removal of an offline copy does not delete the cloud file.
- SAF folder backup in **Backup Mode** (default) or **Manual Only**. Persistable folder permissions, per-folder settings, incremental fingerprints, duplicate avoidance, retry, and sync history.
- Local storage manager, offline-file list, and download manager.

### Known limitations

- **Two-Way Sync is not implemented** and is not offered in the UI. Folder sync does not delete cloud files when local files disappear.
- On-device mode is single-device storage: files disappear when the app is uninstalled or its data is cleared, and there is no cross-device sync. Connect Telegram to get a cloud copy.
- Music/video screens list MyCloud vault files (including files imported in on-device mode); general MediaStore audio-library ingestion is not implemented.
- Queue editing is session-only. Saved, named playlists are not implemented.
- Codec support depends on the Android device and its installed decoders; universal format support is not claimed.
- Offline media is plaintext inside the app-private sandbox so Media3 can seek/decode it. It is not separately encrypted at rest; the cache is excluded from Android backup and verified with BLAKE3.
- Live Telegram authentication/channel creation was not exercised in automated tests. Configure developer Telegram identifiers before attempting sign-in.

See [`docs/android/MEDIA_FOLDER_SYNC.md`](docs/android/MEDIA_FOLDER_SYNC.md) for detailed behavior and limitations, and [`docs/android/SECURITY.md`](docs/android/SECURITY.md) for security boundaries.

## Build the Android app

### Requirements

- JDK 17
- Android SDK platform 36 and platform tools
- Android NDK `27.0.12077973`
- CMake `3.22.1`
- Telegram API application identifiers from the app publisher/developer (only needed for Telegram sign-in; on-device mode works without them)

### Configure Telegram identifiers (developer only)

Set these in your user-level Gradle properties file (`~/.gradle/gradle.properties`) or environment. **Do not commit real values.** APK-embedded API identifiers are extractable and are not secrets. Never put phone numbers, OTPs, 2FA passwords, Telegram session data, or vault keys in Gradle properties or `BuildConfig`.

```properties
PTV_TELEGRAM_API_ID=123456
PTV_TELEGRAM_API_HASH=0123456789abcdef0123456789abcdef
```

Windows user-level file: `%USERPROFILE%\.gradle\gradle.properties`.

### Build and test

From `android/`:

```bat
gradlew.bat assembleDebug
gradlew.bat testDebugUnitTest
gradlew.bat compileDebugAndroidTestKotlin
gradlew.bat connectedDebugAndroidTest
gradlew.bat assembleRelease
gradlew.bat bundleRelease
```

Outputs are under `android/app/build/outputs/`. Release signing uses local files under `android/keystore/`; these are intentionally ignored by Git and must be provisioned separately. Never publish a signing keystore or its password.

## Repository layout

```text
android/                MyCloud Android application and native JNI layer
src/                    Original TeleVault C++ desktop core/application
include/                Public C++ headers (if present in this checkout)
tests/                  Original C++ tests
docs/android/            Android build, security, and feature notes
```

The original desktop sources are retained. The Android build reuses selected C++ crypto, chunker, compression, and model sources; desktop-only UI and platform integrations are not part of the Android app.

## Security notes

- Vault content is encrypted on-device before upload when client-side encryption is enabled.
- Telegram stores the MyCloud chunks in a normal private channel; MyCloud's client-side encryption is separate from Telegram Secret Chats. MyCloud does not claim that Secret Chats protect vault-channel content.
- Telegram API identifiers are application identifiers. User authentication/session material is not part of the build configuration.
- SAF access is limited to folders the user explicitly selects. Local folder deletion never silently deletes Telegram cloud data.
- See [`docs/android/SECURITY.md`](docs/android/SECURITY.md) and [`docs/android/BUILD_ANDROID.md`](docs/android/BUILD_ANDROID.md).

## Contributing

Keep user-facing claims aligned with tested behavior. Do not add mock authentication, fake transfer progress, API credentials, signing secrets, or cloud-deletion behavior without explicit safeguards. See [`CONTRIBUTING.md`](CONTRIBUTING.md).
