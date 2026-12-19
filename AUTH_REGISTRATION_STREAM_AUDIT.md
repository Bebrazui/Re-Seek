# DeepSeek Android (`2.10.1`–`2.10.4`) — аудит авторизации, шифрования и SSE

> Итоговый технический аудит auth/stream слоёв официального APK `com.deepseek.chat` (`2.10.1` / `304`, паритет подтверждён на `2.10.4` / `310`) и их реализации в клиенте **Re:seek**. Секреты, реальные токены, cookies и device ID в документ не включаются.

## 1. Архитектура авторизации

Авторизация разделена на пять независимых слоёв (в клиенте они не сливаются в один middleware):

1. **Client / device headers (`hk`, `mb`, `zf5`):** `x-client-*`, `x-device-model`, условный `x-device-id`, HIF (`x-hif-dliq`, `x-hif-leim`).
2. **Session Bearer (`y7a` / `rz.a`):** после входа `ServerUserInfo.token` (`n7a`) передаётся в `Authorization: Bearer <token>` на `chat.deepseek.com` (за исключением маршрутов логина и регистрации).
3. **`GuestPow` (`cs3` / `bs3` / `ivb`):** условно добавляет `X-DS-Guest-Pow-Response` на 7 guest/auth маршрутах.
4. **`RequestBodyEncryption` (`xj9` / `wj9` / `ccd`):** шифрует тело 12 auth/verification маршрутов (`AES/CBC/PKCS5Padding` + `RSA-OAEP SHA-256` в `x-request-encryption-key`).
5. **CAPTCHA / антифрод:** `com.ishumei.smantifraud` и hCaptcha по серверным флагам (`should_use_sm_device_id`, `hcaptcha_enabled`, `enable_google_sign_in_captcha`).

## 2. Подтверждённая карта auth-маршрутов и DTO

| Endpoint | Метод | DTO / serializer | JSON-ключи (из descriptor) |
|---|---|---|---|
| `/api/v0/users/login` | POST | `u2c` / `s2c` (email), `x2c` / `v2c` (phone) | Email/phone + password, `os="android"`, опционально `credential_id`, `area_code`; тело шифруется |
| `/api/v0/users/login_by_mobile_sms` | POST | `o2c` / `m2c` | `mobile_number`, `sms_verification_code`, `area_code`, `device_id`, `os="android"`; шифрование + `GuestPow` |
| `/api/v0/users/register` | POST | `di9` / `bi9` | `region`, `locale`, `platform`, `device_id`, `payload` (`gi9`); шифрование + `GuestPow` |
| `/api/v0/users/create_sms_verification_code` | POST | `pi3` / `ni3` | `mobile_number`, `ticket`, `locale`, `shumei_verification`, `hcaptcha_token`, `device_id`, `platform`, `scenario`; шифрование + `GuestPow` |
| `/api/v0/users/check_sms_code` | POST | `rx2` / `px2` | `area_code`, `mobile_number`, `ticket`, `sms_verification_code`, `scenario`; тело шифруется |
| `/api/v0/users/oauth/wechat/login` | POST | `lcc` / `jcc` | `device_id`, `code`, `platform`, `channel` |
| `/api/v0/users/oauth/wechat/mobile_verification` | POST | `icc` / `gcc` | `signature`, `mobile_number`, `area_code`, `sms_verification_code`; тело шифруется |
| `/api/v0/users/mfa/verify_signature` | POST | `oo7` / `mo7` | `mfa_session_id`, `mfa_signature` |
| `/api/v0/users/current`, `/settings`, `/auth_token/list` | GET | `b21` | Профиль, настройки, список активных токенов |
| `/api/v0/users/auth_token/revoke`, `/logout`, `/logout_all_sessions` | POST | `kf0`, `k2c` | Отзыв токена / выход из сессии |

### Ответ логина и хранение сессии

- Бизнес-payload ответа: `UsersLoginResponseBizData` (`r2c` / `p2c`) содержит `user` (`ServerUserInfo`, `p7a` / `n7a` — поля `token`, `id`, email/mobile, статус) и опциональный `mfa_ticket`.
- В официальном APK аккаунт (`rk6`) хранится в MMKV под ключом `key_user_info` (`zw` / `x5`), откуда `y7a` читает `Authorization: Bearer <token>`.
- В **Re:seek** токен и `mfa_ticket` шифруются в Android Keystore (`AES-256-GCM`, `allowBackup=false`), `DeepSeekTransport` ограничивает передачу `Bearer` хостом `chat.deepseek.com` и очищает хранилище + cookies при выходе.
- `x-auth-token` в декомпилированном коде принадлежит только ByteDance/APM телеметрии и не используется в chat API.

