# DeepSeek Android 2.10.1 — спецификация для независимого клиента

> Статический анализ установленного Android APK. Документ описывает подтверждённое по декомпилированным исходникам поведение. Это не гарантия совместимости с текущим сервером: серверные правила могут меняться независимо от версии APK. В декомпиляции есть ошибки JADX, поэтому спорные участки помечены отдельно.

## 1. Исходный артефакт и идентификация

| Поле | Подтверждённое значение |
|---|---|
| Package ID | `com.deepseek.chat` |
| Версия | `2.10.1` |
| Version code | `304` |
| minSdk | `32` |
| targetSdk | `36` |
| Launcher | `com.deepseek.chat.MainActivity` |
| Application wrapper | `com.pairip.application.Application` |
| App class | `com.deepseek.chat.App` |
| Основной API host | `chat.deepseek.com` |
| HTTP stack | Ktor, OkHttp engine (в дереве найден OkHttp 4.12.0) |
| Основные локальные хранилища | MMKV; также присутствует WCDB |

APK splits сохранены в `apks\`, JADX output — `jadx\sources\` и `jadx\resources\`.

Важно: `x-client-version` — значение HTTP-заголовка, `versionName` — метаданные APK. Для исследованной сборки оба согласуются: `2.10.1`. Наличие этих значений не доказывает, что сервер принимает только эту версию или что подстановка строки версии достаточна для совместимости.

## 2. Сетевая архитектура

### 2.1 Основной Ktor pipeline

Основной pipeline устанавливается методом `fga.a(...)`. В него регистрируются, среди прочего:

- `xj9.a` — plugin с именем `RequestBodyEncryption`;
- `mu3.b` — request hook, использующий `hk`;
- сетевые/репортинговые и дополнительные плагины Ktor.

`hk` — синтетический callback-класс с несколькими ветками. Его HTTP-ветка (switch default, строки около 703–737) изменяет URL builder и request headers. Она устанавливает host `chat.deepseek.com`, configured port/base URL из объекта `cw`, затем добавляет клиентские поля и условные HIF-поля.

Отдельный plugin `v96` (ветка 3, устанавливается через другой путь) добавляет Referer и базовые client headers. Не следует механически объединять два plugin path: конкретный набор заголовков зависит от экземпляра HTTP-клиента и пути запроса.

### 2.2 Транспорт

- TLS обязателен: в Manifest `usesCleartextTraffic=false`.
- Release network security config доверяет системным trust anchors; user CA указан только в debug overrides.
- Не обнаружено подтверждения, что app использует стандартный `Authorization: Bearer ...` для основного chat API.
- Не удалось статически подтвердить полный CookieStorage/session lifecycle. Поэтому нельзя считать отсутствие явного Authorization доказательством отсутствия авторизации.
- Вхождения `x-auth-token` в части SDK относятся к ByteDance/APM telemetry/crash transport, а не к chat API. Не копировать этот заголовок в клиент по одному совпадению строки.

## 3. Заголовки

### 3.1 Подтверждённые в основном HTTP hook

| Заголовок | Источник / значение | Условность |
|---|---|---|
| `x-client-platform` | `android` | Постоянный для этой Android-сборки |
| `x-client-version` | `2.10.1` | Значение версии клиента |
| `x-client-locale` | Android string resource `R.string.locale` | Зависит от locale/configuration |
| `x-client-bundle-id` | `com.deepseek.chat` | Package ID |
| `x-client-timezone-offset` | Текущий timezone offset в секундах | Вычисляется из timezone rules и текущего времени; кешируется в `a17.b` |
| `x-device-model` | Android `Build.MODEL` | Значение модели устройства |
| `x-device-id` | `i04.b()` через callback `mb` | Условный app/device identifier; добавляется только если включён локальный enable/consent flag и значение не пустое |
| `x-hif-dliq` | `zf5.a` | Добавляется только если значение не null |
| `x-hif-leim` | `zf5.b` | Добавляется только если значение не null |

Ветка `hk` вызывает callback `r35Var4.f(lu3Var)` между базовыми headers и HIF. Callback теперь установлен: `fga.a(...)` создаёт `new mb(vbVar, i04Var)`, а `mb` реализует `r35`. Его активная ветка добавляет `x-device-id`, если `i04.b()` вернул непустое значение. `i04.b()` gated локальным Boolean enable/consent state из `y1c`; при разрешении использует Android `Settings.Secure android_id`, `Build.BRAND` и package context для получения производного идентификатора, кешируемого в `AtomicReference`. Ветка `mb` с `x-rangers-id` в двух найденных конструкторах не активна: оба конструктора задают switch index 0. Это app/device identity metadata; не следует подменять её произвольным или скопированным идентификатором.

### 3.2 Подтверждённые в отдельном plugin

В `v96.java`, ветка 3:

| Заголовок | Значение |
|---|---|
| `Referer` | `https://chat.deepseek.com` |
| `x-client-platform` | `android` |
| `x-client-version` | `2.10.1` |
| `x-client-locale` | `R.string.locale` |
| `x-client-bundle-id` | `com.deepseek.chat` |

