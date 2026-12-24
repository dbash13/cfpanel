package com.cfpanel.android.core.model

data class EditCapabilities(
    val masterEnabled: Boolean = false,
    val dnsProxy: Boolean = true,
    val zoneSecurityAndCache: Boolean = true,
    val wafRules: Boolean = true,
    val workersSettings: Boolean = true,
) {
    val canEditDns: Boolean get() = masterEnabled && dnsProxy
    val canEditZoneSecurityAndCache: Boolean get() = masterEnabled && zoneSecurityAndCache
    val canEditWafRules: Boolean get() = masterEnabled && wafRules
    val canEditWorkers: Boolean get() = masterEnabled && workersSettings
}
