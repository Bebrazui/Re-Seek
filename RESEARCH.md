# DeepSeek Android client — static reverse-engineering notes

APK source: installed package `com.deepseek.chat` (base + arm64 + ru + xxxhdpi splits).
Decompiled tree: `C:\rea deepseek\jadx\sources`.

## Confirmed from decompiled code

- Launcher activity: `com.deepseek.chat.MainActivity`.
- Manifest Application wrapper: `com.pairip.application.Application`; app class: `com.deepseek.chat.App`.
- HTTP stack: Ktor with OkHttp engine (OkHttp 4.12.0 user-agent found).
- Client headers injected by `v96.java`: `Referer`, `x-client-platform: android`, `x-client-version: 2.10.1`, `x-client-locale`, `x-client-bundle-id: com.deepseek.chat`.
- Chat completion route: `/api/v0/chat/completion` (request created in `br0.java`; request routing also visible in `l04.java`). Host is not yet proven from that call site; `chat.deepseek.com` appears as Referer and app web origin.
- Chat operation routes: `/api/v0/chat/edit_message`, `/api/v0/chat/regenerate`, `/api/v0/chat/continue`.
- Other chat routes: `/api/v0/chat/history_messages`, `/api/v0/chat/status`, `/api/v0/chat/resume_stream`, `/api/v0/chat/stop_stream`, `/api/v0/chat/message_feedback`, `/api/v0/chat/create_pow_challenge`.
- Session routes: `/api/v0/chat_session/create`, `/api/v0/chat_session/delete_all`.
- File routes: `/api/v0/file/upload_file`, `/api/v0/index/prepare`, `/api/v0/index/query`.
- Account routes include `/api/v0/users/current`, `/api/v0/users/login`, `/api/v0/users/logout`, `/api/v0/users/settings` and related verification/MFA/OAuth routes.
- Voice routes include `/api/v0/asr/ws` (WebSocket) and `/api/v0/chat/tts/`.
- `es3.java` marks completion/edit/regenerate/continue/call-start as streaming-like endpoints; exact framing/parser still needs confirmation from the response parser and runtime.
- Request context headers are set in `v96.java`; auth-related `x-auth-token` references also appear in crash/analytics SDK code, so do not assume those references describe chat authentication.
- Manifest network security config trusts system certificates in release; user certificates are listed only under `debug-overrides`.

## Constraints / next investigation

- ADB currently reports `no devices/emulators found`, so launch logs and runtime request/response behavior cannot be observed yet.
- No account tokens, cookies, or credential values are included in this report.
- Next: reconnect the Android device with USB debugging authorized; capture sanitized startup logcat; then trace request construction (`l04.java`, `br0.java`) and response/event parsing. Avoid logging authorization headers or cookies.

## Request headers and request-side checks (follow-up)

### Headers injected by the app HTTP pipeline

The primary Ktor request pipeline is installed from `fga.a(...)` and uses `hk(context, mb, zf5, cw)` (`fga.java`). In the relevant `hk.java` branch it:

- fixes the request host to `chat.deepseek.com` and applies the configured base URL/port;
- sets `x-client-platform: android`;
- sets `x-client-version: 2.10.1`;
- sets `x-client-locale` from the localized Android resource;
- sets `x-client-bundle-id: com.deepseek.chat`;
- sets `x-client-timezone-offset` to the device's current UTC offset in seconds;
- sets `x-device-model` to Android `Build.MODEL`;
- invokes an additional request-header callback (`r35Var4.f(...)`), whose exact full behavior needs further tracing;
- conditionally adds `x-hif-dliq` and `x-hif-leim` when values are available from `zf5`.

A second shared Ktor header plugin (`v96.java`, installed by `c0.java` / `tu5.java`) adds `Referer: https://chat.deepseek.com` plus platform/version/locale/bundle-id. This is a separate pipeline installation path; do not assume both plugins run on every single request without confirming which client instance issued it.

### PoW challenge and proof header

- `u61.java` constructs a POST to `/api/v0/chat/create_pow_challenge` with a `mw1` request object.
- `ei2.java` coordinates the PoW workflow and imports `com.deepseek.crypto.PowCalculator`; it has remote-configurable `pow_prefetch` and `pow_prefetch_count` behavior.
- `l04.java` attaches a supplied proof value as `X-DS-PoW-Response` on completion, regenerate, edit, and continue requests when that value is non-null.
- The proof is therefore a conditional request header, not a constant client-identification header. The exact challenge schema / proof computation is not reconstructed here.

