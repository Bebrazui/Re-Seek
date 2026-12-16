# DeepSeek Android 2.10.1 — аудит авторизации, регистрации, SSE и рисков аккаунта

Дата анализа: 12.12.2026  
Исходник: установленный APK `com.deepseek.chat`, versionName `2.10.1`, versionCode `304`, targetSdk 36.  
Метод: статический анализ JADX output. Runtime capture не выполнен: `adb devices -l` возвращает пустой список.

> Это описание клиента, а не гарантированная серверная спецификация. Часть coroutine-кода декомпилирована с ошибками. Где точный flow не восстановлен, это явно отмечено. Секреты, реальные токены, cookies и значения device identifiers в файл не записывались.

## 1. Ключевой вывод

Авторизация DeepSeek Android не сводится к одному HTTP-запросу с `Authorization`. В клиенте обнаружены несколько независимых слоёв:

1. Общие client/device headers (`x-client-*`, `x-device-model`, условный `x-device-id`, HIF metadata).
2. `GuestPow` request plugin для выбранных auth endpoints. Он условно добавляет `X-DS-Guest-Pow-Response`.
3. `RequestBodyEncryption` plugin для отдельного allowlist auth/verification routes. Он шифрует body и добавляет `x-request-encryption-key`.
4. CAPTCHA/anti-fraud интеграции, включая hCaptcha и SmAntiFraud SDK.
5. Login/session state и серверная авторизация. Полный способ хранения/передачи сессии пока не доказан.

Эти механизмы различаются по endpoint и не должны быть слиты в один универсальный middleware.

## 2. Auth endpoints — подтверждённая карта

### 2.1 Endpoints, найденные в исходниках

| Endpoint | Метод | Что подтверждено |
|---|---|---|
| `/api/v0/users/create_sms_verification_code` | POST | Запрос SMS-кода, body DTO `pi3`, serializer `ni3` |
| `/api/v0/users/check_sms_code` | POST | Проверка SMS-кода, body DTO `rx2`, serializer `px2` |
| `/api/v0/users/register` | POST | Регистрация, body DTO `di9`, serializer `bi9` |
| `/api/v0/users/register_by_mobile` | Не найден прямой callsite | Присутствует в GuestPow allowlist и encryption-related routing/config references |
| `/api/v0/users/login_by_mobile_sms` | Не найден прямой callsite | Присутствует в GuestPow allowlist и encryption allowlist |
| `/api/v0/users/login` | Не найден прямой callsite | Присутствует в request-body encryption allowlist; прямой builder callsite в декомпилированном дереве не найден |
| `/api/v0/users/oauth/google/login` | Не найден прямой callsite | Присутствует в GuestPow allowlist; CAPTCHA remote flag существует |
| `/api/v0/users/oauth/wechat/login` | POST | Body DTO `lcc`, serializer `jcc` |
| `/api/v0/users/oauth/wechat/mobile_verification` | POST | Body DTO `icc`, serializer `gcc`; маршрут также в encryption allowlist |
| `/api/v0/users/mfa/verify_signature` | POST | Body DTO `oo7`, serializer `mo7` |
| `/api/v0/users/mfa/trusted_device/verify` | Не полностью разобран | Прямой route literal в `vna.java` |
| `/api/v0/users/mfa/create_verification_code` | Не найден прямой callsite | В GuestPow allowlist |
| `/api/v0/users/current` | GET | Получение текущего пользователя; `b21.java` |
| `/api/v0/users/settings` | GET | Получение настроек пользователя; `b21.java` |
| `/api/v0/users/auth_token/list` | GET | Список auth tokens; `b21.java` |
| `/api/v0/users/auth_token/revoke` | POST | Отзыв token; body DTO `kf0` |
| `/api/v0/users/logout` | POST | Logout; `k2c.java` |
| `/api/v0/users/logout_all_sessions` | POST | Logout всех сессий; `k2c.java` |
| `/api/v0/users/unregister` | POST | Удаление/закрытие аккаунта; `k2c.java` |
| `/api/v0/users/get_birthday` | GET | Дополнительный user endpoint; `k2c.java` |
| `/api/v0/users/rebind_mobile/start` | POST | Начало смены привязанного телефона; DTO `ud9` |
| `/api/v0/users/rebind_mobile/verify_disabled_old_mobile` | POST | Проверка старого номера; DTO `i6c` |
| `/api/v0/users/rebind_mobile/finish` | POST | Завершение смены номера; DTO `ld9` |
| `/api/v0/users/update_settings` | POST | Обновление настроек; DTO `oxb` |

