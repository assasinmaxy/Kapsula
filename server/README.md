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

## Админ-CLI

```bash
python -m app.admin create-user user@example.com secretpass --plan pro --limit-mb 1024
python -m app.admin set-plan user@example.com --plan free --limit-mb 250 --forever
python -m app.admin set-password user@example.com newsecretpass
python -m app.admin block user@example.com
python -m app.admin unblock user@example.com
python -m app.admin list
```
