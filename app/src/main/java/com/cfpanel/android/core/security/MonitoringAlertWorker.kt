package com.cfpanel.android.core.security

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.cfpanel.android.MainActivity
import com.cfpanel.android.R
import com.cfpanel.android.core.data.AccountsRepository
import com.cfpanel.android.core.data.SecurityRepository
import com.cfpanel.android.core.data.ZeroTrustRepository
import com.cfpanel.android.core.data.ZonesRepository
import com.cfpanel.android.core.designsystem.components.daysUntilIsoDate
import com.cfpanel.android.core.model.AlertRuleEvaluator
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.TimeRangeWindow
import com.cfpanel.android.widget.CfPanelStatusWidgetProvider
import com.cfpanel.android.widget.CfPanelWidgetSnapshotStore
import com.cfpanel.android.widget.WidgetStatusSnapshot
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

@EntryPoint
@InstallIn(SingletonComponent::class)
interface MonitoringWorkerEntryPoint {
    fun profileVaultRepository(): ProfileVaultRepository
    fun accountsRepository(): AccountsRepository
    fun zonesRepository(): ZonesRepository
    fun securityRepository(): SecurityRepository
    fun zeroTrustRepository(): ZeroTrustRepository
}

object MonitoringAlertScheduler {
    private const val UNIQUE_WORK_NAME = "cfpanel_periodic_health_alerts"

    fun schedule(context: Context, intervalMinutes: Int = 30) {
        val safeInterval = intervalMinutes.toLong().coerceAtLeast(15L)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<MonitoringAlertWorker>(safeInterval, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}

class MonitoringAlertWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            MonitoringWorkerEntryPoint::class.java,
        )
        val vault = entryPoint.profileVaultRepository()
        val healthAlertsOn = vault.backgroundAlertsEnabled.first()
        val attackConfig = vault.attackAlertConfig.first()
        val attackAlertsOn = attackConfig.enabled
        val customRules = vault.customAlertRules.first().filter { it.enabled }
        val hasWidgets = CfPanelStatusWidgetProvider.hasActiveWidgets(applicationContext)
        if (!healthAlertsOn && !attackAlertsOn && customRules.isEmpty() && !hasWidgets) {
            return Result.success()
        }

        val activeProfile = vault.activeProfile.first()
        if (activeProfile == null) {
            CfPanelWidgetSnapshotStore.clear(applicationContext)
            CfPanelStatusWidgetProvider.updateAllWidgets(applicationContext)
            NotificationManagerCompat.from(applicationContext).cancelAll()
            MonitoringAlertScheduler.cancel(applicationContext)
            return Result.success()
        }
        var tunnelsHealthy = 0
        var tunnelsTotal = 0
        var zonesCount = 0
        var wafMitigated1h = 0L