Email verification endpoints `/api/v0/users/create_email_verification_code` и `/api/v0/users/check_email_code`, а также `email_reset_password` / `mobile_reset_password` присутствуют в encryption allowlist. Прямые callsites в исследованных файлах не найдены; это может быть связано с пропущенными/плохо декомпилированными участками либо неиспользуемыми ветками.

### 2.2 DTO, подтверждённые в callsites

- `pi3` — SMS code request. Имеет 8 сериализуемых полей; default platform = `android`.
- `rx2` — SMS code verification. Имеет 5 сериализуемых полей; конструктор задаёт default country prefix `+86`.
- `di9` — registration request. Имеет 5 сериализуемых полей; default platform = `android`.
- `lcc` — WeChat login. Имеет 4 поля; удобный конструктор задаёт platform `android` и source `google_play`.
- `icc` — WeChat mobile verification. Имеет 4 поля; default country prefix `+86`.
- `oo7` — MFA signature verification, 2 поля.
- `kf0` — token revoke request, 1 поле.
- `ud9`, `ld9`, `i6c` — DTO для rebind-mobile workflow.

Имена полей DTO в Java обфусцированы. Для точных JSON key names надо читать generated serializers (`bi9`, `ni3`, `px2`, `jcc`, `gcc`, `mo7`, etc.) и descriptor strings. Не подставлять имена полей по порядку `a/b/c`.

## 3. GuestPow — отдельный request hook

Ключевые файлы: `cs3.java`, `bs3.java`, `ivb.java`, `a91.java`.

- Plugin key: `GuestPow` (`cs3.a`).
- Plugin зарегистрирован в network client pipeline через `bo5Var.a(cs3.a, new dt4(...))`.
- `bs3` проверяет path against `cs3.b`.
- GuestPow allowlist:
  - `/api/v0/users/register`
  - `/api/v0/users/register_by_mobile`
  - `/api/v0/users/login_by_mobile_sms`
  - `/api/v0/users/oauth/google/login`
  - `/api/v0/users/create_sms_verification_code`
  - `/api/v0/users/create_email_verification_code`
  - `/api/v0/users/mfa/create_verification_code`
- Для этих путей plugin вызывает `ivb.a(path)`; если результат не null, в request добавляется `X-DS-Guest-Pow-Response`.
- `ivb` получает challenge через внутренний provider и преобразует challenge/answer в сериализованный response. В challenge model предусмотрено имя алгоритма; для `DeepSeekHashV1` вызывается native `PowCalculator` API. Полная серверная схема challenge и условия валидации в этом исследовании не восстанавливались.

Важно: `X-DS-Guest-Pow-Response` — не то же самое, что `X-DS-PoW-Response`. Последний используется chat dispatcher для completion/regenerate/edit/continue. GuestPow применяется на auth/registration/verification endpoints из собственного allowlist.

## 4. RequestBodyEncryption — второй независимый auth hook

Файлы: `xj9.java`, `uj9.java`, `wj9.java`, `ccd.java`.

Plugin name: `RequestBodyEncryption`. В `wj9` body transformation применяется только к allowlist:

- `/api/v0/users/create_sms_verification_code`
- `/api/v0/users/create_email_verification_code`
- `/api/v0/users/login_by_mobile_sms`
- `/api/v0/users/login`
- `/api/v0/users/register_by_mobile`
- `/api/v0/users/register`
- `/api/v0/users/check_sms_code`
- `/api/v0/users/check_email_code`
- `/api/v0/users/mobile_reset_password`
- `/api/v0/users/email_reset_password`
- `/api/v0/users/rebind_mobile/finish`
- `/api/v0/users/oauth/wechat/mobile_verification`

