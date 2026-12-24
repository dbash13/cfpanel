package com.cfpanel.android.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ZoneSecurityAuditorTest {

    private val baseZone = CloudflareZone(
        id = "z1",
        name = "example.com",
        status = "active",
        accountId = "a1",
        accountName = "Main",
        planName = "Free",
    )

    @Test
    fun `hardened zone scores 100`() {
        val now = Instant.parse("2026-06-01T00:00:00Z")
        val detail = ZoneDetail(
            zone = baseZone,
            sslMode = "strict",
            alwaysUseHttps = "on",
            minTlsVersion = "1.2",
            dnsRecords = listOf(
                DnsRecordItem("r1", "z1", "A", "example.com", "1.2.3.4", proxied = true, proxiable = true, ttl = 1),
                DnsRecordItem("r2", "z1", "TXT", "example.com", "v=spf1 include:_spf.mx.cloudflare.net ~all", proxied = false, proxiable = false, ttl = 1),
                DnsRecordItem("r3", "z1", "TXT", "_dmarc.example.com", "v=DMARC1; p=quarantine", proxied = false, proxiable = false, ttl = 1),
            ),
            certificatePacks = listOf(
                EdgeCertificatePack("c1", "universal", "active", listOf("example.com"), "google", "txt", "2026-09-01T00:00:00Z"),
            ),
        )

        val report = ZoneSecurityAuditor.evaluate(detail, now)
        assertEquals(100, report.score)
        assertEquals(0, report.issueCount)
    }

    @Test
    fun `weak zone flags quick fix actions`() {
        val detail = ZoneDetail(
            zone = baseZone,
            sslMode = "flexible",
            alwaysUseHttps = "off",
            minTlsVersion = "1.0",
        )

        val report = ZoneSecurityAuditor.evaluate(detail)
        assertEquals(0, report.score)
        val fixes = report.checks.mapNotNull { it.quickFixAction }
        assertTrue(AuditQuickFixAction.ENABLE_ALWAYS_USE_HTTPS in fixes)
        assertTrue(AuditQuickFixAction.SET_MIN_TLS_12 in fixes)
    }

    @Test
    fun `ai era checks detect missing browser check tls13 and ai bot protection`() {
        val detail = ZoneDetail(
            zone = baseZone,
            sslMode = "strict",
            alwaysUseHttps = "on",
            minTlsVersion = "1.2",
            browserCheck = "off",
            tls13 = "off",
            dnssecStatus = "disabled",
            aiBotsProtection = "disabled",
            botFightMode = false,
            rateLimitRulesCount = 0,
        )

        val report = ZoneSecurityAuditor.evaluate(detail)
        val fixes = report.checks.mapNotNull { it.quickFixAction }
        assertTrue(AuditQuickFixAction.ENABLE_BROWSER_CHECK in fixes)
        assertTrue(AuditQuickFixAction.ENABLE_TLS_1_3 in fixes)
        assertTrue(report.checks.any { it.id == "ai_bots" && it.status == AuditCheckStatus.FAIL })
        assertTrue(report.checks.any { it.id == "dnssec" && it.status == AuditCheckStatus.WARN })
        assertTrue(report.checks.any { it.id == "rate_limit" && it.status == AuditCheckStatus.WARN })
    }
}
