package com.cfpanel.android.feature.security

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cfpanel.android.R
import com.cfpanel.android.core.designsystem.components.PermissionMissingCard
import com.cfpanel.android.core.designsystem.components.formatCompactNumber
import com.cfpanel.android.core.designsystem.components.formatCountryDisplayName
import com.cfpanel.android.core.model.FirewallSummary
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SecurityAnalyticsTabContent(
    uiState: SecurityUiState,
    onRefresh: () -> Unit,
    onSelectCountry: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (uiState.permissionMissing) {
        PermissionMissingCard(
            title = stringResource(R.string.security_permission_missing_title),
            description = stringResource(R.string.security_permission_missing_body),
            modifier = modifier,
        )
        return
    }

    val summary = uiState.summary
    if (uiState.isLoading && summary == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (summary == null || summary.totalCount == 0L) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.security_origins_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    PullToRefreshBox(
        isRefreshing = uiState.isLoading,
        onRefresh = onRefresh,
        modifier = modifier,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SecurityGeoThreatMapCard(
                    topCountries = summary.topCountries,
                    onSelectCountry = onSelectCountry,
                )
            }
            item {
                SecurityActionSplitCard(summary = summary)
            }
            item {
                SecurityInsightsCard(summary = summary)
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SecurityGeoThreatMapCard(
    topCountries: List<Pair<String, Long>>,
    onSelectCountry: (String) -> Unit,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
    val landDotColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.34f)
    val bubbleColor = MaterialTheme.colorScheme.error
    val bubbleRing = MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
    val bubbleHalo = MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
    val maxCount = (topCountries.maxOfOrNull { it.second } ?: 1L).coerceAtLeast(1L)

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.security_analytics_map_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(195.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    // Subtle latitude / longitude grid
                    for (i in 1..3) {
                        val y = h * (i / 4f)
                        drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                    }
                    for (i in 1..5) {
                        val x = w * (i / 6f)
                        drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                    }

                    // Crisp Cloudflare Radar-style dotted world map (60x24, lon -180..180, lat 75..-55)
                    val rows = WORLD_DOT_GRID.size
                    val cols = WORLD_DOT_GRID.first().length
                    val stepX = w / cols.toFloat()
                    val stepY = h / rows.toFloat()
                    val dotRadius = (minOf(stepX, stepY) * 0.33f).coerceIn(1.4f, 3.2f)

                    for (r in 0 until rows) {
                        val rowStr = WORLD_DOT_GRID[r]
                        val cy = (r + 0.5f) * stepY
                        for (c in 0 until cols) {
                            if (rowStr[c] == '#') {
                                val cx = (c + 0.5f) * stepX
                                drawCircle(
                                    color = landDotColor,
                                    radius = dotRadius,
                                    center = Offset(cx, cy),
                                )
                            }
                        }
                    }

                    // Plot proportional glowing threat markers aligned to lon -180..180, lat 75..-55
                    topCountries.forEach { (code, count) ->
                        val coords = COUNTRY_LAT_LON[code.uppercase(Locale.US)] ?: return@forEach
                        val x = (((coords.second + 180f) / 360f) * w).coerceIn(8f, w - 8f)
                        val y = (((75f - coords.first) / 130f) * h).coerceIn(8f, h - 8f)
                        val ratio = (count.toFloat() / maxCount.toFloat()).coerceIn(0.18f, 1f)
                        val coreRadius = 4.5f + (ratio * 7.5f)
                        drawCircle(color = bubbleHalo, radius = coreRadius * 2.1f, center = Offset(x, y))
                        drawCircle(
                            color = bubbleRing,
                            radius = coreRadius * 1.45f,
                            center = Offset(x, y),
                            style = Stroke(width = 1.6f),
                        )
                        drawCircle(color = bubbleColor, radius = coreRadius, center = Offset(x, y))
                    }
                }
            }
            if (topCountries.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    topCountries.take(8).forEach { (code, count) ->
                        FilterChip(
                            selected = false,
                            onClick = { onSelectCountry(code) },
                            label = { Text("${formatCountryDisplayName(code)} • ${formatCompactNumber(count)}") },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SecurityActionSplitCard(summary: FirewallSummary) {
    val total = summary.totalCount.coerceAtLeast(1L)
    val blocked = summary.actionCounts["block"] ?: 0L
    val challenged = summary.actionCounts.filterKeys { it.contains("challenge", ignoreCase = true) }.values.sum()
    val allowedOrOther = (total - blocked - challenged).coerceAtLeast(0L)

    val blockedFrac = blocked.toFloat() / total.toFloat()
    val challengedFrac = challenged.toFloat() / total.toFloat()
    val allowedFrac = allowedOrOther.toFloat() / total.toFloat()

    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.security_analytics_split_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(RoundedCornerShape(7.dp)),
            ) {
                if (blockedFrac > 0f) {
                    Box(
                        modifier = Modifier
                            .weight(blockedFrac)
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.error),
                    )
                }
                if (challengedFrac > 0f) {
                    Box(
                        modifier = Modifier
                            .weight(challengedFrac)
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.tertiary),
                    )
                }
                if (allowedFrac > 0f) {
                    Box(
                        modifier = Modifier
                            .weight(allowedFrac)
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${stringResource(R.string.security_action_block)}: ${formatCompactNumber(blocked)} (${(blockedFrac * 100).toInt()}%)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    text = "${stringResource(R.string.security_analytics_challenged_short)}: ${formatCompactNumber(challenged)} (${(challengedFrac * 100).toInt()}%)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
                Text(
                    text = "${stringResource(R.string.security_analytics_allowed_short)}: ${formatCompactNumber(allowedOrOther)} (${(allowedFrac * 100).toInt()}%)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun SecurityInsightsCard(summary: FirewallSummary) {
    val insights = buildList {
        summary.highlights?.let { h ->
            if (h.isSpikeDetected) {
                add(
                    stringResource(
                        R.string.security_insight_spike,
                        String.format(Locale.US, "%.1f", h.spikeMultiplier),
                        h.lastHourCount,
                    ),
                )
            }
            val topLayer = listOf(
                "Managed WAF" to h.managedWafCount,
                "Custom WAF" to h.customWafCount,
                "Bot Fight" to h.botMitigationCount,
                "Rate Limit / DDoS" to h.ddosAndRateLimitCount,
            ).maxByOrNull { it.second }
            if (topLayer != null && topLayer.second > 0L) {
                add(
                    stringResource(
                        R.string.security_insight_top_layer,
                        topLayer.first,
                        formatCompactNumber(topLayer.second),
                    ),
                )
            }
        }
        val topCountry = summary.topCountries.firstOrNull()
        if (topCountry != null && summary.totalCount > 0L) {
            val pct = ((topCountry.second.toDouble() / summary.totalCount.toDouble()) * 100.0).toInt()
            if (pct >= 35) {
                add(
                    stringResource(
                        R.string.security_insight_country_concentration,
                        formatCountryDisplayName(topCountry.first),
                        pct,
                    ),
                )
            }
        }
        val topIp = summary.topBlockedIps.firstOrNull()
        if (topIp != null && summary.totalCount > 0L) {
            val pct = ((topIp.count.toDouble() / summary.totalCount.toDouble()) * 100.0).toInt()
            if (pct >= 20) {
                add(stringResource(R.string.security_insight_ip_concentration, pct, formatCompactNumber(topIp.count)))
            }
        }
        if (isEmpty()) {
            add(stringResource(R.string.security_insight_normal))
        }
    }

    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.security_analytics_insights_title),
                style = MaterialTheme.typography.titleMedium,
            )
            insights.forEach { line ->
                Text(
                    text = "• $line",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val WORLD_DOT_GRID: List<String> = listOf(
    "....................######..................................",
    ".....############...#####.......####.##################.....",
    "..##################.##......##############################.",
    ".####################........##############################.",
    "...##################.......###############################.",
    "....################........###############################.",
    ".....##############........###.###########################..",
    "......############..........##.##########################...",
    ".......##########...........###.########################....",
    "........########.............#####.###################..#...",
    ".........######.............######.##################..##...",
    "..........####..............########..##############........",
    "...........###.............##########...##########..........",
    "............###...........############....#######...........",
    ".............#####........#############....####.#...........",
    "..............#######.....#############.....##..##..........",
    "...............#########...###########..........###.........",
    "................########....#########............###........",
    "................#######......#######.............#####......",
    ".................#####.......#######............#######.....",
    ".................####.........#####.............#######.....",
    "..................###..........###...............#####......",
    "..................##....................................#...",
    "..................#.........................................",
)

private val COUNTRY_LAT_LON: Map<String, Pair<Float, Float>> = mapOf(
    "US" to (38f to -97f), "CA" to (56f to -106f), "MX" to (23f to -102f), "BR" to (-14f to -51f),
    "AR" to (-38f to -63f), "CL" to (-35f to -71f), "CO" to (4f to -74f), "PE" to (-9f to -75f),
    "ES" to (40f to -3f), "PT" to (39f to -8f), "FR" to (46f to 2f), "GB" to (54f to -2f),
    "IE" to (53f to -8f), "DE" to (51f to 10f), "NL" to (52f to 5f), "BE" to (50f to 4f),
    "CH" to (46f to 8f), "IT" to (42f to 12f), "AT" to (47f to 14f), "PL" to (52f to 19f),
    "SE" to (62f to 15f), "NO" to (60f to 8f), "FI" to (64f to 26f), "DK" to (56f to 9f),
    "CZ" to (49f to 15f), "RO" to (45f to 24f), "BG" to (42f to 25f), "GR" to (39f to 22f),
    "UA" to (49f to 31f), "RU" to (61f to 95f), "TR" to (39f to 35f), "IL" to (31f to 34f),
    "AE" to (24f to 54f), "SA" to (24f to 45f), "EG" to (26f to 30f), "MA" to (31f to -7f),
    "NG" to (9f to 8f), "ZA" to (-30f to 22f), "KE" to (0f to 37f),
    "IN" to (20f to 78f), "PK" to (30f to 69f), "CN" to (35f to 104f), "HK" to (22f to 114f),
    "TW" to (23f to 121f), "JP" to (36f to 138f), "KR" to (36f to 128f), "SG" to (1f to 103f),
    "VN" to (14f to 108f), "TH" to (15f to 100f), "ID" to (-2f to 118f), "MY" to (4f to 102f),
    "PH" to (12f to 122f), "AU" to (-25f to 133f), "NZ" to (-40f to 174f),
)
