# TeleVault Android Edition — Implementation Plan

Target: `com.itamadersomajinc.televault` · Publisher: IT Amadersomaj Inc.
Strategy: reuse the existing C++ core; add a first-class Android application around it.
Nothing in the original desktop tree is deleted or rewritten in place.

---

## 0. Verified inventory of the existing repository (Step 1 result)

| Area | Actual file(s) verified | Notes from source inspection |
|---|---|---|
| Build | `CMakeLists.txt`, `src/CMakeLists.txt`, `cmake/FetchDependencies.cmake` | C++23, `tv_core` static lib, `tv_app`, `televault` binary. Deps: OpenSSL, libzstd, libblake3, Boost headers, spdlog, CLI11, nlohmann/json, qrcodegen, FTXUI, optional TDLib `v1.8.0`. |
| Crypto | `src/crypto/aes256gcm.{hpp,cpp}`, `src/crypto/kdf.{hpp,cpp}`, `src/crypto/stream.{hpp,cpp}` | AES-256-GCM via OpenSSL EVP, wire format `[salt:16][nonce:12][ct][tag:16]`, legacy 28-byte read path. KDF = OpenSSL scrypt (N=2^17,r=8,p=1), PBKDF2-SHA256, optional Argon2id. |
| Hashing | `src/chunker/hash.{hpp,cpp}` | BLAKE3 (`blake3.h`), hex digest with prefix length. |
| Chunking | `src/chunker/chunker.{hpp,cpp}`, `fastcdc.{hpp,cpp}`, `writer.{hpp,cpp}` | 20 MB default chunk, 32 MB low-resource, 50 MB max; `ChunkStream` iterator, `read_chunk`, async iterator. |
| Compression | `src/compress/zstd.{hpp,cpp}`, `stream.{hpp,cpp}` | Zstandard level 3 streaming, media bypass helpers. |
| Models | `src/models/file_metadata.hpp`, `vault_index.hpp`, `config.hpp`, `snapshot.hpp`, `transfer_progress.hpp` | JSON schemas (`FileMetadata`, `ChunkInfo`, `VaultIndex`) — the wire contract to keep byte-compatible. |
| Telegram | `src/telegram/client.{hpp,cpp}`, `auth.{hpp,cpp}`, `session.{hpp,cpp}`, `qr.{hpp,cpp}` | C++ TDLib wrapper (phone code, 2FA, QR). **Not directly reusable on Android** — TDLib's supported mobile path is the official JNI/Java API. |
| Orchestration | `src/core/vault.cpp`, `transfer.cpp`, `index.cpp`, `app_context.cpp`, `journal.cpp` | push/pull/cat/ls/verify/recover, chunk-0 preview, atomic `.partial` swap, pinned index, reply-chain layout. |
| Backup/snapshot | `src/backup/engine.cpp`, `snapshot.cpp` | GFS snapshot create/list/restore/prune. |
| Misc | `src/util/*`, `src/gc/gc.cpp`, `src/preview/preview.cpp`, `src/schedule/*`, `src/watcher/*`, `src/webdav/*`, `src/tui/*`, `src/fuse/*` | Desktop-only (inotify, systemd, FUSE, terminal, HTTP servers) — not compiled for Android. |
| Tests | `tests/test_crypto.cpp`, `test_chunker.cpp`, `test_compression.cpp`, `test_models.cpp`, `test_gc.cpp`, `test_retry.cpp`, `test_schedule.cpp`, `test_qr.cpp`, `test_tui.cpp`, `test_async_stress.cpp`, `test_m2_stress.cpp` | GoogleTest suite for the desktop core. |

Docs drift found (documented, not "fixed" by deleting): `ARCHITECTURE.md` names `crypto/crypto.hpp`,
`compress/compress.cpp`, `FileWatcher`, `tv::Crypto` — the real files are `crypto/aes256gcm.hpp`,
`crypto/kdf.hpp`, `compress/zstd.hpp`. Android code follows the **source**, not the doc.

---

## 1. Existing files reused unchanged (compiled into the Android NDK library)

- `src/crypto/aes256gcm.cpp` + `.hpp` — AES-256-GCM, dual wire format.
- `src/crypto/kdf.cpp` + `.hpp` — scrypt / PBKDF2 / Argon2id KDF.
- `src/crypto/stream.cpp` + `.hpp` — key/nonce streaming helpers.
- `src/chunker/chunker.cpp`, `fastcdc.cpp`, `hash.cpp`, `writer.cpp` (+ headers) — chunking + BLAKE3.
- `src/compress/zstd.cpp`, `stream.cpp` (+ headers) — Zstandard.
- `src/models/*.hpp` — FileMetadata / VaultIndex / snapshot / progress JSON contract (header-only).
- `src/util/format.cpp`, `retry.cpp` (+ headers) — formatting + retry policy (portable).
- `LICENSE`, `README.md`, `ARCHITECTURE.md`, `docs/`, `tests/` — untouched; desktop build untouched.