        if (healthAlertsOn || hasWidgets) {
            // 1. Check token expiration (<= 7 days) with Grafana-style state transitions
            if (healthAlertsOn) {
                if (!isProfileStillActive(vault, activeProfile.id)) return Result.success()
                val daysLeft = daysUntilIsoDate(activeProfile.expiresOn)
                val tokenFiring = daysLeft != null && daysLeft <= 7L
                val transition = AlertStateStore.evaluateTransition(
                    context = applicationContext,
                    alertKey = "token:${activeProfile.id}",
                    isConditionMet = tokenFiring,
                    notifyOnResolved = attackConfig.notifyOnResolved,
                    repeatIntervalMinutes = attackConfig.repeatIntervalMinutes,
                )
                when (transition) {
                    AlertTransition.FIRING, AlertTransition.REPEAT_FIRING -> {
                        if (!isProfileStillActive(vault, activeProfile.id)) return Result.success()
                        val title = "[FIRING] " + applicationContext.getString(R.string.alert_token_expiry_title, activeProfile.name)
                        val body = if ((daysLeft ?: 0L) < 0L) {
                            applicationContext.getString(R.string.profiles_token_expired_warning)
                        } else {
                            applicationContext.getString(R.string.profiles_token_expiring_soon_warning, daysLeft ?: 0L)
                        }
                        postNotification(activeProfile.id, NOTIFICATION_ID_TOKEN, title, body)
                    }
                    AlertTransition.RESOLVED -> {
                        if (!isProfileStillActive(vault, activeProfile.id)) return Result.success()
                        postNotification(
                            activeProfile.id,
                            NOTIFICATION_ID_TOKEN,
                            "[RESOLVED] " + applicationContext.getString(R.string.alert_token_expiry_title, activeProfile.name),
                            applicationContext.getString(R.string.alert_resolved_generic_body),
                        )
                    }
                    AlertTransition.NONE -> Unit
                }
            }

            // 2. Check Zero Trust Tunnel health on primary account
            val accountsRes = entryPoint.accountsRepository().getAccounts(forceRefresh = true)
            val firstAccountId = (accountsRes as? AppResult.Success)?.data?.firstOrNull()?.id
            if (firstAccountId != null) {
                val ztRes = entryPoint.zeroTrustRepository().getOverview(
                    accountId = firstAccountId,
                    timeRange = TimeRangeWindow.ONE_HOUR,
                    forceRefresh = true,
                )
                if (ztRes is AppResult.Success && !ztRes.data.tunnelsPermissionMissing) {
                    tunnelsTotal = ztRes.data.tunnels.size
                    val unhealthy = ztRes.data.tunnels.filter { tunnel ->
                        tunnel.status.equals("down", ignoreCase = true) ||
                            tunnel.status.equals("degraded", ignoreCase = true)
                    }
                    tunnelsHealthy = (tunnelsTotal - unhealthy.size).coerceAtLeast(0)
                    if (healthAlertsOn) {
                        if (!isProfileStillActive(vault, activeProfile.id)) return Result.success()
                        val transition = AlertStateStore.evaluateTransition(
                            context = applicationContext,
                            alertKey = "tunnel:${activeProfile.id}",
                            isConditionMet = unhealthy.isNotEmpty(),
                            notifyOnResolved = attackConfig.notifyOnResolved,
                            repeatIntervalMinutes = attackConfig.repeatIntervalMinutes,
                        )
                        when (transition) {
                            AlertTransition.FIRING, AlertTransition.REPEAT_FIRING -> {
                                if (!isProfileStillActive(vault, activeProfile.id)) return Result.success()
                                val names = unhealthy.joinToString(", ") { "${it.name} (${it.status})" }
                                postNotification(
                                    activeProfile.id,
                                    NOTIFICATION_ID_TUNNEL,
                                    "[FIRING] " + applicationContext.getString(R.string.alert_tunnel_unhealthy_title, unhealthy.size),
                                    names,
                                )
                            }
                            AlertTransition.RESOLVED -> {
                                if (!isProfileStillActive(vault, activeProfile.id)) return Result.success()
                                postNotification(
                                    activeProfile.id,
                                    NOTIFICATION_ID_TUNNEL,
                                    "[RESOLVED] " + applicationContext.getString(R.string.alert_tunnel_resolved_title),
                                    applicationContext.getString(R.string.alert_resolved_generic_body),
                                )
                            }
                            AlertTransition.NONE -> Unit
                        }
                    }
                }
            }

            // 3. Check Edge SSL certificate expiry (<= 14 days) on pinned or top 5 zones
            if (healthAlertsOn) {
                val zonesRes = entryPoint.zonesRepository().getZones(page = 1, forceRefresh = false)
                val allZones = (zonesRes as? AppResult.Success)?.data?.zones.orEmpty()
                val certTargets = allZones.filter { it.isPinned }.ifEmpty { allZones.take(5) }
                val expiringDomains = mutableListOf<String>()
                certTargets.forEach { zone ->
                    val detailRes = entryPoint.zonesRepository().getZoneDetail(zone, forceRefresh = false)
                    if (detailRes is AppResult.Success && !detailRes.data.certificatesPermissionMissing) {
                        val soonest = detailRes.data.certificatePacks
                            .filter { it.status.equals("active", ignoreCase = true) }
                            .mapNotNull { daysUntilIsoDate(it.expiresOn) }
                            .minOrNull()
                        if (soonest != null && soonest <= 14L) {
                            expiringDomains += "${zone.name} (${soonest}d)"
                        }
                    }
                }
                if (!isProfileStillActive(vault, activeProfile.id)) return Result.success()
                val transition = AlertStateStore.evaluateTransition(
                    context = applicationContext,
                    alertKey = "ssl:${activeProfile.id}",
                    isConditionMet = expiringDomains.isNotEmpty(),
                    notifyOnResolved = attackConfig.notifyOnResolved,
                    repeatIntervalMinutes = attackConfig.repeatIntervalMinutes,
                )
                when (transition) {
                    AlertTransition.FIRING, AlertTransition.REPEAT_FIRING -> {
                        if (!isProfileStillActive(vault, activeProfile.id)) return Result.success()
                        postNotification(
                            activeProfile.id,
                            NOTIFICATION_ID_CERT,
                            "[FIRING] " + applicationContext.getString(R.string.alert_ssl_expiring_title, expiringDomains.size),
                            expiringDomains.joinToString(", "),
                        )
                    }
                    AlertTransition.RESOLVED -> {
                        if (!isProfileStillActive(vault, activeProfile.id)) return Result.success()
                        postNotification(
                            activeProfile.id,
                            NOTIFICATION_ID_CERT,
                            "[RESOLVED] " + applicationContext.getString(R.string.alert_ssl_resolved_title),
                            applicationContext.getString(R.string.alert_resolved_generic_body),
                        )
                    }
                    AlertTransition.NONE -> Unit
                }
            }
        }