Подтверждённая структура реализации:
- случайный AES-128 key и 16-byte IV;
- AES/CBC/PKCS5Padding для request body;
- RSA-OAEP SHA-256 + MGF1-SHA256 для упаковки AES key + IV;
- заголовок `x-request-encryption-key` содержит RSA-wrapped key material;
- шифруется body, а не все запросы приложения.

Публичный RSA key хранится в объекте `ccd`, но способ его provision/rotation не завершён. Не использовать старый/случайный ключ как будто он заведомо принимается сервером.

## 5. CAPTCHA и anti-fraud

### 5.1 Remote config

В `a13.java` обнаружены remote-config параметры:

- `hcaptcha_enabled`
- `enable_google_sign_in_captcha`
- `should_use_sm_device_id`
- `sm_sdk_host`
- `authed_pow_functions`
- `pow_prefetch`, `pow_prefetch_count`
- `hif_max_retry_interval_secs`
- `report_http_failure_paths`
- `session_prefetch`, `session_prefetch_count`
- `launch_clean_session_interval_seconds`
- `allow_parallel_streams`
- `auto_resume_request_timeout_ms`, `auto_resume_max_time_ms`, `auto_resume_interval_ms`

Наличие флага не означает, что CAPTCHA запускается при каждом входе. Это server-configured feature gate.

### 5.2 SDKs и внешние каналы

- В APK присутствует `com.ishumei.smantifraud` SDK, включая captcha-related classes (`SmCaptchaWebView`, SDK captcha classes).
- В приложении есть интеграция с `hcaptcha` SDK.
- В проекте также присутствуют ByteDance/APM telemetry classes и crash reporting; найденные `x-auth-token` references в некоторых таких классах относятся к telemetry transport, не к доказанному chat API auth header.
- `x-device-id` добавляется основным hook только если локальный enable/consent flag разрешает получение идентификатора. Источник проходит через `i04` и `y1c`; код использует Android ID, brand и package context для производного ID.
- HIF values получаются из отдельных endpoints `https://hif-dliq.deepseek.com/query` и `https://hif-leim.deepseek.com/query`; они передаются как `x-hif-dliq` / `x-hif-leim`, если доступны.

Это доказывает, что приложение имеет антифрод/verification и телеметрические подсистемы. Это не раскрывает конкретную серверную scoring policy и не доказывает, что отдельный сигнал сам по себе приводит к suspension.

## 6. Авторизационная сессия — что пока неизвестно

Подтверждены user routes `current`, `settings`, `logout`, `logout_all_sessions`, `auth_token/list`, `auth_token/revoke`. Но в декомпилированном app request path пока не установлено:

- используется ли основная сессия через cookie, bearer token, собственный Ktor plugin или комбинацию;
- где именно login response сохраняет credential/session;
- какой storage key/объект восстанавливает сессию при холодном старте;
- как `users/current` влияет на auth state;
- есть ли refresh/renew endpoint или серверная ротация cookies.

Наличие cookie parser в Ktor dependency и слова `Cookie`/`Set-Cookie` в общих зависимостях недостаточно для утверждения, что DeepSeek app использует cookie auth. Аналогично, `x-auth-token` в APM не является доказательством auth header для chat endpoints.

Особенно важная находка: стандартный `/api/v0/users/login` есть в encryption allowlist, но прямого callsite для него в декомпилированных Java sources не обнаружено. При этом мобильный login, Google и WeChat routes встречаются в plugin allowlists/реальных builders. Необходимо продолжить исследование DEX strings, generated serializers и UI action wiring, прежде чем описывать password login как полностью восстановленный.

## 7. Streaming response — подтверждённый протокол верхнего уровня

### 7.1 Content type и parser

