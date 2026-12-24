package com.cfpanel.android.core.security

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Generates pre-filled Cloudflare Dashboard URLs to create least-privilege API tokens.
 * Default URL generation is strictly read-only; opt-in v2 quick-edit scopes are only
 * included when explicitly requested via [buildTokenUrlWithOptionalEdits].
 */
object CloudflareTokenUrlBuilder {

    private const val BASE_URL = "https://dash.cloudflare.com/profile/api-tokens"

    enum class MonitoringScope(val permissionKey: String) {
        // Core Account & Zone monitoring
        ACCOUNT_SETTINGS("account_settings"),
        ACCOUNT_ANALYTICS("account_analytics"),
        ZONE("zone"),
        ZONE_SETTINGS("zone_settings"),
        ZONE_DNS("dns"),
        ZONE_SSL("ssl"),
        ZONE_ANALYTICS("analytics"),

        // WAF & Firewall
        FIREWALL_SERVICES("firewall_services"),
        ZONE_WAF("zone_waf"),

        // Zero Trust (Tunnels, Access, Users, Devices, Gateway)
        ZERO_TRUST("zero_trust"),
        ZERO_TRUST_TEAMS("teams"),
        ACCESS_APPS_AND_POLICIES("access"),
        ACCESS_ORGANIZATIONS_USERS("access_acct"),
        ACCESS_AUDIT_LOGS("access_audit_logs"),
        CLOUDFLARE_TUNNEL("argotunnel"),

        // Developer Platform (Pages, Workers, R2, KV)
        CLOUDFLARE_PAGES("page"),
        WORKERS_SCRIPTS("workers_scripts"),
        WORKERS_R2("workers_r2_storage"),
        WORKERS_KV("workers_kv_storage"),
    }

    enum class OptionalEditScope(val permissionKey: String, val permissionType: String = "edit") {
        ZONE_DNS("dns", "edit"),
        ZONE_SETTINGS("zone_settings", "edit"),
        ZONE_WAF("zone_waf", "edit"),
        CACHE_PURGE("cache_purge", "purge"),
        WORKERS_SCRIPTS("workers_scripts", "edit"),
    }

    val coreReadOnlyScopes: Set<MonitoringScope> = setOf(
        MonitoringScope.ACCOUNT_SETTINGS,
        MonitoringScope.ACCOUNT_ANALYTICS,
        MonitoringScope.ZONE,
        MonitoringScope.ZONE_SETTINGS,
        MonitoringScope.ZONE_DNS,
        MonitoringScope.ZONE_SSL,
        MonitoringScope.ZONE_ANALYTICS,
    )

    val wafReadOnlyScopes: Set<MonitoringScope> = setOf(
        MonitoringScope.FIREWALL_SERVICES,
        MonitoringScope.ZONE_WAF,
    )

    val zeroTrustReadOnlyScopes: Set<MonitoringScope> = setOf(
        MonitoringScope.ZERO_TRUST,
        MonitoringScope.ZERO_TRUST_TEAMS,
        MonitoringScope.ACCESS_APPS_AND_POLICIES,
        MonitoringScope.ACCESS_ORGANIZATIONS_USERS,
        MonitoringScope.ACCESS_AUDIT_LOGS,
        MonitoringScope.CLOUDFLARE_TUNNEL,
    )

    val developerReadOnlyScopes: Set<MonitoringScope> = setOf(
        MonitoringScope.CLOUDFLARE_PAGES,
        MonitoringScope.WORKERS_SCRIPTS,
        MonitoringScope.WORKERS_R2,
        MonitoringScope.WORKERS_KV,
    )

    val defaultReadOnlyScopes: Set<MonitoringScope> =
        coreReadOnlyScopes + wafReadOnlyScopes + zeroTrustReadOnlyScopes + developerReadOnlyScopes

    val defaultOptionalEditScopes: Set<OptionalEditScope> = setOf(
        OptionalEditScope.ZONE_DNS,
        OptionalEditScope.ZONE_SETTINGS,
        OptionalEditScope.ZONE_WAF,
        OptionalEditScope.CACHE_PURGE,
        OptionalEditScope.WORKERS_SCRIPTS,
    )

    fun buildReadOnlyTokenUrl(
        scopes: Set<MonitoringScope> = defaultReadOnlyScopes,
        tokenName: String = "CF Panel (Read-Only)",
        accountId: String = "*",
        zoneId: String = "all",
    ): String {
        require(scopes.isNotEmpty()) { "At least one read-only scope is required." }
        return buildUrlFromEntries(
            entries = scopes.map { """{"key":"${it.permissionKey}","type":"read"}""" },
            tokenName = tokenName,
            accountId = accountId,
            zoneId = zoneId,
        )
    }

    fun buildTokenUrlWithOptionalEdits(
        readScopes: Set<MonitoringScope> = defaultReadOnlyScopes,
        editScopes: Set<OptionalEditScope> = emptySet(),
        tokenName: String = if (editScopes.isEmpty()) "CF Panel (Read-Only)" else "CF Panel (Read + Quick Edit)",
        accountId: String = "*",
        zoneId: String = "all",
    ): String {
        require(readScopes.isNotEmpty()) { "At least one read-only scope is required." }
        val editKeys = editScopes.map { it.permissionKey }.toSet()
        val entries = buildList {
            readScopes
                .filterNot { it.permissionKey in editKeys }
                .forEach { add("""{"key":"${it.permissionKey}","type":"read"}""") }
            editScopes.forEach {
                add("""{"key":"${it.permissionKey}","type":"${it.permissionType}"}""")
            }
        }
        return buildUrlFromEntries(
            entries = entries,
            tokenName = tokenName,
            accountId = accountId,
            zoneId = zoneId,
        )
    }

    private fun buildUrlFromEntries(
        entries: List<String>,
        tokenName: String,
        accountId: String,
        zoneId: String,
    ): String {
        val permissionJson = entries.joinToString(prefix = "[", postfix = "]", separator = ",")
        val encodedPermissions = urlEncode(permissionJson)
        val encodedName = urlEncode(tokenName)
        val encodedAccountId = urlEncode(accountId)
        val encodedZoneId = urlEncode(zoneId)
        return "$BASE_URL?permissionGroupKeys=$encodedPermissions&accountId=$encodedAccountId&zoneId=$encodedZoneId&name=$encodedName"
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
}