### 3.3 Не подтверждены как обязательные app headers

В основном chat request call path не найдено надёжного подтверждения ручной установки `User-Agent`, `Accept-Language`, `Origin`, `X-Requested-With`, `Sec-Fetch-*` или `Authorization`. Некоторые такие строки присутствуют в сторонних SDK, WebView, OkHttp или telemetry. Не добавлять их по умолчанию без привязки к конкретному app HTTP client.

Библиотека/engine может самостоятельно добавлять транспортные заголовки (например Host, Content-Length, Accept-Encoding, User-Agent). Это нужно отличать от app-specific headers и проверять на фактическом запросе.

## 4. Request-body encryption

Это важная часть основного pipeline, подтверждённая статически.

- Plugin: `xj9.a`, имя `RequestBodyEncryption`.
- Реализация hook: `uj9` создаёт `wj9`.
- В `wj9.A(...)` шифрование применяется только к маршрутам из `xj9.b`.
- Список маршрутов:
  - `/api/v0/users/create_sms_verification_code`
  - `/api/v0/users/create_email_verification_code`
  - `/api/v0/users/login`
  - `/api/v0/users/login_by_mobile_sms`
  - `/api/v0/users/register`
  - `/api/v0/users/register_by_mobile`
  - `/api/v0/users/check_sms_code`
  - `/api/v0/users/check_email_code`
  - `/api/v0/users/mobile_reset_password`
  - `/api/v0/users/email_reset_password`
  - `/api/v0/users/rebind_mobile/finish`
  - `/api/v0/users/oauth/wechat/mobile_verification`

Подтверждённые детали реализации:
1. Hook получает исходное тело запроса как string, byte array или уже подготовленное тело.
2. Байты тела передаются в `ccd.m(byte[])`.
3. Генерируются случайные 16-byte AES key и 16-byte IV.
4. Собирается 32-byte материал (AES key + IV), который шифруется RSA-OAEP с SHA-256 и MGF1-SHA256.
5. Само тело шифруется AES/CBC/PKCS5Padding.
6. В запрос добавляется `x-request-encryption-key` с RSA-шифротекстом; body заменяется на зашифрованные байты.
7. Используемый RSA PublicKey находится в объекте `ccd`; источник/ротация этого ключа требуют отдельного анализа. Не считать, что можно зашить произвольный ключ или переиспользовать ключ из старой версии.

Это не общий режим для всех endpoints: список маршрутов явно ограничен. Нельзя отправлять уже зашифрованное тело на обычные endpoints или повторно шифровать его. Для независимого клиента корректный путь — использовать поддерживаемый сервером официальный механизм входа/API, если он доступен; имитация защитного механизма без действующего ключевого материала не даст валидного запроса.

## 5. Proof-of-Work и дополнительные серверные данные

### 5.1 PoW

- Challenge endpoint: `POST /api/v0/chat/create_pow_challenge`.
- Request DTO: `mw1`.
- Построение запроса видно в `u61`; coordinator — `ei2`; используется native/crypto API `com.deepseek.crypto.PowCalculator`.
- Remote config содержит `pow_prefetch`, `pow_prefetch_count`, `authed_pow_functions`.
- Chat dispatcher `l04` добавляет `X-DS-PoW-Response` в запросы completion, regenerate, edit и continue, если в соответствующей операции имеется proof value.
- Это не постоянный header. Его наличие зависит от результата отдельного PoW flow и политики для операции.

Challenge/proof — серверная проверка. В текущем исследовании не восстановлен полный DTO challenge, валидатор и все условия применения. Нельзя считать, что пустая строка, постоянная строка или произвольное значение пройдёт проверку.

### 5.2 HIF

- `zf5` получает два значения из серверных flow `dg5.a` и `dg5.b`.
- Они хранятся как `zf5.a` и `zf5.b`.
- `hk` передаёт их в `x-hif-dliq` и `x-hif-leim`, если значения доступны.
- Retry/backoff связан с remote setting `hif_max_retry_interval_secs` и логикой `rm9`.

Семантика значений в декомпилированном коде не установлена. Это opaque server-issued metadata. Не генерировать их самостоятельно и не считать эквивалентом локального device fingerprint.

