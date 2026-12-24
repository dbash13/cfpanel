# Contributing to CF Panel

Thank you for your interest in contributing to **CF Panel**! This is a free, community-driven Android app, and ideas, bug reports, translations, and pull requests are always welcome.

## Ways to Contribute

* **Share ideas:** open a Feature Request issue to propose new Cloudflare monitoring views, diagnostics, or UX improvements.
* **Report bugs:** open a Bug Report issue with reproduction steps and Android version (always redact real tokens, emails, and private IPs).
* **Submit pull requests:** fix bugs, add features, improve tests, or refine English/Spanish translations.

## Development Guidelines

1. **Architecture & Style**
   * 100% native Kotlin + Jetpack Compose + Material 3 Expressive.
   * Follow the existing feature-first structure (`core/{data,designsystem,model,network,security}` and `feature/*`) and UDF/MVVM (`ViewModel` + `StateFlow`).
   * Keep solutions simple and focused (KISS / YAGNI). Do not add new Gradle dependencies without discussing them in an issue first.
   * Declare all dependencies in `gradle/libs.versions.toml`.

2. **Security Requirements (Strict)**
   * **Read-only by default:** any new mutating Cloudflare API endpoint must be strictly opt-in under `EditCapabilities`, require an explicit confirmation dialog in the UI, and be explicitly allowlisted in `CloudflareHostAllowlistInterceptor`.
   * **Post-Quantum TLS:** never weaken `PostQuantumTlsPolicy` (strict TLS 1.3 only with RFC 8446 AEAD cipher suites and zero TLS 1.2 fallback).
   * **Zero secrets in code or logs:** never log `Authorization` headers or tokens, and never commit real API tokens, keystores, or `local.properties`.

3. **Localization & Testing**
   * Keep `app/src/main/res/values/strings.xml` (English) and `app/src/main/res/values-es/strings.xml` (Spanish) in 100% key parity.
   * Add or update unit tests for new logic, allowlist rules, or ViewModels.
   * Ensure GitHub Actions CI (`testDebugUnitTest`, `lintDebug`, `assembleDebug`) passes cleanly.

4. **Commit Messages**
   * Use **Conventional Commits** (`feat:`, `fix:`, `refactor:`, `docs:`, `test:`, `chore:`) in English.

## License Notice

By contributing to CF Panel, you agree that your contributions will be licensed under the same strong-copyleft FOSS license as the project (`GPL-3.0-or-later`, see [LICENSE](LICENSE)).
