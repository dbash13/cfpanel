package com.cfpanel.android.core.designsystem.components

import androidx.compose.runtime.compositionLocalOf

val LocalPrivacyMaskEnabled = compositionLocalOf { false }

private fun stableTag(input: String): String =
    (input.hashCode().toUInt() % 9000u + 1000u).toString()

fun maskDomain(domain: String, masked: Boolean): String {
    if (!masked || domain.isBlank()) return domain
    return "zone-${stableTag(domain)}.example"
}

fun maskAccountName(name: String, masked: Boolean): String {
    if (!masked || name.isBlank()) return name
    return "Account-${stableTag(name)}"
}

fun maskResourceName(prefix: String, name: String, masked: Boolean): String {
    if (!masked || name.isBlank()) return name
    return "$prefix-${stableTag(name)}"
}

fun maskIp(ip: String, masked: Boolean): String {
    if (!masked || ip.isBlank()) return ip
    return if (ip.contains(':')) "2001:db8::****" else "203.0.113.***"
}

fun maskEmail(email: String, masked: Boolean): String {
    if (!masked || email.isBlank()) return email
    val first = email.firstOrNull() ?: 'u'
    return "$first***@***.example"
}

fun maskSecretId(id: String, masked: Boolean): String {
    if (!masked || id.length <= 4) return id
    return "••••••••${id.takeLast(4)}"
}
