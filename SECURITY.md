# Security Policy

## Supported versions

Security fixes are applied to the latest release on `main`.

| Version | Supported |
| --- | :---: |
| Latest release (`v0.7.x` and newer) | Yes |
| Older releases | No |

## Reporting a vulnerability

Please **do not** open a public issue for security problems.

Report privately via [GitHub Security Advisories](https://github.com/Bebrazui/Re-Seek/security/advisories/new). Include:

- affected version and commit;
- steps to reproduce or a proof of concept;
- impact assessment (what an attacker could read, change, or bypass);
- any suggested fix.

You can expect an initial response within a few days. Please allow time for a fix and release before public disclosure.

## Scope

In scope:

- Keystore secret storage, token/cookie handling, and auth flows;
- `json:tool` parsing, prompt-injection and `UNTRUSTED_DATA` isolation;
- connector host allowlists, `shizuku_adb` local bridge boundary, and pack import;
- Alpine `proot` file boundaries, `TarGzExtractor`, and artifact preview sandboxing;
- update/release integrity (`Re-seek-*.apk.sha256`).

Out of scope:

- vulnerabilities in the official DeepSeek service or APK;
- issues that require a rooted device or a compromised local environment, unless Re:seek itself crosses a boundary;
- missing security headers on third-party connector endpoints;
- social engineering or denial of service against the upstream API.
