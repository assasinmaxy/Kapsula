# Privacy Policy — Kapsula

**Effective date / Дата вступления в силу:** 2026-12-28
**Contact / Контакты:** `support@kapsula-notes.ru`

---

## English

Kapsula is a personal note-taking and backup application designed to store notes locally on your device. Optional synchronization can be used with your own self-hosted server (`Kapsula-server`) or the optional Kapsula Cloud service (`https://cloud.kapsula-notes.ru`).

### 1. Data We Process

- **Local-only mode:** All notes, folders, attachments, and audio recordings remain strictly on your device. We do not collect or transmit them.
- **Self-hosted mode (`Kapsula-server`):** Your data is transmitted only to the server you configure and control.
- **Optional Kapsula Cloud mode:**
  - **Email address** (used for account registration, email verification, password reset, and service notifications).
  - **Password hash** (stored using Argon2; plaintext passwords are never stored).
  - **Encrypted vault content** (notes, folders, note backups, and encrypted attachments). Content is encrypted on your device before upload; the cloud server does not hold your encryption key and cannot decrypt your notes.
  - **Technical metadata** (active device identifiers/names, last seen timestamp, storage usage, and rolling 30-day traffic counters to enforce plan quotas).
  - **Consent record** (timestamp and version of the Privacy Policy / Terms accepted during registration).
  - **Optional push token** (Firebase Cloud Messaging token, only if push sync notifications are enabled).
- **Microphone (`RECORD_AUDIO`):** Used only when you actively record an audio note. Audio files stay local unless you enable synchronization.

### 2. Data Storage Location (Russian Federation)

Primary account and cloud synchronization databases for Kapsula Cloud are stored on servers located in the Russian Federation (in accordance with Federal Law No. 152-FZ "On Personal Data").

### 3. How We Use Data

- To provide account access, email verification, password recovery, and encrypted synchronization between your devices.
- To enforce storage and rolling 30-day traffic quotas and prevent abuse.
- We do **not** sell, rent, or share personal data with advertisers or data brokers.

### 4. Account & Data Deletion

You can permanently delete your Kapsula Cloud account and all associated cloud data directly in the app:
**Settings → Synchronization → Cloud → Delete account**.

Deletion immediately removes your account, devices, verification codes, traffic counters, encrypted notes, folders, backups, and attachments from the active cloud database. Local notes stored on your phone are not deleted. Encrypted off-site backups expire automatically according to the backup rotation schedule (7 days).

You may also request deletion by emailing `support@kapsula-notes.ru` from the registered email address.

### 5. Changes to This Policy

When this policy changes, the effective date above is updated. Current version: `https://kapsula-notes.ru/privacy`.

---

## Русский

Kapsula — приложение для личных заметок и резервного копирования с локальным хранением данных на устройстве. По желанию можно включить синхронизацию со своим сервером (`Kapsula-server`) или с облачным сервисом Kapsula Cloud (`https://cloud.kapsula-notes.ru`).

### 1. Какие данные обрабатываются

- **Локальный режим:** все заметки, папки, вложения и аудиозаписи хранятся только на вашем устройстве и никуда не передаются.
- **Свой сервер (`Kapsula-server`):** данные передаются только на указанный вами сервер под вашим управлением.
- **Облачный режим (Kapsula Cloud):**
  - **Адрес электронной почты (email)** — для регистрации, подтверждения аккаунта, восстановления пароля и служебных уведомлений.
  - **Хеш пароля** (Argon2; пароль в открытом виде не хранится).
  - **Зашифрованные данные хранилища** (заметки, папки, резервные копии заметок и вложения). Данные шифруются на устройстве до отправки; сервер не имеет ключа шифрования и не может их расшифровать.
  - **Технические метаданные** (идентификаторы и названия подключённых устройств, время последней активности, объём занятого хранилища и счётчик трафика за скользящие 30 дней для соблюдения лимитов тарифа).
  - **Сведения о согласии** (дата/время и версия Политики конфиденциальности и Пользовательского соглашения при регистрации).
  - **Опциональный push-токен** (FCM), если включены уведомления о синхронизации.
- **Микрофон (`RECORD_AUDIO`):** используется исключительно при записи аудиозаметки по вашему действию.

### 2. Место хранения данных (РФ)

Первичные базы данных аккаунтов и облачной синхронизации Kapsula Cloud размещаются на серверах на территории Российской Федерации (в соответствии с Федеральным законом № 152-ФЗ «О персональных данных»).

### 3. Цели обработки

- Предоставление доступа к аккаунту, подтверждение почты, восстановление пароля и синхронизация между вашими устройствами.
- Контроль лимитов хранилища и трафика за 30 дней, защита от злоупотреблений.
- Мы **не** продаём и **не** передаём персональные данные рекламным сетям и третьим лицам.

### 4. Удаление аккаунта и данных

Вы можете полностью удалить свой аккаунт Kapsula Cloud и все облачные данные прямо в приложении:
**Настройки → Синхронизация → Облако → Удалить аккаунт**.

Удаление немедленно стирает учётную запись, список устройств, коды подтверждения, счётчики трафика, зашифрованные заметки, папки, бэкапы и вложения из рабочей базы облака. Локальные заметки на телефоне при этом сохраняются. Зашифрованные резервные копии сервера автоматически удаляются по истечении срока ротации (7 дней).

Также можно отправить запрос на удаление на адрес `support@kapsula-notes.ru` с почты, привязанной к аккаунту.

### 5. Изменения политики

При обновлении документа изменяется дата вступления в силу выше. Актуальная версия всегда доступна по адресу `https://kapsula-notes.ru/privacy`.
