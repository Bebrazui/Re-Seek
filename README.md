# Re:seek

[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-1.7.8-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue?style=flat-square)](LICENSE)
[![Release](https://img.shields.io/github/v/release/Bebrazui/Re-Seek?style=flat-square)](https://github.com/Bebrazui/Re-Seek/releases)

Independent native Android client for DeepSeek in Kotlin and Jetpack Compose — built around the direct SSE/WebSocket protocol with an embedded Alpine Linux `proot` agent, Live Voice mode without third-party API keys, declarative HTTPS connectors, selective cross-chat memory, and sandboxed HTML/SVG artifact previews.

**[Download Latest APK (`v0.3.0`)](https://github.com/Bebrazui/Re-Seek/releases/latest)** · **No telemetry, no bloat, Android 8.0+ (`arm64-v8a`)**

---

## Screenshots

| Chat & Composer | Attachments Sheet | Connectors Catalog | Settings & Controls |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/chat.png" width="210" alt="Chat screen with ASCII backdrop"/> | <img src="docs/screenshots/attachments.png" width="210" alt="Attachments menu"/> | <img src="docs/screenshots/connectors.png" width="210" alt="Declarative connectors catalog"/> | <img src="docs/screenshots/settings.png" width="210" alt="Full-screen settings"/> |

---

## Why Re:seek

- **Live Voice Mode (Built-In ASR + TTS):** Real-time WebSocket voice conversations using DeepSeek's native speech streams with a 180 Hz high-pass, ZCR, and crest-factor VAD noise gate + instant barge-in. No OpenAI/ElevenLabs keys required.
- **Local Alpine `proot` Agent:** Runs `shell`, `read`, `write`, and `edit` tools inside an embedded `aarch64` Alpine Linux rootfs with `/sdcard` access, attachment staging, and clickable file download cards.
- **Declarative HTTPS Connectors (Even Without Agent Mode):** Add `manifest.json` packs for GitHub, Gmail, Google Calendar, Notion, Telegram, or Open-Meteo (`geocode` + `forecast`) with strict HTTPS host allowlists, Keystore-encrypted tokens bound to manifest hosts, and untrusted-output isolation.
- **Multi-Block Reasoning & Search Timeline:** Preserves interleaved server fragments (`THINK` -> `SEARCH` -> `THINK` -> `RESPONSE`) and collapses multi-step tool/search traces cleanly into an expandable **Work** group.
- **Selective Auto-Memory & Workspaces:** Cross-chat `memory.save` / `memory.forget` bounded to 16 short facts (`<= 120` chars each, `<= 1200` total) with deduplication, alongside isolated project workspaces and full-text chat message search.
- **Sandboxed Artifact Preview:** Live HTML/SVG preview inside a locked-down `WebView` (`allowFileAccess = false`, `allowContentAccess = false`, `domStorageEnabled = false`) with Code/Preview toggle and fullscreen mode.
- **Zero-Allocation PoW & Fast SSE:** Direct `BufferedSource` SSE streaming, O(N) delta reduction, session pre-warming, and a multi-threaded `DeepSeekHashV1` Proof-of-Work solver.

---

## Core Capabilities

| Area | Implementation |
| :--- | :--- |
| **Protocol & Auth** | Encrypted credential exchange (AES-128-CBC + RSA-OAEP SHA-256), Email/SMS verification, MFA handling, interactive hCaptcha & Shumei SDK integration, Keystore AES-256-GCM token and cookie storage. |
| **Streaming & Timeline** | O(N) `DeepSeekDeltaReducer`, interleaved `THINK`/`SEARCH`/`RESPONSE` block preservation (`ChatStreamBlock`), collapsible compact timeline groups, and 16 ms paced rendering. |
| **Search & Navigation** | Inverted-token full-text chat index (`ChatSearchIndexStore`) persisted on device for searching messages and snippets directly from the drawer. |
| **Agent & Connectors** | Sandboxed `proot` Alpine execution + manifest-driven `ConnectorRuntime` (`https://` only, redirect-free, path traversal guards, host-bound Keystore credentials). |
| **UI & Ergonomics** | Dark and light neutral-graphite themes, interactive ASCII canvas, `easeOut` micro-transitions, global UI scale (`80%–125%`), Markdown code blocks & tables, and custom photo/file pickers. |

---

## Architecture

```mermaid
flowchart TD
    UI["Compose UI\nChatScreen · AuthScreen · LiveVoiceScreen · ConnectorsScreen"] --> VM["ChatViewModel"]
    VM --> REPO["Chat & Voice Repositories\nChatRepository · DeepSeekAuthRepository · DeepSeekVoiceRepository"]
    VM --> TOOLS["Agent & Memory Layer\nAgentToolEngine · MemoryWorkspaceStore · ChatSearchIndexStore"]
    REPO --> NET["Transport & Protocol\nDeepSeekTransport · SseStreamClient · DeepSeekDeltaReducer · DeepSeekPowSolver"]
    TOOLS --> ALPINE["Alpine proot Runtime\nAlpineShellRuntime"]
    TOOLS --> CONN["Connector Runtime\nConnectorRepository · ConnectorRuntime · ConnectorSecretStore"]
    UI --> PREVIEW["Sandboxed Preview\nArtifactPreview · MarkdownText"]
```

### Key Modules

- **Application (`app/`):** Jetpack Compose UI, `ChatViewModel`, OkHttp SSE/WebSocket transport, AES-256-GCM Keystore vault, Alpine rootfs extractor & executor, connector engine, search index, and 90-test unit suite.
- **Anti-fraud Bridge (`shumei/`):** Local Android library module (`com.ishumei.smantifraud`) integrating genuine device identity signals without bypassing verification checks.

---

## Security Highlights

- **Keystore-Backed Secrets:** Session tokens, HTTP cookies, MFA tickets, and connector credentials are encrypted in Android Keystore (AES-256-GCM) with `android:allowBackup="false"`. Connector secrets are bound to the manifest's verified `hosts` allowlist.
- **Hardened Extractors & Parsers:** `TarGzExtractor` rejects dangling symlinks, hardlinks outside target root, and oversized PAX/ustar metadata; `DeepSeekToolParser` executes only strict ```` ```json:tool ```` / DSML invocations with untrusted-data tagging on external tool output.
- **Sandboxed Previews:** Rendered HTML/SVG artifacts run without file, content URI, or DOM storage access.
- **No Anti-Bot Bypass:** CAPTCHA, MFA, GuestPoW, ChatPoW, and Shumei follow official client flows and prompt the user interactively when verification is needed.

---

## Getting Started

### Option 1: Install Prebuilt APK

1. Open [GitHub Releases](https://github.com/Bebrazui/Re-Seek/releases).
2. Download `Re-seek-v0.3.0-arm64.apk` (Android 8.0+ / `arm64-v8a`).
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

Built APKs are written under `app/build/outputs/apk/`.

---

## Documentation

- [RESEARCH.md](RESEARCH.md) — APK structure, API endpoints, serializers, and challenge flows.
- [CUSTOM_CLIENT_SPEC.md](CUSTOM_CLIENT_SPEC.md) — Recovered protocol contracts and request/response schemas.
- [AUTH_REGISTRATION_STREAM_AUDIT.md](AUTH_REGISTRATION_STREAM_AUDIT.md) — Auth, SMS/Email verification, RSA+AES payload encryption, and SSE framing audit.
- [RUNTIME_TRACE_FINDINGS.md](RUNTIME_TRACE_FINDINGS.md) — Runtime instrumentation notes and delta stream verification.
- [CONNECTORS.md](CONNECTORS.md) — Declarative connector manifest specification (`api: 1`).

---

## Disclaimer

This repository is an independent technical implementation created for interoperability and research purposes. It is not affiliated with, endorsed by, or sponsored by DeepSeek. Users must comply with DeepSeek's Terms of Service and applicable laws.
