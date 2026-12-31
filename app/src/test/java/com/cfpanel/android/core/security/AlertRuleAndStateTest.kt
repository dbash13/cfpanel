package com.cfpanel.android.core.security

import com.cfpanel.android.core.model.AlertBlockField
import com.cfpanel.android.core.model.AlertBlockOperator
import com.cfpanel.android.core.model.AlertConditionBlock
import com.cfpanel.android.core.model.AlertMatchMode
import com.cfpanel.android.core.model.AlertRuleEvaluator
import com.cfpanel.android.core.model.CustomAlertRule
import com.cfpanel.android.core.model.FirewallEvent
import com.cfpanel.android.widget.CfPanelWidgetRefreshReceiver
import com.cfpanel.android.widget.CfPanelWidgetSnapshotStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertRuleAndStateTest {

    @Test
    fun `grafana transitions fire once suppress duplicates and emit resolved`() {
        val t0 = 1_000_000L
        val first = AlertStateStore.computeTransition(
            previous = AlertDeliveryState(isFiring = false),
            isConditionMet = true,
            notifyOnResolved = true,
            repeatIntervalMinutes = 0,
            nowMs = t0,
        )
        assertEquals(AlertTransition.FIRING, first)

        val suppressed = AlertStateStore.computeTransition(
            previous = AlertDeliveryState(isFiring = true, firedAtEpochMs = t0, lastNotifiedAtEpochMs = t0),
            isConditionMet = true,
            notifyOnResolved = true,
            repeatIntervalMinutes = 0,
            nowMs = t0 + 3_600_000L,
        )
        assertEquals(AlertTransition.NONE, suppressed)

        val repeated = AlertStateStore.computeTransition(
            previous = AlertDeliveryState(isFiring = true, firedAtEpochMs = t0, lastNotifiedAtEpochMs = t0),
            isConditionMet = true,
            notifyOnResolved = true,
            repeatIntervalMinutes = 60,
            nowMs = t0 + 3_600_000L,
        )
        assertEquals(AlertTransition.REPEAT_FIRING, repeated)

        val resolved = AlertStateStore.computeTransition(
            previous = AlertDeliveryState(isFiring = true, firedAtEpochMs = t0, lastNotifiedAtEpochMs = t0),
            isConditionMet = false,
            notifyOnResolved = true,
            repeatIntervalMinutes = 0,
            nowMs = t0 + 7_200_000L,
        )
        assertEquals(AlertTransition.RESOLVED, resolved)
    }

    @Test
    fun `custom alert rule evaluator combines AND and EXCLUDES blocks accurately`() {
        val rule = CustomAlertRule(
            id = "r1",
            name = "Outside ES Login Blocks",
            matchMode = AlertMatchMode.ALL,
            blocks = listOf(
                AlertConditionBlock(field = AlertBlockField.ACTION, value = "block"),
                AlertConditionBlock(field = AlertBlockField.PATH_CONTAINS, value = "/login"),
                AlertConditionBlock(
                    field = AlertBlockField.COUNTRY,
                    operator = AlertBlockOperator.EXCLUDES,
                    value = "ES",
                ),
            ),
            thresholdPerHour = 1,
        )

        val events = listOf(
            FirewallEvent(
                rayId = "1",
                datetime = "2026-12-31T10:00:00Z",
                action = "block",
                source = "firewallCustom",
                ruleId = "w1",
                clientIp = "203.0.113.5",
                clientAsn = "64512",
                clientCountryName = "US",
                clientRequestPath = "/login",
                clientRequestHttpMethodName = "POST",
                userAgent = "Bot",
                zoneId = "z1",
                zoneName = "example.com",
            ),
            FirewallEvent(
                rayId = "2",
                datetime = "2026-12-31T10:01:00Z",
                action = "block",
                source = "firewallCustom",
                ruleId = "w1",
                clientIp = "203.0.113.6",
                clientAsn = "64512",
                clientCountryName = "ES",
                clientRequestPath = "/login",
                clientRequestHttpMethodName = "POST",
                userAgent = "User",
                zoneId = "z1",
                zoneName = "example.com",
            ),
        )

        assertEquals(1, AlertRuleEvaluator.countMatchingEvents(rule, events))
    }

    @Test
    fun `alert history store isolates entries per profile and preserves other profiles on cap and delete`() {
        val otherEntry = AlertHistoryEntry(
            id = "b-1",
            profileId = "prof-b",
            category = "TUNNEL",
            title = "Tunnel down",
            body = "tunnel-1",
            timestampEpochMs = 100L,
        )
        var entries = listOf(otherEntry)
        for (i in 1..55) {
            entries = AlertHistoryStore.appendEntryForProfile(
                entries = entries,
                newEntry = AlertHistoryEntry(
                    id = "a-$i",
                    profileId = "prof-a",
                    category = "ATTACK",
                    title = "Spike $i",
                    body = "body-$i",
                    timestampEpochMs = 200L + i,
                ),
            )
        }

        val profAEntries = AlertHistoryStore.filterEntriesForProfile(entries, "prof-a")
        val profBEntries = AlertHistoryStore.filterEntriesForProfile(entries, "prof-b")
        assertEquals(50, profAEntries.size)
        assertEquals("a-55", profAEntries.first().id)
        assertEquals(listOf("b-1"), profBEntries.map { it.id })
        assertTrue(AlertHistoryStore.filterEntriesForProfile(entries, null).isEmpty())
        assertTrue(AlertHistoryStore.filterEntriesForProfile(entries, "  ").isEmpty())

        val legacyEntry = AlertHistoryEntry(
            id = "legacy",
            profileId = "",
            category = "SSL",
            title = "Legacy",
            body = "old",
            timestampEpochMs = 50L,
        )
        val afterRemove = AlertHistoryStore.removeEntriesForProfile(entries + legacyEntry, "prof-a")
        assertTrue(AlertHistoryStore.filterEntriesForProfile(afterRemove, "prof-a").isEmpty())
        assertTrue(afterRemove.none { it.id == "legacy" })
        assertEquals(listOf("b-1"), afterRemove.map { it.id })
    }

    @Test
    fun `alert state store removeProfileKeys removes exact profile without prefix collision`() {
        val firing = AlertDeliveryState(isFiring = true, firedAtEpochMs = 100L, lastNotifiedAtEpochMs = 100L)
        val states = mapOf(
            "token:prof-1" to firing,
            "tunnel:prof-1" to firing,
            "ssl:prof-1" to firing,
            "attack:prof-1" to firing,
            "rule:prof-1:r1" to firing,
            "token:prof-10" to firing,
            "token:prof-2" to firing,
            "rule:prof-2:r1" to firing,
        )

        val remaining = AlertStateStore.removeProfileKeys(states, "prof-1")

        assertEquals(
            setOf("token:prof-10", "token:prof-2", "rule:prof-2:r1"),
            remaining.keys,
        )
    }

    @Test
    fun `widget snapshot store shouldAllowRefresh enforces minimum cooldown`() {
        val cooldown = CfPanelWidgetRefreshReceiver.MIN_REFRESH_COOLDOWN_MS
        assertEquals(30_000L, cooldown)
        assertEquals("cfpanel_widget_refresh", CfPanelWidgetRefreshReceiver.UNIQUE_WORK_NAME)

        assertTrue(CfPanelWidgetSnapshotStore.shouldAllowRefresh(lastTriggerMs = 0L, nowMs = 1_000L, cooldownMs = cooldown))
        assertFalse(CfPanelWidgetSnapshotStore.shouldAllowRefresh(lastTriggerMs = 1_000L, nowMs = 30_999L, cooldownMs = cooldown))
        assertTrue(CfPanelWidgetSnapshotStore.shouldAllowRefresh(lastTriggerMs = 1_000L, nowMs = 31_000L, cooldownMs = cooldown))
        assertTrue(CfPanelWidgetSnapshotStore.shouldAllowRefresh(lastTriggerMs = 100_000L, nowMs = 95_000L, cooldownMs = cooldown))
    }
}
