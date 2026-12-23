# Kapsula Sync Server

Сервер синхронизации для блокнота **Капсула** (PostgreSQL + FastAPI).
Сервер **не хранит** ключи шифрования — все заметки, папки, бэкапы и вложения приходят с устройства уже зашифрованными.

## Быстрый запуск (Docker + PostgreSQL)

```bash
chmod +x install.sh
./install.sh
```

Скрипт сгенерирует пароли/токен (`POSTGRES_PASSWORD`, `KAPSULA_SERVER_TOKEN`), сохранит их в `.env` и поднимет PostgreSQL + сервер на выбранном порту (по умолчанию `8080`).

## Переменные окружения

- `KAPSULA_DATABASE_URL` — строка подключения PostgreSQL (`postgresql://user:pass@host:5432/db`).
- `KAPSULA_WORKERS` — число воркеров `uvicorn` (по умолчанию `2`).
- `KAPSULA_CLOUD_MODE` — `1` отключает `/` и `/download/kapsula.db` (404), оставляя только API.
- `KAPSULA_DEV_MODE` — `1` выводит 6-значные коды подтверждения в лог при отсутствии SMTP (иначе без SMTP возвращается `503`).
- `KAPSULA_SMTP_HOST`, `KAPSULA_SMTP_PORT`, `KAPSULA_SMTP_USER`, `KAPSULA_SMTP_PASSWORD`, `KAPSULA_SMTP_FROM`, `KAPSULA_SMTP_TLS` — настройки SMTP для кодов подтверждения и сброса пароля.
- `KAPSULA_SERVER_TOKEN` — Bearer-токен для v1 self-hosted эндпоинтов (`/api/v1/*`).
- `KAPSULA_AUTO_CAPTURE` — `1` (по умолчанию) автоматически добавляет первое подключившееся устройство в `data/allowed_vaults.txt`.
- `KAPSULA_ALLOWED_VAULTS_FILE` — путь к файлу allowlist (по умолчанию `/data/allowed_vaults.txt`).
- `KAPSULA_FCM_SERVICE_ACCOUNT_FILE` — путь к JSON-файлу сервисного аккаунта Firebase для отправки тихих FCM push-уведомлений о новых изменениях (по умолчанию пусто).
- `KAPSULA_FCM_ENABLED` — явное включение/выключение FCM push (`1`/`0`). По умолчанию включается автоматически, если задан и существует файл `KAPSULA_FCM_SERVICE_ACCOUNT_FILE`.

### FCM push-уведомления (опционально)

Без настроенного сервисного аккаунта Firebase push-уведомления отключены (сервер использует no-op режим), при этом обычная pull-синхронизация продолжает работать без изменений. В push-сообщениях никогда не передаётся содержимое заметок — отправляется только сигнал `sync_changed`, после которого устройства сами забирают зашифрованные данные.

При запуске через `docker-compose.yml` положите JSON-файл сервиса в `server/data/firebase-service-account.json` (эта папка смонтирована в контейнер как `/data`) и задайте в `server/.env`:

```env
KAPSULA_FCM_SERVICE_ACCOUNT_FILE=/data/firebase-service-account.json
KAPSULA_FCM_ENABLED=1
```

## Список разрешённых устройств (`allowed_vaults.txt`)

- Первое устройство, подключившееся с корректным `KAPSULA_SERVER_TOKEN`, **автоматически добавляется** в `data/allowed_vaults.txt` (при `KAPSULA_AUTO_CAPTURE=1`).
- Все последующие устройства отклоняются с `HTTP 403`, пока вы не добавите их вручную.
- Чтобы безопасно добавить второе устройство и не потерять данные существующих:
  1. Попробуйте подключиться с нового устройства один раз.
  2. Скопируйте его `vault_id` из логов: `docker compose logs kapsula-server`.
  3. **Допишите** новую строку в конец `data/allowed_vaults.txt` (например: `<vault_id> # phone-2`), **не удаляя** существующие строки.
  4. Файл перечитывается автоматически — перезапуск контейнера не требуется.
- Удаление строки из `data/allowed_vaults.txt` только блокирует синхронизацию для этого устройства и **не удаляет** его зашифрованные данные с сервера.

## Админ-CLI

```bash
python -m app.admin create-user user@example.com secretpass --plan pro --limit-mb 1024
python -m app.admin set-plan user@example.com --plan free --limit-mb 250 --forever
python -m app.admin set-password user@example.com newsecretpass
python -m app.admin block user@example.com
python -m app.admin unblock user@example.com
python -m app.admin list
```
