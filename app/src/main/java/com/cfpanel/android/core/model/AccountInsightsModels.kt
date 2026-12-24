package com.cfpanel.android.core.model

data class WorkerScriptItem(
    val id: String,
    val usageModel: String,
    val createdOn: String? = null,
    val modifiedOn: String? = null,
    val accountId: String = "",
)

data class WorkerBindingItem(
    val name: String,
    val type: String,
)

data class WorkerScriptSettings(
    val scriptName: String,
    val compatibilityDate: String? = null,
    val compatibilityFlags: List<String> = emptyList(),
    val logpush: Boolean = false,
    val usageModel: String = "",
    val placementMode: String? = null,
    val observabilityEnabled: Boolean = false,
    val observabilitySamplingRate: Double? = null,
    val tags: List<String> = emptyList(),
    val bindings: List<WorkerBindingItem> = emptyList(),
)

data class PagesProjectItem(
    val id: String,
    val name: String,
    val subdomain: String,
    val domains: List<String>,
    val productionBranch: String,
    val latestDeploymentStatus: String,
    val latestDeploymentStage: String,
    val latestDeploymentEnv: String,
    val latestDeploymentUrl: String,
    val latestDeploymentCreatedOn: String? = null,
    val accountId: String = "",
)

data class PagesDeploymentItem(
    val id: String,
    val environment: String,
    val status: String,
    val stageName: String,
    val url: String,
    val branch: String,
    val commitMessage: String,
    val createdOn: String? = null,
)

data class AccountAuditLogItem(
    val id: String,
    val actionType: String,
    val actionResult: Boolean,
    val actorEmail: String,
    val actorIp: String,
    val actorType: String,
    val resourceType: String,
    val resourceId: String,
    val timestamp: String,
    val sourceInterface: String,
    val accountId: String = "",
)

data class R2BucketItem(
    val name: String,
    val location: String,
    val creationDate: String? = null,
    val storageClass: String = "",
    val accountId: String = "",
)

data class KvNamespaceItem(
    val id: String,
    val title: String,
    val supportsUrlEncoding: Boolean = false,
    val accountId: String = "",
)

data class KvKeyItem(
    val name: String,
    val expiration: Long? = null,
)

data class AccountInsightsOverview(
    val workers: List<WorkerScriptItem> = emptyList(),
    val workersPermissionMissing: Boolean = false,
    val pagesProjects: List<PagesProjectItem> = emptyList(),
    val pagesPermissionMissing: Boolean = false,
    val auditLogs: List<AccountAuditLogItem> = emptyList(),
    val auditLogsPermissionMissing: Boolean = false,
    val r2Buckets: List<R2BucketItem> = emptyList(),
    val r2PermissionMissing: Boolean = false,
    val kvNamespaces: List<KvNamespaceItem> = emptyList(),
    val kvPermissionMissing: Boolean = false,
    val isFromCache: Boolean = false,
    val fetchedAtEpochMs: Long = System.currentTimeMillis(),
) {
    val allPermissionsMissing: Boolean
        get() = workersPermissionMissing &&
            pagesPermissionMissing &&
            auditLogsPermissionMissing &&
            r2PermissionMissing &&
            kvPermissionMissing
}
