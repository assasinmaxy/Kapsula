# Kapsula (Капсула)

Offline-first encrypted Android notebook with folder hierarchy, versioned backups, image attachments, Markdown tables, and optional self-hosted Docker sync server.

## What's New in v1.1.0

- **Password-protected keys & standard OpenSSL offline decryption:** exported master keys and encrypted vault snapshots use standard OpenSSL `AES-256-CBC` with `PBKDF2WithHmacSHA256` (`600,000` iterations, `Salted__` header). You can decrypt both the key and the vault database without the app using the standard `openssl` CLI.
- **Security audit improvements:** PIN derivation upgraded to `PBKDF2WithHmacSHA256` (`600,000` iterations) with brute-force lockout after 5 failed attempts; master key stays wrapped in `AndroidKeyStore` (`AES-256-GCM`); `FLAG_SECURE` protects key display screens; temporary secret buffers are zeroed after use.
- **Editor formatting toolbar & tables:** buttons for **Bold**, **Underline**, **Bullet list** (`•`), **Numbered list** (`1.`), **Insert table**, **Add column**, **Add row**, plus full Markdown table rendering in Preview.
- **Image & photo attachments:** attach images from the gallery or take a photo with the camera; all attachments are encrypted on disk with AES-256-GCM.
- **Streamlined main screen UI:** removed the top-bar folder button; tapping the bottom `+` button opens a menu to choose between **New note** and **New folder**. Folder rows no longer display nesting level or the "Folder" subtitle.
- **Localization (EN default + RU):** follows the device language with English as default fallback — including the app installer label (`Kapsula` by default, `Капсула` for Russian locale).
- **Zero-knowledge sync without server key prompt:** removed the unnecessary server access token field from app sync settings; only the encrypted database and OpenSSL-encrypted vault snapshot are synced.
- **Easy encrypted DB download from server:** the server provides a web page (`GET /`) and direct download endpoints for encrypted vault snapshots (`/download/snapshots/<vault>.enc`) and the raw encrypted SQLite file (`/download/kapsula.db`).
- **Signed release APK:** built as signed `kapsula-v1.1.0.apk` without `debug` in the filename or manifest.
- **Fixed crash on "Save key to file":** safe background/fallback file saving (`SafeFileSaver`) and state preservation across activity switches.

## Key Features

- **On-device encryption (AES-256-GCM):** the master key is generated on the device and stored wrapped by `AndroidKeyStore`. The sync server never receives your key or password and cannot decrypt your notes.
- **Vault transfer & recovery:** export/save your key (plaintext `KAPSULA-1-...` or OpenSSL password-protected `kapsula-key.enc.txt`) during onboarding or in Settings, and restore the vault on a new device.
- **App lock:** fingerprint (`BiometricPrompt`) and fallback PIN with lockout protection.
- **Folder hierarchy:** up to 100 nesting levels, up to 1,000 notes and 1,000 subfolders per level.
- **Editor & Preview:** formatting toolbar, Markdown tables, bullet/numbered lists, checklists, links, and encrypted image/camera attachments.
- **Hidden backups:** automatic pre-edit backups (default 3, configurable) with history inspection and one-tap restore in note properties.
- **Offline & auto-sync:** works completely offline; optional background auto-sync (`WorkManager`) merges simultaneous edits with `git`-style conflict markers and timestamps.
- **Import & export:** import/export notes, folders, or the entire vault as `.md`/`.txt`, or export a portable OpenSSL-encrypted `.enc` vault snapshot.

## Decrypting Without the App (OpenSSL CLI)

Both password-protected exported keys and encrypted vault snapshots (exported from the app or downloaded from the sync server) can be decrypted on any Linux/macOS/Windows machine with OpenSSL 3.x / 1.1.1+:

### 1. Decrypt an encrypted database snapshot (`kapsula-vault.enc` or `<vault_id>.enc`)

```bash
openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 \
  -in kapsula-vault.enc \
  -out kapsula-vault.json
```

Enter your vault password when prompted. The output is a UTF-8 JSON file containing all folders, notes, and metadata.

### 2. Decrypt a password-protected master key file (`kapsula-key.enc.txt`)

```bash
grep '^U2FsdGVkX1' kapsula-key.enc.txt | base64 -d | \
  openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256
```

This prints the raw `KAPSULA-1-...` master key.

## Project Structure

- `android/` — Android app (Kotlin, Jetpack Compose, Material 3, Room, WorkManager, BiometricPrompt, minSdk 26 / targetSdk 35).
- `server/` — FastAPI + SQLite (WAL) sync server in Docker with `install.sh`.
- `SPEC.md` — original technical specification.

## Quick Start: Sync Server (Docker)

```bash
cd server
chmod +x install.sh
./install.sh
```

The script launches `kapsula-server` on port `8080` with zero-knowledge encrypted storage in `server/data/`:

- Open `http://<SERVER_IP>:8080/` in a browser to download your encrypted vault snapshot (`/download/snapshots/<vault_id>.enc`) or raw encrypted SQLite database (`/download/kapsula.db`).
- In the Android app go to **Settings**, enter `http://<SERVER_IP>:8080`, tap **Test**, then **Save**. No server access key is required by default (an optional `KAPSULA_SERVER_TOKEN` env var can still be configured on the server if desired).

## Building the Android Release APK

Configure release signing in a file outside git (e.g. `~/.config/kapsula/signing.properties` with `storeFile`, `storePassword`, `keyAlias`, `keyPassword`) and set `KAPSULA_SIGNING_PROPS`:

```bash
cd android
KAPSULA_SIGNING_PROPS=~/.config/kapsula/signing.properties \
  gradle testDebugUnitTest assembleRelease --no-daemon
```

Signed release APK output: `android/app/build/outputs/apk/release/kapsula-v1.1.0.apk`.
