# CF Panel

Native Android application (Kotlin + Jetpack Compose + Material 3 Expressive) for monitoring and optionally managing Cloudflare accounts, zones, WAF/Firewall security, Zero Trust, and developer resources directly from Android 14+ devices.

> **Community-Driven Project:** CF Panel is a free, community-driven application. Feature ideas, bug reports, translations, and pull requests from the community are always welcome! See [CONTRIBUTING.md](CONTRIBUTING.md) to get started.
>
> **Disclaimer:** CF Panel is an independent community project and is not affiliated with, endorsed by, or sponsored by Cloudflare, Inc.

## Screenshots

Captured directly from Android using the built-in **Privacy Screenshot Mask** mode:

| Zones & Health | Security & WAF Highlights | Firewall Events |
| :---: | :---: | :---: |
| <img src="docs/screenshots/zones.jpg" alt="Zones overview and Cloudflare status banner" width="240" /> | <img src="docs/screenshots/security-waf.jpg" alt="Security WAF Protection Highlights and KPIs" width="240" /> | <img src="docs/screenshots/security-events.jpg" alt="Security Firewall Events list" width="240" /> |

| Zero Trust Tunnels | Zero Trust Access | Account Audit Logs |
| :---: | :---: | :---: |
| <img src="docs/screenshots/zerotrust-tunnels.jpg" alt="Zero Trust Tunnels health and connectors" width="240" /> | <img src="docs/screenshots/zerotrust-access.jpg" alt="Zero Trust Access protected applications" width="240" /> | <img src="docs/screenshots/account-audit.jpg" alt="Account Audit Logs with Critical filter" width="240" /> |

## Core Security & Privacy Principles

* **Read-only by default, granular opt-in Edit Mode:** works out of the box with strictly read-only Cloudflare API tokens. Users who want quick actions can opt in to Edit Mode and enable only the exact capabilities they need (`DNS Proxy`, `Under Attack & Cache`, `WAF Rules`, `Workers`). Every mutating action requires explicit confirmation.
* **Post-Quantum Ready (NIST FIPS 203 / CNSA 2.0):**
  * **Data in transit:** strictly enforces **TLS 1.3 only** (zero TLS 1.2 fallback) with RFC 8446 AEAD cipher suites (`TLS_AES_256_GCM_SHA384`, `TLS_CHACHA20_POLY1305_SHA256`, `TLS_AES_128_GCM_SHA256`) plus fail-closed post-handshake verification, enabling native hybrid Post-Quantum key exchange (`X25519MLKEM768`) on Android 14+ with Cloudflare's edge.
  * **Data at rest:** API tokens are encrypted per profile using **Google Tink (`AES256_GCM`)** backed by **Android Keystore** with profile-bound AAD. Cloud backup (`data_extraction_rules.xml`) strictly allowlists **only** non-sensitive UI/alert preferences (`cfpanel_non_sensitive_prefs.xml`) while 100% excluding API tokens, Tink keysets, Room databases, alert history, and widget snapshots.
  * **Strict network allowlist & screen protection:** HTTPS-only with explicit host, HTTP method, and path allowlisting, response size caps, sanitized logs, and `FLAG_SECURE` when biometric lock is active.
* **Localization:** full English (`en`) and Spanish (`es`) UI support with Android per-app language selection.

## Features