- В Ktor MIME registry `bf3.java` зарегистрирован `text/event-stream`.
- `g0.java` проверяет response Content-Type; при `text/event-stream` переводит ответ в streaming handler.
- Для SSE handler используется `x-ds-sse-heartbeat-timeout-secs`; если заголовок отсутствует или не парсится, default = 10 секунд.
- Для non-SSE JSON response используется JSON decoder и envelope `e6a` / `a7a`.
- SSE и JSON paths отличаются: клиент не должен пытаться читать streaming response как один завершённый JSON document.

### 7.2 Метаданные ответа

`bq5.java` извлекает:
- `x-ds-trace-id`
- `cf-ray` (нормализуется до части до `-`)
- `hwc-ray`
- `x-ds-served-by`
- elapsed timing из request/response attributes.

Эти поля используются для диагностики/telemetry и полезны при сравнении ошибок. Их не нужно подделывать или считать обязательными request headers.

### 7.3 Resume / stop / retry

- `l04.java` dispatches `/api/v0/chat/completion`, `/api/v0/chat/regenerate`, `/api/v0/chat/edit_message`, `/api/v0/chat/continue`, `/api/v0/chat/resume_stream`.
- `resume_stream` — отдельная операция, а не обычный retry completion.
- `stop_stream` присутствует как отдельный endpoint в endpoint map.
- Таймауты задаются независимо: `completion_request_timeout_ms`, `regenerate_request_timeout_ms`, `edit_request_timeout_ms`, `continue_request_timeout_ms`, `resume_request_timeout_ms`.
- Remote config содержит `auto_resume_request_timeout_ms`, `auto_resume_max_time_ms`, `auto_resume_interval_ms` и `allow_parallel_streams`.
- `br0.java` обрабатывает streaming completion как последовательность промежуточных результатов/ошибок, а не как единичный обычный response; бизнес-ошибки разбираются отдельно от транспортных исключений.

### 7.4 Что ещё не восстановлено

- точный JSON schema каждого SSE `data:` event;
- event types и terminal marker;
- heartbeat event wire representation;
- resume cursor/IDs и точные request DTO для resume/stop;
- обработка каждого server error code.

`kv1` содержит сложный stream collector, но JADX не смог корректно декомпилировать его coroutine state machine (RegionMaker overflow, unsupported loop patterns). Для завершения нужен повторный анализ smali/DEX либо runtime capture.

## 8. Сигналы, которые могут быть связаны с риском блокировки аккаунта

В APK не обнаружена документация серверной suspension policy. Поэтому ниже — не утверждения о причинах блокировки, а риск-факторы, которые разумно учитывать при разработке клиента.

### Подтверждённые клиентские механизмы

- GuestPow для части login/register/verification routes.
- CAPTCHA feature gates для auth flows.
- SmAntiFraud SDK и условный device ID.
- HIF server-issued metadata.
- Отдельный `X-DS-PoW-Response` для защищённых chat operations.
- IP-to-country lookup endpoint (`/api/v0/ip_to_country_code`).
- Remote config `report_http_failure_paths` и отдельная APM/crash telemetry инфраструктура.

### Возможные operational risks — не доказанные причины suspension

- Частые повторные запросы SMS/email verification и login при ошибках.
- Повторные регистрации или циклы logout/login в коротком интервале.
- Параллельные/дублированные completion и resume запросы, если клиент теряет состояние предыдущего stream.
- Агрессивные автоматические retries при 401/403/429/5xx или CAPTCHA/PoW challenges.
- Несогласованное состояние сессии между устройствами/клиентами.
- Неправильная сериализация, повторная отправка одноразовых verification payloads, неверная обработка MFA.
- Использование фиктивных device metadata, копирование чужой сессии или попытки игнорировать серверные verification failures.
- Неподдерживаемые частые запросы или нагрузка, выходящая за установленные сервером лимиты.

Ни один из перечисленных пунктов нельзя назвать фактической причиной suspension без server-side evidence. Не следует пытаться обходить эти проверки: для устойчивого клиента нужно корректно отображать challenge/verification states, соблюдать лимиты, не повторять одноразовые операции и прекращать retries на постоянных auth/permission errors.

## 9. Рекомендации для будущей реализации

