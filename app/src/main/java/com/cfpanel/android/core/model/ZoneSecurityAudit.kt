package com.cfpanel.android.core.model

import java.time.Instant
import java.time.temporal.ChronoUnit

enum class AuditCheckStatus {
    PASS,
    WARN,
    FAIL,
}

enum class AuditQuickFixAction {
    ENABLE_ALWAYS_USE_HTTPS,
    SET_MIN_TLS_12,
    ENABLE_BROWSER_CHECK,
    ENABLE_TLS_1_3,
}

data class SecurityAuditCheck(
    val id: String,
    val status: AuditCheckStatus,
    val detail: String,
    val quickFixAction: AuditQuickFixAction? = null,
)

data class ZoneSecurityAuditReport(
    val score: Int,
    val checks: List<SecurityAuditCheck>,
) {
    val passedCount: Int get() = checks.count { it.status == AuditCheckStatus.PASS }
    val issueCount: Int get() = checks.count { it.status != AuditCheckStatus.PASS }
}

object ZoneSecurityAuditor {

    fun evaluate(detail: ZoneDetail, nowInstant: Instant = Instant.now()): ZoneSecurityAuditReport {
        val checks = mutableListOf<SecurityAuditCheck>()
        var earnedPoints = 0
        var maxPoints = 0

        // 1. SSL/TLS Encryption Mode (25 pts)
        val ssl = detail.sslMode?.lowercase()
        if (!ssl.isNullOrBlank()) {
            maxPoints += 25
            when (ssl) {
                "strict" -> {
                    earnedPoints += 25
                    checks += SecurityAuditCheck("ssl_mode", AuditCheckStatus.PASS, "Full (Strict)")
                }
                "full" -> {
                    earnedPoints += 18
                    checks += SecurityAuditCheck("ssl_mode", AuditCheckStatus.WARN, "Full (upgrade to Strict recommended)")
                }
                else -> {
                    checks += SecurityAuditCheck("ssl_mode", AuditCheckStatus.FAIL, ssl.replaceFirstChar { it.uppercase() })
                }
            }
        }

        // 2. Always Use HTTPS (20 pts)
        val https = detail.alwaysUseHttps?.lowercase()
        if (!https.isNullOrBlank()) {
            maxPoints += 20
            if (https == "on") {
                earnedPoints += 20
                checks += SecurityAuditCheck("always_https", AuditCheckStatus.PASS, "ON")
            } else {
                checks += SecurityAuditCheck(
                    id = "always_https",
                    status = AuditCheckStatus.FAIL,
                    detail = "OFF",
                    quickFixAction = AuditQuickFixAction.ENABLE_ALWAYS_USE_HTTPS,
                )
            }
        }

        // 3. Minimum TLS Version (15 pts)
        val minTls = detail.minTlsVersion?.trim()
        if (!minTls.isNullOrBlank()) {
            maxPoints += 15
            if (minTls == "1.2" || minTls == "1.3") {
                earnedPoints += 15
                checks += SecurityAuditCheck("min_tls", AuditCheckStatus.PASS, "TLS $minTls")
            } else {
                checks += SecurityAuditCheck(
                    id = "min_tls",
                    status = AuditCheckStatus.FAIL,
                    detail = "TLS $minTls",
                    quickFixAction = AuditQuickFixAction.SET_MIN_TLS_12,
                )
            }
        }

        // 4. Email Auth SPF & DMARC (15 pts, when DNS records are available)
        if (!detail.dnsPermissionMissing && detail.dnsRecords.isNotEmpty()) {
            maxPoints += 15
            val txtRecords = detail.dnsRecords.filter { it.type.equals("TXT", ignoreCase = true) }
            val hasSpf = txtRecords.any { it.content.contains("v=spf1", ignoreCase = true) }
            val hasDmarc = txtRecords.any {
                it.name.startsWith("_dmarc", ignoreCase = true) ||
                    it.content.contains("v=DMARC1", ignoreCase = true)
            }
            when {
                hasSpf && hasDmarc -> {
                    earnedPoints += 15
                    checks += SecurityAuditCheck("email_auth", AuditCheckStatus.PASS, "SPF + DMARC")
                }
                hasSpf || hasDmarc -> {
                    earnedPoints += 8
                    val present = if (hasSpf) "SPF only (missing DMARC)" else "DMARC only (missing SPF)"
                    checks += SecurityAuditCheck("email_auth", AuditCheckStatus.WARN, present)
                }
                else -> {
                    checks += SecurityAuditCheck("email_auth", AuditCheckStatus.WARN, "No SPF / DMARC TXT")
                }
            }

            // 5. Web Origin Proxy Protection (15 pts)
            val zoneApex = detail.zone.name.lowercase()
            val webRecords = detail.dnsRecords.filter { rec ->
                (rec.type.equals("A", ignoreCase = true) || rec.type.equals("AAAA", ignoreCase = true)) &&
                    (rec.name.equals(zoneApex, ignoreCase = true) || rec.name.equals("www.$zoneApex", ignoreCase = true))
            }
            if (webRecords.isNotEmpty()) {
                maxPoints += 15
                val unproxied = webRecords.count { !it.proxied }
                if (unproxied == 0) {
                    earnedPoints += 15
                    checks += SecurityAuditCheck("dns_proxy", AuditCheckStatus.PASS, "${webRecords.size}/${webRecords.size} proxied")
                } else {
                    earnedPoints += 5
                    checks += SecurityAuditCheck("dns_proxy", AuditCheckStatus.WARN, "$unproxied/${webRecords.size} DNS-only")
                }
            }
        }

        // 6. Edge SSL Certificate Expiry (10 pts, when certificate packs are available)
        if (!detail.certificatesPermissionMissing && detail.certificatePacks.isNotEmpty()) {
            maxPoints += 10
            val activePacks = detail.certificatePacks.filter { it.status.equals("active", ignoreCase = true) }
            val soonestDays = activePacks.mapNotNull { pack ->
                pack.expiresOn?.let { iso ->
                    runCatching { ChronoUnit.DAYS.between(nowInstant, Instant.parse(iso)) }.getOrNull()
                }
            }.minOrNull()
            when {
                activePacks.isEmpty() -> {
                    checks += SecurityAuditCheck("edge_certs", AuditCheckStatus.FAIL, "No active certificate")
                }
                soonestDays != null && soonestDays <= 14L -> {
                    earnedPoints += 4
                    checks += SecurityAuditCheck("edge_certs", AuditCheckStatus.WARN, "Expires in ${soonestDays}d")
                }
                else -> {
                    earnedPoints += 10
                    val label = if (soonestDays != null) "${activePacks.size} active (${soonestDays}d)" else "${activePacks.size} active"
                    checks += SecurityAuditCheck("edge_certs", AuditCheckStatus.PASS, label)
                }
            }
        }

        // 7. AI Scrapers & Bot Fight Mode (15 pts, when bot_management is accessible)
        val aiBots = detail.aiBotsProtection?.lowercase()
        val fightMode = detail.botFightMode
        if (!aiBots.isNullOrBlank() || fightMode != null) {
            maxPoints += 15
            val blockingAi = aiBots == "block" || aiBots == "only_on_ad_pages"
            when {
                blockingAi && fightMode == true -> {
                    earnedPoints += 15
                    checks += SecurityAuditCheck("ai_bots", AuditCheckStatus.PASS, "AI Scrapers Blocked + Bot Fight ON")
                }
                blockingAi || fightMode == true -> {
                    earnedPoints += 10
                    val label = if (blockingAi) "AI Scrapers: $aiBots" else "Bot Fight ON (AI Scrapers off)"
                    checks += SecurityAuditCheck("ai_bots", AuditCheckStatus.WARN, label)
                }
                else -> {
                    checks += SecurityAuditCheck("ai_bots", AuditCheckStatus.FAIL, "AI Scrapers & Bot Fight OFF")
                }
            }
        }

        // 8. Browser Integrity Check against headless AI bots (10 pts)
        val browserCheck = detail.browserCheck?.lowercase()
        if (!browserCheck.isNullOrBlank()) {
            maxPoints += 10
            if (browserCheck == "on") {
                earnedPoints += 10
                checks += SecurityAuditCheck("browser_check", AuditCheckStatus.PASS, "ON (blocks malformed/headless clients)")
            } else {
                checks += SecurityAuditCheck(
                    id = "browser_check",
                    status = AuditCheckStatus.FAIL,
                    detail = "OFF",
                    quickFixAction = AuditQuickFixAction.ENABLE_BROWSER_CHECK,
                )
            }
        }

        // 9. TLS 1.3 Post-Quantum Readiness on Edge (10 pts)
        val tls13 = detail.tls13?.lowercase()
        if (!tls13.isNullOrBlank()) {
            maxPoints += 10
            if (tls13 == "on" || tls13 == "zrt") {
                earnedPoints += 10
                checks += SecurityAuditCheck("tls_1_3", AuditCheckStatus.PASS, "TLS 1.3 ON (PQ X25519MLKEM768 ready)")
            } else {
                checks += SecurityAuditCheck(
                    id = "tls_1_3",
                    status = AuditCheckStatus.FAIL,
                    detail = "OFF",
                    quickFixAction = AuditQuickFixAction.ENABLE_TLS_1_3,
                )
            }
        }

        // 10. DNSSEC Cryptographic Integrity (10 pts)
        val dnssec = detail.dnssecStatus?.lowercase()
        if (!dnssec.isNullOrBlank()) {
            maxPoints += 10
            when (dnssec) {
                "active" -> {
                    earnedPoints += 10
                    checks += SecurityAuditCheck("dnssec", AuditCheckStatus.PASS, "Active")
                }
                "pending" -> {
                    earnedPoints += 5
                    checks += SecurityAuditCheck("dnssec", AuditCheckStatus.WARN, "Pending DS record")
                }
                else -> {
                    checks += SecurityAuditCheck("dnssec", AuditCheckStatus.WARN, "Disabled")
                }
            }
        }

        // 11. Rate Limiting against automated AI floods / credential stuffing (10 pts)
        val rateLimitCount = detail.rateLimitRulesCount
        if (rateLimitCount != null) {
            maxPoints += 10
            if (rateLimitCount > 0) {
                earnedPoints += 10
                checks += SecurityAuditCheck("rate_limit", AuditCheckStatus.PASS, "$rateLimitCount active rule(s)")
            } else {
                checks += SecurityAuditCheck("rate_limit", AuditCheckStatus.WARN, "No Rate Limiting rules configured")
            }
        }

        val normalizedScore = if (maxPoints > 0) {
            ((earnedPoints.toDouble() / maxPoints.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        } else {
            0
        }

        return ZoneSecurityAuditReport(
            score = normalizedScore,
            checks = checks,
        )
    }
}
