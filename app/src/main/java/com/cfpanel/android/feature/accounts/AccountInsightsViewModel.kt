package com.cfpanel.android.feature.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cfpanel.android.R
import com.cfpanel.android.core.data.AccountInsightsRepository
import com.cfpanel.android.core.data.AccountsRepository
import com.cfpanel.android.core.designsystem.components.UiText
import com.cfpanel.android.core.designsystem.components.toUiText
import com.cfpanel.android.core.model.AccountAuditLogItem
import com.cfpanel.android.core.model.AccountInsightsOverview
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.CloudflareAccount
import com.cfpanel.android.core.model.KvKeyItem
import com.cfpanel.android.core.model.KvNamespaceItem
import com.cfpanel.android.core.model.PagesDeploymentItem
import com.cfpanel.android.core.model.PagesProjectItem
import com.cfpanel.android.core.model.WorkerScriptItem
import com.cfpanel.android.core.model.WorkerScriptSettings
import com.cfpanel.android.core.security.ProfileVaultRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class AccountInsightsTab {
    AUDIT_LOGS,
    PAGES,
    WORKERS,
    R2,
    KV,
}

data class WorkerInspectionState(
    val worker: WorkerScriptItem,
    val isLoading: Boolean = true,
    val isUpdating: Boolean = false,
    val settings: WorkerScriptSettings? = null,
    val feedback: UiText? = null,
    val error: UiText? = null,
)

data class PagesInspectionState(
    val project: PagesProjectItem,
    val isLoading: Boolean = false,
    val isRetrying: Boolean = false,
    val feedback: UiText? = null,
    val deployments: List<PagesDeploymentItem> = emptyList(),
    val error: UiText? = null,
)

data class KvInspectionState(
    val namespace: KvNamespaceItem,
    val isLoading: Boolean = false,
    val keys: List<KvKeyItem> = emptyList(),
    val selectedKey: String? = null,
    val selectedValue: String? = null,
    val isLoadingValue: Boolean = false,
    val error: UiText? = null,
)

data class AccountInsightsUiState(
    val isLoading: Boolean = false,
    val accounts: List<CloudflareAccount> = emptyList(),
    val selectedAccountId: String? = null,
    val selectedTab: AccountInsightsTab = AccountInsightsTab.AUDIT_LOGS,
    val overview: AccountInsightsOverview? = null,
    val selectedAuditLog: AccountAuditLogItem? = null,
    val selectedWorkerInspection: WorkerInspectionState? = null,
    val selectedPagesInspection: PagesInspectionState? = null,
    val selectedKvInspection: KvInspectionState? = null,
    val errorMessage: UiText? = null,
)

