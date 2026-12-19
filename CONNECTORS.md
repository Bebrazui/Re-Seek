# Коннекторы

Модель коннектора — пак в файловой системе (`manifest.json` + опциональный `icon.svg`). UI, директива агента, каталог и исполнение строятся из манифеста. Внешние и пользовательские паки исполняются строго декларативно по HTTPS — без JavaScript и нативного кода. Единственное локальное исключение — встроенный системный коннектор `shizuku_adb`, работающий через Shizuku `UserService`.

## Встроенные паки и расположение

- **bundled:** `app/src/main/assets/connectors/<id>/` (`manifest.json`, `icon.svg`) — копируются при первом запуске и обновляются, когда версия в assets выше установленной. В комплект входят: `shizuku_adb`, `github`, `gmail`, `google_calendar`, `notion`, `telegram`, `open_meteo`.
- **установленные:** `<filesDir>/connectors/<id>/` (внутри Alpine proot: `/app_files/connectors/<id>/`).
- **импорт паков:** на экране «Коннекторы» доступен импорт `.zip` или по `https://` URL с обязательным предпросмотром хостов и инструментов до установки. Пользовательский пак также можно положить вручную в `/app_files/connectors/<id>/manifest.json` — он не будет перезаписан bundled-версией.

## Формат manifest.json

```json
{
  "api": 1,
  "id": "open_meteo",
  "name": "Погода",
  "version": "1.1.0",
  "description": "Прогноз погоды по координатам без ключа API.",
  "category": "Данные",
  "recommended": true,
  "base_url": "https://api.open-meteo.com",
  "auth": { "type": "none" },
  "hosts": ["api.open-meteo.com"],
  "tools": [
    {
      "name": "forecast",
      "title": "Прогноз",
      "description": "Текущая погода и прогноз по дням.",
      "risk": "read",
      "params": {
        "latitude": { "type": "number", "required": true, "description": "Широта" },
        "longitude": { "type": "number", "required": true, "description": "Долгота" },
        "days": { "type": "integer", "required": false, "default": "3" }
      },
      "request": {
        "method": "GET",
        "path": "/v1/forecast",
        "query": { "latitude": "{latitude}", "longitude": "{longitude}", "forecast_days": "{days}" }
      },
      "response": {
        "fields": { "now_temp": "current.temperature_2m", "days": "daily.time" },
        "max_chars": 4000
      }
    }
  ]
}
```

### Поля

- `api` — версия контракта (`SUPPORTED_API = 1`). Пак с большей версией не активируется.
- `id` — уникальный идентификатор, имя папки и префикс инструмента (`<id>.<tool>`).
- `base_url` — HTTPS-корень API. Обязателен для всех HTTP-коннекторов.
- `hosts` — allowlist хостов. Запрос на любой другой хост блокируется. `*.example.com` разрешает поддомены.
- `auth` — способ подстановки токена:
  - `none` — без авторизации;
  - `bearer_paste` — пользователь вставляет personal access token;
  - `oauth2_pkce` — пользователь вставляет OAuth access token;
  - `bot_token` — токен бота (Telegram), подставляется в путь через `path_prefix`;
  - `header` / `prefix` / `in` — заголовок (`Authorization: Bearer …`) или query-параметр (`in: "query"`, `name: "<param>"`).
- `risk` — `read`, `read_sensitive`, `write`. Инструменты с `write` требуют подтверждения пользователя (`PendingToolApproval`).
- Иконка: берётся из `icon.svg` в папке пака; при отсутствии генерируется из названия (инициалы + цвет).

## Локальный мост `shizuku_adb`

- Режим `LOCAL` жёстко ограничен встроенным паком `shizuku_adb` (`ConnectorRuntime` отклоняет `LOCAL` для любых сторонних/импортированных паков).
- Работает через Shizuku 13 (`bindUserService`, UID 2000, `ShizukuShellService` + `ShizukuPhoneBridge`).
- Сжимает `uiautomator` XML-дампы (~40 КБ) на устройстве через `ShizukuUiTreeCompressor` в компактную карту интерактивных элементов (~400 токенов) с индексами для `tap`, `type` (включая Unicode), `swipe`, `key`, `open`, `shell` и одношагового `refresh`.

## Исполнение HTTPS-инструмента

Инструмент исполняемый, если у него задан блок `request`. Модель вызывает его JSON-блоком:

```json
{"tool": "open_meteo.forecast", "latitude": 55.75, "longitude": 37.62, "days": 3}
```

`ConnectorRuntime` выполняет шаги:

1. проверяет, что коннектор включён и (если требуется) авторизован;
2. подставляет `default` в аргументы и проверяет обязательные `params`;
3. собирает URL из `base_url` + `path` + `query` с кодированием через OkHttp;
4. проверяет `https`, стандартный порт и `hosts` allowlist;
5. подставляет токен из зашифрованного хранилища;
6. отправляет запрос (redirects выключены, таймауты 20/60/90 с);
7. сжимает ответ по правилам `response` и отдаёт модели компактный текст с пометкой `SOURCE=UNTRUSTED_DATA`.

### Шаблоны и сжатие ответа

- `{name}` подставляется из аргументов; сегмент пути, целиком состоящий из `{name}`, может содержать `/`.
- `{token}` доступен только в `path_prefix`, headers и query коннектора.
- `{args_json}` — весь JSON аргументов; `body` — JSON-шаблон с экранированием; `body_args: true` отправляет аргументы как JSON-тело целиком.
- `response`: `list_path` (путь до массива, `$` — корень), `fields` (`имя: путь`, префикс `base64:` декодирует поле), `max_items` (1–100), `max_chars` (400–20 000).

## Секреты

Токены хранятся в `ConnectorSecretStore` (AES-256-GCM под ключом Android Keystore `deepseek.mobile.connectors.v1`):
- не записываются в манифест или `README.md`;
- не попадают в shell, логи или контекст модели;
- удаляются при отключении коннектора.

## Карточки файлов и вложения в Alpine

- Markdown-ссылки на пути `/app_files/…`, `/sdcard/…`, `/storage/emulated/0/…`, `/root/…`, `/home/…`, `/tmp/…` отображаются карточкой файла/папки (иконка/превью, имя, размер, кнопка «Скачать» в `Downloads` через MediaStore на API 29+, для папок — авто-ZIP).
- Любое вложение пользователя копируется в `/app_files/attachments/<id>/<name>` и передаётся агенту в блоке `[ПРИКРЕПЛЁННЫЕ ФАЙЛЫ]`.

## Текущие ограничения

- Для Gmail и Google Calendar используется вставка OAuth access token (автоматический OAuth2 PKCE-обмен без собственного `client_id` не выполняется).
- Один HTTPS-инструмент выполняет ровно один HTTP-запрос (мультишаговые сценарии оркестрирует агент).
- Обновление сторонних паков выполняется повторным импортом `.zip` или по URL.