1. Использовать официальный login/registration UI flow и поддерживаемые способы входа, если сервер допускает сторонние клиенты.
2. Не хранить credentials или cookies в plaintext logs; хранить сессию только в защищённом storage и очищать её при logout/revoke.
3. Разнести transport middleware: common headers, GuestPow capability handling, request-body encryption, session provider, HIF metadata. Не объединять эти механизмы в один static header map.
4. Не генерировать фиктивные CAPTCHA/PoW/HIF/device values и не подменять серверные результаты.
5. Не делать бесконечные retries. Для 401/403 — auth/verification state; для 429 — соблюдать Retry-After/server policy; для 5xx/network timeout — ограниченный backoff и защита от duplicate sends.
6. Для SSE использовать потоковое чтение `text/event-stream`, incremental UTF-8 decode, heartbeat timeout, cancellation и отдельный resume flow.
7. Сохранять server trace IDs (`x-ds-trace-id`, `cf-ray`, `hwc-ray`, `x-ds-served-by`) в redacted diagnostics.
8. Ограничить число одновременных streams согласно актуальному remote config и не повторять completion при неясном результате предыдущего запроса.
9. Отделить HTTP status от business error envelope; HTTP 200 не гарантирует, что business operation успешна.
10. Перед тестированием использовать собственную учётную запись и не выполнять массовые SMS/register/login прогоны.

## 10. Что требуется для завершения аудита

- [ ] Подключить телефон по ADB; сейчас устройств нет.
- [ ] Проследить обычный user-approved login в официальном приложении: request path, redirects, response headers, session persistence. В лог не писать значения cookies/tokens.
- [ ] Проследить `users/current` после входа и после cold start.
- [ ] Пройти один штатный registration/verification flow только если он действительно нужен; не запускать массовые запросы кодов.
- [ ] Проверить Google/WeChat/OAuth ветки по реальным UI entry points, не извлекая OAuth secrets.
- [ ] Разобрать serializers `bi9`, `ni3`, `px2`, `jcc`, `gcc`, `mo7` для точных JSON keys.
- [ ] Найти источник RSA public key в `ccd` и его provisioning path.
- [ ] Разобрать `kv1` через smali/DEX и определить stream event schema/resume cursor.
- [ ] Проверить фактические status/error codes на штатных сценариях и различать transient failures от auth restrictions.
- [ ] Проверить какие remote config values активны, не изменяя их и не обходя проверки.

## 11. Основные исходники

- `cs3.java`, `bs3.java`, `ivb.java`, `a91.java` — GuestPow plugin, allowlist, request hook и challenge orchestration.
- `xj9.java`, `uj9.java`, `wj9.java`, `ccd.java` — request body encryption allowlist и cryptographic transform.
- `j2c.java`, `i2c.java`, `l2c.java`, `k2c.java`, `vna.java` — auth/user request builders.
- `di9.java`, `pi3.java`, `rx2.java`, `lcc.java`, `icc.java`, `oo7.java`, `kf0.java` — auth request DTOs.
- `a13.java` — remote-config settings and IDs.
- `fga.java`, `hk.java`, `v96.java`, `mb.java`, `i04.java`, `y1c.java`, `zf5.java` — HTTP pipeline, headers, device metadata and HIF.
- `l04.java`, `br0.java`, `ei2.java`, `g0.java`, `kv1.java`, `bq5.java`, `bf3.java` — chat dispatcher, completion lifecycle, response parsing, SSE and diagnostics.

---

**Итоговая оценка:** статический анализ теперь подтверждает два разных proof/enforcement request hooks для разных endpoint groups, отдельное request-body encryption, CAPTCHA/anti-fraud integrations и SSE response path с heartbeat metadata и resume support. Но полный логин/регистрация и session persistence пока не восстановлены, а stream event schema не подтверждена. Следующий критический шаг — один контролируемый runtime capture с подключённого телефона, без записи секретов и без многократных verification запросов.
## 12. Дополнительная проверка: точные auth JSON keys и runtime setup (2026-12-12)

Serializer descriptors восстановлены напрямую из JADX:

| DTO / serializer | JSON keys в порядке descriptor | Примечания |
|---|---|---|
| `di9` / `bi9` RegisterByEmailRequest | `region`, `locale`, `platform`, `device_id`, `payload` | `platform` default `android`; `payload` сериализуется вложенным `gi9` |
| `pi3` / `ni3` CreateSmsVerificationCodeRequest | `mobile_number`, `ticket`, `locale`, `shumei_verification`, `hcaptcha_token`, `device_id`, `platform`, `scenario` | `platform` default `android`; `scenario` сериализуется через `rna` wrapper |
| `rx2` / `px2` CheckSmsCodeRequest | `area_code`, `mobile_number`, `ticket`, `sms_verification_code`, `scenario` | `area_code` default `+86`; `scenario` через `rna` |
| `lcc` / `jcc` WeChatSignInRequest | `device_id`, `code`, `platform`, `channel` | `platform` default `android`; DTO constructor default `channel=google_play` |
| `icc` / `gcc` WeChatSignInMobileVerificationRequest | `signature`, `mobile_number`, `area_code`, `sms_verification_code` | `area_code` default `+86` |
| `oo7` / `mo7` MfaVerifySignatureRequest | `mfa_session_id`, `mfa_signature` | MFA signature payload; treat as secret |

These are serializer-level field names. They do not prove which auth flow is exposed in the current UI or that every DTO is currently used.

### Vivo runtime preparation

- ADB device: `10AF2Q0QCM0038A`, model property `V2405A`, device codename `PD2405`, Android 17 / API 37, ABI `arm64-v8a`.
- Installed package `com.deepseek.chat` version `2.10.1`, versionCode `304`; installed split set includes base, arm64-v8a, ru, xxxhdpi.
- DeepSeek process launched; a PID-scoped Logcat capture is running under `runtime/capture-vivo.ps1`, writing to `runtime/vivo-app-redacted.log`.
- Capture redacts common credential, token, cookie, OTP, email and phone patterns. This is best-effort log hygiene, not a guarantee that arbitrary app log messages cannot contain sensitive data. Review the capture before sharing it.
- Startup logs show PairIP `LicenseClient` could not bind to `com.android.vending.licensing.IBackgroundLicensingService`. This is a local licensing-service binding failure; it is not evidence of a DeepSeek account suspension or server-side auth rejection.
- Logcat is diagnostic only: it does not expose every HTTP request or SSE frame. No Frida instrumentation is active on Vivo; no APK has been modified or reinstalled.

### Current runtime checkpoint

- [x] ADB device connected and identified.
- [x] Official installed app launched without replacing its APK.
- [x] PID-scoped, best-effort redacted Logcat capture started.
- [x] Exact JSON serializer keys for six auth DTOs recovered.
- [ ] Observe one normal user-approved login and `users/current` lifecycle.
- [ ] Observe one normal chat completion/SSE stream and response termination.
- [ ] Inspect cold-start session restoration.


### Frida host tooling checkpoint

- Isolated host environment created at `runtime/frida-venv`; `frida-tools 14.13.2` and Frida core `17.31.1` installed and CLI version verified.
- Vivo package is not debuggable (`run-as: package not debuggable`). Direct Frida attach without root is unavailable; Gadget would require embedding/patching a separate APK build. The installed official APK has not been changed.
- Preferred next runtime target remains the rooted Samsung. Once it is charged and connected, verify `adb root`/`su`, ABI and Android version, then use a matching Frida Server build. No login should be attempted until the instrumentation path is validated.

## Follow-up recovery from generated serializers and coroutine DEX

Additional contracts confirmed from the 2.10.1 APK:

