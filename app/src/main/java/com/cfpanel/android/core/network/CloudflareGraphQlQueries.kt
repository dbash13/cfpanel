package com.cfpanel.android.core.network

import kotlinx.serialization.json.JsonPrimitive

object CloudflareGraphQlQueries {

    fun zoneTrafficHourlyQuery(
        zoneId: String,
        sinceIso: String,
        untilIso: String,
    ): GraphQlRequestDto = GraphQlRequestDto(
        query = """
            query ZoneTrafficHourly(${'$'}zoneTag: String!, ${'$'}since: Time!, ${'$'}until: Time!) {
              viewer {
                zones(filter: { zoneTag: ${'$'}zoneTag }) {
                  httpRequests1hGroups(
                    limit: 30
                    orderBy: [datetime_DESC]
                    filter: { datetime_geq: ${'$'}since, datetime_leq: ${'$'}until }
                  ) {
                    dimensions {
                      datetime
                    }
                    sum {
                      requests
                      cachedRequests
                      bytes
                      cachedBytes
                      threats
                      pageViews
                      encryptedRequests
                      responseStatusMap {
                        edgeResponseStatus
                        requests
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent(),
        variables = mapOf(
            "zoneTag" to JsonPrimitive(zoneId),
            "since" to JsonPrimitive(sinceIso),
            "until" to JsonPrimitive(untilIso),
        ),
    )

    fun zoneTrafficDailyQuery(
        zoneId: String,
        sinceDate: String,
        untilDate: String,
    ): GraphQlRequestDto = GraphQlRequestDto(
        query = """
            query ZoneTrafficDaily(${'$'}zoneTag: String!, ${'$'}since: Date!, ${'$'}until: Date!) {
              viewer {
                zones(filter: { zoneTag: ${'$'}zoneTag }) {
                  httpRequests1dGroups(
                    limit: 10
                    orderBy: [date_DESC]
                    filter: { date_geq: ${'$'}since, date_leq: ${'$'}until }
                  ) {
                    dimensions {
                      date
                    }
                    sum {
                      requests
                      cachedRequests
                      bytes
                      cachedBytes
                      threats
                      pageViews
                      encryptedRequests
                      responseStatusMap {
                        edgeResponseStatus
                        requests
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent(),
        variables = mapOf(
            "zoneTag" to JsonPrimitive(zoneId),
            "since" to JsonPrimitive(sinceDate),
            "until" to JsonPrimitive(untilDate),
        ),
    )

    fun firewallEventsQuery(
        zoneId: String,
        sinceIso: String,
        untilIso: String,
        limit: Int = 100,
    ): GraphQlRequestDto = GraphQlRequestDto(
        query = """
            query FirewallEvents(${'$'}zoneTag: String!, ${'$'}since: Time!, ${'$'}until: Time!, ${'$'}limit: Int!) {
              viewer {
                zones(filter: { zoneTag: ${'$'}zoneTag }) {
                  firewallEventsAdaptive(
                    limit: ${'$'}limit
                    orderBy: [datetime_DESC]
                    filter: { datetime_geq: ${'$'}since, datetime_leq: ${'$'}until }
                  ) {
                    rayName
                    datetime
                    action
                    source
                    ruleId
                    clientIP
                    clientAsn
                    clientASNDescription
                    clientCountryName
                    clientRequestHTTPHost
                    clientRequestPath
                    clientRequestHTTPMethodName
                    userAgent
                  }
                }
              }
            }
        """.trimIndent(),
        variables = mapOf(
            "zoneTag" to JsonPrimitive(zoneId),
            "since" to JsonPrimitive(sinceIso),
            "until" to JsonPrimitive(untilIso),
            "limit" to JsonPrimitive(limit),
        ),
    )

    fun firewallEventsGroupsQuery(
        zoneId: String,
        sinceIso: String,
        untilIso: String,
    ): GraphQlRequestDto = GraphQlRequestDto(
        query = """
            query FirewallEventGroups(${'$'}zoneTag: String!, ${'$'}since: Time!, ${'$'}until: Time!) {
              viewer {
                zones(filter: { zoneTag: ${'$'}zoneTag }) {
                  actionGroups: firewallEventsAdaptiveGroups(
                    limit: 25
                    orderBy: [count_DESC]
                    filter: { datetime_geq: ${'$'}since, datetime_leq: ${'$'}until }
                  ) {
                    count
                    dimensions {
                      action
                    }
                  }
                  countryGroups: firewallEventsAdaptiveGroups(
                    limit: 30
                    orderBy: [count_DESC]
                    filter: { datetime_geq: ${'$'}since, datetime_leq: ${'$'}until }
                  ) {
                    count
                    dimensions {
                      clientCountryName
                    }
                  }
                }
              }
            }
        """.trimIndent(),
        variables = mapOf(
            "zoneTag" to JsonPrimitive(zoneId),
            "since" to JsonPrimitive(sinceIso),
            "until" to JsonPrimitive(untilIso),
        ),
    )

    fun gatewayAnalyticsQuery(
        accountId: String,
        sinceIso: String,
        untilIso: String,
    ): GraphQlRequestDto = GraphQlRequestDto(
        query = """
            query GatewayAnalytics(${'$'}accountTag: String!, ${'$'}since: Time!, ${'$'}until: Time!) {
              viewer {
                accounts(filter: { accountTag: ${'$'}accountTag }) {
                  gatewayResolverQueriesAdaptiveGroups(
                    limit: 20
                    filter: { datetime_geq: ${'$'}since, datetime_leq: ${'$'}until }
                  ) {
                    count
                    dimensions {
                      resolverDecision
                    }
                  }
                  gatewayL7RequestsAdaptiveGroups(
                    limit: 20
                    filter: { datetime_geq: ${'$'}since, datetime_leq: ${'$'}until }
                  ) {
                    count
                    dimensions {
                      action
                    }
                  }
                }
              }
            }
        """.trimIndent(),
        variables = mapOf(
            "accountTag" to JsonPrimitive(accountId),
            "since" to JsonPrimitive(sinceIso),
            "until" to JsonPrimitive(untilIso),
        ),
    )
}
