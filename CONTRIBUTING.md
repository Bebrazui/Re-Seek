# Contributing to Re:seek

Thanks for your interest in improving Re:seek. Bug reports, fixes, connector packs, docs, and translations are welcome.

## Ways to contribute

- **Report a bug:** open a [Bug report](https://github.com/Bebrazui/Re-Seek/issues/new/choose) with version, device, Android version, and redacted logs.
- **Suggest a feature:** start a [Feature request](https://github.com/Bebrazui/Re-Seek/issues/new/choose) or a [Discussion](https://github.com/Bebrazui/Re-Seek/discussions).
- **Send a pull request:** keep changes focused; one topic per PR.
- **Share a connector pack or skill:** open a Discussion or PR with the manifest and a short description.
- **Improve docs / translations:** README, `README.ru.md`, protocol docs, and UI strings.

## Development setup

**Requirements:** JDK 17+, Android SDK with `platforms;android-36` and `build-tools;36.0.0`, Android device or emulator with `arm64-v8a` (the app ships only `arm64-v8a` native libraries).

```powershell
# from the mobile-client directory
.\gradlew.bat :app:assembleDebug          # debug APK
.\gradlew.bat :app:testDebugUnitTest      # unit tests
.\gradlew.bat :app:lintDebug              # Android Lint
```

CI runs the unit tests and Lint on every push and pull request (`.github/workflows/ci.yml`).

## Code guidelines

- **Kotlin / Compose:** follow the existing package layout (`data/`, `data/connectors/`, `ui/`, `automation/`, `assist/`) and Kotlin official style.
- **Protocol changes:** the DeepSeek protocol implementation follows the official APK (`2.10.1`–`2.10.4`). Attach evidence (decompiled snippet reference, runtime trace, or captured frame) and update `RESEARCH.md` / `CUSTOM_CLIENT_SPEC.md` when a contract changes.
- **Security boundaries:** do not weaken `json:tool` parsing, `UNTRUSTED_DATA` isolation, connector host allowlists, Keystore storage, or preview sandboxing. Do not add analytics or crash telemetry.
- **No anti-bot bypass:** verification checks (Shumei, HIF, PoW, CAPTCHA, MFA) must stay interactive and follow official flows.
- **Tests:** add or update unit tests for every behavior change. Tests must run on the JVM without a device.
- **Token economy:** tool-output caps and prompt blocks are deliberately compact; measure before increasing prompt or output budgets.

## Pull request checklist

- [ ] `.\gradlew.bat :app:testDebugUnitTest` passes.
- [ ] `.\gradlew.bat :app:lintDebug` passes (or new warnings are explained).
- [ ] Tested on a device; device and Android version are listed.
- [ ] No APKs, `.hprof` dumps, keystores, tokens, or decompiled third-party code committed.
- [ ] Docs updated when setup, behavior, or protocol contracts change.

## Commit messages

Short imperative subject, optional body explaining *why*. Example:

```
token-economy: cap shizuku output at 1800 chars with line boundary
```

## Reporting security issues

Do **not** open a public issue for vulnerabilities. Follow [SECURITY.md](SECURITY.md).

## License

By contributing, you agree that your contributions are licensed under the [MIT License](LICENSE).
