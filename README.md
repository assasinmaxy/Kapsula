# Kapsula (Капсула)

Offline-first encrypted Android notebook with nested folders, Trash viewer, Markdown tables, wiki-links, tags, templates, versioned backups, image/audio attachments, and an optional self-hosted sync server.

---

## Why your notes are safe here (plain language)

Imagine a regular paper notebook, but everything written in it is scrambled into a secret alphabet that only you know. That is what Kapsula does with every note.

Here is how it works, without complicated words:

- **The key is born on your phone and never leaves it.** When you create your vault, the app generates a secret key right on your device. It is stored in the phone's secure chip. The key is never sent anywhere — not to the sync server, not to us.
- **The server only stores sealed boxes.** When your notes sync, the server receives them already scrambled (encrypted). For the server your notes look like a pile of sealed metal boxes: it can stack them, sort them, and hand them back to you — but it cannot look inside and cannot read a single word.
- **Nobody can open the boxes without your two secrets.** To restore your notes you need **both** the key **and** your vault password. Even if someone steals your encrypted backup file, or the entire server, or both — all they get is sealed boxes. There is no "master key" hidden anywhere: there is nothing to hack, because the code to the lock exists only in your head and on your phone.
- **You can check it yourself.** The encrypted files use standard OpenSSL encryption. A curious (or advanced) user can download their encrypted archive from the server and try to open it on a computer — it is truly unreadable without your key and password. Instructions are at the bottom of this page.

What this means for you in practice:

1. If you lose your phone, your notes are safe from strangers — they are encrypted.
2. But you are also responsible for your key and password: **we cannot restore them for you.** Keep them somewhere safe (see the first steps below).
3. The PIN code you set is just the lock on the app's door on this phone. It is convenient and quick — but the real protection of your notes is the key + vault password pair.

---

## First steps in the app

1. **Create a vault.** On first launch tap *Create new vault*. The app asks for a **vault password** (minimum 6 characters). This is the password that encrypts your notes. Write it down somewhere safe and keep it separately from the phone — without it not even your own backups can be opened.
2. **Save your key.** The app will show a key string like `KAPSULA-ENC-1-...` and offer to email it to yourself or save it to a file. Do it. The key + your password together are the only way to restore your notes on a new phone if this one is lost. Keep them in different places (for example: key in your email, password in your head/paper notebook).
3. **Set a PIN (optional but recommended).** The PIN unlocks the app on this phone — it is a quick alternative to fingerprint. It does not encrypt anything and is not needed on other devices. If your phone has a fingerprint sensor, you can unlock with it too.
4. **Use it like a normal notebook.** Tap **+** to create notes and folders, write text, add photos, record audio, attach files. The app works fully offline — no account required.

Restoring on a new device: install Kapsula, tap *Restore by key*, paste your saved key (`KAPSULA-ENC-1-...`), enter your vault password — your notes come back.

---

## Syncing between devices: use your own server

Sync is optional. Without it, Kapsula is a fully offline app. If you want automatic backup and several devices with the same notes, run your own sync server. This is the recommended way: **you** own the machine, the server still cannot read anything (see above), and there are no subscription fees.

### Requirements

- Any always-on Linux machine: a home computer, a mini-PC (like a Raspberry Pi), or a rented VPS.
- Docker + Docker Compose plugin.
- ~200 MB of disk space plus room for your notes.

### Quick install (3 commands)

```bash
git clone https://github.com/assasinmaxy/Kapsula.git
cd Kapsula/server
chmod +x install.sh && ./install.sh
```

The installer asks for a port (default `8080`), generates strong database passwords and a server token into the `.env` file, then builds and starts two containers: PostgreSQL and the Kapsula server.

When it finishes, it prints the server address and the generated `KAPSULA_SERVER_TOKEN`.

### Connect the Android app

