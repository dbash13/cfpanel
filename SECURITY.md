# Security Policy

Security and privacy are core priorities for **CF Panel**.

## Supported Versions

Only the latest build on `main` (targeting Android 14 / API 34+) is actively supported with security updates.

## Reporting a Vulnerability

If you discover a security vulnerability (for example, token leakage, TLS downgrade bypass, SSRF/allowlist bypass, or insecure storage):

1. **Do not** open a public GitHub issue with exploit details or real credentials.
2. Use GitHub's **Private Vulnerability Reporting** ("Security" tab -> "Report a vulnerability") on this repository if enabled, or contact the repository maintainer directly.
3. Include a clear description, reproduction steps, and affected files/versions.

## Reminder for Public Issues & PRs

When posting screenshots, logs, or bug reports:
* **Never** include real Cloudflare API tokens, `Authorization` headers, or keystores.
* Redact private IP addresses, internal tunnel hostnames, and personal emails.
