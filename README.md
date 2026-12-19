# Re:seek

[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-1.7.8-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue?style=flat-square)](LICENSE)
[![Release](https://img.shields.io/github/v/release/Bebrazui/Re-Seek?style=flat-square)](https://github.com/Bebrazui/Re-Seek/releases)

Native Android client for DeepSeek in Kotlin and Jetpack Compose — built directly on the SSE/WebSocket protocol with an embedded Alpine Linux `proot` shell agent, Shizuku phone automation, a system Digital Assistant floating overlay, Live Voice without third-party API keys, declarative HTTPS connectors, selective cross-chat memory, and sandboxed HTML/SVG artifact previews.

**[Download Latest APK (`v0.5.0`)](https://github.com/Bebrazui/Re-Seek/releases/latest)** · **No analytics/crash telemetry (official Shumei/HIF checks only) · Android 8.0+ (`arm64-v8a`)**

---

## Screenshots

| Chat & Composer | Attachments Sheet | Connectors Catalog | Settings & Controls |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/chat.png" width="210" alt="Chat screen with ASCII backdrop"/> | <img src="docs/screenshots/attachments.png" width="210" alt="Attachments menu"/> | <img src="docs/screenshots/connectors.png" width="210" alt="Declarative connectors catalog"/> | <img src="docs/screenshots/settings.png" width="210" alt="Settings screen"/> |

---

## What Makes Re:seek Different

- **Phone Control via Shizuku (`shizuku_adb`):** Built-in connector powered by Shizuku 13 (`bindUserService`, UID 2000) that compresses verbose 40 KB `uiautomator` dumps on-device into an indexed ~400-token UI map (`tap` by element ID, Unicode `type`, `swipe`, `key`, `open`, `shell`, and single-turn `refresh`).
- **System Digital Assistant & Home Widget:** Register Re:seek as Android's default Digital Assistant (`VoiceInteractionService` + `ACTION_ASSIST`) to summon a floating command dock over any app with a monochrome deforming-grid reveal, or launch new chat, temporary chat, and Live Voice straight from the home screen widget.
- **Alpine Linux `proot` Shell Agent:** Streamlined `shell` tool inside an embedded `aarch64` Alpine rootfs (`ash`, `apk`, `/sdcard` access, up to 48 steps, automatic `resume_stream` / `continue` recovery, `code 26` session resync, clickable file/folder cards with auto-ZIP download).
- **Live Voice & Native TTS:** Full-duplex WebSocket voice mode with 180 Hz high-pass + ZCR + crest-factor VAD noise gate and barge-in, plus one-tap **Speak/Stop** on any message via DeepSeek's native TTS stream.
- **Native Selection Quote Reply & Temporary Chat:** Highlight any fragment in a message to get a native **Quote** button right next to Copy in Android's floating toolbar, or toggle **Temporary Chat** to skip memory injection/indexing and delete the session on exit.
- **Server Limits Dashboard & 2-Screen Settings:** Live server quota/mute inspection (`/api/v0/chat/status`), structured limit error cards in chat with reset countdowns, local 5h/daily/monthly token budgets, and a clean two-level Settings hierarchy.
- **Declarative HTTPS Connectors:** Bundled packs for Shizuku, GitHub, Gmail, Google Calendar, Notion, Telegram, and Open-Meteo plus one-click `.zip` / `https://` pack import with mandatory host/tool inspection, Keystore-encrypted tokens, and `UNTRUSTED_DATA` isolation.
- **Smooth Streaming, Transitions & Citations (`main` / next release):** 60 Hz delta reducer with frame-synced smooth auto-scroll that yields on finger drag, subtle block fade-in during generation, active shimmer transitions across reasoning and web search, and clickable `[reference:N]`/`[citation:N]` inline badges with source chips.
- **Reasoning Controls, Token Economy & Sandboxed Previews:** Adjustable reasoning depth, code syntax highlighting with one-tap Downloads export, selective cross-chat memory + workspaces, full-text message search, and locked-down HTML/SVG `WebView` previews.

---

## Architecture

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

### Modules

- **Application (`app/`):** Jetpack Compose UI, `ChatViewModel`, OkHttp SSE/WebSocket transport, AES-256-GCM Keystore vault, Alpine rootfs runtime, Shizuku `UserService` bridge, declarative connector engine, Digital Assistant overlay, home widget, and unit test suite.
- **Anti-fraud Bridge (`shumei/`):** Local Android library module (`com.ishumei.smantifraud`) integrating genuine device identity signals without bypassing verification checks.

---

## Security Highlights

- **Keystore-Backed Secrets:** Session tokens, HTTP cookies, MFA tickets, and connector credentials are encrypted in Android Keystore (AES-256-GCM) with `android:allowBackup="false"`.
- **Hardened Boundaries:** `LOCAL` connector execution is restricted exclusively to the bundled `shizuku_adb` pack; third-party imported packs are strictly limited to HTTPS + verified `hosts` allowlists. `TarGzExtractor` rejects dangling symlinks, hardlinks outside root, and oversized headers.
- **Sandboxed Previews:** Rendered HTML/SVG artifacts run with `allowFileAccess = false`, `allowContentAccess = false`, and `domStorageEnabled = false`.
- **No Anti-Bot Bypass & No Analytics Telemetry:** ByteDance/APM crash and usage telemetry is omitted; CAPTCHA, MFA, GuestPoW, ChatPoW, Shumei, and HIF device-authenticity checks follow official client flows and prompt the user interactively when verification is needed.

---

## Getting Started

### Option 1: Install Prebuilt APK

1. Open [GitHub Releases](https://github.com/Bebrazui/Re-Seek/releases/latest).
2. Download `Re-seek-v0.5.0-arm64.apk` (Android 8.0+ / `arm64-v8a`).
3. Install on your device and sign in with your DeepSeek account.

### Option 2: Build from Source

**Requirements:** JDK 17+, Android SDK (`compileSdk 36`, `minSdk 26`).

```powershell
# Debug APK
.\gradlew.bat :app:assembleDebug

# Unit tests & Lint
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug

# Signed Release APK (set keystore env vars first)
.\gradlew.bat :app:assembleRelease
```

To sign a release build via Gradle, export:
`RE_SEEK_KEYSTORE_PATH`, `RE_SEEK_KEYSTORE_PASSWORD`, `RE_SEEK_KEY_ALIAS`, `RE_SEEK_KEY_PASSWORD`.

---

## Documentation

- [RESEARCH.md](RESEARCH.md) — Static analysis of official DeepSeek Android APK (`2.10.1`–`2.10.4` parity): endpoints, headers, and subsystems.
- [CUSTOM_CLIENT_SPEC.md](CUSTOM_CLIENT_SPEC.md) — Verified protocol contracts, request/response schemas, SSE delta reducer, and quota/error models.
- [AUTH_REGISTRATION_STREAM_AUDIT.md](AUTH_REGISTRATION_STREAM_AUDIT.md) — Verified auth lifecycle (`Bearer` session, RSA+AES body encryption, `GuestPow`, MFA) and SSE framing audit.
- [RUNTIME_TRACE_FINDINGS.md](RUNTIME_TRACE_FINDINGS.md) — Frida runtime capture record and resolution status against live client behavior.
- [CONNECTORS.md](CONNECTORS.md) — Declarative HTTPS connector manifest specification (`api: 1`), pack import, and `shizuku_adb` local bridge boundary.

---

## Disclaimer

This repository is an independent technical implementation created for interoperability and research purposes. It is not affiliated with, endorsed by, or sponsored by DeepSeek. Users must comply with DeepSeek's Terms of Service and applicable laws.