1. Open Kapsula → **Settings** → sync section → **My server**.
2. Enter the server **IP or hostname** (without `http://` or `https://`).
3. Enter the **port** (optional — defaults to `443`).
4. Paste the server token (from the server's `.env` file, variable `KAPSULA_SERVER_TOKEN`), or generate a new strong token in the app when setting up a new server.
5. Tap **Test**, then **Save**.

Notes:

- Self-hosted connections use **HTTPS**. Put your sync server behind a reverse proxy with TLS (nginx, Caddy, Traefik) and forward port `443` (or your custom HTTPS port).
- For home-only access, a VPN like Tailscale/WireGuard keeps traffic private.
- **Device allowlist (`data/allowed_vaults.txt`):** the first device that connects with your token is automatically added (`KAPSULA_AUTO_CAPTURE=1` by default). Subsequent devices receive HTTP 403 until you add them manually: try connecting once, copy the device's `vault_id` from `docker compose logs kapsula-server`, and **append** a line like `<vault_id> # phone-2` to `data/allowed_vaults.txt` without deleting existing lines (reloads automatically, no restart needed). Removing a line only blocks sync for that device and does not delete encrypted data from the server.

### Optional: instant sync via FCM push notifications

The server and Android app support optional silent Firebase Cloud Messaging (FCM) signals (`sync_changed`) so other devices pull updates right away. **No note content is ever sent through Firebase** — devices always fetch encrypted data from your server.

Without Firebase credentials, push notifications stay disabled (no-op) and regular sync on editor exit, app open, and periodic background sync continues to work normally.

To enable FCM:

1. Copy the Firebase service-account JSON into `server/data/firebase-service-account.json`, then set the server (`server/.env`) values:
   ```env
   KAPSULA_FCM_SERVICE_ACCOUNT_FILE=/data/firebase-service-account.json
   KAPSULA_FCM_ENABLED=1
   ```
2. Android build: add your Firebase project's `google-services.json` (or equivalent Firebase string resources).

### Optional: cloud mode with user accounts (email registration)

By default the self-hosted server is a personal vault. If you want to let several people register with email confirmation (each with their own storage quota, 250 MB by default), enable cloud mode in the server's `.env`:

```env
KAPSULA_CLOUD_MODE=1
KAPSULA_SMTP_HOST=smtp.gmail.com
KAPSULA_SMTP_PORT=587
KAPSULA_SMTP_USER=your.address@gmail.com
KAPSULA_SMTP_PASSWORD=<gmail-app-password>
KAPSULA_SMTP_FROM=your.address@gmail.com
KAPSULA_SMTP_TLS=1
```

Then restart with `docker compose up -d`. Users register in the app with an email + password and confirm with a 6-digit code sent to their inbox. Accounts can be managed on the server with the admin CLI:

```bash
docker compose exec kapsula-server python -m app.admin list
docker compose exec kapsula-server python -m app.admin set-plan user@example.com --plan free --limit-mb 250 --forever
docker compose exec kapsula-server python -m app.admin block user@example.com
```

### Everyday server maintenance

```bash
cd Kapsula/server
docker compose ps          # check it is running
docker compose logs -f     # view logs
docker compose restart     # restart
docker compose down        # stop (data stays in ./data and the postgres volume)
docker compose up -d --build   # update after pulling new code
```

Your encrypted data lives in `server/data/` and the PostgreSQL volume. Backing that folder up is enough — but remember, it is all sealed boxes: restoring still requires each user's key and password.

---

## Decrypting without the app (OpenSSL CLI)

Both password-protected exported keys and encrypted vault snapshots (exported from the app or downloaded from the sync server) can be decrypted on any Linux/macOS/Windows machine with OpenSSL 3.x / 1.1.1+.

Vault archives (`schema_version = 2`) use **two-factor layered OpenSSL encryption** (inner layer: master key, outer layer: vault password), so having only the master key without the password is not enough to decrypt the archive:

### 1. Decrypt the password-protected master key (`kapsula-key.enc.txt`)

```bash
KEY=$(grep -m1 '^KAPSULA-ENC-1-' kapsula-key.enc.txt | sed 's/^KAPSULA-ENC-1-//' | base64 -d | \
  openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256)
```

Enter your vault password when prompted. This extracts the `KAPSULA-1-...` master key into `$KEY`.

### 2. Two-factor decrypt of the database archive (`kapsula-vault.enc` or `<vault_id>.enc`)

```bash
openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 \
  -in kapsula-vault.enc | \
openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 \
  -pass pass:"$KEY" \
  -out kapsula-vault.json
```

Enter your vault password when prompted (for the outer layer); `$KEY` decrypts the inner layer. The output is a UTF-8 JSON file containing all folders, notes, and metadata.

---

## Downloads

Signed Android release APKs are published on [GitHub Releases](https://github.com/assasinmaxy/Kapsula/releases).

## Project structure

- `android/` — Android app (Kotlin, Jetpack Compose, Material 3, Room, WorkManager, BiometricPrompt, minSdk 26 / targetSdk 35).
- `server/` — FastAPI + PostgreSQL sync server in Docker with `install.sh` (see `server/README.md` for all environment variables and the admin CLI).
- `SPEC.md` — original technical specification.

## Building the Android release APK

Configure release signing in a file outside git (e.g. `~/.config/kapsula/signing.properties` with `storeFile`, `storePassword`, `keyAlias`, `keyPassword`) and set `KAPSULA_SIGNING_PROPS`:

```bash
cd android
KAPSULA_SIGNING_PROPS=~/.config/kapsula/signing.properties \
  ./gradlew testDebugUnitTest assembleRelease --no-daemon
```
