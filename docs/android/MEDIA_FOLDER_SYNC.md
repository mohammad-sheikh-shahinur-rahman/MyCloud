# MyCloud media playback, offline cache, and folder backup

## Playback

MyCloud uses AndroidX Media3 ExoPlayer with a `MediaSessionService`. It exposes
background notification/lock-screen transport controls, queue controls, audio
focus and noisy-route handling. Audio uses device-supported decoders; common
formats include MP3, AAC/M4A, FLAC, WAV, Ogg and Opus when the device has a
compatible decoder. Codec support is device/OS dependent, not universal.

Video playback uses Media3's device decoders, seeking, speed, landscape mode,
brightness/volume controls, audio/subtitle track selection and Android Picture
in Picture on API 26+. Unsupported codecs surface a playback error rather than
pretending to play. Playback history and resume position are persisted in Room.

Playback is available for vault audio/video files. The music/video tabs operate
on the MyCloud vault library; local MediaStore audio ingestion is not included
in this build. A cloud-only file is first retrieved from Telegram, authenticated
per chunk and checked against its full-file BLAKE3 hash, then made available to
the player. The player queue is editable for the current session, but saved,
named playlists are not implemented. There is no custom media server.

## On-device mode (no Telegram account)

The welcome screen offers **Use MyCloud without Telegram**. This is a real vault,
not a demo: imports and camera-roll/folder backups are chunked, sealed with the
same native AES-256-GCM/BLAKE3 pipeline, and written to the app-private
`noBackupFilesDir/localvault` directory. Room still indexes the files, so Home,
Photos, Videos, Music, Files, search, playback, verification, offline copies and
deletion work normally. No TDLib client is created and no network call is made.

Local mode has no cloud copy: clearing app data or uninstalling MyCloud deletes
those files. Telegram can be connected later from Settings → Account; existing
on-device files stay on the device and remain readable. In local mode, deleting
a vault file removes only the on-device chunks (and its plaintext playback
cache); there is nothing remote to delete.

## Offline copies

- WorkManager performs persistent, retryable offline downloads.
- Plain media files are stored under app-private, non-backed-up
  `noBackupFilesDir/offline` because standard Media3 decoders need seekable media
  bytes. This is Android sandbox storage, not separately encrypted at rest; a
  rooted/compromised OS can read it. Telegram cloud chunks remain
  client-side-encrypted when that setting is enabled.
- Room stores the file ID, local path, size, verified BLAKE3, download time and
  playback resume state. Removing an offline copy deletes only that local file
  and Room row; it does not delete Telegram messages.
- Settings → Offline storage sets the cache cap. Least-recently played copies
  are evicted first when space is needed; the just-requested copy is retained
  even if it alone exceeds the configured cap.

## Folder backup

Folder Sync uses Android's Storage Access Framework. Users pick every tree they
want to grant; MyCloud does not enumerate or assume access to restricted Android
folders. Persistable URI permission is retained for WorkManager jobs. Each tree
has independent enabled/automatic, Wi-Fi/mobile-network, charging, media-type,
subfolder, duplicate-detection and sync-mode options.

Backup Mode is the default. It scans selected trees, compares stored metadata,
hashes changed/new content with the native BLAKE3 implementation, reuses
unchanged files, recognizes content-identical renames when possible, and uploads
new/modified content through the existing vault (the Telegram vault, or the
encrypted on-device vault when on-device mode is enabled). WorkManager
constraints and retry policy survive app/device restarts. Missing local files are
marked in Room; they are **never** deleted from Telegram. Manual Only runs only
when the user requests a scan.

**Two-Way Sync is not implemented in this build.** It is intentionally not
exposed as a selectable mode: reliable cross-device conflict resolution needs a
shared folder manifest and a user-confirmation flow. MyCloud does not silently
overwrite local files or delete cloud files. Do not describe Backup Mode as
two-way synchronization.
