# Re:seek

[English](README.md) | **Русский**

[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-1.7.8-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue?style=flat-square)](LICENSE)
[![Release](https://img.shields.io/github/v/release/Bebrazui/Re-Seek?style=flat-square)](https://github.com/Bebrazui/Re-Seek/releases)
[![Stars](https://img.shields.io/github/stars/Bebrazui/Re-Seek?style=flat-square&logo=github)](https://github.com/Bebrazui/Re-Seek/stargazers)

<a href="docs/social-preview.png"><img src="docs/social-preview.png" alt="Re:seek — нативный Android-клиент DeepSeek со встроенным Alpine-агентом" width="100%"/></a>

**Это не обёртка над своим или чужим API и не прокси.** Re:seek — полноценный нативный Android-клиент DeepSeek, **переписанный с нуля** на Kotlin и Jetpack Compose. Он работает напрямую с вашим **официальным аккаунтом DeepSeek** (`chat.deepseek.com`), синхронизирует реальные чаты и историю и общается по родному SSE/WebSocket-протоколу без промежуточных серверов и API-ключей.

Поверх функциональности официального клиента добавлены встроенный shell-агент в Alpine Linux (`proot`), управление телефоном через Shizuku, системный плавающий оверлей Digital Assistant, Live Voice и нативный голосовой ввод/озвучка, декларативные HTTPS-коннекторы, выборочная память между чатами, автоматизации по расписанию и песочница для HTML/SVG-артефактов.

**[Скачать последний APK (`v0.9.0`)](https://github.com/Bebrazui/Re-Seek/releases/latest)** · **Официальный аккаунт DeepSeek · Без API-ключей и прокси · Без аналитики и crash-телеметрии (только официальные проверки Shumei/HIF) · Android 8.0+ (`arm64-v8a`) · MIT**

> Если Re:seek вам полезен, поставьте **[звезду репозиторию](https://github.com/Bebrazui/Re-Seek/stargazers)** — это помогает другим Android- и AI-разработчикам находить проект.

---

## Чем Re:seek отличается

- **Shell-агент в Alpine Linux (`proot`):** инструменты `shell`, `bg` и `analys` внутри встроенного `aarch64`-рутфса Alpine (`ash`, `apk`, доступ к `/sdcard`, до 48 шагов, автоматическое восстановление через `resume_stream` / `continue`, пересинхронизация сессии при `code 26`, кликабельные карточки файлов и папок с авто-ZIP). Модель сама запускает команды, правит файлы и отдаёт артефакты прямо в чат.
- **Управление телефоном через Shizuku (`shizuku_adb`):** встроенный коннектор на Shizuku 13 (`bindUserService`, UID 2000), который сжимает многословные 40-КБ дампы `uiautomator` прямо на устройстве в индексированную карту UI на ~400 токенов (`tap` по ID элемента, Unicode-ввод `type`, `swipe`, `key`, `open`, `shell` и одноходовой `refresh`).
- **Системный Digital Assistant и виджет:** назначьте Re:seek ассистентом по умолчанию (`VoiceInteractionService` + `ACTION_ASSIST`), чтобы вызывать плавающую панель команд поверх любого приложения, или запускайте новый чат, временный чат и Live Voice прямо с домашнего виджета.
- **Автоматизации по расписанию и слэш-команды:** правила на WorkManager (периодические, ≥ 15 мин) и AlarmManager (ежедневно по времени) с HTTPS-пречеком (SHA-256 + ключевое слово), диплинком `reseek://run?task=<id>` и инструментами `automation.create` / `list` / `delete` из чата. Слэш-команды `/automation` и `/<skill_id>` с автодополнением.
- **Agent Skills и память проекта:** изолированные в vault скиллы, подгружаемые по требованию через `skill.load` или `/<skill_id>`, проектный `facts.md`, выборочная память между чатами, пространства и полнотекстовый поиск по сообщениям.
- **Live Voice и нативный TTS:** полно­дуплексный голосовой режим по WebSocket с VAD-шумодавом (high-pass 180 Гц + ZCR + crest-factor) и barge-in, плюс кнопка **Озвучить/Стоп** на любом сообщении через нативный TTS-поток DeepSeek.
- **Цитирование из выделения и временный чат:** выделите фрагмент сообщения — рядом с «Копировать» появится нативная кнопка **Цитата**; включите **Временный чат**, чтобы отключить память/индексацию и удалить сессию при выходе.
- **Дашборд лимитов и настройки в 2 экрана:** живая проверка квот/мьютов сервера (`/api/v0/chat/status`), структурные карточки ошибок лимитов с таймером сброса, локальные бюджеты токенов на 5 ч / день / месяц и чистая двухуровневая иерархия настроек.
- **Декларативные HTTPS-коннекторы:** встроенные пакеты Shizuku, GitHub, Gmail, Google Calendar, Notion, Telegram и Open-Meteo плюс импорт `.zip` / `https://` в один клик с обязательной проверкой хостов и инструментов, токенами в Keystore и изоляцией `UNTRUSTED_DATA`.
- **Плавный стриминг, переходы и цитаты:** delta-reducer на 60 Гц с синхронизированной с кадрами плавной автопрокруткой (уступает пальцу), мягкое появление блоков, shimmer-переходы reasoning и веб-поиска, кликабельные бейджи `[reference:N]`/`[citation:N]` с чипами источников.
- **Офлайн-кэш чатов и режим исследования:** локальный кэш для чтения без сети, структурированные research-прогоны, регулируемая глубина рассуждений, подсветка кода с экспортом в Downloads и изолированные HTML/SVG-превью в `WebView`.

---

## Скриншоты

| Чат и ввод | Меню вложений | Каталог коннекторов |
| :---: | :---: | :---: |
| <img src="docs/screenshots/chat.png" width="250" alt="Экран чата с ASCII-фоном"/> | <img src="docs/screenshots/attachments.png" width="250" alt="Меню вложений"/> | <img src="docs/screenshots/connectors.png" width="250" alt="Каталог декларативных коннекторов"/> |

| Agent Skills | Настройки | Статистика токенов |
| :---: | :---: | :---: |
| <img src="docs/screenshots/skills.png" width="250" alt="Экран Agent Skills"/> | <img src="docs/screenshots/settings.png" width="250" alt="Экран настроек"/> | <img src="docs/screenshots/stats.png" width="250" alt="Экран статистики токенов"/> |

*Снято на Vivo V2405A (Android 17), Re:seek `v0.7.0`.*

---

## Re:seek против официального приложения DeepSeek для Android

| Возможность | Re:seek | Официальное приложение DeepSeek |
| --- | :---: | :---: |
| Открытый исходный код (MIT) | Да | Нет |
| Чат, рассуждения, веб-поиск, загрузка файлов (паритет протокола 2.10.1–2.10.4) | Да | Да |
| Shell-агент Alpine Linux на устройстве (`proot`) | Да | Нет |
| Управление телефоном через Shizuku (`shizuku_adb`) | Да | Нет |
| Декларативные HTTPS-коннекторы (GitHub, Gmail, Calendar, Notion, Telegram, Open-Meteo) | Да | Нет |
| Автоматизации по расписанию (WorkManager / AlarmManager) | Да | Нет |
| Оверлей Digital Assistant + виджет на главном экране | Да | Нет |
| Agent Skills, проектный `facts.md`, пространства, память между чатами | Да | Нет |
| Локальная статистика токенов и бюджеты на 5 ч / день / месяц | Да | Нет |
| Масштаб интерфейса, управление промптом/памятью, офлайн-кэш чатов | Да | Ограниченно |
| Сторонняя аналитика / APM-телеметрия | Нет | ByteDance / APM включены |

*Сравнение отражает официальный APK DeepSeek для Android `2.10.1`–`2.10.4` на момент написания (декабрь 2026).*

---

## Архитектура

```mermaid
flowchart TD
    UI["Compose UI\nChatScreen · AuthScreen · LiveVoiceScreen · ConnectorsScreen · AssistOverlay"] --> VM["ChatViewModel"]
    VM --> REPO["Chat & Voice Repositories\nChatRepository · DeepSeekAuthRepository · DeepSeekVoiceRepository"]
    VM --> TOOLS["Agent & Memory Layer\nAgentToolEngine · MemoryWorkspaceStore · ChatSearchIndexStore"]
    REPO --> NET["Transport & Protocol\nDeepSeekTransport · SseStreamClient · DeepSeekDeltaReducer · DeepSeekPowSolver"]
    TOOLS --> ALPINE["Alpine proot Runtime\nAlpineShellRuntime"]
    TOOLS --> CONN["Connectors & Shizuku\nConnectorRepository · ConnectorRuntime · ShizukuPhoneBridge"]
    UI --> PREVIEW["Sandboxed Preview & Widgets\nArtifactPreview · MarkdownText · ReSeekWidgetProvider"]
```

### Модули

- **Приложение (`app/`):** UI на Jetpack Compose, `ChatViewModel`, OkHttp SSE/WebSocket-транспорт, AES-256-GCM vault в Android Keystore, runtime Alpine-рутфса, мост Shizuku `UserService`, движок декларативных коннекторов, оверлей Digital Assistant, домашний виджет, планировщик автоматизаций и набор unit-тестов.
- **Anti-fraud мост (`shumei/`):** локальный Android-модуль (`com.ishumei.smantifraud`), передающий подлинные сигналы идентификаторов устройства без обхода проверок.

---

## Безопасность

- **Секреты в Keystore:** токены сессий, HTTP-cookies, MFA-тикеты и учётные данные коннекторов шифруются в Android Keystore (AES-256-GCM), `android:allowBackup="false"`.
- **Жёсткие границы:** `LOCAL`-исполнение коннекторов разрешено только встроенному пакету `shizuku_adb`; сторонние импортированные пакеты строго ограничены HTTPS и allowlist'ом проверенных `hosts`. `TarGzExtractor` отклоняет висячие симлинки, хардлинки за пределами корня и слишком большие заголовки.
- **Песочница превью:** HTML/SVG-артефакты рендерятся с `allowFileAccess = false`, `allowContentAccess = false` и `domStorageEnabled = false`.
- **Без обхода анти-бота и без аналитики:** crash- и usage-телеметрия ByteDance/APM удалена; CAPTCHA, MFA, GuestPoW, ChatPoW, Shumei и HIF-проверки подлинности устройства повторяют официальные сценарии клиента и при необходимости интерактивно запрашивают подтверждение пользователя.

---

## Начало работы

### Вариант 1: установить готовый APK

1. Откройте [GitHub Releases](https://github.com/Bebrazui/Re-Seek/releases/latest).
2. Скачайте `Re-seek-v0.7.0-arm64.apk` (Android 8.0+ / `arm64-v8a`).
3. Установите на устройство и войдите в свой аккаунт DeepSeek.

### Вариант 2: установка через Obtainium (автообновления)

1. Установите [Obtainium](https://github.com/ImranR98/Obtainium).
2. Нажмите **Add App** и вставьте `https://github.com/Bebrazui/Re-Seek`.
3. Obtainium будет отслеживать GitHub-релизы и сам предлагать обновления.

### Вариант 3: собрать из исходников

**Требования:** JDK 17+, Android SDK (`compileSdk 36`, `minSdk 26`).

```powershell
# Debug APK
.\gradlew.bat :app:assembleDebug

# Unit-тесты и Lint
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug

# Подписанный Release APK (сначала задайте переменные окружения keystore)
.\gradlew.bat :app:assembleRelease
```

Для подписи release-сборки через Gradle задайте:
`RE_SEEK_KEYSTORE_PATH`, `RE_SEEK_KEYSTORE_PASSWORD`, `RE_SEEK_KEY_ALIAS`, `RE_SEEK_KEY_PASSWORD`.

### Совместимость

- **Android:** 8.0+ (API 26), только `arm64-v8a`.
- **Shizuku:** Shizuku 13+ для управления телефоном через `shizuku_adb` (остальное приложение работает и без него).
- **Проверено на:** Vivo V2405A (Android 17 / API 37).

---

## Документация

- [RESEARCH.md](RESEARCH.md) — статический анализ официального APK DeepSeek для Android (паритет `2.10.1`–`2.10.4`): эндпоинты, заголовки, подсистемы.
- [CUSTOM_CLIENT_SPEC.md](CUSTOM_CLIENT_SPEC.md) — проверенные контракты протокола, схемы запросов/ответов, SSE delta-reducer и модели квот/ошибок.
- [AUTH_REGISTRATION_STREAM_AUDIT.md](AUTH_REGISTRATION_STREAM_AUDIT.md) — аудит авторизации (`Bearer`-сессия, RSA+AES-шифрование тела, `GuestPow`, MFA) и SSE-фрейминга.
- [RUNTIME_TRACE_FINDINGS.md](RUNTIME_TRACE_FINDINGS.md) — запись runtime-трассировки Frida и статус расхождений с живым клиентом.
- [CONNECTORS.md](CONNECTORS.md) — спецификация декларативных HTTPS-коннекторов (`api: 1`), импорт пакетов и граница локального моста `shizuku_adb`.

---

## Участие в разработке

Issues и pull requests приветствуются. См. [CONTRIBUTING.md](CONTRIBUTING.md) — сборка, стиль кода и чек-лист тестов/линта. По вопросам безопасности следуйте [SECURITY.md](SECURITY.md). Обсуждения — в [GitHub Discussions](https://github.com/Bebrazui/Re-Seek/discussions).

Если проект нравится:

- **[Поставьте звезду](https://github.com/Bebrazui/Re-Seek/stargazers)** — это помогает другим находить Re:seek.
- **[Следите за релизами](https://github.com/Bebrazui/Re-Seek/releases)** — чтобы получать новые APK.
- Делитесь опытом и идеями в Discussions.

---

## Отказ от ответственности

Этот репозиторий — независимая техническая реализация, созданная для совместимости и исследований. Она не связана с DeepSeek, не одобрена и не спонсируется им. Пользователи обязаны соблюдать Условия использования DeepSeek и применимое законодательство.
