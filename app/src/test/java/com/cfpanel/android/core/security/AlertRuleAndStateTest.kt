package com.cfpanel.android.core.security

import com.cfpanel.android.core.model.AlertBlockField
import com.cfpanel.android.core.model.AlertBlockOperator
import com.cfpanel.android.core.model.AlertConditionBlock
import com.cfpanel.android.core.model.AlertMatchMode
import com.cfpanel.android.core.model.AlertRuleEvaluator
import com.cfpanel.android.core.model.CustomAlertRule
import com.cfpanel.android.core.model.FirewallEvent
import org.junit.Assert.assertEquals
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
}