### 5.3 Remote-config flags, связанные с проверками

Обнаружены ключи:
- `should_use_sm_device_id`
- `sm_sdk_host`
- `hcaptcha_enabled`
- `enable_google_sign_in_captcha`
- `authed_pow_functions`
- `pow_prefetch`
- `pow_prefetch_count`
- `hif_max_retry_interval_secs`

Это подтверждает наличие переключателей/настроек соответствующих подсистем, но не доказывает, что все они выполняются на каждом chat request. Точный SmAntiFraud data flow и конкретная привязка callback `r35Var4` требуют продолжения анализа.

## 6. Chat request dispatch

Основной dispatcher: `l04.e(...)`.

Подтверждённые операции:

| Операция / DTO | Endpoint | HTTP method |
|---|---|---|
| completion (`m12`) | `/api/v0/chat/completion` | POST |
| regenerate (`hi2`) | `/api/v0/chat/regenerate` | POST |
| resume stream (`ni2`) | `/api/v0/chat/resume_stream` | POST |
| edit (`f02`) | `/api/v0/chat/edit_message` | POST |
| continue | `/api/v0/chat/continue` | POST |

Для каждого типа dispatcher выбирает сериализатор/serializer descriptor и отдельный timeout. Timeout значения могут браться из MMKV override, remote settings cache или remote config. Для completion, regenerate, resume, edit и continue используются отдельные настройки:
- `completion_request_timeout_ms`
- `regenerate_request_timeout_ms`
- `resume_request_timeout_ms`
- `edit_request_timeout_ms`
- `continue_request_timeout_ms`

Dispatcher создаёт request builder, задаёт POST, путь, DTO body и serializer, затем условно прикладывает PoW header. Тела сериализуются через Kotlin serialization/внутренние serializer descriptors; точные JSON field names нужно извлекать по моделям и сериализаторам соответствующих DTO, а не выводить из имён endpoint.

### 6.1 Прочие подтверждённые endpoint groups

**Chat**
- `/api/v0/chat/history_messages`
- `/api/v0/chat/status`
- `/api/v0/chat/resume_stream`
- `/api/v0/chat/stop_stream`
- `/api/v0/chat/message_feedback`
- `/api/v0/chat/create_pow_challenge`

**Sessions**
- `/api/v0/chat_session/create`
- `/api/v0/chat_session/delete_all`

**Files / knowledge index**
- `/api/v0/file/upload_file`
- `/api/v0/index/prepare`
- `/api/v0/index/query`

**Users / auth**
- `/api/v0/users/current`
- `/api/v0/users/login`
- `/api/v0/users/logout`
- `/api/v0/users/settings`
- `/api/v0/users/auth_token/list`
- Также обнаружены registration, mobile/email verification, MFA, OAuth/WeChat/Google и password-reset routes.

**Voice**
- `/api/v0/asr/ws` — WebSocket route.
- `/api/v0/chat/tts/` — TTS route.

Наличие маршрута в декомпиляции не означает, что он доступен анонимно или поддерживается внешними клиентами.

## 7. Streaming / response handling

- `es3.java` помечает completion/edit/regenerate/continue/call-start как streaming-like операции.
- Dispatcher включает `resume_stream` и `stop_stream` как отдельные действия.
- Полный wire framing (SSE vs иной формат), heartbeat, event schema, финальные события, reconnect semantics и resume cursor пока не подтверждены.
- Для полноценного клиента нужно отдельно разобрать response parser и сериализаторы stream events. Не считать обычный JSON response эквивалентом streaming протокола.

## 8. Авторизация и cookies — открытый вопрос

Статический поиск не выявил подтверждённого app-specific `Authorization` header на call sites chat endpoints. При этом:
- есть `/api/v0/users/login`, `/api/v0/users/current`, `/api/v0/users/logout` и auth-related routes;
- есть сетевой Cookie/Set-Cookie parsing code в зависимостях;
- в текущем дереве JADX не удалось надёжно связать cookie storage implementation с основным chat Ktor client;
- вхождения `x-auth-token` в части SDK относятся к telemetry/crash reporting.

Следовательно, способ поддержания authenticated session ещё не установлен. Нельзя корректно строить custom client, полагаясь на предположение «Cookie auth» или «Bearer auth». Требуется проследить login response → session persistence → следующий `/users/current` → logout, не записывая сами секреты в логи или документацию.

## 9. Рекомендуемая архитектура собственного клиента

Разделить реализацию на независимые компоненты:

1. **Transport** — TLS, base URL, timeouts, redirects, compression, cancellation.
2. **Client metadata** — версия приложения, package ID, platform, locale, timezone, model; только корректные реальные значения своего клиента.
3. **Session provider** — официально полученная пользовательская сессия; защищённое хранение, expiry/logout, без копирования чужих токенов.
4. **Request serializers** — DTO и точная сериализация JSON/multipart по endpoint.
5. **Chat API** — create session, completion, history, edit, regenerate, continue, stop, status, feedback.
6. **Streaming parser** — event framing, partial deltas, finish/error, reconnect/resume.
7. **File API** — upload + index prepare/query.
8. **Voice API** — ASR WebSocket и TTS отдельно от chat transport.
9. **Capability/verification handling** — обрабатывать серверный отказ/требование challenge/CAPTCHA штатным поддерживаемым способом; не подставлять фиктивные PoW/HIF/device values и не обходить проверку.
10. **Observability** — request ID, endpoint, latency, HTTP status, server error code; обязательная редактировка Authorization/Cookie/Set-Cookie и чувствительных полей.

## 10. Что необходимо подтвердить до заявления «запрос реально проходит»

Статическая декомпиляция не может подтвердить приём запроса сервером. Нужны следующие проверки на разрешённой учётной записи и актуальном официальном клиенте:

- [ ] Установить фактический auth/session mechanism без экспорта credentials.
- [ ] Проследить реальный request lifecycle `login → current → chat` и logout.
- [ ] Восстановить exact JSON schemas для DTO completion/session/history и обязательные поля.
- [ ] Разобрать streaming framing и response event parser.
- [ ] Проверить, какие endpoints требуют PoW и какие server-issued metadata обязательны в конкретном состоянии.
- [ ] Выяснить источник/обновление RSA public key для request-body encryption, если требуется реализация официального login flow.
- [ ] Сверить версию клиента и серверные remote-config values на текущей версии приложения.
- [ ] Провести runtime test с USB debugging на подключённом устройстве; на момент исследования ADB сообщал `no devices/emulators found`.
- [ ] Проверить реальные HTTP status/error codes и поведение retry/cancellation.

## 11. Ограничения текущего исследования

1. Это статический анализ APK 2.10.1 / versionCode 304, а не актуальная серверная спецификация.
2. JADX сообщил о сотнях ошибок декомпиляции; часть coroutine/control-flow восстановлена неполно.
3. Динамическая трассировка не проводилась: ADB-устройство не было подключено.
4. Auth/session storage, callback `r35Var4`, точные DTO fields, streaming wire protocol, HIF semantics и полная PoW schema остаются открытыми.
5. Сервер может отклонять внешний клиент независимо от корректности обычных HTTP headers: серверная политика, аккаунт, лимиты, CAPTCHA/PoW и изменения API находятся вне контроля клиента.

## 12. Исходники, на которые опирается документ

- `AndroidManifest.xml` — package/version/SDK/TLS config.
- `fga.java` — основной Ktor plugin installation.
- `hk.java` — основной app header hook и host selection.
- `mb.java`, `i04.java`, `y1c.java` — разрешение и добавление `x-device-id`.
- `v96.java` — дополнительный header plugin.
- `xj9.java`, `uj9.java`, `wj9.java`, `ccd.java`, `tj9.java` — request-body encryption path.
- `l04.java` — chat dispatcher, routes, timeouts, PoW header.
- `br0.java`, DTO и serializer descriptors — completion request model path.
- `u61.java`, `ei2.java` — PoW challenge/coordinator.
- `zf5.java`, `rm9.java` — HIF values/retry configuration.
- `b21.java` — user/session routes including current/settings/auth token list.
- `cs3.java`, `xj9.java` — auth endpoint groups and encryption route allowlist.
- `es3.java` — streaming-like operation classification.

---

**Итог:** уже подтверждены клиентская идентификация, часть HTTP pipeline, основные chat routes, условный PoW/HIF flow и отдельное RSA-OAEP + AES-CBC шифрование тел для ряда auth endpoints. Этого достаточно, чтобы спроектировать слои собственного клиента, но пока недостаточно, чтобы честно обещать успешный login и прохождение всех серверных проверок. Критические блокеры — auth/session lifecycle, точные DTO, streaming parser, динамические server-issued checks и runtime verification.


## Дополнение: auth middleware и SSE

Смотри AUTH_REGISTRATION_STREAM_AUDIT.md: в APK обнаружен отдельный GuestPow plugin для auth/registration endpoints (X-DS-Guest-Pow-Response), отдельный RequestBodyEncryption allowlist, CAPTCHA/SmAntiFraud integrations и SSE handler для `text/event-stream` с heartbeat timeout header. Полный session lifecycle и stream event schema пока не подтверждены.
