# DeepSeek Android (`2.10.1`–`2.10.4`) — спецификация протокола для Re:seek

> Контракты восстановлены по декомпиляции официального APK `com.deepseek.chat` (`2.10.1` / `304`), проверены на паритет с `2.10.4` (`310`) и подтверждены в реальной работе клиента **Re:seek** (`v0.5.0`). Серверные политики, лимиты и remote-config могут меняться на стороне DeepSeek независимо от версии APK.

## 1. Исходный артефакт и паритет версий

| Поле | Подтверждённое значение |
|---|---|
| Package ID | `com.deepseek.chat` |
| Базовый разбор | `2.10.1` (`versionCode 304`) |
| Актуальная сверка | `2.10.4` (`versionCode 310`) — 0 изменений по API (83/83 маршрута), 0 новых заголовков, 0 новых UI-строк (785/785); изменилась только нативная библиотека `libandroidx.graphics.path.so` |
| minSdk / targetSdk (официальный APK) | `32` / `36` (`Re:seek`: `minSdk 26`, `targetSdk 36`) |
| Основной API host | `chat.deepseek.com` |
| HTTP stack (официальный APK) | Ktor + OkHttp 4.12.0 |
| Локальные хранилища (официальный APK) | MMKV (`key_user_info`), WCDB |

## 2. Транспорт и авторизация сессии (подтверждено и проверено)

- **TLS:** обязателен (`usesCleartextTraffic=false`).
- **Авторизация:** `Authorization: Bearer <token>`.
  - Токен приходит в `UsersLoginResponseBizData` (`r2c` / `p2c`) → `user` (`ServerUserInfo`, `p7a` / `n7a`, поле `token`).
  - В официальном клиенте хранится в MMKV (`key_user_info`) и подставляется Ktor bearer-провайдером `y7a` из `rz.a`.
  - В **Re:seek** токен и опциональный `mfa_ticket` шифруются в Android Keystore (`AES-256-GCM`), `allowBackup=false`; `DeepSeekTransport` добавляет `Authorization: Bearer` только на `chat.deepseek.com`, исключая маршруты логина и регистрации.
  - Вхождения `x-auth-token` в APK относятся к телеметрии ByteDance/APM и не используются в chat API.

## 3. Заголовки клиента

### 3.1 Основной HTTP pipeline (`fga.a` → `hk`)

| Заголовок | Значение / источник | Условие |
|---|---|---|
| `x-client-platform` | `android` | Постоянный |
| `x-client-version` | `2.10.4` (`ChatProtocolAdapter.kt:25,42`, также `User-Agent: DeepSeek/2.10.4 Android/<sdk>`); паритет API/заголовков сверен с APK `2.10.4` | Постоянный |
| `x-client-locale` | Локаль клиента (`ru_RU` / `en_US`) | Постоянный |
| `x-client-bundle-id` | `com.deepseek.chat` | Постоянный |
| `x-client-timezone-offset` | UTC-смещение в секундах | Вычисляется локально |
| `x-device-model` | `Build.MODEL` | Постоянный |
| `x-device-id` | Производный device ID (`mb` → `i04.b()`, gated `y1c`) | При включённом согласии |
| `x-hif-dliq` / `x-hif-leim` | Opaque-метаданные с `hif-dliq.deepseek.com/query` и `hif-leim.deepseek.com/query` | При наличии |

Отдельный плагин `v96` на вспомогательных запросах добавляет `Referer: https://chat.deepseek.com` и базовые `x-client-*`.

## 4. Шифрование тела auth-запросов (`RequestBodyEncryption`)

Плагин `xj9.a` (`wj9` → `ccd.m`) применяет шифрование строго к 12 маршрутам:

- `/api/v0/users/create_sms_verification_code`, `/api/v0/users/create_email_verification_code`
- `/api/v0/users/login`, `/api/v0/users/login_by_mobile_sms`
- `/api/v0/users/register`, `/api/v0/users/register_by_mobile`
- `/api/v0/users/check_sms_code`, `/api/v0/users/check_email_code`
- `/api/v0/users/mobile_reset_password`, `/api/v0/users/email_reset_password`
- `/api/v0/users/rebind_mobile/finish`, `/api/v0/users/oauth/wechat/mobile_verification`

Алгоритм (подтверждён и реализован в Re:seek):
1. Генерируются случайные 16-байтный ключ AES-128 и 16-байтный IV.
2. Тело запроса шифруется `AES/CBC/PKCS5Padding`.
3. 32 байта (`key || iv`) оборачиваются публичным RSA-ключом сервера (`RSA-OAEP`, `SHA-256`, `MGF1-SHA256`) и передаются в заголовке `x-request-encryption-key`.

## 5. Proof-of-Work и антифрод

- **Chat PoW (`X-DS-PoW-Response`):** challenge запрашивается через `POST /api/v0/chat/create_pow_challenge`, решается алгоритмом `DeepSeekHashV1` (`DeepSeekPowSolver` в Re:seek) и прикладывается к `completion`, `regenerate`, `edit_message` и `continue`.
- **Guest PoW (`X-DS-Guest-Pow-Response`):** отдельный плагин `GuestPow` (`cs3` / `bs3` / `ivb`) для `register`, `register_by_mobile`, `login_by_mobile_sms`, `oauth/google/login`, `create_sms_verification_code`, `create_email_verification_code`, `mfa/create_verification_code`.
- **Антифрод и CAPTCHA:** официальный APK использует `com.ishumei.smantifraud` и hCaptcha по серверным флагам (`should_use_sm_device_id`, `hcaptcha_enabled`, `enable_google_sign_in_captcha`). Re:seek интегрирует нативный модуль `shumei/` и интерактивное прохождение проверок без обхода защит.

