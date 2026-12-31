package com.cfpanel.android.core.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class AlertMatchMode {
    ALL,
    ANY,
}

@Serializable
enum class AlertBlockField {
    ACTION,
    COUNTRY,
    PATH_CONTAINS,
    SOURCE,
    IP_PREFIX,
    ZONE_CONTAINS,
}

@Serializable
enum class AlertBlockOperator {
    MATCHES,
    EXCLUDES,
}

@Serializable
data class AlertConditionBlock(
    val id: String = UUID.randomUUID().toString(),
    val field: AlertBlockField,
    val operator: AlertBlockOperator = AlertBlockOperator.MATCHES,
    val value: String,
)

@Serializable
data class CustomAlertRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val enabled: Boolean = true,
    val matchMode: AlertMatchMode = AlertMatchMode.ALL,
    val blocks: List<AlertConditionBlock> = emptyList(),
    val thresholdPerHour: Int = 10,
    val pinnedZonesOnly: Boolean = false,
    val notifyOnResolved: Boolean = true,
    val repeatIntervalMinutes: Int = 0,
)

object AlertRuleEvaluator {

    fun countMatchingEvents(
        rule: CustomAlertRule,
        events: List<FirewallEvent>,
        pinnedZoneIds: Set<String> = emptySet(),
    ): Int {
        if (!rule.enabled) return 0
        return events.count { event -> matchesEvent(rule, event, pinnedZoneIds) }
    }

    fun matchesEvent(
        rule: CustomAlertRule,
        event: FirewallEvent,
        pinnedZoneIds: Set<String> = emptySet(),
    ): Boolean {
        if (rule.pinnedZonesOnly && pinnedZoneIds.isNotEmpty() && event.zoneId !in pinnedZoneIds) {
            return false
        }
        val activeBlocks = rule.blocks.filter { it.value.isNotBlank() }
        if (activeBlocks.isEmpty()) return true
        return when (rule.matchMode) {
            AlertMatchMode.ALL -> activeBlocks.all { evaluateBlock(it, event) }
            AlertMatchMode.ANY -> activeBlocks.any { evaluateBlock(it, event) }
        }
    }

    private fun evaluateBlock(block: AlertConditionBlock, event: FirewallEvent): Boolean {
        val needle = block.value.trim()
        val rawMatch = when (block.field) {
            AlertBlockField.ACTION -> event.action.equals(needle, ignoreCase = true) ||
                event.action.contains(needle, ignoreCase = true)
            AlertBlockField.COUNTRY -> event.clientCountryName.equals(needle, ignoreCase = true)
            AlertBlockField.PATH_CONTAINS -> event.clientRequestPath.contains(needle, ignoreCase = true)
            AlertBlockField.SOURCE -> event.source.contains(needle, ignoreCase = true)
            AlertBlockField.IP_PREFIX -> event.clientIp.startsWith(needle, ignoreCase = true)
            AlertBlockField.ZONE_CONTAINS -> event.zoneName.contains(needle, ignoreCase = true) ||
                event.clientRequestHost.contains(needle, ignoreCase = true)
        }
        return when (block.operator) {
            AlertBlockOperator.MATCHES -> rawMatch
            AlertBlockOperator.EXCLUDES -> !rawMatch
        }
    }
}

object AlertRulePresets {

    fun suggestions(): List<CustomAlertRule> = listOf(
        CustomAlertRule(
            id = "preset-login-bruteforce",
            name = "Login / Admin Brute Force",
            matchMode = AlertMatchMode.ALL,
            blocks = listOf(
                AlertConditionBlock(id = "p1-b1", field = AlertBlockField.ACTION, value = "block"),
                AlertConditionBlock(id = "p1-b2", field = AlertBlockField.PATH_CONTAINS, value = "/login"),
            ),
            thresholdPerHour = 10,
            notifyOnResolved = true,
            repeatIntervalMinutes = 0,
        ),
        CustomAlertRule(
            id = "preset-ai-bots",
            name = "AI Scrapers & Bot Burst",
            matchMode = AlertMatchMode.ANY,
            blocks = listOf(
                AlertConditionBlock(id = "p2-b1", field = AlertBlockField.SOURCE, value = "bot"),
                AlertConditionBlock(id = "p2-b2", field = AlertBlockField.ACTION, value = "managed_challenge"),
            ),
            thresholdPerHour = 25,
            notifyOnResolved = true,
            repeatIntervalMinutes = 0,
        ),
        CustomAlertRule(
            id = "preset-ratelimit-ddos",
            name = "Rate Limit / DDoS Flood",
            matchMode = AlertMatchMode.ANY,
            blocks = listOf(
                AlertConditionBlock(id = "p3-b1", field = AlertBlockField.SOURCE, value = "rateLimit"),
                AlertConditionBlock(id = "p3-b2", field = AlertBlockField.SOURCE, value = "ddos"),
            ),
            thresholdPerHour = 20,
            notifyOnResolved = true,
            repeatIntervalMinutes = 0,
        ),
        CustomAlertRule(
            id = "preset-geo-anomaly",
            name = "Geo-Anomaly (Outside ES)",
            matchMode = AlertMatchMode.ALL,
            blocks = listOf(
                AlertConditionBlock(
                    id = "p4-b1",
                    field = AlertBlockField.COUNTRY,
                    operator = AlertBlockOperator.EXCLUDES,
                    value = "ES",
                ),
                AlertConditionBlock(id = "p4-b2", field = AlertBlockField.ACTION, value = "block"),
            ),
            thresholdPerHour = 30,
            notifyOnResolved = true,
            repeatIntervalMinutes = 0,
        ),
        CustomAlertRule(
            id = "preset-sensitive-paths",
            name = "Sensitive File Probing (/.env)",
            matchMode = AlertMatchMode.ANY,
            blocks = listOf(
                AlertConditionBlock(id = "p5-b1", field = AlertBlockField.PATH_CONTAINS, value = "/.env"),
                AlertConditionBlock(id = "p5-b2", field = AlertBlockField.PATH_CONTAINS, value = "/wp-login"),
            ),
            thresholdPerHour = 3,
            notifyOnResolved = true,
            repeatIntervalMinutes = 0,
        ),
        CustomAlertRule(
            id = "preset-api-abuse",
            name = "API Endpoint Abuse",
            matchMode = AlertMatchMode.ALL,
            blocks = listOf(
                AlertConditionBlock(id = "p6-b1", field = AlertBlockField.PATH_CONTAINS, value = "/api/"),
                AlertConditionBlock(id = "p6-b2", field = AlertBlockField.ACTION, value = "block"),
            ),
            thresholdPerHour = 25,
            notifyOnResolved = true,
            repeatIntervalMinutes = 0,
        ),
    )
}
