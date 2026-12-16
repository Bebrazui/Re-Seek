# Re:seek

[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-1.7.8-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue?style=flat-square)](LICENSE)
[![Release](https://img.shields.io/github/v/release/Bebrazui/Re-Seek?style=flat-square)](https://github.com/Bebrazui/Re-Seek/releases)

Independent native Android client for DeepSeek built in Kotlin and Jetpack Compose from recovered mobile protocol contracts, designed for fast streaming, local tool execution, voice interaction, and modular workspace control.

---

## Core Capabilities

| Area | What Is Implemented |
| :--- | :--- |
| **Protocol & Auth** | Encrypted credential exchange (AES-128-CBC + RSA-OAEP SHA-256), Email/SMS verification, MFA handling, hCaptcha & Shumei SDK integration, Keystore AES-256-GCM token and cookie storage. |
| **Fast Streaming & PoW** | Direct `BufferedSource` SSE streaming, O(N) `DeepSeekDeltaReducer`, pre-warmed sessions, and multi-threaded zero-allocation `DeepSeekHashV1` Proof-of-Work solver. |
| **Live Voice Mode** | Real-time WebSocket ASR + PCM TTS streaming with custom 180 Hz high-pass, ZCR, and crest-factor VAD filtering to reject ambient noise and handling bumps, plus barge-in support. |
| **Alpine Agent (`proot`)** | Embedded `aarch64` Alpine Linux rootfs (`proot`) for local `shell`, `read`, `write`, and `edit` tools, attachment staging into `/app_files/attachments`, and downloadable file cards. |
| **Declarative Connectors** | Manifest-driven HTTPS connectors (`manifest.json`) with allowlisted hosts, Keystore secret storage, two-column tile catalog with vector brand icons, and execution without requiring Alpine agent mode. |
| **Selective Auto-Memory** | Cross-chat long-term fact extraction (`memory.save` / `memory.forget`) bounded by strict limits (`16` facts, `120` chars/fact, `1200` chars total) with automatic deduplication, FIFO eviction, and no extra LLM roundtrip when text output is present. |
| **Workspaces** | Isolated project spaces with custom instructions, filtered chat history, scoped auto-memory, and dedicated `/app_files/workspaces/<id>` directories. |
| **Artifact Preview** | Inline HTML and SVG rendering inside a sandboxed `WebView` (`allowFileAccess=false`, `allowContentAccess=false`, `domStorageEnabled=false`) with `Preview` / `Code` toggle and fullscreen viewer. |
| **UI & Ergonomics** | Dark and light graphite themes, interactive ASCII canvas background, global UI scale slider (`80%–125%`), Markdown tables/code blocks, custom photo/file pickers, and configurable auto-approval & timeouts. |

---

## Architecture

```mermaid
flowchart TD
    UI["Compose UI\nChatScreen · AuthScreen · LiveVoiceScreen · ConnectorsScreen"] --> VM["ChatViewModel"]
    VM --> REPO["Chat & Voice Repositories\nChatRepository · DeepSeekAuthRepository · DeepSeekVoiceRepository"]
    VM --> TOOLS["Agent & Memory Layer\nAgentToolEngine · MemoryWorkspaceStore"]
    REPO --> NET["Transport & Protocol\nDeepSeekTransport · SseStreamClient · DeepSeekDeltaReducer · DeepSeekPowSolver"]
    TOOLS --> ALPINE["Alpine proot Runtime\nAlpineShellRuntime"]
    TOOLS --> CONN["Connector Runtime\nConnectorRepository · ConnectorRuntime · ConnectorSecretStore"]
    UI --> PREVIEW["Sandboxed Preview\nArtifactPreview · MarkdownText"]
```

### Key Modules

- **Application (`app/`):** Jetpack Compose UI, `ChatViewModel`, OkHttp SSE/WebSocket transport, AES-256-GCM Keystore vault, Alpine rootfs extractor & executor, connector engine, and unit test suite.
- **Anti-fraud Bridge (`shumei/`):** Local Android library module (`com.ishumei.smantifraud`) integrating genuine device identity signals without forging or bypassing verification checks.

---

## Security & Privacy

- **Keystore-Backed Secrets:** Session tokens, HTTP cookies, MFA tickets, and connector API credentials are encrypted using Android Keystore keys (AES-256-GCM); `android:allowBackup="false"` disables unencrypted/ciphertext cloud backups.
- **Sandboxed Artifact Execution:** Rendered HTML/SVG previews disable file access, content URI access, and DOM storage (`allowFileAccess = false`, `allowContentAccess = false`, `domStorageEnabled = false`).
- **Scoped Connectors:** Outbound connector calls require `https://`, verify standard ports, enforce per-manifest host allowlists with redirects disabled, inject tokens at the transport boundary, and label responses as untrusted data.
- **No Anti-Bot Bypass:** CAPTCHA, MFA, GuestPoW, ChatPoW, and Shumei challenges follow official client protocols and prompt the user interactively when verification is required.

---

## Getting Started

### Option 1: Install Prebuilt APK

1. Open [GitHub Releases](https://github.com/Bebrazui/Re-Seek/releases).
2. Download the latest `Re-seek-v*-arm64.apk` (Android 8.0+ / `arm64-v8a`).
3. Install on your device and sign in with your DeepSeek account.

### Option 2: Build from Source

**Requirements:** JDK 17+, Android SDK (`compileSdk 36`, `minSdk 26`).

```powershell
# Debug APK
.\gradlew.bat :app:assembleDebug

# Unit tests & Lint
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug

# Release APK (unsigned unless RE_SEEK_KEYSTORE_* env vars are set)
.\gradlew.bat :app:assembleRelease
```

To produce a signed release APK via Gradle, export:
`RE_SEEK_KEYSTORE_PATH`, `RE_SEEK_KEYSTORE_PASSWORD`, `RE_SEEK_KEY_ALIAS`, `RE_SEEK_KEY_PASSWORD`.

Built APKs are placed under `app/build/outputs/apk/`.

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