## 2. Existing files that need Android adaptation

| File | Why | Approach |
|---|---|---|
| `CMakeLists.txt` / `src/CMakeLists.txt` | desktop targets, pkg-config, FUSE, FTXUI, Boost | **not modified**; Android has its own `android/app/src/main/cpp/CMakeLists.txt` that lists the reusable `src/` files explicitly |
| `src/crypto/aes256gcm.cpp`, `kdf.cpp` | `#include <openssl/*>` | linked against a static OpenSSL 3 built for `arm64-v8a`/`x86_64` with the NDK; no source change |
| `src/chunker/hash.cpp` | `blake3.h` | BLAKE3 C sources vendored for NDK (SIMD dispatch disabled portably where needed) |
| `src/compress/*` | `zstd.h` | zstd `lib/common`, `lib/compress`, `lib/decompress` vendored for NDK |
| `src/util/platform.cpp`, `logging.cpp`, `config.cpp` | XDG paths, spdlog, `uname` | **not compiled** on Android; Kotlin owns paths/logging/settings |
| `src/telegram/*` | C++ TDLib client | **not compiled** on Android; replaced by an official TDLib-Java client (same MTProto semantics, same channel topology) |
| `src/core/*`, `src/backup/*` | bound to `tv::TelegramClient` | orchestration re-implemented in Kotlin on top of the reused native chunk/crypto/hash primitives + TDLib Java; identical `FileMetadata`/`VaultIndex` JSON so desktop and Android vaults interoperate |

## 3. New files required

- `android/` Gradle project (AGP 8.13.2, Gradle 8.13, Kotlin 2.2.21, KSP, compileSdk 36, minSdk 26).
- `android/app/src/main/cpp/` — `CMakeLists.txt`, `jni_core.cpp` (JNI bridge), `native_pipeline.{hpp,cpp}`
  (chunk → compress → encrypt → hash, and the inverse), `third_party/blake3`, `third_party/zstd`,
  `third_party/openssl/<abi>/` (static libs from the NDK cross-build).
- `android/tdlib/` — TDLib Java binding (`TdApi.java` generated from `td_api.tl`, `Client.java` JSON
  dispatch, `TdLog`), plus `jniLibs/<abi>/libtdjni.so`.
- Kotlin app (`com.itamadersomajinc.televault`) in Clean-Architecture packages:
  `core/{crypto,native,model,data,util}`, `feature/{auth,home,photos,albums,files,settings,viewer,search,people,backup}`,
  `ui/{theme,components}`.
- Room database (files, chunks, uploads, favorites, people/faces, media index, duplicates, backup history).
- WorkManager backup worker, Keystore key manager, biometric gate.
- Docs: this plan + `docs/android/BUILD_ANDROID.md`, `docs/android/SECURITY.md`.

## 4. Dependencies that need NDK porting

| Dependency | Status | Resolution |
|---|---|---|
| OpenSSL 3 (`libcrypto`, `libssl`) | not shipped by Android | cross-built static per ABI with NDK r27c (same build used by TDLib), staged in `third_party/openssl`. `RAND_bytes`, AES-GCM, scrypt, PBKDF2 preserved 1:1. |
| BLAKE3 | portable C | vendored `blake3.c/blake3_dispatch.c/blake3_portable.c` (+ NEON/SSE paths when the compiler supports them) |
| Zstandard | portable C | vendored `lib/{common,compress,decompress}` compiled by the NDK toolchain |
| nlohmann/json, CLI11, spdlog, FTXUI, Boost, FUSE | desktop only | not needed by the Android module (JSON on the JNI boundary is hand-built/parsed; no CLI, no TUI, no FUSE) |
| TDLib | needs Android JNI build | built from source for `arm64-v8a` + `x86_64` (`TD_ENABLE_JNI=ON`), producing `libtdjni.so` |

## 5. TDLib Android integration strategy

- Build `tdlib v1.8.71` from source with NDK r27c + static OpenSSL, `-DTD_ENABLE_JNI=ON`, for
  `arm64-v8a` and `x86_64`; ship `libtdjni.so` + `libc++_shared.so` in `jniLibs`.
- Generate `TdApi.java` from `td_api.tl` with TDLib's own generator; ship `Client.java` (JSON
  receive loop) — this is the officially supported Android surface, not a CLI wrapper.
- `TdClient` runs a single receive loop on a dedicated coroutine dispatcher; results are dispatched
  to `CompletableDeferred<Object>` by `@extra`. Authorization state machine:
  `WaitTdlibParameters → WaitPhoneNumber → WaitCode → WaitPassword → Ready` plus QR login.