- Password login DTOs: `UsersLoginWithEmailAndPwdRequest` (`u2c` / serializer `s2c`) and `UsersLoginWithPhoneAndPwdRequest` (`x2c` / serializer `v2c`). Both use `/api/v0/users/login`, are in the encrypted-body allowlist, default `os` to `android`, and accept optional `credential_id`. Phone login has optional nullable `area_code`.
- SMS login DTO: `UsersLoginByMobileSmsRequest` (`o2c` / serializer `m2c`) uses `/api/v0/users/login_by_mobile_sms`, fields `mobile_number`, `sms_verification_code`, nullable-but-required `area_code`, `device_id`, and default `os=android`. This route is in both the encryption and GuestPow allowlists.
- Login response: `UsersLoginResponseBizData` (`r2c` / serializer `p2c`) contains required `user` and optional `mfa_ticket`. `ServerUserInfo` (`p7a` / serializer `n7a`) contains `token`, `id`, email/mobile, status and profile fields. The official client maps this into persisted user state and has a separate MFA continuation path; the custom client must not expose or log the raw response body.
- SSE framing: `kv1.A` was re-decompiled using JADX `--show-bad-code --comments-level debug`. The collector recognizes `event: ` and `data: ` lines, dispatches each data line immediately, then clears the event name. It ignores comments, blank lines, `id`, `retry` and unknown fields. `x-ds-sse-heartbeat-timeout-secs` controls the read timeout; default is 10 seconds.
- Chat event dispatcher: `cy1.a` recognizes `ready`, `finish`, `toast`, `hint`, `title`, `update_chat_status`, `update_session`, `update_parent_message`, `update_file`, `close`, `check_client_update`, and `auto_tts_capability`. Unnamed data frames are `DeltaCommand` objects (`p`, `o`, `v`). `aad.H` confirms delta operations `SET`, `APPEND`, and `BATCH`.

The custom client now includes password/SMS login request DTOs and request builders, source-compatible SSE framing, and typed decoding for the core `ready`, `title`, `toast`, `close`, `finish`, and delta events. Full server validation, token persistence/session header integration, MFA completion, genuine device identity and GuestPow providers remain separate tasks.


### Delta reducer implementation checkpoint

The `aad.H` dispatcher was inspected beyond the operation names. It traverses slash-separated paths through w53 nodes, routes SET to node setters and APPEND to node appenders. For BATCH, it resolves the target node, deserializes a list of wx3 commands, carries forward omitted p and o fields, defaults operation to SET, then recursively applies each command. The message root maps `response` to `az`; `az` maps `fragments` to `f12`; `f12` indexes fragments. RESPONSE / TEMPLATE_RESPONSE content and THINK content are distinct fragment fields.

The custom client now implements this traversal/operation model over a JSON response tree in DeepSeekDeltaReducer.kt. APPEND supports fragment arrays and text content, BATCH supports inherited path/operation, and snapshots expose separate answer and thinking text. ChatRepository.sendReduced wires it to decoded SSE. Unit tests cover append, set, batch inheritance and invalid paths. This remains source-derived and fixture-tested; server payload compatibility is not yet live-verified.


### Auth session lifecycle checkpoint

Recovered directly from the APK:
- `ServerUserInfo` serializer `n7a` names its first field `token` and second field `id`; the login business payload serializer `p2c` names `user` and optional `mfa_ticket`.
- The account model `rk6` also starts with `token`, then `id`. The official account store serializes it under MMKV key `key_user_info` (`zw` / `x5`).
- The official API client registers a Ktor bearer provider (`y7a`); its token supplier reads `rz.a`, populated from `ServerUserInfo.token`. It writes `Authorization: Bearer <token>`. The `x-auth-token` occurrences inspected in the other classes belong to telemetry/SDK upload code and are not the chat API session header.

The custom client now parses the login response into a typed outcome without returning raw response bodies. Session token and optional MFA ticket are encrypted with AES-256-GCM using an Android Keystore key. `DeepSeekTransport` adds the Bearer header only to `chat.deepseek.com`, excludes login/registration endpoints, and preserves explicit Authorization headers. App startup wires the encrypted session store into the transport. Sign-out clears both the encrypted session and clearable cookie jar. `allowBackup=false` is set in the app manifest.

Validation: parser tests cover user/token fields, optional MFA ticket, and malformed login payloads; transport tests cover Bearer injection, login exclusion, host scoping and explicit header preservation. This remains source-derived and fixture-tested. MFA continuation, live login validation and authenticated chat are not yet complete.