## 6. Карта маршрутов API

### Чат и стриминг (`l04`)
| Операция | Метод и путь |
|---|---|
| Completion | `POST /api/v0/chat/completion` |
| Regenerate | `POST /api/v0/chat/regenerate` |
| Edit message | `POST /api/v0/chat/edit_message` |
| Continue | `POST /api/v0/chat/continue` |
| Resume stream | `POST /api/v0/chat/resume_stream` |
| Stop stream | `POST /api/v0/chat/stop_stream` |
| History | `GET /api/v0/chat/history_messages` |
| Quota / status | `GET /api/v0/chat/status` |
| Chat PoW | `POST /api/v0/chat/create_pow_challenge` |
| Feedback | `POST /api/v0/chat/message_feedback` |

### Сессии, файлы, голос и аккаунт
- **Сессии:** `/api/v0/chat_session/create`, `/api/v0/chat_session/fetch_page`, `/api/v0/chat_session/delete`, `/api/v0/chat_session/delete_all`, `/api/v0/chat_session/update_title`.
- **Файлы:** `/api/v0/file/upload_file`, `/api/v0/index/prepare`, `/api/v0/index/query`.
- **Голос:** WebSocket `/api/v0/asr/ws` (Live Voice), `/api/v0/chat/tts/` (нативная озвучка сообщений).
- **Аккаунт:** `/api/v0/users/current`, `/api/v0/users/login`, `/api/v0/users/login_by_mobile_sms`, `/api/v0/users/logout`, `/api/v0/users/settings`, `/api/v0/client/settings`, `/api/v0/users/auth_token/list`, `/api/v0/users/auth_token/revoke`, MFA и verification endpoints.

## 7. SSE-протокол и Delta Reducer (подтверждено и работает)

- Ответ приходит как `text/event-stream`; таймаут чтения задаётся заголовком `x-ds-sse-heartbeat-timeout-secs` (по умолчанию 10 с).
- Парсер (`kv1.A` → `SseStreamClient` в `DeepSeekTransport.kt`) читает строки `event:` и `data:`, диспатчит каждый `data:` кадр немедленно и сбрасывает имя события.
- Именованные события:
  - **обрабатываются в Re:seek (`DeepSeekChatEvents.kt`):** `ready`, `title`, `toast`, `close`, `finish`;
  - **восстановлены из схемы APK (`cy1.a`), но в Re:seek не используются** (попадают в `DeepSeekChatEvent.Other`): `hint`, `update_chat_status`, `update_session`, `update_parent_message`, `update_file`, `check_client_update`, `auto_tts_capability`.
- Безымянные кадры — `DeltaCommand` (`p` — slash-путь, `o` — операция `SET` / `APPEND` / `BATCH`, `v` — значение). `BATCH` наследует `p` и `o` (по умолчанию `SET`).
- Дерево `response/fragments` разделяет фрагменты типов `THINK`, `SEARCH` / `TOOL_SEARCH` (источники и индексы для `[reference:N]` / `[citation:N]`) и `RESPONSE` / `TEMPLATE_RESPONSE`. Реализовано в `DeepSeekDeltaReducer.kt` с эмит-интервалом 16 мс (60 Гц).

## 8. Квоты и коды бизнес-ошибок

- `GET /api/v0/chat/status` возвращает `UserChatStatus` (`t0c`) со списком `QuotaStatus` (`o99`: `model_type`, `is_exhausted`, `reset_at`, `msg`, `alert`).
- `GET /api/v0/client/settings` возвращает `ModelConfig` (`kt7`: `input_character_limit`, `edit_quota`, `regenerate_quota`, флаги `think`/`search`/`tts`/`file`/`call`).
- Подтверждённые бизнес-коды: `3` (лимит сообщений в сессии), `10` (лимит файлов), `11`/`24`/`25` (WIP / конфликт активного стрима), `26` (невалидный `parent_message_id` — требуется ресинк истории), `29` (`usage_limit_reached`).
- Диагностические заголовки ответа (`bq5`): `x-ds-trace-id`, `cf-ray`, `hwc-ray`, `x-ds-served-by`.

## 9. Статус верификации

| Компонент | Статус |
|---|---|
| `Authorization: Bearer` и Keystore-хранение сессии | Подтверждено и работает в Re:seek |
| `RequestBodyEncryption` (AES-CBC + RSA-OAEP) | Подтверждено и работает в Re:seek |
| `ChatPoW` (`DeepSeekHashV1`) и `GuestPow` | Подтверждено и работает в Re:seek |
| SSE-фрейминг, `DeltaCommand` (`SET`/`APPEND`/`BATCH`), `SEARCH`/`THINK` цитаты | Подтверждено и работает в Re:seek |
| `resume_stream`, `continue`, `stop_stream`, авто-ресинк на `code 26` / `WIP` | Подтверждено и работает в Re:seek |
| Live Voice (`/api/v0/asr/ws`) и нативный TTS (`/api/v0/chat/tts/`) | Подтверждено и работает в Re:seek |
| `/api/v0/chat/status` квоты и обработка ошибок лимитов | Подтверждено и работает в Re:seek |
| Паритет протокола с APK `2.10.4` (`versionCode 310`) | Проверено (0 изменений API/заголовков) |
| Серверные антифрод-пороги и политика блокировок | Закрытая серверная логика (не подлежит обходу) |
