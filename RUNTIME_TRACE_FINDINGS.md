# DeepSeek Android — журнал runtime-трассировки и статус закрытия пробелов

## 1. Историческая сессия Frida (2026-12-12)

- **Устройство:** Samsung SM-N9750, Android 15, пакет `com.deepseek.chat` (`2.10.1` / `304`, PID 5921).
- **Граница приватности:** тела запросов/ответов, текст чата, cookies, токены, OTP и device ID не перехватывались.

### Зафиксированные вызовы

| Метод | Host | Путь | Наблюдение |
|---|---|---|---|
| POST | `chat.deepseek.com` | `/api/v0/chat/completion` | HTTP 200; немедленный вход в SSE-корутину `kv1.A(Object)` |
| POST | `chat.deepseek.com` | `/api/v0/chat/create_pow_challenge` | HTTP 200 |
| GET | `chat.deepseek.com` | `/api/v0/chat/history_messages` | HTTP 200 |
| GET | `chat.deepseek.com` | `/api/v0/chat/status` | HTTP 200 |
| POST | `chat.deepseek.com` | `/api/v0/telemetry` | HTTP 200 |
| GET | `hif-dliq.deepseek.com` | `/query` | Запрос зафиксирован |

Переход после `/api/v0/chat/completion` в `kv1.A(Object)` подтвердил в рантайме, что официальный клиент использует именно SSE-ветку (`g0.java` → `text/event-stream`, heartbeat timeout из `x-ds-sse-heartbeat-timeout-secs`).

## 2. Живые проверки клиента Re:seek (2026-12-17 — 2026-12-19)

- **Устройство:** Vivo `V2405A` (`PD2405`, Android 17 / API 37, `arm64-v8a`), пакет `com.example.deepseekclient`, сборка `0.5.0` (`versionCode 5`; на момент проверки `x-client-version: 2.10.1`, в `main` обновлено до `2.10.4`).
- **Проверено вручную на устройстве:** вход в аккаунт (`RequestBodyEncryption` + Keystore `Authorization: Bearer`), стриминг чата (`ChatPoW` + `SseStreamClient` в `DeepSeekTransport.kt` + `DeepSeekDeltaReducer`), восстановление потока (`resume_stream`, `continue`, ресинк на `code 26` / `WIP`), загрузка серверных квот (`/api/v0/chat/status`), Live Voice (`/api/v0/asr/ws`) и нативный TTS, локальный мост `shizuku_adb`.
- **Ограничение артефактов:** сырые HTTP/Frida-трейсы этих пользовательских сессий в репозиторий не сохранялись по соображениям приватности (в репозитории зафиксирована только таблица сессии Frida от 2026-12-12 выше).

## 3. Статус закрытия пробелов трассировки

Вопросы, оставшиеся открытыми после сессии 2026-12-12, закрыты разбором DEX/сериализаторов и ручной проверкой сборок **Re:seek** на Vivo `V2405A`:

| Пробел 2026-12-12 | Итоговое разрешение |
|---|---|
| Механизм передачи сессии (`Cookie` vs `Bearer`) | Закрыто: подтверждён `Authorization: Bearer <token>` (`y7a` / `rz.a` ← `ServerUserInfo.token`), работает в Re:seek |
| Схема SSE-кадров и терминальные маркеры | Закрыто: восстановлены `kv1.A`, `cy1.a` и `aad.H` (`SET`/`APPEND`/`BATCH`); в Re:seek (`DeepSeekTransport.kt` + `DeepSeekChatEvents.kt` + `DeepSeekDeltaReducer.kt`) обрабатываются `ready`, `title`, `toast`, `close`, `finish` и `DeltaCommand`, остальные события схемы APK складываются в `Other` |
| Классификация `/chat/status`, `/history_messages`, `/create_pow_challenge` | Закрыто: полные контракты восстановлены и интегрированы в `ChatRepository` и `ServerQuotaStatus` |
| Обновления официального клиента после `2.10.1` | Закрыто: на `2.10.4` (`versionCode 310`) зафиксировано 0 изменений по API-маршрутам (83/83) и заголовкам; Re:seek обновлён на `x-client-version: 2.10.4` |
