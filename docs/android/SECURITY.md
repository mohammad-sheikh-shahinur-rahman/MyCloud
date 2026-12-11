# MyCloud Android — Security Notes

## Data flow

1. A file is read through `ContentResolver`/MediaStore and staged in app cache.
2. It is split with the original FastCDC/TeleVault chunker.
3. Each chunk is optionally zstd-compressed, then encrypted with AES-256-GCM
   using a random 96-bit nonce per chunk.
4. BLAKE3 hashes are computed over the **plaintext** chunk (before compression).
5. Ciphertext chunks are uploaded as Telegram documents to a private channel.
   In on-device mode the same ciphertext chunks are written to
   `noBackupFilesDir/localvault` instead; no TDLib client or network transport
   is created.
6. Metadata (file name, size, chunk map, BLAKE3 hashes, message ids) is written
   as JSON, encrypted as a chunk itself, and pinned in the channel. On-device
   files keep the equivalent metadata in the local Room database.
7. The local Room database stores the same metadata for fast UI access.
8. User-requested offline copies are decrypted only after per-chunk authentication
   and whole-file BLAKE3 verification, then stored in the app-private,
   non-backed-up `noBackupFilesDir/offline` cache for Media3 playback. Removing
   that copy only removes the local cache entry; Telegram messages are untouched.

Downloads reverse the process and verify the BLAKE3 hash after decryption and
decompression. A mismatch aborts the file.

## Keys

- The master vault key is generated on-device with `SecureRandom`.
- It is wrapped by an Android Keystore AES key
  (`televault.master.v1`, `setUserAuthenticationRequired(false)`), so the raw key
  is never stored in plaintext preferences.
- Optional biometric lock gates the UI; it does not export the key.
- No password, OTP, 2FA password, session key or vault key is logged. `TvLog`
  only logs ids, sizes and error messages; `redact()` masks values.
- `android:allowBackup="false"`, data-extraction rules exclude all app data, and
  the TDLib database is stored under the app sandbox with its own key.

## Threat model

Protected against:

- Telegram servers or channel members reading file contents (ciphertext only).
- Offline theft of the device storage without the Keystore key.
- Silent corruption: every chunk is authenticated and hash-verified.
- Accidental plaintext logging.

Not protected against:

- A compromised OS/root with the app unlocked and Keystore accessible.
- Loss of the Keystore key (factory reset, lock-screen change that invalidates
  keys): old chunks become undecryptable. This is intentional client-side
  encryption, not a bug.
- Telegram account takeover: the attacker sees ciphertext and metadata
  (sizes/timestamps) but not plaintext.
- Traffic analysis and Telegram-side metadata.
- Uninstalling the app or clearing its data in on-device mode: the encrypted
  chunks have no cloud copy and are deleted with the app. Keystore loss has the
  same effect on cloud chunks as described above.

## Secret Chats

Telegram Secret Chats use Telegram's own end-to-end encryption and are
independent from MyCloud's vault. MyCloud stores vault chunks in a normal
private channel so they can be recovered across devices; those chunks are
encrypted client-side by MyCloud. MyCloud does not claim that Secret Chats add
another layer to vault storage.

## Release hygiene

- `android/keystore.properties` contains a local signing password. Move it to
  CI secrets and rotate the key before a public release.
- Telegram API application identifiers are configured by the developer through
  `PTV_TELEGRAM_API_ID` and `PTV_TELEGRAM_API_HASH`. APK values are extractable
  identifiers, not secrets. User passwords, OTPs, sessions and vault keys never
  go in `BuildConfig`.
- Offline media copies are plaintext inside the app-private sandbox so Media3
  can decode them. They are excluded from Android backup and verified by BLAKE3,
  but they are accessible to a rooted/compromised OS while present.
- R8 is enabled for release, with keep rules for JNI/TDLib/Room/ML libraries.
