package com.cfpanel.android.core.model

data class AttackAlertConfig(
    val enabled: Boolean = false,
    val thresholdPerHour: Int = 25,
    val pinnedZonesOnly: Boolean = false,
    val spikeOnly: Boolean = false,
    val intervalMinutes: Int = 30,
    val notifyOnResolved: Boolean = true,
    val repeatIntervalMinutes: Int = 0, // 0 = Grafana-style once on FIRING + once on RESOLVED
)