@HiltViewModel
class AccountInsightsViewModel @Inject constructor(
    private val accountsRepository: AccountsRepository,
    private val insightsRepository: AccountInsightsRepository,
    private val profileVaultRepository: ProfileVaultRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountInsightsUiState())
    val uiState: StateFlow<AccountInsightsUiState> = _uiState.asStateFlow()

    private var currentProfileId: String? = null
    private var loadJob: Job? = null
    private var workerJob: Job? = null
    private var pagesJob: Job? = null
    private var pagesRetryJob: Job? = null
    private var kvListJob: Job? = null
    private var kvValueJob: Job? = null
    private var workerUpdateJob: Job? = null

    init {
        viewModelScope.launch {
            profileVaultRepository.activeProfileId
                .distinctUntilChanged()
                .collect { profileId ->
                    cancelAllJobs()
                    currentProfileId = profileId
                    _uiState.value = AccountInsightsUiState()
                    if (profileId != null) {
                        loadAccountsAndInsights(expectedProfileId = profileId, forceRefresh = false)
                    }
                }
        }
    }

    private fun cancelAllJobs() {
        loadJob?.cancel()
        loadJob = null
        workerJob?.cancel()
        workerJob = null
        pagesJob?.cancel()
        pagesJob = null
        pagesRetryJob?.cancel()
        pagesRetryJob = null
        kvListJob?.cancel()
        kvListJob = null
        kvValueJob?.cancel()
        kvValueJob = null
        workerUpdateJob?.cancel()
        workerUpdateJob = null
    }

    fun refresh() {
        val expectedProfileId = currentProfileId ?: return
        loadAccountsAndInsights(expectedProfileId = expectedProfileId, forceRefresh = true)
    }

    fun onSelectAccount(accountId: String?) {
        val expectedProfileId = currentProfileId ?: return
        if (accountId == _uiState.value.selectedAccountId) return
        _uiState.update { it.copy(selectedAccountId = accountId, selectedAuditLog = null) }
        loadOverview(expectedProfileId, accountId, forceRefresh = false)
    }

    fun onSelectTab(tab: AccountInsightsTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun openAuditLogDetail(item: AccountAuditLogItem) {
        _uiState.update { it.copy(selectedAuditLog = item) }
    }

    fun closeAuditLogDetail() {
        _uiState.update { it.copy(selectedAuditLog = null) }
    }

    fun openWorkerInspection(worker: WorkerScriptItem) {
        val expectedProfileId = currentProfileId ?: return
        val accountId = worker.accountId.ifBlank { _uiState.value.selectedAccountId.orEmpty() }
        if (accountId.isBlank()) return
        workerJob?.cancel()
        workerUpdateJob?.cancel()
        _uiState.update {
            it.copy(selectedWorkerInspection = WorkerInspectionState(worker = worker, isLoading = true))
        }
        workerJob = viewModelScope.launch {
            val res = insightsRepository.getWorkerSettings(accountId, worker.id)
            if (currentProfileId != expectedProfileId) return@launch
            when (res) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        selectedWorkerInspection = WorkerInspectionState(
                            worker = worker,
                            isLoading = false,
                            settings = res.data,
                        ),
                    )
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(
                        selectedWorkerInspection = WorkerInspectionState(
                            worker = worker,
                            isLoading = false,
                            error = res.error.toUiText(),
                        ),
                    )
                }
            }
        }
    }

    fun closeWorkerInspection() {
        workerJob?.cancel()
        workerJob = null
        workerUpdateJob?.cancel()
        workerUpdateJob = null
        _uiState.update { it.copy(selectedWorkerInspection = null) }
    }

    fun openPagesInspection(project: PagesProjectItem) {
        val expectedProfileId = currentProfileId ?: return
        val accountId = project.accountId.ifBlank { _uiState.value.selectedAccountId.orEmpty() }
        if (accountId.isBlank()) return
        pagesJob?.cancel()
        pagesRetryJob?.cancel()
        _uiState.update {
            it.copy(selectedPagesInspection = PagesInspectionState(project = project, isLoading = true))
        }
        pagesJob = viewModelScope.launch {
            val res = insightsRepository.getPagesDeployments(accountId, project.name)
            if (currentProfileId != expectedProfileId) return@launch
            when (res) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        selectedPagesInspection = PagesInspectionState(
                            project = project,
                            isLoading = false,
                            deployments = res.data,
                        ),
                    )
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(
                        selectedPagesInspection = PagesInspectionState(
                            project = project,
                            isLoading = false,
                            error = res.error.toUiText(),
                        ),
                    )
                }
            }
        }
    }

    fun closePagesInspection() {
        pagesJob?.cancel()
        pagesJob = null
        pagesRetryJob?.cancel()
        pagesRetryJob = null
        _uiState.update { it.copy(selectedPagesInspection = null) }
    }

    fun retryPagesDeployment(deploymentId: String) {
        val expectedProfileId = currentProfileId ?: return
        val current = _uiState.value.selectedPagesInspection ?: return
        val accountId = current.project.accountId.ifBlank { _uiState.value.selectedAccountId.orEmpty() }
        if (accountId.isBlank()) return
        pagesRetryJob?.cancel()
        pagesRetryJob = viewModelScope.launch {
            if (profileVaultRepository.activeProfileId.first() != expectedProfileId ||
                currentProfileId != expectedProfileId
            ) {
                return@launch
            }
            _uiState.update {
                it.copy(selectedPagesInspection = current.copy(isRetrying = true, feedback = null, error = null))
            }
            val res = insightsRepository.retryPagesDeployment(accountId, current.project.name, deploymentId)
            if (currentProfileId != expectedProfileId) return@launch
            when (res) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        selectedPagesInspection = (it.selectedPagesInspection ?: current).copy(
                            isRetrying = false,
                            feedback = UiText.Resource(R.string.edit_action_success),
                        ),
                    )
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(
                        selectedPagesInspection = (it.selectedPagesInspection ?: current).copy(
                            isRetrying = false,
                            error = res.error.toUiText(),
                        ),
                    )
                }
            }
        }
    }

    fun openKvInspection(namespace: KvNamespaceItem) {
        val expectedProfileId = currentProfileId ?: return
        val accountId = namespace.accountId.ifBlank { _uiState.value.selectedAccountId.orEmpty() }
        if (accountId.isBlank()) return
        kvListJob?.cancel()
        kvValueJob?.cancel()
        _uiState.update {
            it.copy(selectedKvInspection = KvInspectionState(namespace = namespace, isLoading = true))
        }
        kvListJob = viewModelScope.launch {
            val res = insightsRepository.listKvKeys(accountId, namespace.id)
            if (currentProfileId != expectedProfileId) return@launch
            when (res) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        selectedKvInspection = KvInspectionState(
                            namespace = namespace,
                            isLoading = false,
                            keys = res.data,
                        ),
                    )
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(
                        selectedKvInspection = KvInspectionState(
                            namespace = namespace,
                            isLoading = false,
                            error = res.error.toUiText(),
                        ),
                    )
                }
            }
        }
    }

    fun inspectKvKeyValue(keyName: String) {
        val expectedProfileId = currentProfileId ?: return
        val current = _uiState.value.selectedKvInspection ?: return
        val namespaceId = current.namespace.id
        val accountId = current.namespace.accountId.ifBlank { _uiState.value.selectedAccountId.orEmpty() }
        if (accountId.isBlank()) return
        kvValueJob?.cancel()
        _uiState.update {
            it.copy(
                selectedKvInspection = current.copy(
                    selectedKey = keyName,
                    selectedValue = null,
                    isLoadingValue = true,
                    error = null,
                ),
            )
        }
        kvValueJob = viewModelScope.launch {
            val res = insightsRepository.getKvValue(accountId, namespaceId, keyName)
            if (currentProfileId != expectedProfileId) return@launch
            _uiState.update { state ->
                val activeKv = state.selectedKvInspection
                if (activeKv == null || activeKv.namespace.id != namespaceId || activeKv.selectedKey != keyName) {
                    state
                } else {
                    when (res) {
                        is AppResult.Success -> state.copy(
                            selectedKvInspection = activeKv.copy(
                                isLoadingValue = false,
                                selectedValue = res.data,
                            ),
                        )
                        is AppResult.Error -> state.copy(
                            selectedKvInspection = activeKv.copy(
                                isLoadingValue = false,
                                error = res.error.toUiText(),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun closeKvInspection() {
        kvListJob?.cancel()
        kvListJob = null
        kvValueJob?.cancel()
        kvValueJob = null
        _uiState.update { it.copy(selectedKvInspection = null) }
    }

    fun updateWorkerSetting(logpush: Boolean? = null, observabilityEnabled: Boolean? = null) {
        val expectedProfileId = currentProfileId ?: return
        val current = _uiState.value.selectedWorkerInspection ?: return
        val accountId = current.worker.accountId.ifBlank { _uiState.value.selectedAccountId.orEmpty() }
        if (accountId.isBlank()) return
        workerUpdateJob?.cancel()
        workerUpdateJob = viewModelScope.launch {
            if (profileVaultRepository.activeProfileId.first() != expectedProfileId ||
                currentProfileId != expectedProfileId
            ) {
                return@launch
            }
            _uiState.update {
                it.copy(selectedWorkerInspection = current.copy(isUpdating = true, feedback = null, error = null))
            }
            val res = insightsRepository.updateWorkerScriptSettings(
                accountId = accountId,
                scriptName = current.worker.id,
                logpush = logpush,
                observabilityEnabled = observabilityEnabled,
            )
            if (currentProfileId != expectedProfileId) return@launch
            when (res) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        selectedWorkerInspection = (it.selectedWorkerInspection ?: current).copy(
                            isUpdating = false,
                            settings = res.data,
                            feedback = UiText.Resource(R.string.edit_action_success),
                        ),
                    )
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(
                        selectedWorkerInspection = (it.selectedWorkerInspection ?: current).copy(
                            isUpdating = false,
                            error = res.error.toUiText(),
                        ),
                    )
                }
            }
        }
    }

    private fun loadAccountsAndInsights(expectedProfileId: String, forceRefresh: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val accRes = accountsRepository.getAccounts(forceRefresh = forceRefresh)
            if (currentProfileId != expectedProfileId) return@launch
            when (accRes) {
                is AppResult.Success -> {
                    val accounts = accRes.data
                    val preservedSelection = _uiState.value.selectedAccountId
                        ?.takeIf { id -> accounts.any { it.id == id } }
                    val targetAccountId = if (accounts.size == 1) accounts.first().id else preservedSelection
                    _uiState.update { it.copy(accounts = accounts, selectedAccountId = targetAccountId) }
                    if (accounts.isNotEmpty()) {
                        fetchOverview(expectedProfileId, targetAccountId, accounts, forceRefresh)
                    } else {
                        _uiState.update { it.copy(isLoading = false) }
                    }
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = accRes.error.toUiText()) }
                }
            }
        }
    }

    private fun loadOverview(expectedProfileId: String, accountId: String?, forceRefresh: Boolean) {
        val accounts = _uiState.value.accounts
        if (accounts.isEmpty()) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            fetchOverview(expectedProfileId, accountId, accounts, forceRefresh)
        }
    }

    private suspend fun fetchOverview(
        expectedProfileId: String,
        selectedAccountId: String?,
        accounts: List<CloudflareAccount>,
        forceRefresh: Boolean,
    ) {
        if (selectedAccountId != null) {
            val res = insightsRepository.getOverview(selectedAccountId, forceRefresh = forceRefresh)
            if (currentProfileId != expectedProfileId) return
            when (res) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isLoading = false, overview = res.data, errorMessage = null) }
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.error.toUiText()) }
                }
            }
            return
        }

        val perAccount = coroutineScope {
            accounts.map { acc ->
                async { insightsRepository.getOverview(acc.id, forceRefresh = forceRefresh) }
            }.awaitAll()
        }
        if (currentProfileId != expectedProfileId) return
        val successes = perAccount.filterIsInstance<AppResult.Success<AccountInsightsOverview>>().map { it.data }
        if (successes.isEmpty()) {
            val firstError = perAccount.filterIsInstance<AppResult.Error>().firstOrNull()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = firstError?.error?.toUiText(),
                )
            }
            return
        }

        val merged = AccountInsightsOverview(
            workers = successes.flatMap { it.workers }.distinctBy { "${it.accountId}:${it.id}" },
            workersPermissionMissing = successes.all { it.workersPermissionMissing },
            pagesProjects = successes.flatMap { it.pagesProjects }.distinctBy { "${it.accountId}:${it.id}" },
            pagesPermissionMissing = successes.all { it.pagesPermissionMissing },
            auditLogs = successes.flatMap { it.auditLogs }
                .distinctBy { it.id }
                .sortedByDescending { it.timestamp },
            auditLogsPermissionMissing = successes.all { it.auditLogsPermissionMissing },
            r2Buckets = successes.flatMap { it.r2Buckets }.distinctBy { it.name },
            r2PermissionMissing = successes.all { it.r2PermissionMissing },
            kvNamespaces = successes.flatMap { it.kvNamespaces }.distinctBy { it.id },
            kvPermissionMissing = successes.all { it.kvPermissionMissing },
            isFromCache = successes.all { it.isFromCache },
            fetchedAtEpochMs = successes.maxOfOrNull { it.fetchedAtEpochMs } ?: System.currentTimeMillis(),
        )
        _uiState.update { it.copy(isLoading = false, overview = merged, errorMessage = null) }
    }
}
