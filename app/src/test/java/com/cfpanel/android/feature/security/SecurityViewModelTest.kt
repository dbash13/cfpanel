package com.cfpanel.android.feature.security

import com.cfpanel.android.core.model.FirewallEvent
import com.cfpanel.android.core.model.FirewallSummary
import org.junit.Assert.assertEquals
import org.junit.Test

class SecurityViewModelTest {

    private val sampleEvents = listOf(
        FirewallEvent(
            rayId = "r1",
            datetime = "2026-12-23T12:00:00Z",
            action = "block",
            source = "firewallManaged",
            ruleId = "rule-sqli",
            clientIp = "198.51.100.1",
            clientAsn = "64500",
            clientCountryName = "DE",
            clientRequestPath = "/admin",
            clientRequestHttpMethodName = "GET",
            userAgent = "curl/8.0",
            zoneId = "z1",
            zoneName = "example.com",
        ),
        FirewallEvent(
            rayId = "r2",
            datetime = "2026-12-23T11:55:00Z",
            action = "managed_challenge",
            source = "botFight",
            ruleId = "rule-bot",
            clientIp = "198.51.100.2",
            clientAsn = "64501",
            clientCountryName = "US",
            clientRequestPath = "/login",
            clientRequestHttpMethodName = "POST",
            userAgent = "Mozilla/5.0",
            zoneId = "z1",
            zoneName = "example.com",
        ),
    )

    @Test
    fun `combined action, country and rule filters narrow events accurately`() {
        val summary = FirewallSummary(
            events = sampleEvents,
            buckets = emptyList(),
            totalCount = 2L,
            topCountries = listOf("DE" to 1L, "US" to 1L),
            actionCounts = mapOf("block" to 1L, "managed_challenge" to 1L),
        )

        val baseState = SecurityUiState(summary = summary)
        assertEquals(2, baseState.filteredEvents.size)

        val blockOnly = baseState.copy(selectedAction = "block")
        assertEquals(listOf("r1"), blockOnly.filteredEvents.map { it.rayId })

        val countryUs = baseState.copy(selectedCountry = "US")
        assertEquals(listOf("r2"), countryUs.filteredEvents.map { it.rayId })

        val ruleQuery = baseState.copy(ruleOrSourceQuery = "sqli")
        assertEquals(listOf("r1"), ruleQuery.filteredEvents.map { it.rayId })
    }

    @Test
    fun `firewallEventItemKey generates unique keys for same ray datetime and zone across multiple rules`() {
        val multiRuleEvents = listOf(
            sampleEvents[0].copy(
                rayId = "ray-shared",
                datetime = "2026-12-31T12:00:00Z",
                zoneId = "z1",
                ruleId = "rule-1",
                action = "skip",
            ),
            sampleEvents[0].copy(
                rayId = "ray-shared",
                datetime = "2026-12-31T12:00:00Z",
                zoneId = "z1",
                ruleId = "rule-2",
                action = "managed_challenge",
            ),
            sampleEvents[0].copy(
                rayId = "ray-shared",
                datetime = "2026-12-31T12:00:00Z",
                zoneId = "z1",
                ruleId = "rule-2",
                action = "block",
            ),
        )

        val keys = multiRuleEvents.mapIndexed(::firewallEventItemKey)

        assertEquals(3, keys.distinct().size)
        assertEquals("0_ray-shared_2026-12-31T12:00:00Z_z1_rule-1_skip", keys[0])
        assertEquals("1_ray-shared_2026-12-31T12:00:00Z_z1_rule-2_managed_challenge", keys[1])
        assertEquals("2_ray-shared_2026-12-31T12:00:00Z_z1_rule-2_block", keys[2])

        val state = SecurityUiState(
            summary = FirewallSummary(
                events = multiRuleEvents,
                buckets = emptyList(),
                totalCount = 3L,
                topCountries = emptyList(),
                actionCounts = emptyMap(),
            ),
        )
        assertEquals(3, state.filteredEvents.size)
    }
}