        if (attackAlertsOn || customRules.isNotEmpty() || hasWidgets) {
            val zonesRes = entryPoint.zonesRepository().getZones(page = 1, forceRefresh = false)
            val allZones = (zonesRes as? AppResult.Success)?.data?.zones.orEmpty()
            val pinnedZoneIds = allZones.filter { it.isPinned }.map { it.id }.toSet()
            val targetZones = if (attackConfig.pinnedZonesOnly && customRules.isEmpty()) {
                allZones.filter { it.isPinned }.ifEmpty { allZones }
            } else {
                allZones
            }
            zonesCount = (zonesRes as? AppResult.Success)?.data?.totalCount ?: allZones.size
            if (targetZones.isNotEmpty()) {
                val wafRes = entryPoint.securityRepository().getFirewallSummary(
                    zones = targetZones,
                    selectedZoneId = null,
                    timeRange = if (attackConfig.spikeOnly) TimeRangeWindow.SIX_HOURS else TimeRangeWindow.ONE_HOUR,
                    forceRefresh = true,
                )
                if (wafRes is AppResult.Success) {
                    val highlights = wafRes.data.highlights
                    val lastHourCount = highlights?.lastHourCount ?: wafRes.data.totalCount
                    wafMitigated1h = lastHourCount
                    if (attackAlertsOn) {
                        if (!isProfileStillActive(vault, activeProfile.id)) return Result.success()
                        val thresholdMet = lastHourCount >= attackConfig.thresholdPerHour.toLong()
                        val spikeOk = !attackConfig.spikeOnly || (highlights?.isSpikeDetected == true)
                        val transition = AlertStateStore.evaluateTransition(
                            context = applicationContext,
                            alertKey = "attack:${activeProfile.id}",
                            isConditionMet = thresholdMet && spikeOk,
                            notifyOnResolved = attackConfig.notifyOnResolved,
                            repeatIntervalMinutes = attackConfig.repeatIntervalMinutes,
                        )
                        when (transition) {
                            AlertTransition.FIRING, AlertTransition.REPEAT_FIRING -> {
                                if (!isProfileStillActive(vault, activeProfile.id)) return Result.success()
                                val topIp = wafRes.data.topBlockedIps.firstOrNull()?.label ?: "--"
                                val topCountry = wafRes.data.topCountries.firstOrNull()?.first ?: "--"
                                postNotification(
                                    activeProfile.id,
                                    NOTIFICATION_ID_ATTACK,
                                    "[FIRING] " + applicationContext.getString(R.string.alert_attack_detected_title, lastHourCount),
                                    applicationContext.getString(R.string.alert_attack_detected_body, topIp, topCountry),
                                )
                            }
                            AlertTransition.RESOLVED -> {
                                if (!isProfileStillActive(vault, activeProfile.id)) return Result.success()
                                postNotification(
                                    activeProfile.id,
                                    NOTIFICATION_ID_ATTACK,
                                    "[RESOLVED] " + applicationContext.getString(R.string.alert_attack_resolved_title),
                                    applicationContext.getString(R.string.alert_resolved_generic_body),
                                )
                            }
                            AlertTransition.NONE -> Unit
                        }
                    }

                    // Evaluate custom & preset block-based alert rules (Grafana-style FIRING/RESOLVED)
                    customRules.forEachIndexed { idx, rule ->
                        if (!isProfileStillActive(vault, activeProfile.id)) return Result.success()
                        val matched = AlertRuleEvaluator.countMatchingEvents(
                            rule = rule,
                            events = wafRes.data.events,
                            pinnedZoneIds = pinnedZoneIds,
                        )
                        val isFiring = matched >= rule.thresholdPerHour.coerceAtLeast(1)
                        val transition = AlertStateStore.evaluateTransition(
                            context = applicationContext,
                            alertKey = "rule:${activeProfile.id}:${rule.id}",
                            isConditionMet = isFiring,
                            notifyOnResolved = rule.notifyOnResolved,
                            repeatIntervalMinutes = rule.repeatIntervalMinutes,
                        )
                        val notifId = NOTIFICATION_ID_CUSTOM_BASE + (idx % 50)
                        when (transition) {
                            AlertTransition.FIRING, AlertTransition.REPEAT_FIRING -> {
                                if (!isProfileStillActive(vault, activeProfile.id)) return Result.success()
                                postNotification(
                                    activeProfile.id,
                                    notifId,
                                    "[FIRING] ${rule.name} ($matched/h)",
                                    applicationContext.getString(
                                        R.string.alert_custom_rule_firing_body,
                                        matched,
                                        rule.thresholdPerHour,
                                    ),
                                )
                            }
                            AlertTransition.RESOLVED -> {
                                if (!isProfileStillActive(vault, activeProfile.id)) return Result.success()
                                postNotification(
                                    activeProfile.id,
                                    notifId,
                                    "[RESOLVED] ${rule.name}",
                                    applicationContext.getString(R.string.alert_resolved_generic_body),
                                )
                            }
                            AlertTransition.NONE -> Unit
                        }
                    }
                }
            }
        }

