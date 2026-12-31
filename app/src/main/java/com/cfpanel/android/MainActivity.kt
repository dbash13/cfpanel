package com.cfpanel.android

import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.cfpanel.android.core.designsystem.components.LocalPrivacyMaskEnabled
import com.cfpanel.android.core.designsystem.components.maskAccountName
import com.cfpanel.android.core.designsystem.theme.CfPanelTheme
import com.cfpanel.android.core.model.AttackAlertConfig
import com.cfpanel.android.core.model.CustomAlertRule
import com.cfpanel.android.core.model.EditCapabilities
import com.cfpanel.android.core.model.ThemeMode
import com.cfpanel.android.core.security.AlertHistoryStore
import com.cfpanel.android.core.security.BiometricLockManager
import com.cfpanel.android.feature.accounts.AccountInsightsScreen
import com.cfpanel.android.feature.accounts.AlertHistorySheetContent
import com.cfpanel.android.feature.accounts.GlobalSearchCategory
import com.cfpanel.android.feature.accounts.GlobalSearchSheetContent
import com.cfpanel.android.feature.accounts.IncidentSheetContent
import com.cfpanel.android.feature.accounts.QuickToolsViewModel
import com.cfpanel.android.feature.onboarding.BiometricLockScreen
import com.cfpanel.android.feature.onboarding.OnboardingScreen
import com.cfpanel.android.feature.onboarding.ProfilesHomeScreen
import com.cfpanel.android.feature.onboarding.ProfilesSessionUiState
import com.cfpanel.android.feature.onboarding.ProfilesSessionViewModel
import com.cfpanel.android.feature.onboarding.findFragmentActivity
import com.cfpanel.android.feature.security.SecurityScreen
import com.cfpanel.android.feature.security.SecurityTab
import com.cfpanel.android.feature.zerotrust.ZeroTrustScreen
import com.cfpanel.android.feature.zones.ZonesScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.serialization.Serializable

@Serializable
private data class OnboardingRoute(val allowBack: Boolean = false)

@Serializable
private data object MainDashboardRoute

private enum class DashboardTab(
    @StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    ZONES(R.string.tab_zones, Icons.Rounded.Language),
    SECURITY(R.string.tab_security, Icons.Rounded.Shield),
    ZERO_TRUST(R.string.tab_zero_trust, Icons.Rounded.Security),
    ACCOUNT(R.string.tab_account, Icons.Rounded.Dashboard),
    PROFILES(R.string.tab_profiles, Icons.Rounded.Person),
}

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val initialTab = when (intent?.action) {
            "com.cfpanel.android.SHORTCUT_SECURITY",
            com.cfpanel.android.core.security.MonitoringAlertWorker.ACTION_OPEN_SECURITY,
            com.cfpanel.android.core.security.MonitoringAlertWorker.ACTION_OPEN_SECURITY_POSTURE,
            -> DashboardTab.SECURITY
            "com.cfpanel.android.SHORTCUT_ZEROTRUST",
            com.cfpanel.android.core.security.MonitoringAlertWorker.ACTION_OPEN_ZEROTRUST,
            -> DashboardTab.ZERO_TRUST
            com.cfpanel.android.core.security.MonitoringAlertWorker.ACTION_OPEN_PROFILES,
            -> DashboardTab.PROFILES
            else -> DashboardTab.ZONES
        }
        val initialSecurityTab = if (
            intent?.action == com.cfpanel.android.core.security.MonitoringAlertWorker.ACTION_OPEN_SECURITY_POSTURE
        ) {
            SecurityTab.POSTURE
        } else {
            null
        }
        val openIncidentOnStart = intent?.action == com.cfpanel.android.widget.CfPanelQuickTileService.ACTION_OPEN_INCIDENT
        setContent {
            CfPanelApp(
                initialTab = initialTab,
                initialSecurityTab = initialSecurityTab,
                openIncidentOnStart = openIncidentOnStart,
            )
        }
    }
}