* **Guided Onboarding & Multi-Profile Vault:** scope selector (Core, WAF/Firewall, Zero Trust, Developer, and granular optional Edit scopes), one-tap Cloudflare Dashboard token URL builder, clipboard helper, live `GET /user/tokens/verify` inspection with token expiration warnings, biometric lock, and isolated per-profile Room cache.
* **Zones & Diagnostics:** account/status/pinned filter sheet, Health Overview, Configuration at a Glance, **Security Posture Audit (0-100 score + 1-tap fixes)**, 24h/7d Traffic Analytics, DNS records with **live `1.1.1.1` DoH resolution check**, Edge SSL/TLS certificates, Cache/Redirect/Transform rules, plus opt-in Under Attack Mode and Cache Purge.
* **Security (WAF / Firewall):** Events, Origins (Top IPs, ASNs, Paths, Sources), and Firewall Config tabs; tappable KPI cards and WAF Protection Highlights with spike detection; sanitized event inspection with **1-tap IP blocking** (Edit Mode) and **shareable Markdown Incident Report export**.
* **Zero Trust:** Tunnels (including connectors, remote ingress/published route properties, and private network CIDR routes), Access apps/policies/audit logs, Gateway DNS/HTTP analytics & rules, Users, and enrolled WARP Devices.
* **Account Insights:** Audit Logs, Pages, Workers (with properties inspection and opt-in `Logpush` / `Observability` settings), R2 buckets, and KV namespaces.
* **Stateful Monitoring & Custom Alert Rules:** background **WorkManager** engine with Grafana-style **`FIRING` / `RESOLVED`** state transitions (fires once on incident, optional repeat interval, and recovery notifications) for Tunnel health, token expiry, and **Attack Spike Alerts** (custom hourly threshold + pinned-zones filter), plus a **draggable block-based Custom Alert Rules Builder** (`ALL`/`ANY` rules matching or excluding Action, Country, Path, Source, IP Prefix, and Zone, with 1-tap presets for Brute Force, AI/Bot Burst, Rate Limit/DDoS, Geo-Anomaly, Sensitive Path Probing, and API Abuse).
* **Native Android Integrations:** Global Search, Incident/Panic Sheet, Cloudflare Global Status Radar banner (`cloudflarestatus.com`), Light / Dark / System theme selector, Android App Shortcuts, and a profile-isolated **Home Screen Status Widget**.

## Tech Stack

* Kotlin 2.2+ (Coroutines + Flow)
* Jetpack Compose + Material 3 Expressive (`1.5.0`)
* Navigation Compose (type-safe routes with `kotlinx.serialization`)
* Hilt + KSP
* Retrofit + OkHttp + `kotlinx.serialization`
* Google Tink + Android Keystore + Preferences DataStore + Biometric
* Room (SQLite) + WorkManager + Native AppWidget
* Gradle Kotlin DSL + Version Catalog (`gradle/libs.versions.toml`)

## Build & CI

* **Minimum SDK:** Android 14 (API 34): enforces strict TLS 1.3 only for native Post-Quantum hybrid key exchange (`X25519MLKEM768`).
* **CI Pipeline:** GitHub Actions ([android-ci.yml](.github/workflows/android-ci.yml)) runs unit tests (`testDebugUnitTest`), Android Lint (`lintDebug`), and debug APK assembly (`assembleDebug`) with persistent debug signing and incremental `versionCode`.

```bash
# Run unit tests
./gradlew testDebugUnitTest

# Run Android Lint
./gradlew lintDebug

# Build debug APK
./gradlew assembleDebug
```

## Community & Contributing

CF Panel is built for and with the community:
* Have an idea for a new Cloudflare panel, diagnostic tool, or UX improvement? Open a **Feature Request** issue!
* Found a bug or API edge case? Open a **Bug Report** issue (please redact any real tokens, account IDs, or private IPs).
* Want to contribute code or translations? Pull requests are very welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) and [SECURITY.md](SECURITY.md) before opening a PR.

## License

This project is free, open-source, and community-driven under the **GNU General Public License v3.0 or later (`GPL-3.0-or-later`)**:
* **Free & Open Source (FOSS / F-Droid compatible):** anyone may study, use, modify, and share this project freely.
* **Strong Copyleft:** any modified or derivative work distributed to others must remain open source and be licensed under the same **GPL-3.0-or-later** license, preventing proprietary closed-source forks.

See [LICENSE](LICENSE) for the full license text.