## 3. `GuestPow` и `RequestBodyEncryption`

- **GuestPow allowlist (7 маршрутов):** `/register`, `/register_by_mobile`, `/login_by_mobile_sms`, `/oauth/google/login`, `/create_sms_verification_code`, `/create_email_verification_code`, `/mfa/create_verification_code` (все под `/api/v0/users`). Использует алгоритм `DeepSeekHashV1` и заголовок `X-DS-Guest-Pow-Response` (отличается от чат-заголовка `X-DS-PoW-Response`).
- **RequestBodyEncryption allowlist (12 маршрутов):** `create_sms_verification_code`, `create_email_verification_code`, `login`, `login_by_mobile_sms`, `register`, `register_by_mobile`, `check_sms_code`, `check_email_code`, `mobile_reset_password`, `email_reset_password`, `rebind_mobile/finish`, `oauth/wechat/mobile_verification`. Тело шифруется случайным `AES-128-CBC/PKCS5Padding`, а `key || iv` (32 байта) оборачиваются `RSA-OAEP (SHA-256 / MGF1-SHA256)` в `x-request-encryption-key`.

## 4. SSE-фрейминг и Delta Reducer

- `g0.java` переключает ответ `text/event-stream` в потоковый коллектор `kv1.A` с heartbeat-таймаутом из `x-ds-sse-heartbeat-timeout-secs` (по умолчанию 10 с).
- Парсер распознаёт строки `event: ` и `data: `, диспатчит каждый `data:` кадр сразу и сбрасывает имя события; пустые строки, комментарии, `id` и `retry` игнорируются.
- Именованные события:
  - **обрабатываются в Re:seek (`DeepSeekChatEvents.kt`):** `ready`, `title`, `toast`, `close`, `finish`;
  - **присутствуют в схеме APK (`cy1.a`), но в Re:seek не используются** (уходят в `DeepSeekChatEvent.Other`): `hint`, `update_chat_status`, `update_session`, `update_parent_message`, `update_file`, `check_client_update`, `auto_tts_capability`.
- Безымянные кадры — `DeltaCommand` (`p`, `o`, `v`) с операциями `SET`, `APPEND`, `BATCH` (`aad.H`). `BATCH` наследует `p` и `o` (default `SET`).
- `response/fragments` разделяет `THINK`, `SEARCH` / `TOOL_SEARCH` и `RESPONSE` / `TEMPLATE_RESPONSE`.
- Диагностические заголовки ответа (`bq5`): `x-ds-trace-id`, `cf-ray`, `hwc-ray`, `x-ds-served-by`.
- В **Re:seek** реализовано в `DeepSeekTransport.kt` (`SseStreamClient`), `DeepSeekChatEvents.kt`, `DeepSeekDeltaReducer.kt` и `ChatRepository.kt`, включая `resume_stream`, `continue`, `stop_stream` и авто-ресинк при `code 26` / `WIP` (`11`/`24`/`25`). Client headers в `ChatProtocolAdapter.kt` отправляют `x-client-version: 2.10.4` и `User-Agent: DeepSeek/2.10.4 Android/<sdk>`.

## 5. Операционные риски и политика клиента

- Серверная политика антифрода и блокировок не раскрыта в APK.
- Клиент обязан соблюдать штатные ограничения: не делать бесконечные ретраи на `401`/`403`/`429` и CAPTCHA, не дублировать одноразовые verification-запросы, не подделывать PoW/HIF/device-сигналы, не логировать токены и cookies и проверять бизнес-ошибки даже при HTTP 200.

## 6. Ключевые исходники официального APK

- `cs3.java`, `bs3.java`, `ivb.java`, `a91.java` — `GuestPow`.
- `xj9.java`, `uj9.java`, `wj9.java`, `ccd.java` — `RequestBodyEncryption`.
- `u2c`, `x2c`, `o2c`, `r2c`, `p7a`, `n7a`, `rk6`, `y7a`, `rz` — auth DTO, `ServerUserInfo.token` и Ktor Bearer provider.
- `fga.java`, `hk.java`, `v96.java`, `mb.java`, `i04.java`, `y1c.java`, `zf5.java` — HTTP pipeline, headers и HIF.
- `l04.java`, `br0.java`, `ei2.java`, `g0.java`, `kv1.java`, `cy1.java`, `aad.java`, `bq5.java` — чат-диспетчер, PoW, SSE и delta reducer.