@Composable
private fun CfPanelApp(
    initialTab: DashboardTab = DashboardTab.ZONES,
    initialSecurityTab: SecurityTab? = null,
    openIncidentOnStart: Boolean = false,
    sessionViewModel: ProfilesSessionViewModel = hiltViewModel(),
) {
    val sessionState by sessionViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val isDarkTheme = when (sessionState.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    CfPanelTheme(darkTheme = isDarkTheme) {
    val backgroundArgb = MaterialTheme.colorScheme.background.toArgb()
    LaunchedEffect(isDarkTheme, backgroundArgb) {
        val window = context.findFragmentActivity()?.window ?: return@LaunchedEffect
        window.setBackgroundDrawable(ColorDrawable(backgroundArgb))
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !isDarkTheme
        controller.isAppearanceLightNavigationBars = !isDarkTheme
    }
    var isUnlocked by remember { mutableStateOf(false) }
    var lockError by remember { mutableStateOf<String?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                val activity = context.findFragmentActivity()
                if (activity == null || !activity.isChangingConfigurations) {
                    isUnlocked = false
                    lockError = null
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(sessionState.biometricLockEnabled) {
        val window = context.findFragmentActivity()?.window ?: return@LaunchedEffect
        if (sessionState.biometricLockEnabled) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    if (!sessionState.isLoaded) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return@CfPanelTheme
    }

    val requiresLock = sessionState.biometricLockEnabled &&
        sessionState.profiles.isNotEmpty() &&
        !isUnlocked

    if (requiresLock) {
        val promptTitle = stringResource(R.string.biometric_prompt_title)
        val promptSubtitle = stringResource(R.string.biometric_prompt_subtitle)
        val biometricUnavailableMsg = stringResource(R.string.biometric_unavailable_error)
        val triggerPrompt = {
            val activity = context.findFragmentActivity()
            if (activity != null && BiometricLockManager.isAvailable(activity)) {
                BiometricLockManager.authenticate(
                    activity = activity,
                    title = promptTitle,
                    subtitle = promptSubtitle,
                    onSuccess = {
                        lockError = null
                        isUnlocked = true
                    },
                    onError = { message ->
                        lockError = message
                    },
                )
            } else {
                isUnlocked = false
                lockError = biometricUnavailableMsg
            }
        }

        LaunchedEffect(lifecycleOwner, requiresLock) {
            if (requiresLock) {
                lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    triggerPrompt()
                }
            }
        }

        BiometricLockScreen(
            errorMessage = lockError,
            onUnlockClick = triggerPrompt,
        )
        return@CfPanelTheme
    }

    val navController = rememberNavController()
    val startDestination: Any = remember {
        if (sessionState.profiles.isEmpty()) {
            OnboardingRoute(allowBack = false)
        } else {
            MainDashboardRoute
        }
    }
    var hadProfiles by rememberSaveable { mutableStateOf(sessionState.profiles.isNotEmpty()) }

    LaunchedEffect(sessionState.profiles.isEmpty()) {
        if (sessionState.profiles.isNotEmpty()) {
            hadProfiles = true
        } else if (hadProfiles) {
            hadProfiles = false
            navController.navigate(OnboardingRoute(allowBack = false)) {
                popUpTo(0) { inclusive = true }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = startDestination,
    ) {
        composable<OnboardingRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<OnboardingRoute>()
            OnboardingScreen(
                allowBack = route.allowBack,
                onNavigateBack = { navController.popBackStack() },
                onProfileSaved = {
                    isUnlocked = true
                    navController.navigate(MainDashboardRoute) {
                        popUpTo(0) { inclusive = true }
                    }
                },
            )
        }

        composable<MainDashboardRoute> {
            MainDashboardShell(
                initialTab = initialTab,
                initialSecurityTab = initialSecurityTab,
                openIncidentOnStart = openIncidentOnStart,
                sessionState = sessionState,
                onSelectProfile = sessionViewModel::selectProfile,
                onDeleteProfile = sessionViewModel::deleteProfile,
                onToggleBiometricLock = sessionViewModel::setBiometricLockEnabled,
                onToggleBackgroundAlerts = sessionViewModel::setBackgroundAlertsEnabled,
                onToggleAttackAlerts = sessionViewModel::setAttackAlertsEnabled,
                onSelectAttackThreshold = sessionViewModel::setAttackAlertThreshold,
                onUpdateAttackAlertConfig = sessionViewModel::updateAttackAlertConfig,
                onToggleEditMode = sessionViewModel::setEditModeEnabled,
                onUpdateEditCapabilities = sessionViewModel::updateEditCapabilities,
                onSelectThemeMode = sessionViewModel::setThemeMode,
                onUpsertCustomAlertRule = sessionViewModel::upsertCustomAlertRule,
                onToggleCustomAlertRule = sessionViewModel::toggleCustomAlertRule,
                onDeleteCustomAlertRule = sessionViewModel::deleteCustomAlertRule,
                onApplyBackupPayload = sessionViewModel::applyNonSensitiveBackup,
                onOpenTokenDetails = sessionViewModel::openTokenDetails,
                onCloseTokenDetails = sessionViewModel::closeTokenDetails,
                onReverifyToken = sessionViewModel::reverifyProfileToken,
                onDismissStatusBanner = sessionViewModel::dismissStatusBanner,
                onAddProfileClick = {
                    navController.navigate(OnboardingRoute(allowBack = true))
                },
            )
        }
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainDashboardShell(
    initialTab: DashboardTab,
    initialSecurityTab: SecurityTab? = null,
    openIncidentOnStart: Boolean = false,
    sessionState: ProfilesSessionUiState,
    onSelectProfile: (String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onToggleBiometricLock: (Boolean) -> Unit,
    onToggleBackgroundAlerts: (Boolean) -> Unit,
    onToggleAttackAlerts: (Boolean) -> Unit,
    onSelectAttackThreshold: (Int) -> Unit,
    onUpdateAttackAlertConfig: ((AttackAlertConfig) -> AttackAlertConfig) -> Unit,
    onToggleEditMode: (Boolean) -> Unit,
    onUpdateEditCapabilities: ((EditCapabilities) -> EditCapabilities) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onUpsertCustomAlertRule: (CustomAlertRule) -> Unit,
    onToggleCustomAlertRule: (String, Boolean) -> Unit,
    onDeleteCustomAlertRule: (String) -> Unit,
    onApplyBackupPayload: (com.cfpanel.android.core.security.NonSensitivePrefsBackupPayload) -> Unit,
    onOpenTokenDetails: (String) -> Unit,
    onCloseTokenDetails: () -> Unit,
    onReverifyToken: (String) -> Unit,
    onDismissStatusBanner: () -> Unit,
    onAddProfileClick: () -> Unit,
    quickToolsViewModel: QuickToolsViewModel = hiltViewModel(),
) {
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    var privacyMaskEnabled by rememberSaveable { mutableStateOf(false) }
    var requestedSecurityTab by remember { mutableStateOf<SecurityTab?>(initialSecurityTab) }
    var showGlobalSearch by remember { mutableStateOf(false) }
    var showAlertCenter by remember { mutableStateOf(false) }
    val appContext = LocalContext.current
    val activeProfileId = sessionState.activeProfile?.id
    var alertEntries by remember(activeProfileId) {
        mutableStateOf(AlertHistoryStore.loadForProfile(appContext, activeProfileId))
    }
    var lastProfileId by remember { mutableStateOf(activeProfileId) }
    var showIncidentSheet by remember { mutableStateOf(openIncidentOnStart) }
    LaunchedEffect(activeProfileId) {
        alertEntries = AlertHistoryStore.loadForProfile(appContext, activeProfileId)
        if (lastProfileId != activeProfileId) {
            lastProfileId = activeProfileId
            showAlertCenter = false
            showGlobalSearch = false
            showIncidentSheet = false
        }
    }
    LaunchedEffect(openIncidentOnStart) {
        if (openIncidentOnStart) {
            quickToolsViewModel.loadIncidentSnapshot()
        }
    }
    val incidentState by quickToolsViewModel.incidentState.collectAsStateWithLifecycle()
    val searchState by quickToolsViewModel.searchState.collectAsStateWithLifecycle()

    CompositionLocalProvider(LocalPrivacyMaskEnabled provides privacyMaskEnabled) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(selectedTab.labelRes))
                        sessionState.activeProfile?.let { active ->
                            Text(
                                text = maskAccountName(active.name, LocalPrivacyMaskEnabled.current),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    val privacyStateDesc = stringResource(
                        if (privacyMaskEnabled) R.string.status_enabled else R.string.status_disabled,
                    )
                    IconButton(
                        onClick = { privacyMaskEnabled = !privacyMaskEnabled },
                        modifier = Modifier.semantics { stateDescription = privacyStateDesc },
                    ) {
                        Icon(
                            imageVector = if (privacyMaskEnabled) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = stringResource(R.string.privacy_mask_toggle_cd),
                            tint = if (privacyMaskEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = {
                            quickToolsViewModel.openGlobalSearch()
                            showGlobalSearch = true
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = stringResource(R.string.global_search_title),
                        )
                    }
                    IconButton(
                        onClick = {
                            alertEntries = AlertHistoryStore.loadForProfile(appContext, activeProfileId)
                            showAlertCenter = true
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = stringResource(R.string.alert_center_title),
                        )
                    }
                    IconButton(
                        onClick = {
                            quickToolsViewModel.loadIncidentSnapshot()
                            showIncidentSheet = true
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = stringResource(R.string.incident_sheet_title),
                        )
                    }
                    if (selectedTab == DashboardTab.PROFILES) {
                        IconButton(onClick = onAddProfileClick) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.profiles_add_cd),
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                DashboardTab.entries.forEach { tab ->
                    val label = stringResource(tab.labelRes)
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = { Icon(imageVector = tab.icon, contentDescription = label) },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        val cfStatus = sessionState.cloudflareStatus
        val showStatusBanner = cfStatus != null && cfStatus.hasActiveAlert && !sessionState.statusBannerDismissed
        Column(modifier = Modifier.padding(innerPadding)) {
            if (showStatusBanner && cfStatus != null) {
                val bannerDetail = cfStatus.activeIncidents.firstOrNull()
                    ?: cfStatus.description
                androidx.compose.material3.Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    androidx.compose.foundation.layout.Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.cf_status_banner_title),
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Text(
                                text = bannerDetail,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                            )
                        }
                        androidx.compose.material3.TextButton(onClick = onDismissStatusBanner) {
                            Text(stringResource(R.string.action_dismiss))
                        }
                    }
                }
            }
            val contentModifier = Modifier.weight(1f)
        when (selectedTab) {
            DashboardTab.ZONES -> ZonesScreen(
                editCapabilities = sessionState.editCapabilities,
                activeProfile = sessionState.activeProfile,
                onOpenSecurityPosture = {
                    requestedSecurityTab = SecurityTab.POSTURE
                    selectedTab = DashboardTab.SECURITY
                },
                modifier = contentModifier,
            )
            DashboardTab.SECURITY -> SecurityScreen(
                editCapabilities = sessionState.editCapabilities,
                requestedTab = requestedSecurityTab,
                onConsumeRequestedTab = { requestedSecurityTab = null },
                modifier = contentModifier,
            )
            DashboardTab.ZERO_TRUST -> ZeroTrustScreen(modifier = contentModifier)
            DashboardTab.ACCOUNT -> AccountInsightsScreen(
                canEditWorkers = sessionState.editCapabilities.canEditWorkers,
                modifier = contentModifier,
            )
            DashboardTab.PROFILES -> ProfilesHomeScreen(
                uiState = sessionState,
                onSelectProfile = onSelectProfile,
                onDeleteProfile = onDeleteProfile,
                onToggleBiometricLock = onToggleBiometricLock,
                onToggleBackgroundAlerts = onToggleBackgroundAlerts,
                onToggleAttackAlerts = onToggleAttackAlerts,
                onSelectAttackThreshold = onSelectAttackThreshold,
                onUpdateAttackAlertConfig = onUpdateAttackAlertConfig,
                onToggleEditMode = onToggleEditMode,
                onUpdateEditCapabilities = onUpdateEditCapabilities,
                onSelectThemeMode = onSelectThemeMode,
                onUpsertCustomAlertRule = onUpsertCustomAlertRule,
                onToggleCustomAlertRule = onToggleCustomAlertRule,
                onDeleteCustomAlertRule = onDeleteCustomAlertRule,
                onApplyBackupPayload = onApplyBackupPayload,
                onAddProfileClick = onAddProfileClick,
                onOpenTokenDetails = onOpenTokenDetails,
                onCloseTokenDetails = onCloseTokenDetails,
                onReverifyToken = onReverifyToken,
                modifier = contentModifier,
            )
        }
        }
    }

    if (showGlobalSearch) {
        ModalBottomSheet(onDismissRequest = { showGlobalSearch = false }) {
            GlobalSearchSheetContent(
                state = searchState,
                onQueryChange = quickToolsViewModel::onSearchQueryChange,
                onSelectResult = { item ->
                    showGlobalSearch = false
                    selectedTab = when (item.category) {
                        GlobalSearchCategory.ZONE -> DashboardTab.ZONES
                        GlobalSearchCategory.ATTACK_IP -> DashboardTab.SECURITY
                        GlobalSearchCategory.TUNNEL,
                        GlobalSearchCategory.ACCESS_APP,
                        GlobalSearchCategory.USER,
                        GlobalSearchCategory.DEVICE,
                        -> DashboardTab.ZERO_TRUST
                    }
                },
            )
        }
    }

    if (showAlertCenter) {
        ModalBottomSheet(onDismissRequest = { showAlertCenter = false }) {
            AlertHistorySheetContent(
                entries = alertEntries,
                onSelectCategory = { cat ->
                    showAlertCenter = false
                    when (cat) {
                        "TUNNEL" -> selectedTab = DashboardTab.ZERO_TRUST
                        "TOKEN" -> selectedTab = DashboardTab.PROFILES
                        "SSL" -> {
                            requestedSecurityTab = SecurityTab.POSTURE
                            selectedTab = DashboardTab.SECURITY
                        }
                        else -> {
                            requestedSecurityTab = SecurityTab.EVENTS
                            selectedTab = DashboardTab.SECURITY
                        }
                    }
                },
                onClearAll = {
                    AlertHistoryStore.clearForProfile(appContext, activeProfileId)
                    alertEntries = emptyList()
                },
            )
        }
    }

    if (showIncidentSheet) {
        ModalBottomSheet(onDismissRequest = { showIncidentSheet = false }) {
            IncidentSheetContent(
                state = incidentState,
                editModeEnabled = sessionState.editCapabilities.canEditZoneSecurityAndCache,
                onEnableUnderAttack = quickToolsViewModel::enableUnderAttackOnZone,
                onPurgeCache = quickToolsViewModel::purgeCacheOnZone,
                onBulkUnderAttack = quickToolsViewModel::enableUnderAttackOnAllPinned,
                onBulkPurgeCache = quickToolsViewModel::purgeCacheOnAllPinned,
                onBulkBlockIp = quickToolsViewModel::blockIpOnAllPinned,
            )
        }
    }
    }
}
