# DeepSeek Android (`2.10.1`–`2.10.4`) — результаты статического анализа

Исследованные артефакты: официальный пакет `com.deepseek.chat` (`2.10.1` / `versionCode 304`, затем сверка обновлений с `2.10.4` / `versionCode 310`, split-APK `base + arm64-v8a + ru + xxxhdpi`).

## 1. Структура официального APK

- Launcher: `com.deepseek.chat.MainActivity`.
- Application wrapper: `com.pairip.application.Application`; основной класс приложения: `com.deepseek.chat.App`.
- Сетевой стек: Ktor поверх OkHttp 4.12.0; TLS обязателен (`usesCleartextTraffic=false`), в release доверяются только системные CA.
- Локальные хранилища: MMKV (`key_user_info` для сериализованной учётной записи `rk6`) и WCDB.
- Сверка `2.10.1` → `2.10.4` (`versionCode 310`): состав API-маршрутов не изменился (83/83), клиентские заголовки и UI-строки (785/785) идентичны, обновилась только нативная библиотека `libandroidx.graphics.path.so`.

## 2. HTTP-конвейер и заголовки

- Основной Ktor pipeline (`fga.a`) регистрирует:
  - `hk(context, mb, zf5, cw)` — фиксирует host `chat.deepseek.com`, добавляет `x-client-platform: android`, `x-client-version`, `x-client-locale`, `x-client-bundle-id: com.deepseek.chat`, `x-client-timezone-offset`, `x-device-model` (`Build.MODEL`), условно `x-device-id` (через `mb` → `i04.b()`, gated флагом `y1c`) и opaque HIF-заголовки `x-hif-dliq` / `x-hif-leim` (из `zf5`, обновляются с `hif-dliq.deepseek.com/query` и `hif-leim.deepseek.com/query`);
  - `y7a` — Ktor bearer-провайдер, подставляющий `Authorization: Bearer <token>` из `rz.a` (`ServerUserInfo.token`);
  - `xj9.a` (`RequestBodyEncryption`) — шифрует тело 12 auth/verification маршрутов (`AES/CBC/PKCS5Padding` + `RSA-OAEP SHA-256` в заголовке `x-request-encryption-key`);
  - `cs3.a` (`GuestPow`) — добавляет `X-DS-Guest-Pow-Response` на 7 guest/auth маршрутах.
- Отдельный плагин `v96` на вспомогательных запросах добавляет `Referer: https://chat.deepseek.com` и базовые `x-client-*`.
- Уточнение классификации: вхождения `x-auth-token` (`dvc`, `gnc`, `hnc`, `ltc`, `u4d`, `vu8`, `wu8`) относятся к ByteDance/APM телеметрии (`com.bytedance.apm`), а не к авторизации chat API.

## 3. Основные группы маршрутов

- **Чат (`l04`):** `/api/v0/chat/completion`, `/api/v0/chat/edit_message`, `/api/v0/chat/regenerate`, `/api/v0/chat/continue`, `/api/v0/chat/resume_stream`, `/api/v0/chat/stop_stream`, `/api/v0/chat/history_messages`, `/api/v0/chat/status`, `/api/v0/chat/message_feedback`, `/api/v0/chat/create_pow_challenge`.
- **Сессии:** `/api/v0/chat_session/create`, `/api/v0/chat_session/fetch_page`, `/api/v0/chat_session/delete`, `/api/v0/chat_session/delete_all`, `/api/v0/chat_session/update_title`.
- **Файлы:** `/api/v0/file/upload_file`, `/api/v0/index/prepare`, `/api/v0/index/query`.
- **Голос:** `/api/v0/asr/ws` (WebSocket), `/api/v0/chat/tts/`.
- **Аккаунт и настройки:** `/api/v0/users/current`, `/api/v0/users/login`, `/api/v0/users/login_by_mobile_sms`, `/api/v0/users/logout`, `/api/v0/users/settings`, `/api/v0/client/settings`, `/api/v0/users/auth_token/list`, `/api/v0/users/auth_token/revoke`, MFA и verification endpoints.

## 4. PoW, стриминг и лимиты

- **Chat PoW:** `u61` / `ei2` запрашивают challenge с `/api/v0/chat/create_pow_challenge`, считают `DeepSeekHashV1` через `com.deepseek.crypto.PowCalculator` и прикладывают `X-DS-PoW-Response` на `completion`, `regenerate`, `edit_message` и `continue`.
- **SSE (`g0`, `kv1`, `cy1`, `aad`):** MIME `text/event-stream`, heartbeat timeout из `x-ds-sse-heartbeat-timeout-secs` (default 10 с). Схема APK включает события `ready`, `finish`, `toast`, `hint`, `title`, `update_chat_status`, `update_session`, `update_parent_message`, `update_file`, `close`, `check_client_update`, `auto_tts_capability` и безымянные `DeltaCommand` (`p`, `o`: `SET`/`APPEND`/`BATCH`, `v`); Re:seek обрабатывает `ready`, `title`, `toast`, `close`, `finish` и `DeltaCommand`, остальные складывает в `Other`. Client headers в Re:seek (`ChatProtocolAdapter.kt`) отправляют `x-client-version: 2.10.4`.
- **Диагностика (`bq5`):** `x-ds-trace-id`, `cf-ray`, `hwc-ray`, `x-ds-served-by`.
- **Квоты и настройки (`a13`, `g13`, `kt7`, `o99`, `t0c`):** серверные квоты приходят в `/api/v0/chat/status`; дефолтные лимиты клиента: 61 440 токенов истории/файлов, 50 файлов на вход, 100 МиБ на файл, 99 закреплённых сессий.
- **Плавный скролл и цитаты:** официальный клиент синхронизирует автоскролл стрима с кадрами через `MutatePriority.Default`, рендерит переходы между `THINK`/`SEARCH` и преобразует маркеры `[reference:N]` / `[citation:N]` в кликабельные ссылки на источники из фрагментов `SEARCH`.

Полные схемы запросов/ответов и статус реализации в **Re:seek** см. в [CUSTOM_CLIENT_SPEC.md](CUSTOM_CLIENT_SPEC.md) и [AUTH_REGISTRATION_STREAM_AUDIT.md](AUTH_REGISTRATION_STREAM_AUDIT.md).
