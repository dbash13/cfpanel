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
}
