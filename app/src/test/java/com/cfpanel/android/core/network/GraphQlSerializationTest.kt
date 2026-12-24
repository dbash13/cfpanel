package com.cfpanel.android.core.network

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GraphQlSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    @Test
    fun `decodes cloudflare graphql response with null errors field`() {
        val raw = """
            {
              "data": {
                "viewer": {
                  "zones": [
                    {
                      "firewallEventsAdaptive": [
                        {
                          "rayName": "abc123",
                          "datetime": "2026-12-24T17:00:00Z",
                          "action": "block",
                          "source": "firewallManaged",
                          "ruleId": "r1",
                          "clientIP": "203.0.113.5",
                          "clientAsn": "64512",
                          "clientASNDescription": "Example ISP",
                          "clientCountryName": "ES",
                          "clientRequestHTTPHost": "example.com",
                          "clientRequestPath": "/login",
                          "clientRequestHTTPMethodName": "POST",
                          "userAgent": "Mozilla/5.0"
                        }
                      ]
                    }
                  ]
                }
              },
              "errors": null,
              "extensions": {"warnings": []}
            }
        """.trimIndent()

        val parsed = json.decodeFromString<GraphQlResponseDto<FirewallGraphQlData>>(raw)
        assertNull(parsed.errors)
        val event = parsed.data?.viewer?.zones?.first()?.firewallEventsAdaptive?.first()
        assertEquals("abc123", event?.rayName)
        assertEquals("Example ISP", event?.clientASNDescription)
    }
}