### HIF headers

`zf5.java` periodically obtains two values from a server-side flow (`dg5.a` and `dg5.b`) and stores them as `a` / `b`; `hk.java` emits those as `x-hif-dliq` and `x-hif-leim` when non-null. Retry interval is controlled by remote setting `hif_max_retry_interval_secs` (backoff configured in `rm9`). The decompiled coroutine bodies have JADX control-flow errors, so semantic labels for the two opaque values are not established. Treat them as opaque server-issued HIF metadata, not as ordinary device properties.

### Other checks / settings visible in code

- Remote config contains `should_use_sm_device_id`, `sm_sdk_host`, `hcaptcha_enabled`, `enable_google_sign_in_captcha`, `authed_pow_functions`, `pow_prefetch`, and `pow_prefetch_count`.
- These prove the app has configuration hooks for device-ID selection, anti-fraud/captcha, and PoW behavior. They do not prove each setting causes a header on every chat request. The exact SmAntiFraud data flow and `r35Var4` callback remain to be traced.
- `network_security_config.xml` allows system trust anchors in release; user trust anchors appear only in `debug-overrides`.

### Important classification correction

The literal `x-auth-token` occurrences inspected in `dvc.java`, `gnc.java`, `hnc.java`, `ltc.java`, `u4d.java`, `vu8.java`, and `wu8.java` belong to ByteDance/APM telemetry or crash-reporting transport (`o6d` exposes `com.bytedance.apm` types and its own `aid`, `device_id`, `uid`). They are not evidence that the DeepSeek chat API uses `x-auth-token`. No app-chat `Authorization` or `Cookie` header was positively identified in these call sites; authentication may be maintained by the Ktor cookie/session machinery and should be traced separately. Never export actual session cookies or credentials into this report.

## Follow-up: callback resolution and request-body encryption (12/12/2026)

- Resolved the callback passed into `hk`: `fga.a(...)` constructs `mb(vbVar, i04Var)`, and `mb` implements `r35`. Its active constructor branch adds `x-device-id` when `i04.b()` returns a non-empty value.
- `i04.b()` is gated by a local enable/consent Boolean in `y1c`; when enabled it derives a device/app identifier using Android `Settings.Secure.android_id`, `Build.BRAND`, and package context, then caches it. The exact derived value is intentionally not copied into this report.
- The `mb` branch that adds `x-rangers-id` is not active in the two located constructors; both use switch index 0.
- `xj9.a` is a Ktor plugin named `RequestBodyEncryption`. Its allowlist is limited to auth/verification/password-reset routes. `wj9` transforms those request bodies and adds `x-request-encryption-key`; `ccd.m` uses fresh AES key + IV, RSA-OAEP SHA-256/MGF1-SHA256 wrapping, and AES-CBC/PKCS5Padding for the body. Public-key provisioning/rotation remains unresolved.
- A dedicated custom-client specification was created at `C:\rea deepseek\CUSTOM_CLIENT_SPEC.md` (see its sections 3–5 for headers, device metadata, encryption, PoW and HIF).

## Follow-up: auth and streaming audit (12/12/2026)

A dedicated report was created: `C:\rea deepseek\AUTH_REGISTRATION_STREAM_AUDIT.md`.

New confirmed findings:
- `GuestPow` is a separate Ktor request plugin (`cs3` / `bs3` / `ivb`) that conditionally adds `X-DS-Guest-Pow-Response` for register, mobile register/login, Google OAuth login, SMS/email verification-code creation, and MFA verification-code creation.
- `RequestBodyEncryption` is a separate plugin with a 12-route auth/verification allowlist. It encrypts only selected bodies and adds `x-request-encryption-key`.
- The APK contains hCaptcha and SmAntiFraud SDK integration and remote flags for CAPTCHA/device ID selection; these do not reveal the server suspension policy.
- SSE is recognized as `text/event-stream`; `g0` uses `x-ds-sse-heartbeat-timeout-secs` (default 10 seconds) and has a separate streaming response path. `resume_stream`, auto-resume settings and `allow_parallel_streams` were found.
- Response diagnostics read `x-ds-trace-id`, `cf-ray`, `hwc-ray`, and `x-ds-served-by`.
- Full login/session persistence and the exact SSE event schema remain unresolved; ADB currently sees no device.