        if (hasWidgets) {
            if (!isProfileStillActive(vault, activeProfile.id)) return Result.success()
            CfPanelWidgetSnapshotStore.save(
                applicationContext,
                WidgetStatusSnapshot(
                    profileId = activeProfile.id,
                    profileName = activeProfile.name,
                    zonesCount = zonesCount,
                    tunnelsHealthy = tunnelsHealthy,
                    tunnelsTotal = tunnelsTotal,
                    wafBlocked1h = wafMitigated1h,
                    updatedAtEpochMs = System.currentTimeMillis(),
                ),
            )
            CfPanelStatusWidgetProvider.updateAllWidgets(applicationContext)
        }

        return Result.success()
    }

    private suspend fun isProfileStillActive(
        vault: ProfileVaultRepository,
        expectedProfileId: String,
    ): Boolean = vault.activeProfile.first()?.id == expectedProfileId

    private fun postNotification(
        profileId: String,
        notificationId: Int,
        title: String,
        body: String,
    ) {
        val category = when (notificationId) {
            NOTIFICATION_ID_TOKEN -> "TOKEN"
            NOTIFICATION_ID_TUNNEL -> "TUNNEL"
            NOTIFICATION_ID_ATTACK -> "ATTACK"
            NOTIFICATION_ID_CERT -> "SSL"
            else -> "ATTACK"
        }
        AlertHistoryStore.append(applicationContext, profileId, category, title, body)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            applicationContext.getString(R.string.alert_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        manager?.createNotificationChannel(channel)

        val action = when (notificationId) {
            NOTIFICATION_ID_TOKEN -> ACTION_OPEN_PROFILES
            NOTIFICATION_ID_TUNNEL -> ACTION_OPEN_ZEROTRUST
            NOTIFICATION_ID_ATTACK -> ACTION_OPEN_SECURITY
            NOTIFICATION_ID_CERT -> ACTION_OPEN_SECURITY_POSTURE
            else -> ACTION_OPEN_SECURITY
        }
        val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
            this.action = action
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            applicationContext,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(contentPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(applicationContext).notify(notificationId, notification)
    }

    companion object {
        const val ACTION_OPEN_SECURITY = "com.cfpanel.android.ALERT_OPEN_SECURITY"
        const val ACTION_OPEN_SECURITY_POSTURE = "com.cfpanel.android.ALERT_OPEN_SECURITY_POSTURE"
        const val ACTION_OPEN_ZEROTRUST = "com.cfpanel.android.ALERT_OPEN_ZEROTRUST"
        const val ACTION_OPEN_PROFILES = "com.cfpanel.android.ALERT_OPEN_PROFILES"

        private const val CHANNEL_ID = "cfpanel_health_alerts"
        private const val NOTIFICATION_ID_TOKEN = 1001
        private const val NOTIFICATION_ID_TUNNEL = 1002
        private const val NOTIFICATION_ID_ATTACK = 1003
        private const val NOTIFICATION_ID_CERT = 1004
        private const val NOTIFICATION_ID_CUSTOM_BASE = 2000
    }
}
