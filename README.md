# DeepSeek Mobile (Android)

Native Android client prototype using Kotlin, Jetpack Compose and OkHttp.

## Build

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:lintDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

## Implemented

- Compose chat shell.
- OkHttp HTTPS transport with cookie matching by domain/path.
- AES-GCM encrypted cookie persistence using an Android Keystore key.
- SSE framing and streaming transport; raw events are forwarded on the main thread.
- `POST /api/v0/chat_session/create` and response parsing: `data.chat_session.id`, `current_message_id`, `model_type`, and `ttl_seconds` from the `pn2` / `l6a` serializers.
- Completion request DTO with exact keys from `k12.java`; `ChatRepository` creates sessions and submits completion requests through SSE.
- Email verification request/check and email registration payloads recovered from `yh3`, `fx2`, `bi9`, `ei9`.
- SMS verification request/check payloads recovered from `ni3` and `px2`.
- AES-128-CBC + RSA-OAEP SHA-256 request encryption matching `ccd.m` / `wj9`; RSA public key recovered from `g3a.java`.
- Auth repository parses the recovered login response (`r2c` / `p7a`) into a safe typed outcome; raw bodies and token-bearing payloads are not exposed to callers.
- Session token and optional MFA ticket are stored as AES-256-GCM ciphertext under an Android Keystore key; `allowBackup=false` prevents ciphertext-only session backups.
- `DeepSeekTransport` mirrors the official Ktor bearer provider: `Authorization: Bearer <ServerUserInfo.token>`. Login endpoints are excluded; the token is scoped to `chat.deepseek.com`. Sign-out clears session data and persisted cookies.

## Connectors

- Manifest-driven connector catalog: bundled packs are seeded into `<filesDir>/connectors`
  (`/app_files/connectors` in Alpine), scanned at runtime, and exposed on a full-screen
  "Коннекторы" page with search, recommended section and minimal cards (avatar, name,
  version, description, Подключить/Отключить button; see `CONNECTORS.md`).
- Enabled connectors are injected into the agent directive at the start of a chat; the model
  reads `manifest.json`/`README.md` from the connector folder for schemas.
- Tools with a declarative `request` are executed by `ConnectorRuntime`: HTTPS-only host
  allowlist, template rendering, token injection from an Android Keystore vault, response
  shaping and `UNTRUSTED_DATA` marking. `write` tools require approval.
- Attachments (photos, files, pasted text) are staged into `/app_files/attachments/...` and
  listed in the agent prompt, so the model can use them while building a project.
- Markdown links to Alpine paths (`[file](/app_files/...)`) render as download cards with
  name, type icon, size and a "Скачать" button (MediaStore Downloads on API 29+).

## Remaining blockers before end-to-end account use

1. **MFA continuation is incomplete.** Password/SMS login response parsing, encrypted session persistence and Bearer injection are implemented from the recovered APK contract. The MFA continuation request and post-MFA session transition still need to be recovered and wired.
2. **Human verification providers are not integrated.** Email/SMS code creation requires real Shumei verification (`region`, `rid`), hCaptcha token and genuine device ID. `AuthHumanVerificationProvider` is the integration boundary.
3. **GuestPow provider is not integrated.** Registration and verification-code creation require a server-issued `X-DS-Guest-Pow-Response`. `AuthChallengeProvider` is required; the client does not fabricate or bypass the challenge.
4. **Chat Shumei identity and chat PoW providers are not integrated.** Completion is guarded until a genuine device identity is supplied; chat PoW is attached only when supplied by a verified provider.
5. **SSE business-event coverage is partial.** Core events are decoded and Delta commands update a local response-fragment tree. Less common events, full fragment variants and live-server compatibility still need validation.

The send button remains disabled until the login/MFA UI and official verification/device providers are integrated. The app does not bypass CAPTCHA, MFA, GuestPow, chat PoW, or device-integrity checks. Cookies are encrypted at rest; diagnostics do not record credentials or session secrets.

## Newly transferred APK contracts

- Email/password and phone/password login request builders use the recovered `s2c` / `v2c` serializers and encrypted `/api/v0/users/login` body.
- SMS login uses the recovered `m2c` serializer, encrypted `/api/v0/users/login_by_mobile_sms`, and a server-issued GuestPow response.
- SSE framing now matches the original `kv1` collector: each `data: ` line is delivered immediately with the preceding `event: ` name; event names are cleared after dispatch. The heartbeat timeout header is honored, defaulting to 10 seconds.
- `DeepSeekChatEventDecoder` maps the recovered chat event envelope and delta commands (`p`, `o`, `v`). `DeepSeekDeltaReducer` applies `SET`, `APPEND`, and `BATCH` to the `response.fragments` tree, including BATCH path/operation inheritance; `ChatRepository.sendReduced` emits accumulated response/thinking snapshots.

These are source-derived implementations, not yet validated against live login or completion responses. The official response includes a user token and optional MFA ticket. Token persistence and Bearer transport are wired; MFA continuation is not. No credentials, tokens, cookies or message bodies are logged.


## Delta reducer checkpoint

- `aad.H` confirms path traversal and the SET / APPEND / BATCH operations. BATCH entries inherit omitted path and operation fields from the preceding entry; the default operation is SET.
- DeepSeekDeltaReducer currently handles JSON object/array paths, appends fragment lists and text fields, and separates RESPONSE / TEMPLATE_RESPONSE content from THINK content for rendering.
- ChatRepository.sendReduced connects decoded SSE events to the reducer and emits a snapshot after each event. This is a local implementation tested with fixtures; no live DeepSeek completion has been validated.





