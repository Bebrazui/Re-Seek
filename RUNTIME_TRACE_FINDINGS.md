# DeepSeek Android 2.10.1 — Runtime Trace Findings

Date: 2026-12-12
Device: Samsung SM-N9750, Android 15, package `com.deepseek.chat`.

## Capture

Frida attached to the already-running app process (PID 5921). The first tracer session lost its USB device connection (`Device lost`) before user interaction. ADB remained authorized and the app process stayed alive. A second session attached successfully; all four hook groups reported installed.

Trace: `C:\rea deepseek\logs\auth-model-trace-retry.jsonl`

Privacy boundary: request/response bodies, chat text, cookies, credentials, OTPs, authorization headers and device identifiers were not captured.

## Observed events

| Method | Host | Path | Status / observation |
|---|---|---|---|
| POST | chat.deepseek.com | `/api/v0/chat/completion` | HTTP 200; SSE reader coroutine started immediately after response |
| POST | chat.deepseek.com | `/api/v0/chat/create_pow_challenge` | HTTP 200 |
| GET | chat.deepseek.com | `/api/v0/chat/history_messages` | HTTP 200 |
| GET | chat.deepseek.com | `/api/v0/chat/status` | HTTP 200 |
| POST | chat.deepseek.com | `/api/v0/telemetry` | HTTP 200 (observed twice) |
| GET | hif-dliq.deepseek.com | `/query` | Request observed; response not present in captured tail |

## Streaming interpretation

The completion response was followed by entry into `kv1.A(Object)`, the coroutine previously identified in static analysis as part of the SSE reader. Static code in `g0.java` checks the response MIME type against `text/event-stream`, reads `x-ds-sse-heartbeat-timeout-secs` (default 10 seconds), and selects the streaming collector path. This makes the completion response + reader invocation strong runtime evidence that the app used its SSE path for the model response.

The runtime response hook did not resolve `Content-Type` or `Content-Length`; those fields appeared null. Therefore the exact runtime MIME value was not independently recorded. The SSE parser hook currently logs reader start and thrown errors, but not individual events, event counts, completion markers, or normal termination. No response payload was captured.

## Gaps

- Login was completed before Frida was attached. No login, registration, MFA, or session-establishment exchange was captured. Do not infer the auth transport from this trace.
- The `tn5.$init(kp5)` request-construction hook installed but did not observe the chat request. The response hook did observe it. Request instrumentation needs to move to a later Ktor call/send boundary if request metadata is required.
- Route classifier currently labels `/chat/status`, `/chat/history_messages`, and `/chat/create_pow_challenge` as `other`; this is a classifier omission, not evidence that these are non-chat routes.
- The SSE hook confirms reader entry but does not yet establish event schema or normal stream termination.

## Next technical work

1. Correct route classification for status/history/PoW endpoints.
2. Instrument a later Ktor request execution boundary to observe method/path for chat requests without reading bodies or sensitive headers.
3. Improve SSE lifecycle instrumentation to distinguish suspension/resumption, normal completion, cancellation, and exceptions without reading event payloads.
4. Capture authentication only in a separately approved controlled session, with the user authenticating locally. Do not clear app data or log out without explicit approval.
