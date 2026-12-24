package com.cfpanel.android.core.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

class CloudflareTokenUrlBuilderTest {

    @Test
    fun `default url uses https dashboard host and strictly read permissions`() {
        val url = CloudflareTokenUrlBuilder.buildReadOnlyTokenUrl()
        val decoded = URLDecoder.decode(url, StandardCharsets.UTF_8.name())

        assertTrue(url.startsWith("https://dash.cloudflare.com/profile/api-tokens?"))
        assertTrue(decoded.contains(""""type":"read""""))
        assertTrue(decoded.contains(""""key":"dns","type":"read""""))
        assertTrue(decoded.contains(""""key":"ssl","type":"read""""))
        assertTrue(decoded.contains(""""key":"zone_waf","type":"read""""))
        assertTrue(decoded.contains(""""key":"access_acct","type":"read""""))
        assertTrue(decoded.contains(""""key":"access_audit_logs","type":"read""""))
        assertTrue(decoded.contains(""""key":"teams","type":"read""""))
        assertTrue(decoded.contains(""""key":"page","type":"read""""))
        assertTrue(decoded.contains(""""key":"workers_scripts","type":"read""""))
        assertFalse(decoded.contains(""""type":"edit""""))
        assertFalse(decoded.contains(""""type":"purge""""))
        assertFalse(decoded.contains(""""type":"revoke""""))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `empty scopes throws illegal argument exception`() {
        CloudflareTokenUrlBuilder.buildReadOnlyTokenUrl(scopes = emptySet())
    }
}
