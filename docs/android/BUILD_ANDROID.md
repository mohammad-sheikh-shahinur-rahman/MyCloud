# MyCloud Android — Build & Run

MyCloud is the Android edition of the TeleVault project. It keeps the original
C++ core (AES-256-GCM, BLAKE3, zstd, chunking) and replaces the desktop layers
with Kotlin, Jetpack Compose and the official TDLib Java/JNI bindings.

- Application ID (release): `com.itamadersomajinc.mycloud`
- Debug suffix: `.debug` → `com.itamadersomajinc.mycloud.debug`
- App label: **MyCloud**
- Publisher: IT Amadersomaj Inc.
- Min SDK 26, target/compile SDK 36
- ABIs: `arm64-v8a`, `x86_64`

## 1. Prerequisites

| Tool | Version |
|---|---|
| JDK | 17 (tested with 17.0.18) |
| Android SDK | platform 36, build-tools 35+, platform-tools |
| NDK | 27.0.12077973 |
| CMake | 3.22.1 (SDK copy) |
| Gradle | wrapper 8.13 |

Set `sdk.dir` in `android/local.properties` or `ANDROID_HOME`.

## 2. Developer-only Telegram API configuration

The developer configures the app's Telegram API application identifiers before
shipping. Normal users never enter `api_id` or `api_hash` in the app. These
values are embedded in the APK and can be extracted, so treat them as public
application identifiers—not secrets. Never place phone numbers, OTPs, 2FA
passwords, Telegram session data, or vault keys in Gradle properties or
`BuildConfig`.

Set these locally in `android/gradle.properties`, your user-level
`~/.gradle/gradle.properties`, or as environment variables (keep local values
out of source control):

```properties
PTV_TELEGRAM_API_ID=123456
PTV_TELEGRAM_API_HASH=0123456789abcdef0123456789abcdef
```

Or pass them to Gradle for a local build:

```bat
gradlew.bat assembleDebug -PPTV_TELEGRAM_API_ID=123456 -PPTV_TELEGRAM_API_HASH=0123456789abcdef0123456789abcdef
```

If the identifiers are absent, Telegram sign-in is not offered. The welcome
screen leads with **Open MyCloud without Telegram**, which starts a real
on-device vault with no TDLib client and no network access. The app never asks
users for API credentials. A build with identifiers shows both choices, and
users can connect Telegram later from Settings → Account.

## 3. Build

From `J:\televault\android`:

```bat
gradlew.bat assembleDebug
gradlew.bat assembleRelease
gradlew.bat bundleRelease
```

Outputs:

- `app/build/outputs/apk/debug/app-debug.apk`
- `app/build/outputs/apk/release/app-release.apk`
- `app/build/outputs/bundle/release/app-release.aab`

The native core is compiled by CMake for each ABI and linked against:

- the reused desktop sources `../../src/{crypto,chunker,compress}` (unmodified),
- vendored BLAKE3, zstd, spdlog, nlohmann/json,
- static OpenSSL 3.0.16 staged per ABI in
  `app/src/main/cpp/third_party/openssl/<abi>`,
- prebuilt `libtdjni.so` + `libc++_shared.so` in `app/src/main/jniLibs/<abi>`.

`libtdjni.so` is built from TDLib v1.8.71 with NDK r27c (see
`docs/android/IMPLEMENTATION_PLAN.md`). It is not rebuilt by Gradle.

## 4. Signing

`android/keystore.properties` points at `keystore/televault-release.jks`.
The file contains the release password in plain text; it is for this local
deliverable only. Replace it with environment variables / a CI secret store
before publishing, and never commit it to a public repository.

The release build enables R8 + resource shrinking. JNI symbols, TDLib classes,
Room entities and MediaPipe/ML Kit/Tesseract classes are kept by
`app/proguard-rules.pro`.

## 5. Tests

Instrumented tests exercise the real native library on a device/emulator:

```bat
gradlew.bat connectedDebugAndroidTest
```

Covered: BLAKE3 known vectors, scrypt/PBKDF2 determinism, AES-GCM round-trip,
tamper rejection, wrong-key rejection, zstd round-trip and corruption
rejection, sealed-chunk round-trip (compressed and raw), BLAKE3 hash mismatch
rejection, chunk-count arithmetic, and an end-to-end on-device vault test that
imports, downloads, verifies, caches and deletes a file while a failing
Telegram provider proves no TDLib client is touched.

The tests require the `x86_64` ABI libraries, which are included.

## 6. First run

1. Grant photo/video access when prompted (camera-roll backup).
2. Choose **Open MyCloud without Telegram** for an on-device vault, or
   **Continue with Telegram** when the build is configured for sign-in.
3. With Telegram: sign in with phone → OTP → 2FA password if enabled.
4. After authorization, MyCloud checks the account-bound private storage index,
   reuses the saved channel when accessible, and initializes a private channel
   plus pinned index only when one is not already registered. If prior storage is
   missing, the app asks before creating replacement storage.
5. Upload from Files/Home, or run a backup from Home/Settings.
6. Optional: enable biometric lock and keep the vault key in Android Keystore.

## 7. Media and folder backup

See [`MEDIA_FOLDER_SYNC.md`](MEDIA_FOLDER_SYNC.md) for the Media3 playback,
verified offline cache, SAF folder backup, cache privacy and current limitations.
Folder backup defaults to Backup Mode and never propagates local deletions to
Telegram. Two-Way Sync is not implemented in this build and is not exposed as a
mode.

## 8. Known constraints

- Secret Chats are Telegram's own E2EE feature and are separate from MyCloud
  vault chunks. MyCloud does not claim to add a second E2EE layer on top of
  Telegram Secret Chats.
- The face embedder uses a bundled MobileNetV3-Small image embedder; grouping
  quality depends on the model and is tuned with a cosine threshold. All
  inference is local.
- Bangla OCR uses Tesseract with the bundled `ben.traineddata`; Latin and
  Devanagari use ML Kit.
- Recovery can only restore messages still present in the storage channel and
  decryptable with the current Keystore key. Losing the Keystore key (factory
  reset, key invalidation) makes previously uploaded chunks unrecoverable by
  design.
