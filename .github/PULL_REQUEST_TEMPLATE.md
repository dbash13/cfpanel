## Summary

Describe the changes in this pull request and reference any related issue (`Closes #...`).

## Checklist

- [ ] Code follows the existing Kotlin + Jetpack Compose + Material 3 Expressive conventions.
- [ ] No secrets, real API tokens, keystores, or `local.properties` included.
- [ ] Any new Cloudflare API endpoint is explicitly allowlisted in `CloudflareHostAllowlistInterceptor` (and gated behind `EditCapabilities` + confirmation dialog if mutating).
- [ ] English (`values/strings.xml`) and Spanish (`values-es/strings.xml`) string resources are in sync.
- [ ] Unit tests added or updated where applicable.
- [ ] Commits follow Conventional Commits (`feat:`, `fix:`, `docs:`, etc.).