- `api_id`/`api_hash` are developer-configured Gradle identifiers
  (`PTV_TELEGRAM_API_ID`, `PTV_TELEGRAM_API_HASH`); normal users never enter them. No auth step is simulated.
- TDLib database/encryption key is derived from an Android Keystore AES key (hardware-backed when
  available), so the MTProto session at rest is encrypted.
- Storage channel: map each Telegram user ID to a Room record; recover across reinstall by the
  owner-bound `VaultIndex`; verify current-user write permissions; otherwise create the private
  `MyCloud Private Storage` channel and pin its initial index. Missing saved storage requires
  explicit replacement confirmation.
- Chunk uploads are TDLib `InputFileLocal` → `SendMessage` with `reply_to` = metadata message;
  downloads use `DownloadFile` with `updateFile` progress events. Resume/retry reuses TDLib's
  internal file persistence (`file://` DB) + our own `upload_tasks` table.

## 6. JNI architecture

```
Kotlin  NativeCore (object, external fun)
   │  ── primitives only, no UI, no threads owned by C++ ──
   ├─ init(workDir: String): Unit
   ├─ blake3Hex(path|bytes): String
   ├─ deriveKeyScrypt(password, saltB64): ByteArray      (PBKDF2 + Argon2id variants too)
   ├─ encryptChunk(key, plain): ByteArray                (identical wire format to desktop)
   ├─ decryptChunk(key, cipher): ByteArray               (dual 44/28-byte format)
   ├─ compressZstd(bytes, level)/decompressZstd(bytes)
   ├─ sealChunk(key, plain, compress): JSON  {cipherPath, cipherHash, plainHash, size...}
   ├─ openChunk(key, cipherPath, expectedPlainHash, compressed): plaintext pipe
   └─ version()/capabilities(): JSON  (blake3, zstd version, aes-gcm self-test result)
```

Design rules: every `JNIEXPORT` validates its arguments, catches **all** C++ exceptions and rethrows
as a Java `IllegalStateException`/`IllegalArgumentException`; no `NewStringUTF` on arbitrary binary;
chunk I/O is streamed through `std::ifstream` so 100 MB+ files never need 2× RAM; progress is emitted
from Kotlin (per chunk), not from JNI callbacks.

## 7. Build & testing strategy

1. `android/gradlew.bat assembleDebug` after every stage — never proceed on a red build.
2. Native unit verification: `NativeCoreInstrumentedTest` (crypto round-trip, wire-format vector,
   BLAKE3 known-answer vector, zstd round-trip, chunk reassembly + corruption rejection) on the
   emulator; JVM unit tests for Kotlin pure logic (chunk planner, manifest codec, dedup hashing,
   retry policy, formatters).
3. `assembleRelease` with R8 + `bundleRelease` (AAB).
4. Emulator (`android-37.0 x86_64`) install + launch smoke test via `adb`.
5. TDLib path verified by `TdClient` unit-level handshake against a real network only when the user
   supplies credentials — the app must degrade honestly (explicit error state) otherwise.

## 8. Feature → implementation mapping (no mock data anywhere)

| Feature | Implementation |
|---|---|
| Auth | real TDLib `setAuthenticationPhoneNumber` / `checkAuthenticationCode` / `checkAuthenticationPassword`, session encrypted with Keystore key, `logOut` |
| Storage | real chunked upload/download through TDLib, native AES-256-GCM + BLAKE3 + zstd, `.partial` staging + verification + atomic rename, retry with backoff, dedupe by (size, BLAKE3) |
| Gallery | MediaStore `images`/`video` + vault index in Room, buckets as albums, favorites, timeline grouping, FTS search, full-screen viewer (zoom + Media3 player), file-details sheet |
| Backup | WorkManager `PeriodicWorkRequest` with `NetworkType.UNMETERED` + battery constraints, camera + selected-folder sources, retry/backoff, history table |
| AI | MediaPipe Tasks `FaceDetector` + `ImageEmbedder` (real `.tflite` assets) for detection + clustering into People; ML Kit text recognition (Latin/Devanagari) **and** Tesseract (`ben.traineddata`) for Bangla; dHash duplicate detection; ML Kit image labeling for categories; FTS-backed smart search |
| Security | Android Keystore AES-256-GCM data key, optional BiometricPrompt gate, optional client-side encryption of chunk payloads (`encrypted=true` in metadata), no password/OTP logging, DNS-less privacy notes, Secret-Chat clarification in Settings |

*Honest limits stated in-app:* ordinary Telegram channels are **not** end-to-end encrypted like Secret
Chats; TeleVault adds client-side AES-256-GCM on top, but metadata still lives in your Telegram account.
