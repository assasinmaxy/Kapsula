# Kapsula (Капсула)

Offline-first encrypted Android notebook with nested folders, Trash viewer, Markdown tables, wiki-links, tags, templates, versioned backups, image/audio attachments, and an optional self-hosted sync server.

## How encryption works

Every note is encrypted locally on your device before it hits disk or the network:

- **Keys never leave the phone.** When you create a vault, Kapsula generates a master key on your device and stores it in Android Keystore. The sync server never receives this key.
- **The server sees ciphertext only.** Sync uploads encrypted snapshots and attachments, so even someone with full access to the server cannot read your notes.
- **Two secrets are needed to decrypt.** Restoring a backup outside the app requires both the exported key (`KAPSULA-ENC-1-...`) and your vault password. There is no master key or recovery backdoor on the server.
- **Standard OpenSSL format.** You can verify the encryption yourself by downloading the `.enc` archive and decrypting it locally with the `openssl` CLI (commands below).

Keep your key and vault password in separate places. The app cannot recover them if lost. The PIN code only locks the app on the current phone; it does not encrypt data and is not used on other devices.

## First steps in the app

1. **Create a vault.** On first launch tap *Create new vault* and choose a **vault password** (at least 6 characters). This password encrypts your notes and exported key file.
2. **Save your key.** Copy the generated `KAPSULA-ENC-1-...` key to a file or email it to yourself. To restore on a new device, you need both the key and your vault password, so store them separately.
3. **Set a PIN (optional).** The PIN is a quick local unlock fallback if fingerprint is unavailable.
4. **Start writing.** Tap **+** to create notes and folders, add photos, record audio, or attach files. Everything works offline without an account.

To restore on another phone, install Kapsula, tap *Restore by key*, paste `KAPSULA-ENC-1-...`, and enter your vault password.

## Syncing between devices (self-hosted server)

Sync is optional. If you want automatic backup and sync across devices, you can run your own server with Docker.

### Requirements

- A Linux machine (home server, Raspberry Pi, or VPS)
- Docker with the Docker Compose plugin
- ~200 MB of disk space plus room for notes and attachments

### Quick install

```bash
git clone https://github.com/assasinmaxy/Kapsula.git
cd Kapsula/server
chmod +x install.sh && ./install.sh
```

The script asks for a port (default `8080`), generates database credentials and `KAPSULA_SERVER_TOKEN` in `.env`, then builds and starts PostgreSQL and the Kapsula server container. Once finished, it prints the server address and the generated token.

### Connect the Android app

1. Open Kapsula, go to **Settings**, open the sync section, and select **My server**.
2. Enter the server **IP or hostname** (without `http://` or `https://`).
3. Enter the **port** (optional, defaults to `443`).
4. Paste `KAPSULA_SERVER_TOKEN` from `server/.env`, or generate a new token in the app when setting up a fresh server.
5. Tap **Test**, then **Save**.

A few things to keep in mind:

- Self-hosted connections use **HTTPS**. Put the server behind a TLS reverse proxy (nginx, Caddy, or Traefik) on port `443` (or a custom port), or keep traffic inside a VPN such as Tailscale or WireGuard.
- **Device allowlist (`data/allowed_vaults.txt`):** the first device connecting with your token is added automatically (`KAPSULA_AUTO_CAPTURE=1` by default). Additional devices receive HTTP 403 until you add them. Try connecting once from the new device, grab its `vault_id` from `docker compose logs kapsula-server`, and append `<vault_id> # phone-2` to `data/allowed_vaults.txt` without removing existing lines. The file reloads automatically without a container restart. Removing a line blocks sync for that device without deleting its encrypted data on the server.

### Instant sync with FCM push notifications (optional)

Both the server and Android app support silent Firebase Cloud Messaging (`sync_changed`) pings so other devices pull changes right away. Note content is never sent over Firebase; devices still fetch encrypted data directly from your server.

Without Firebase credentials, push stays disabled (no-op) and sync falls back to editor-exit, app-open, and periodic background runs.

To enable FCM:

1. Put your Firebase service-account JSON at `server/data/firebase-service-account.json` and update `server/.env`:
   ```env
   KAPSULA_FCM_SERVICE_ACCOUNT_FILE=/data/firebase-service-account.json
   KAPSULA_FCM_ENABLED=1
   ```
2. Add your `google-services.json` (or matching Firebase string resources) to the Android build.

### Multi-user cloud mode (optional)

By default, the server acts as a personal sync endpoint. To allow multiple accounts with email verification and a 250 MB default quota, enable cloud mode in `server/.env`:

```env
KAPSULA_CLOUD_MODE=1
KAPSULA_SMTP_HOST=smtp.gmail.com
KAPSULA_SMTP_PORT=587
KAPSULA_SMTP_USER=your.address@gmail.com
KAPSULA_SMTP_PASSWORD=<gmail-app-password>
KAPSULA_SMTP_FROM=your.address@gmail.com
KAPSULA_SMTP_TLS=1
```

Restart with `docker compose up -d`. Users can then sign up with email and a 6-digit verification code. Manage accounts via the admin CLI:

```bash
docker compose exec kapsula-server python -m app.admin list
docker compose exec kapsula-server python -m app.admin set-plan user@example.com --plan free --limit-mb 250 --forever
docker compose exec kapsula-server python -m app.admin block user@example.com
```

### Server maintenance

```bash
cd Kapsula/server
docker compose ps              # check container status
docker compose logs -f         # follow logs
docker compose restart         # restart services
docker compose down            # stop containers (data stays in ./data and the postgres volume)
docker compose up -d --build   # rebuild after git pull
```

Encrypted snapshots and attachments live in `server/data/` and the PostgreSQL volume.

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

- `android/`: Android app (Kotlin, Jetpack Compose, Material 3, Room, WorkManager, BiometricPrompt, minSdk 26 / targetSdk 35)
- `server/`: FastAPI + PostgreSQL sync server with Docker setup and `install.sh` (see `server/README.md` for all env vars and admin commands)
- `SPEC.md`: initial technical specification

## Building the Android release APK

Put release signing details outside git (for example `~/.config/kapsula/signing.properties` with `storeFile`, `storePassword`, `keyAlias`, `keyPassword`) and pass `KAPSULA_SIGNING_PROPS`:

```bash
cd android
KAPSULA_SIGNING_PROPS=~/.config/kapsula/signing.properties \
  ./gradlew testDebugUnitTest assembleRelease --no-daemon
```
