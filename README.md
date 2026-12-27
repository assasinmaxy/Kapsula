# Kapsula

Offline-first encrypted Android notebook with nested folders, Trash viewer, Markdown tables, wiki-links, tags, templates, versioned backups, image/audio attachments, and optional sync.

## How encryption works

Every note is encrypted locally on your device before it hits disk or the network:

- **Keys never leave the phone.** When you create a vault, Kapsula generates a master key on your device and stores it in Android Keystore.
- **Sync servers see ciphertext only.** Even someone with full access to the server cannot read your notes.
- **Two secrets are needed to decrypt.** Restoring a backup outside the app requires both the exported key (`KAPSULA-ENC-1-...`) and your vault password. There is no master key or recovery backdoor.
- **Standard OpenSSL format.** You can verify the encryption yourself by downloading the `.enc` archive and decrypting it locally with the `openssl` CLI (commands below).

Keep your key and vault password in separate places. The app cannot recover them if lost. The PIN code only locks the app on the current phone; it does not encrypt data and is not used on other devices.

## First steps in the app

1. **Create a vault.** On first launch tap *Create new vault* and choose a **vault password**. This password encrypts your exported key and backups.
2. **Save your key.** Copy the generated `KAPSULA-ENC-1-...` key to a file or email it to yourself. To restore on a new device, you need both the key and your vault password, so store them separately.
3. **Set a PIN (optional).** The PIN is a quick local unlock fallback if fingerprint is unavailable (4 digits minimum; 6+ recommended, 8+ best).
4. **Start writing.** Tap **+** to create notes and folders, add photos, record audio, or attach files. Everything works offline without an account.

To restore on another phone, install Kapsula, tap *Restore by key*, paste `KAPSULA-ENC-1-...`, and enter your vault password.

## Syncing between devices

Sync is optional and disabled by default. To self-host your own sync server and connect the Android app to it, follow the full setup and connection guide in [Kapsula-server](https://github.com/assasinmaxy/Kapsula-server).

## Decrypting without the app (OpenSSL CLI)

Exported keys and `.enc` vault snapshots can be decrypted on Linux, macOS, or Windows with OpenSSL 1.1.1+ or 3.x.

Vault archives (`schema_version = 2`) use two-layer OpenSSL encryption (master key inside, vault password outside), so both are required:

### 1. Decrypt the exported master key (`kapsula-key.enc.txt`)

```bash
KEY=$(grep -m1 '^KAPSULA-ENC-1-' kapsula-key.enc.txt | sed 's/^KAPSULA-ENC-1-//' | base64 -d | \
  openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256)
```

Enter your vault password when prompted. `$KEY` will hold the `KAPSULA-1-...` master key.

### 2. Decrypt the database archive (`kapsula-vault.enc` or `<vault_id>.enc`)

```bash
openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 \
  -in kapsula-vault.enc | \
openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 \
  -pass pass:"$KEY" \
  -out kapsula-vault.json
```

Enter your vault password when prompted. The resulting `kapsula-vault.json` contains your decrypted folders, notes, and metadata.

## Downloads

Signed Android release APKs are on [GitHub Releases](https://github.com/assasinmaxy/Kapsula/releases).

## Project structure

- `android/`: Android app (Kotlin, Jetpack Compose, Material 3, Room, WorkManager, BiometricPrompt, minSdk 26 / targetSdk 35).

## Building the Android release APK

Put release signing details outside git (for example `~/.config/kapsula/signing.properties` with `storeFile`, `storePassword`, `keyAlias`, `keyPassword`) and pass `KAPSULA_SIGNING_PROPS`:

```bash
cd android
KAPSULA_SIGNING_PROPS=~/.config/kapsula/signing.properties \
  ./gradlew testDebugUnitTest assembleRelease --no-daemon
```

## License

Kapsula is licensed under the [GNU Affero General Public License v3.0 (AGPL-3.0)](LICENSE).
