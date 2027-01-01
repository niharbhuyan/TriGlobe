package com.example

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.ai.GeminiIntelligenceRepository
import com.example.data.cloud.CloudSyncRepository
import com.example.data.local.CountryCatalog
import com.example.data.local.MeridianDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.remote.CoilCacheProvider
import com.example.firebase.attemptAutoSignIn
import com.example.firebase.authStateFlow
import com.example.firebase.configureAppCheck
import com.example.firebase.onGoogleSignInClicked
import com.example.firebase.signOutUser
import com.example.ads.AdMobConfig
import com.example.ads.AdMobManager
import com.example.sync.AlertNotificationManager
import com.example.sync.AutoSyncWorker
import androidx.compose.ui.unit.dp
import com.example.ui.components.AdMobAdaptiveBannerSlot
import com.example.ui.components.TriGlobeLogoBadge
import com.example.ui.components.TriGlobeScreenWatermark
import com.example.ui.components.TriGlobeSyncTopAppBar
import com.example.ui.screens.AiStudioScreen
import com.example.ui.screens.ControlPanelScreen
import com.example.ui.screens.ExploreClocksScreen
import com.example.ui.screens.PulseDashboardScreen
import com.example.ui.screens.SavedOfflineScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MeridianPulseTheme
import com.example.ui.viewmodel.AiStudioViewModel
import com.example.ui.viewmodel.ControlViewModel
import com.example.ui.viewmodel.DashboardViewModel
import com.example.data.ai.ImageResolutionOption
import com.example.util.LocalUhdDisplayProfile
import com.example.util.LocalizedStrings
import com.example.util.UhdDisplayResolver
import androidx.lifecycle.lifecycleScope
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val ROUTE_PULSE = "pulse"
private const val ROUTE_EXPLORE = "explore"
private const val ROUTE_SAVED = "saved"
private const val ROUTE_AI_LAB = "ai_lab"
private const val ROUTE_CONTROL = "control"
private const val ROUTE_SETTINGS = "settings"

private data class NavDestinationItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

class MainActivity : FragmentActivity() {

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            window.colorMode = ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT
        }

        // STEP 1: Mandatory Firebase App Check configuration with launch intent BEFORE UI or Firebase calls
        configureAppCheck(this, intent)

        // STEP 2: Initialize offline-first 4K image cache, low-bandwidth HTTP disk cache, notification channels, AdMob SDK & WorkManager sync
        CoilCacheProvider.initialize(this)
        com.example.data.remote.LowBandwidthHttpClient.initialize(this)
        AlertNotificationManager.ensureChannels(this)
        AdMobManager.initializeAsync(this)
        lifecycleScope.launch {
            val initialPrefs = PreferencesRepository(applicationContext).settingsFlow.first()
            CoilCacheProvider.initialize(
                context = applicationContext,
                uhd4kEnabled = initialPrefs.uhd4kEnabled,
                dataSaverMode = initialPrefs.dataSaverMode
            )
            AutoSyncWorker.schedule(
                context = applicationContext,
                intervalMinutes = initialPrefs.autoSyncIntervalMinutes,
                enabled = initialPrefs.autoSyncEnabled,
                batteryNotLow = initialPrefs.dataSaverMode,
                replaceExisting = false
            )
            if (initialPrefs.autoSyncEnabled) {
                com.example.sync.AutomatedDataSyncService.startMonitoring(applicationContext)
            }
            com.example.sync.FeatureAutoUpdateOrchestrator.updateNextPlannedCycle(
                intervalMinutes = initialPrefs.autoSyncIntervalMinutes,
                enabled = initialPrefs.autoSyncEnabled
            )
            com.example.sync.AlertFatigueGovernor.refreshSnapshot(applicationContext, initialPrefs)
            com.example.sync.TriGlobeMessagingService.syncTopicSubscriptions(applicationContext, initialPrefs)
        }

        enableEdgeToEdge()

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            MeridianAppRoot(widthSizeClass = windowSizeClass.widthSizeClass)
        }
    }
}

@Composable
private fun MeridianAppRoot(widthSizeClass: WindowWidthSizeClass) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val prefsRepo = remember(context) { PreferencesRepository(context.applicationContext) }
    val localSettings by prefsRepo.settingsFlow.collectAsStateWithLifecycle(
        initialValue = com.example.data.local.UserSettingsState()
    )

    val auth = remember { runCatching { Firebase.auth }.getOrNull() }
    val authFlow = remember(auth) { auth?.authStateFlow() ?: kotlinx.coroutines.flow.flowOf(null) }
    val currentUser by authFlow.collectAsStateWithLifecycle(initialValue = auth?.currentUser)

    // Silently restore existing Google session on startup without blocking offline/live access
    LaunchedEffect(auth) {
        if (auth != null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val (physicalWidthPx, physicalHeightPx, densityDpi) = remember(context) {
        UhdDisplayResolver.detectPhysicalResolution(context)
    }
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val uhdProfile = remember(
        physicalWidthPx,
        physicalHeightPx,
        densityDpi,
        screenWidthDp,
        widthSizeClass,
        localSettings.uhd4kEnabled,
        localSettings.adaptive4kGridEnabled,
        localSettings.aiImageResolution
    ) {
        UhdDisplayResolver.buildProfile(
            physicalWidthPx = physicalWidthPx,
            physicalHeightPx = physicalHeightPx,
            densityDpi = densityDpi,
            screenWidthDp = screenWidthDp,
            isExpandedScreen = widthSizeClass == WindowWidthSizeClass.Expanded,
            uhd4kEnabled = localSettings.uhd4kEnabled,
            adaptive4kGridEnabled = localSettings.adaptive4kGridEnabled,
            aiResolutionCode = localSettings.aiImageResolution
        )
    }

    LaunchedEffect(localSettings.uhd4kEnabled, localSettings.dataSaverMode) {
        CoilCacheProvider.initialize(
            context = context.applicationContext,
            uhd4kEnabled = localSettings.uhd4kEnabled,
            dataSaverMode = localSettings.dataSaverMode
        )
    }

    CompositionLocalProvider(LocalUhdDisplayProfile provides uhdProfile) {
        MeridianPulseTheme(themeMode = localSettings.themeMode) {
            val activeUid = currentUser?.uid.orEmpty()
            key(activeUid) {
                MeridianMainShell(
                    currentUser = currentUser,
                    currentUserId = activeUid,
                    prefsRepo = prefsRepo,
                    credentialManager = credentialManager,
                    widthSizeClass = widthSizeClass
                )
            }
        }
    }
}

@Composable
private fun MeridianMainShell(
    currentUser: FirebaseUser?,
    currentUserId: String,
    prefsRepo: PreferencesRepository,
    credentialManager: CredentialManager,
    widthSizeClass: WindowWidthSizeClass
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isSigningIn by remember { mutableStateOf(false) }
    var authErrorMessage by remember { mutableStateOf<String?>(null) }

    val dao = remember(context) { MeridianDatabase.getInstance(context.applicationContext).meridianDao() }
    val cloudSync = remember(context) { CloudSyncRepository(context.applicationContext) }
    val geminiRepo = remember { GeminiIntelligenceRepository() }

    val dashboardVm: DashboardViewModel = viewModel(
        key = "dash_${currentUserId.ifBlank { "guest" }}",
        factory = DashboardViewModel.provideFactory(
            appContext = context.applicationContext,
            dao = dao,
            cloudSync = cloudSync,
            geminiRepo = geminiRepo,
            currentUserId = currentUserId,
            prefsRepo = prefsRepo
        )
    )
    val aiStudioVm: AiStudioViewModel = viewModel(
        key = "ai_${currentUserId.ifBlank { "guest" }}",
        factory = AiStudioViewModel.provideFactory(geminiRepo, cloudSync)
    )
    val controlVm: ControlViewModel = viewModel(
        key = "ctrl_${currentUserId.ifBlank { "guest" }}",
        factory = ControlViewModel.provideFactory(
            appContext = context.applicationContext,
            prefsRepo = prefsRepo,
            cloudSync = cloudSync,
            currentUserId = currentUserId
        )
    )
    val secureAuthVm: com.example.ui.viewmodel.SecureAuthViewModel = viewModel(
        key = "secure_auth_${currentUserId.ifBlank { "guest" }}",
        factory = com.example.ui.viewmodel.SecureAuthViewModel.provideFactory(context.applicationContext)
    )
    val secureAuthState by secureAuthVm.uiState.collectAsStateWithLifecycle()

    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        secureAuthVm.refreshOnResume()
    }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) {
        secureAuthVm.onAppBackgrounded()
    }

    val triggerGoogleSignIn: () -> Unit = {
        if (!isSigningIn) {
            authErrorMessage = null
            isSigningIn = true
            onGoogleSignInClicked(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {
                    isSigningIn = false
                    authErrorMessage = null
                },
                onAuthError = { msg ->
                    isSigningIn = false
                    authErrorMessage = msg
                    controlVm.showStatus(msg)
                },
                scope = scope,
                onAuthCancelled = {
                    isSigningIn = false
                }
            )
        }
    }

    val isSettingsLoaded by controlVm.isSettingsLoaded.collectAsStateWithLifecycle()
    val settings by controlVm.settings.collectAsStateWithLifecycle()
    val backgroundSyncState by controlVm.backgroundSyncStateLabel.collectAsStateWithLifecycle()

    val isVaultHydrated = isSettingsLoaded && secureAuthState.lastAutoRefreshedMillis > 0L

    val isSecurityLocked = remember(
        isVaultHydrated,
        currentUser,
        settings.biometricLockEnabled,
        secureAuthState.biometricSessionVerified,
        secureAuthState.mfaStepUpVerified,
        secureAuthState.mfaProtectProfileAndSync,
        secureAuthState.enrolledFactors
    ) {
        if (!isVaultHydrated) {
            true
        } else {
            val bioGateLocked = settings.biometricLockEnabled &&
                !(secureAuthState.biometricSessionVerified || secureAuthState.mfaStepUpVerified)
            val mfaGateLocked = currentUser != null &&
                secureAuthState.mfaProtectProfileAndSync &&
                !secureAuthState.isProfileAndSyncAuthorized(settings.biometricLockEnabled)
            bioGateLocked || mfaGateLocked
        }
    }

    LaunchedEffect(
        isSecurityLocked,
        secureAuthState.biometricSessionVerified,
        secureAuthState.mfaStepUpVerified
    ) {
        controlVm.markBiometricUnlocked(secureAuthState.biometricSessionVerified)
        controlVm.markTotpStepUpVerified(secureAuthState.mfaStepUpVerified)
        controlVm.setCloudSyncLocked(isSecurityLocked)
        dashboardVm.setCloudSyncLocked(isSecurityLocked)
    }

    val runAutoDetection: (com.example.data.local.UserSettingsState) -> Unit = { targetSettings ->
        dashboardVm.autoDetectCountryAndState(
            settings = targetSettings,
            onDetectedFull = { detectedCountry, detectedState, detectedDistrict ->
                controlVm.updateSetting {
                    it.copy(
                        preferredCountry = detectedCountry,
                        preferredState = detectedState,
                        preferredDistrict = detectedDistrict
                    )
                }
            }
        )
    }

    val locationPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) {
        runAutoDetection(settings)
    }

    val triggerAutoDetectLocation: () -> Unit = {
        if (com.example.util.LocationAutoDetector.hasLocationPermission(context)) {
            runAutoDetection(settings)
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    LaunchedEffect(prefsRepo) {
        val initialSettings = prefsRepo.settingsFlow.first()
        if (initialSettings.autoDetectLocation) {
            runAutoDetection(initialSettings)
        }
    }
    val isAdmin by controlVm.isAdmin.collectAsStateWithLifecycle()
    val rbacRole by controlVm.rbacRole.collectAsStateWithLifecycle()
    val adminRecords by controlVm.adminRecords.collectAsStateWithLifecycle()
    val adminMonitoredUsers by controlVm.adminMonitoredUsers.collectAsStateWithLifecycle()
    val biometricUnlocked by controlVm.biometricUnlocked.collectAsStateWithLifecycle()
    val totpStepUpVerified by controlVm.totpStepUpVerified.collectAsStateWithLifecycle()
    val statusBanner by controlVm.statusBanner.collectAsStateWithLifecycle()
    val isClearingCache by controlVm.isClearingCache.collectAsStateWithLifecycle()
    val lastCacheClearMessage by controlVm.lastCacheClearMessage.collectAsStateWithLifecycle()
    val analyticsSummary by controlVm.analyticsSummary.collectAsStateWithLifecycle()

    val filterState by dashboardVm.filterState.collectAsStateWithLifecycle()
    val isOnline by dashboardVm.isOnline.collectAsStateWithLifecycle()
    val nowMillis by dashboardVm.currentTimeMillis.collectAsStateWithLifecycle()
    val weather by dashboardVm.currentWeather.collectAsStateWithLifecycle()
    val allWeather by dashboardVm.allCachedWeather.collectAsStateWithLifecycle()
    val pinnedClocks by dashboardVm.pinnedClocks.collectAsStateWithLifecycle()
    val recentIngestionLogs by dashboardVm.recentIngestionLogs.collectAsStateWithLifecycle()
    val articles by dashboardVm.filteredArticles.collectAsStateWithLifecycle()
    val bookmarks by dashboardVm.bookmarkedArticles.collectAsStateWithLifecycle()
    val weatherBookmarks by dashboardVm.bookmarkedWeatherReports.collectAsStateWithLifecycle()
    val bookmarkedWeatherKeys = remember(weatherBookmarks) { weatherBookmarks.map { it.reportKey }.toSet() }
    val decisionEvaluations by dashboardVm.decisionEvaluations.collectAsStateWithLifecycle()
    val latestDailyDigest by dashboardVm.latestDailyDigest.collectAsStateWithLifecycle()
    val sqlDatabaseStats by dashboardVm.sqlDatabaseStats.collectAsStateWithLifecycle()
    val dailyBriefingState by dashboardVm.dailyBriefingState.collectAsStateWithLifecycle()
    val audioBriefingState by dashboardVm.audioBriefingState.collectAsStateWithLifecycle()
    val weatherInsightState by dashboardVm.weatherInsightState.collectAsStateWithLifecycle()
    val articleAiState by dashboardVm.articleAiState.collectAsStateWithLifecycle()
    val inlineArticleSummaries by dashboardVm.inlineArticleSummaries.collectAsStateWithLifecycle()
    val articlePollStates by dashboardVm.articlePollStates.collectAsStateWithLifecycle()
    val syncSnapshot by dashboardVm.syncSnapshot.collectAsStateWithLifecycle()
    val offlineCacheDiagnostics by dashboardVm.offlineCacheDiagnostics.collectAsStateWithLifecycle()
    val mapsInsightState by dashboardVm.mapsInsightState.collectAsStateWithLifecycle()
    val perspectiveState by dashboardVm.perspectiveState.collectAsStateWithLifecycle()

    val chatMessages by aiStudioVm.chatMessages.collectAsStateWithLifecycle()
    val chatMode by aiStudioVm.chatMode.collectAsStateWithLifecycle()
    val chatBusy by aiStudioVm.chatBusy.collectAsStateWithLifecycle()
    val chatError by aiStudioVm.chatError.collectAsStateWithLifecycle()
    val audioState by aiStudioVm.audioTranscriptionState.collectAsStateWithLifecycle()
    val videoState by aiStudioVm.videoAnalysisState.collectAsStateWithLifecycle()
    val selectedAspectRatio by aiStudioVm.selectedAspectRatio.collectAsStateWithLifecycle()
    val selectedResolution by aiStudioVm.selectedResolution.collectAsStateWithLifecycle()
    val imageGenState by aiStudioVm.imageGenState.collectAsStateWithLifecycle()
    val interpreterState by aiStudioVm.interpreterState.collectAsStateWithLifecycle()
    val photoScanState by aiStudioVm.photoScanState.collectAsStateWithLifecycle()
    val itineraryGenState by aiStudioVm.itineraryGenState.collectAsStateWithLifecycle()

    LaunchedEffect(settings.aiImageResolution) {
        aiStudioVm.selectResolution(ImageResolutionOption.fromCode(settings.aiImageResolution))
    }

    val copy = remember(settings.languageCode) { LocalizedStrings.copyFor(settings.languageCode) }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_PULSE

    val destinations = remember(copy) {
        listOf(
            NavDestinationItem(ROUTE_PULSE, copy.navPulse, Icons.Filled.Public, Icons.Outlined.Public),
            NavDestinationItem(ROUTE_EXPLORE, copy.navExplore, Icons.Filled.Schedule, Icons.Outlined.Schedule),
            NavDestinationItem(ROUTE_SAVED, copy.navSaved, Icons.Filled.Bookmarks, Icons.Outlined.Bookmarks),
            NavDestinationItem(ROUTE_AI_LAB, copy.navAiLab, Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
            NavDestinationItem(ROUTE_CONTROL, copy.navControl, Icons.Filled.Tune, Icons.Outlined.Tune)
        )
    }

    val haptics = LocalHapticFeedback.current
    val navigateTo: (String) -> Unit = { route ->
        if (route != currentRoute) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val useNavigationRail = widthSizeClass != WindowWidthSizeClass.Compact
    val isExpandedScreen = widthSizeClass == WindowWidthSizeClass.Expanded

    val unreadBookmarkCount = remember(bookmarks, weatherBookmarks) {
        bookmarks.count { !it.isReadOffline } + weatherBookmarks.count { !it.isReadOffline }
    }
    val hostActivity = context as? Activity
    val activeBannerUnitId = remember(currentRoute) { AdMobConfig.bannerForRoute(currentRoute) }

    val currentSectionSubtitle = remember(currentRoute, copy) {
        when (currentRoute) {
            ROUTE_EXPLORE -> copy.worldClocksTitle
            ROUTE_SAVED -> copy.offlineSavedTitle
            ROUTE_AI_LAB -> copy.navAiLab
            ROUTE_CONTROL -> copy.navControl
            ROUTE_SETTINGS -> "App Settings"
            else -> "Time • Sky • Story"
        }
    }

    val openSettingsScreen: () -> Unit = {
        if (currentRoute != ROUTE_SETTINGS) {
            navController.navigate(ROUTE_SETTINGS) {
                launchSingleTop = true
            }
        }
    }

    val updateProtectedSetting: ((com.example.data.local.UserSettingsState) -> com.example.data.local.UserSettingsState) -> Unit = { transform ->
        val proposed = transform(settings)
        val turningOffBiometricLock = settings.biometricLockEnabled && !proposed.biometricLockEnabled
        val protectionActive = settings.biometricLockEnabled ||
            (currentUser != null && secureAuthState.mfaProtectProfileAndSync)
        val authorized = if (currentUser != null) {
            secureAuthState.isProfileAndSyncAuthorized(settings.biometricLockEnabled)
        } else {
            !settings.biometricLockEnabled ||
                secureAuthState.biometricSessionVerified ||
                secureAuthState.mfaStepUpVerified
        }
        val requiresStepUp = turningOffBiometricLock || (protectionActive && !authorized)
        if (requiresStepUp) {
            secureAuthVm.runProtectedProfileOrSyncAction(
                actionLabel = if (turningOffBiometricLock) {
                    "Disable Biometric Security Lock"
                } else {
                    "Update Protected Profile Preferences"
                },
                biometricLockEnabled = settings.biometricLockEnabled
            ) {
                controlVm.updateSetting(transform)
            }
        } else {
            controlVm.updateSetting(transform)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                TriGlobeSyncTopAppBar(
                    sectionSubtitle = currentSectionSubtitle,
                    isOnline = isOnline,
                    isRefreshing = filterState.isRefreshing,
                    syncSnapshot = syncSnapshot,
                    persistedLastSyncMillis = settings.lastSyncMillis,
                    nowMillis = nowMillis,
                    currentUser = currentUser,
                    isSigningIn = isSigningIn,
                    onRefreshClick = {
                        dashboardVm.refreshCurrentCountry(settings, forceRefresh = true)
                        controlVm.triggerBackgroundSyncNow()
                    },
                    onGoogleSignIn = triggerGoogleSignIn,
                    onOpenAccountSettings = { navigateTo(ROUTE_CONTROL) },
                    onOpenSettings = openSettingsScreen
                )
                if (currentRoute == ROUTE_PULSE || currentRoute == ROUTE_EXPLORE || currentRoute == ROUTE_SAVED) {
                    com.example.ui.components.MinimalistCountryNavStrip(
                        selectedCountryCode = filterState.selectedCountryCode,
                        pinnedClocks = pinnedClocks,
                        allWeather = allWeather,
                        tempUnit = settings.temperatureUnit,
                        nowMillis = nowMillis,
                        alertsEnabled = settings.severeWeatherAlerts || settings.breakingNewsAlerts || settings.urgentUpdatesAlerts,
                        maxAlertsPerDay = settings.maxAlertsPerDay,
                        onSelectCountry = { code ->
                            dashboardVm.selectCountry(code, settings)
                            controlVm.updateSetting { it.copy(preferredCountry = code, preferredState = "", preferredDistrict = "") }
                        },
                        onOpenAllCountries = { navigateTo(ROUTE_EXPLORE) },
                        onOpenAlertPreferences = openSettingsScreen
                    )
                }
            }
        },
        bottomBar = {
            if (!useNavigationRail) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AdMobAdaptiveBannerSlot(
                        adUnitId = activeBannerUnitId,
                        isOnline = isOnline,
                        dataSaverMode = settings.dataSaverMode
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 2.dp,
                        modifier = Modifier.testTag("bottom_navigation_bar")
                    ) {
                        destinations.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(item.route) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                icon = {
                                    if (item.route == ROUTE_SAVED && unreadBookmarkCount > 0) {
                                        BadgedBox(
                                            badge = {
                                                Badge {
                                                    Text(if (unreadBookmarkCount > 99) "99+" else unreadBookmarkCount.toString())
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.label
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    }
                                },
                                label = { Text(item.label, maxLines = 1) },
                                modifier = Modifier.testTag("nav_item_${item.route}")
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (useNavigationRail) {
                NavigationRail(
                    header = {
                        TriGlobeLogoBadge(
                            size = 42.dp,
                            cornerRadius = 12.dp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    },
                    modifier = Modifier.testTag("side_navigation_rail")
                ) {
                    destinations.forEach { item ->
                        val selected = currentRoute == item.route
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateTo(item.route) },
                            icon = {
                                if (item.route == ROUTE_SAVED && unreadBookmarkCount > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge {
                                                Text(if (unreadBookmarkCount > 99) "99+" else unreadBookmarkCount.toString())
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                }
                            },
                            label = { Text(item.label) },
                            modifier = Modifier.testTag("rail_item_${item.route}")
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    TriGlobeScreenWatermark()
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_PULSE,
                        enterTransition = { fadeIn(animationSpec = tween(180)) },
                        exitTransition = { fadeOut(animationSpec = tween(140)) },
                        popEnterTransition = { fadeIn(animationSpec = tween(180)) },
                        popExitTransition = { fadeOut(animationSpec = tween(140)) }
                    ) {
                    composable(ROUTE_PULSE) {
                        PulseDashboardScreen(
                            filterState = filterState,
                            settings = settings,
                            copy = copy,
                            isOnline = isOnline,
                            nowMillis = nowMillis,
                            weather = weather,
                            allWeather = allWeather,
                            pinnedClocks = pinnedClocks,
                            articles = articles,
                            decisionEvaluations = decisionEvaluations,
                            latestDailyDigest = latestDailyDigest,
                            dailyBriefingState = dailyBriefingState,
                            weatherInsightState = weatherInsightState,
                            articleAiState = articleAiState,
                            inlineArticleSummaries = inlineArticleSummaries,
                            articlePollStates = articlePollStates,
                            syncSnapshot = syncSnapshot,
                            isExpandedScreen = isExpandedScreen,
                            currentUser = currentUser,
                            isSigningIn = isSigningIn,
                            authErrorMessage = authErrorMessage,
                            onGoogleSignIn = triggerGoogleSignIn,
                            onOpenAccountSettings = { navigateTo(ROUTE_CONTROL) },
                            onSelectCountry = { code ->
                                dashboardVm.selectCountry(code, settings)
                                controlVm.updateSetting { it.copy(preferredCountry = code, preferredState = "", preferredDistrict = "") }
                            },
                            onSelectState = { stateName ->
                                dashboardVm.selectState(stateName, settings)
                                val nextState = if (filterState.selectedStateName.equals(stateName, ignoreCase = true)) "" else stateName
                                controlVm.updateSetting { it.copy(preferredState = nextState, preferredDistrict = "") }
                            },
                            onSelectDistrict = { districtName ->
                                dashboardVm.selectDistrict(districtName, settings)
                                val nextDist = if (filterState.selectedDistrictName.equals(districtName, ignoreCase = true)) "" else districtName
                                val resolvedState = if (nextDist.isNotBlank() && filterState.selectedStateName.isBlank()) {
                                    com.example.data.local.CountryCatalog.districtsForCountry(filterState.selectedCountryCode)
                                        .firstOrNull { it.name.equals(nextDist, ignoreCase = true) }
                                        ?.stateName
                                        .orEmpty()
                                } else {
                                    filterState.selectedStateName
                                }
                                controlVm.updateSetting {
                                    it.copy(preferredState = resolvedState, preferredDistrict = nextDist)
                                }
                            },
                            onSelectCountryAndState = { code, stateName ->
                                dashboardVm.selectCountry(code, settings, initialStateName = stateName)
                                controlVm.updateSetting { it.copy(preferredCountry = code, preferredState = stateName, preferredDistrict = "") }
                            },
                            onSelectRegion = { code, stateName, districtName ->
                                dashboardVm.selectCountry(code, settings, initialStateName = stateName, initialDistrictName = districtName)
                                controlVm.updateSetting {
                                    it.copy(preferredCountry = code, preferredState = stateName, preferredDistrict = districtName)
                                }
                            },
                            onAutoDetectLocation = triggerAutoDetectLocation,
                            onSelectCategory = { cat -> dashboardVm.selectCategory(cat, settings) },
                            onSearchQueryChange = dashboardVm::updateSearchQuery,
                            onToggleTag = dashboardVm::toggleTagFilter,
                            onRefresh = {
                                dashboardVm.refreshCurrentCountry(settings, forceRefresh = true)
                                scope.launch {
                                    com.example.sync.FeatureAutoUpdateOrchestrator.refreshAllSecondarySuites(
                                        context = context,
                                        countryCode = filterState.selectedCountryCode,
                                        settings = settings,
                                        isOnline = isOnline,
                                        triggerLabel = "PULL_REFRESH"
                                    )
                                }
                            },
                            onDismissAlert = dashboardVm::dismissAlert,
                            onToggleBookmark = dashboardVm::toggleBookmark,
                            onArticleOpened = { art ->
                                dashboardVm.logArticleRead(art)
                                AdMobManager.onArticleOpened(hostActivity, isOnline, settings.dataSaverMode)
                            },
                            onClearArticleAi = dashboardVm::clearArticleAiState,
                            onGenerateDailyBriefing = { deep, search ->
                                dashboardVm.generateDailyBriefing(
                                    languageCode = settings.languageCode,
                                    deepThinking = deep,
                                    useSearchGrounding = search,
                                    watchlistKeywords = settings.watchlistKeywords(),
                                    isMorningAutoDigest = false
                                )
                            },
                            onGenerateTravelAdvisory = {
                                dashboardVm.generateTravelPackingAdvisory(settings.languageCode)
                            },
                            onGenerateWeatherInsight = { force ->
                                dashboardVm.generateNaturalLanguageWeatherInsight(
                                    tempUnit = settings.temperatureUnit,
                                    languageCode = settings.languageCode,
                                    forceRefresh = force
                                )
                            },
                            onRunSortScoreAndDecide = {
                                dashboardVm.runSortScoreAndDecide(settings.languageCode)
                            },
                            onArticleSummarize = { art ->
                                dashboardVm.summarizeOrTranslateArticle(art, settings.languageCode, translateOnly = false)
                            },
                            onArticleTranslate = { art ->
                                dashboardVm.summarizeOrTranslateArticle(art, settings.languageCode, translateOnly = true)
                            },
                            onArticlePerspectiveMatrix = { art ->
                                dashboardVm.analyzeArticlePerspectiveMatrix(art, settings.languageCode)
                            },
                            onGenerateConciseSummary = { art, force ->
                                dashboardVm.generateConciseArticleSummary(art, settings.languageCode, forceRefresh = force)
                            },
                            onDismissConciseSummary = dashboardVm::dismissInlineArticleSummary,
                            onVoteArticlePoll = dashboardVm::castArticlePollVote,
                            onUpdateWatchlistKeywords = { updatedKeywords ->
                                controlVm.updateSetting {
                                    it.copy(watchlistKeywordsCsv = updatedKeywords.joinToString(","))
                                }
                            },
                            onUpdateSetting = controlVm::updateSetting,
                            onSaveCustomNewsFeed = { selectedCategories ->
                                val normalized = selectedCategories
                                    .map { com.example.data.local.CountryCatalog.normalizeCategoryKey(it) }
                                    .distinctBy { it.lowercase() }
                                val allCount = com.example.data.local.CountryCatalog.customizableFeedCategories.size
                                val csv = if (normalized.isEmpty() || normalized.size >= allCount) {
                                    ""
                                } else {
                                    normalized.joinToString(",")
                                }
                                val updatedSettings = settings.copy(preferredNewsCategoriesCsv = csv)
                                controlVm.updateSetting { it.copy(preferredNewsCategoriesCsv = csv) }
                                dashboardVm.applyCustomizedNewsFeed(
                                    categories = if (csv.isBlank()) emptyList() else normalized,
                                    settings = updatedSettings
                                )
                            },
                            onBuildMorningAnchorScript = {
                                dashboardVm.buildMorningAnchorScript(settings.languageCode)
                            },
                            audioBriefingState = audioBriefingState,
                            onGenerateCustomizedAudioBriefing = {
                                dashboardVm.generateCustomizedAudioBriefing(settings)
                            },
                            perspectiveState = perspectiveState,
                            onCompareDualCountryPerspective = { primaryCode, secondaryCode, topicQuery ->
                                dashboardVm.compareDualCountryNewsPerspective(
                                    primaryCountryCode = primaryCode,
                                    secondaryCountryCode = secondaryCode,
                                    topicQuery = topicQuery,
                                    settings = settings
                                )
                            },
                            biometricQuickLoginAvailable = secureAuthState.biometricLoginRecord.enabled,
                            biometricModalitiesLabel = secureAuthState.biometricModalitiesLabel,
                            boundBiometricEmail = secureAuthState.biometricLoginRecord.boundEmail,
                            onBiometricQuickLogin = {
                                secureAuthVm.authenticateWithBiometrics(
                                    activity = hostActivity as? FragmentActivity,
                                    reasonTitle = "Unlock & Sign In to TriGlobe",
                                    reasonSubtitle = "Verify fingerprint or face to sign in and unlock your saved bookmarks & profile"
                                ) {
                                    triggerGoogleSignIn()
                                }
                            },
                            bookmarkedWeatherKeys = bookmarkedWeatherKeys,
                            onToggleWeatherBookmark = dashboardVm::toggleWeatherReportBookmark
                        )
                    }

                    composable(ROUTE_EXPLORE) {
                        ExploreClocksScreen(
                            selectedCountryCode = filterState.selectedCountryCode,
                            selectedStateName = filterState.selectedStateName,
                            selectedDistrictName = filterState.selectedDistrictName,
                            copy = copy,
                            nowMillis = nowMillis,
                            tempUnit = settings.temperatureUnit,
                            pinnedClocks = pinnedClocks,
                            allWeather = allWeather,
                            mapsInsightState = mapsInsightState,
                            perspectiveState = perspectiveState,
                            languageCode = settings.languageCode,
                            isOnline = isOnline,
                            isRefreshing = filterState.isRefreshing,
                            currentUser = currentUser,
                            cloudSync = cloudSync,
                            onSelectCountry = { code ->
                                dashboardVm.selectCountry(code, settings)
                                controlVm.updateSetting { it.copy(preferredCountry = code, preferredState = "", preferredDistrict = "") }
                            },
                            onSelectState = { stateName ->
                                dashboardVm.selectState(stateName, settings)
                                val nextState = if (filterState.selectedStateName.equals(stateName, ignoreCase = true)) "" else stateName
                                controlVm.updateSetting { it.copy(preferredState = nextState, preferredDistrict = "") }
                            },
                            onSelectDistrict = { districtName ->
                                dashboardVm.selectDistrict(districtName, settings)
                                val nextDist = if (filterState.selectedDistrictName.equals(districtName, ignoreCase = true)) "" else districtName
                                val resolvedState = if (nextDist.isNotBlank() && filterState.selectedStateName.isBlank()) {
                                    com.example.data.local.CountryCatalog.districtsForCountry(filterState.selectedCountryCode)
                                        .firstOrNull { it.name.equals(nextDist, ignoreCase = true) }
                                        ?.stateName
                                        .orEmpty()
                                } else {
                                    filterState.selectedStateName
                                }
                                controlVm.updateSetting {
                                    it.copy(preferredState = resolvedState, preferredDistrict = nextDist)
                                }
                            },
                            onSelectRegion = { code, stateName, districtName ->
                                dashboardVm.selectCountry(code, settings, initialStateName = stateName, initialDistrictName = districtName)
                                controlVm.updateSetting {
                                    it.copy(preferredCountry = code, preferredState = stateName, preferredDistrict = districtName)
                                }
                            },
                            onAutoDetectLocation = triggerAutoDetectLocation,
                            onTogglePin = dashboardVm::togglePinClock,
                            onAddClockFromMap = dashboardVm::addOrPinClockFromMap,
                            onRemoveClockFromMap = dashboardVm::removeClockFromMap,
                            onReorderClock = dashboardVm::reorderPinnedClock,
                            onUpdateClockLabel = dashboardVm::updateClockCustomLabel,
                            onRefreshAllWeather = {
                                dashboardVm.refreshWeatherForAllPinned()
                                dashboardVm.refreshCurrentCountry(settings, forceRefresh = true)
                                scope.launch {
                                    com.example.sync.FeatureAutoUpdateOrchestrator.refreshAllSecondarySuites(
                                        context = context,
                                        countryCode = filterState.selectedCountryCode,
                                        settings = settings,
                                        isOnline = isOnline,
                                        triggerLabel = "EXPLORE_PULL_REFRESH"
                                    )
                                }
                            },
                            onFetchMapsInsight = { country ->
                                dashboardVm.fetchRegionalMapsInsight(country, settings.languageCode)
                            },
                            onCompareDualCountryPerspective = { primaryCode, secondaryCode, topicQuery ->
                                dashboardVm.compareDualCountryNewsPerspective(
                                    primaryCountryCode = primaryCode,
                                    secondaryCountryCode = secondaryCode,
                                    topicQuery = topicQuery,
                                    settings = settings
                                )
                            },
                            worldClockConfigJson = settings.worldClockConfigJson,
                            onUpdateWorldClockConfig = { json ->
                                controlVm.updateSetting { it.copy(worldClockConfigJson = json) }
                            }
                        )
                    }

                    composable(ROUTE_SAVED) {
                        val requiresMfaGate = currentUser != null &&
                            secureAuthState.mfaProtectProfileAndSync &&
                            secureAuthState.hasAnyEnrolledMfa
                        val isVaultUnlocked = if (settings.biometricLockEnabled || requiresMfaGate) {
                            secureAuthState.biometricSessionVerified || secureAuthState.mfaStepUpVerified
                        } else {
                            true
                        }
                        if (!isVaultUnlocked) {
                            com.example.ui.components.BiometricAndMfaLockGateCard(
                                title = "Saved Offline Vault Locked",
                                subtitle = "Verify your ${secureAuthState.biometricModalitiesLabel} or MFA authenticator code to access saved stories and offline notes.",
                                authState = secureAuthState,
                                onVerifyBiometrics = { act ->
                                    secureAuthVm.authenticateWithBiometrics(act) {
                                        controlVm.markBiometricUnlocked(true)
                                    }
                                },
                                onVerifyStepUpTotp = { code ->
                                    secureAuthVm.verifyStepUpTotpCode(code) {
                                        controlVm.markTotpStepUpVerified(true)
                                    }
                                }
                            )
                        } else {
                            SavedOfflineScreen(
                                bookmarks = bookmarks,
                                copy = copy,
                            dataSaverMode = settings.dataSaverMode,
                            isOnline = isOnline,
                            languageCode = settings.languageCode,
                            articleAiState = articleAiState,
                            inlineArticleSummaries = inlineArticleSummaries,
                            isSignedIn = currentUser != null,
                            isSigningIn = isSigningIn,
                            onGoogleSignIn = triggerGoogleSignIn,
                            onToggleBookmark = dashboardVm::toggleBookmark,
                            onToggleReadStatus = dashboardVm::toggleBookmarkReadStatus,
                            onSaveBookmarkNote = dashboardVm::saveBookmarkNote,
                            onPrefetchAllOffline = { onDone ->
                                dashboardVm.prefetchAllBookmarksForOffline(onDone)
                            },
                            onClearReadBookmarks = dashboardVm::clearReadBookmarks,
                            onArticleOpened = { art ->
                                dashboardVm.logArticleRead(art)
                                AdMobManager.onArticleOpened(hostActivity, isOnline, settings.dataSaverMode)
                            },
                            onClearArticleAi = dashboardVm::clearArticleAiState,
                            onSummarize = { art ->
                                dashboardVm.summarizeOrTranslateArticle(art, settings.languageCode, translateOnly = false)
                            },
                            onTranslate = { art ->
                                dashboardVm.summarizeOrTranslateArticle(art, settings.languageCode, translateOnly = true)
                            },
                            onPerspectiveMatrix = { art ->
                                dashboardVm.analyzeArticlePerspectiveMatrix(art, settings.languageCode)
                            },
                            onGenerateConciseSummary = { art, force ->
                                dashboardVm.generateConciseArticleSummary(art, settings.languageCode, forceRefresh = force)
                            },
                            onDismissConciseSummary = dashboardVm::dismissInlineArticleSummary,
                            activeCountry = CountryCatalog.resolveRegionTarget(
                                filterState.selectedCountryCode,
                                filterState.selectedStateName,
                                filterState.selectedDistrictName
                            ),
                            activeWeather = weather,
                            tempUnit = settings.temperatureUnit,
                            currentUser = currentUser,
                            cloudSync = cloudSync,
                            pinnedClocks = pinnedClocks,
                            itineraryGenState = itineraryGenState,
                            onGenerateItinerary = { daysCount, travelStyle, weatherSummary, holidayCtx, daylightWindow ->
                                aiStudioVm.generateTripItinerary(
                                    context = context,
                                    countryCode = filterState.selectedCountryCode,
                                    daysCount = daysCount,
                                    travelStyle = travelStyle,
                                    weatherSummary = weatherSummary,
                                    holidayContext = holidayCtx,
                                    daylightWindow = daylightWindow,
                                    languageCode = settings.languageCode
                                )
                            },
                            onSelectCountry = { code ->
                                dashboardVm.selectCountry(code, settings)
                                controlVm.updateSetting { it.copy(preferredCountry = code, preferredState = "", preferredDistrict = "") }
                                    navController.navigate(ROUTE_PULSE) {
                                        popUpTo(navController.graph.startDestinationId) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                            offlineCacheDiagnostics = offlineCacheDiagnostics,
                            pendingSyncCount = syncSnapshot.pendingMutationsCount,
                            encryptedVaultCount = sqlDatabaseStats.encryptedVaultCount,
                            weatherCacheCount = sqlDatabaseStats.weatherCacheCount,
                            onDownloadFullOfflinePack = { onDone ->
                                dashboardVm.downloadComprehensiveOfflineBundle(settings, onDone)
                            },
                            weatherBookmarks = weatherBookmarks,
                            onRemoveWeatherBookmark = dashboardVm::removeWeatherReportBookmark,
                            onToggleWeatherReadStatus = dashboardVm::toggleWeatherBookmarkReadStatus,
                            onSaveWeatherNote = dashboardVm::saveWeatherBookmarkNote,
                            isRefreshing = filterState.isRefreshing,
                            onRefresh = {
                                dashboardVm.refreshCurrentCountry(settings, forceRefresh = true)
                                dashboardVm.refreshWeatherForAllPinned()
                                dashboardVm.refreshOfflineCacheDiagnostics()
                            }
                            )
                        }
                    }

                    composable(ROUTE_AI_LAB) {
                        AiStudioScreen(
                            countryCode = filterState.selectedCountryCode,
                            languageCode = settings.languageCode,
                            chatMessages = chatMessages,
                            chatMode = chatMode,
                            chatBusy = chatBusy,
                            chatError = chatError,
                            audioState = audioState,
                            videoState = videoState,
                            selectedAspectRatio = selectedAspectRatio,
                            imageGenState = imageGenState,
                            interpreterState = interpreterState,
                            photoScanState = photoScanState,
                            itineraryGenState = itineraryGenState,
                            activeWeather = weather,
                            isOnline = isOnline,
                            currentUser = currentUser,
                            cloudSync = cloudSync,
                            onSelectChatMode = aiStudioVm::selectChatMode,
                            onSendMessage = { msg ->
                                aiStudioVm.sendChatMessage(msg, filterState.selectedCountryCode, settings.languageCode)
                            },
                            onResetChat = aiStudioVm::clearChatHistory,
                            onTranscribeAudio = { bytes ->
                                aiStudioVm.transcribeAudio(bytes, filterState.selectedCountryCode, settings.languageCode)
                            },
                            onAnalyzeVideo = { uri, question ->
                                aiStudioVm.analyzeSelectedVideo(context, uri, question, filterState.selectedCountryCode)
                            },
                            onSelectAspectRatio = aiStudioVm::selectAspectRatio,
                            selectedResolution = selectedResolution,
                            onSelectResolution = { res ->
                                aiStudioVm.selectResolution(res)
                                controlVm.updateSetting { it.copy(aiImageResolution = res.code) }
                            },
                            onGenerateImage = { prompt ->
                                aiStudioVm.generateEditorialVisual(
                                    prompt = prompt,
                                    countryCode = filterState.selectedCountryCode,
                                    resolutionOverride = selectedResolution
                                )
                            },
                            onTranslatePhrase = { phrase, srcLang, targetOpt ->
                                aiStudioVm.interpretTravelPhrase(
                                    phrase = phrase,
                                    sourceLanguageName = srcLang,
                                    targetOption = targetOpt,
                                    countryCode = filterState.selectedCountryCode
                                )
                            },
                            onScanPhotoBitmap = { bmp, mode ->
                                aiStudioVm.scanTravelPhotoBitmap(
                                    bitmap = bmp,
                                    mode = mode,
                                    countryCode = filterState.selectedCountryCode,
                                    languageCode = settings.languageCode,
                                    uhd4kEnabled = settings.uhd4kEnabled
                                )
                            },
                            onScanPhotoUri = { uri, mode ->
                                aiStudioVm.scanTravelPhotoUri(
                                    context = context,
                                    imageUri = uri,
                                    mode = mode,
                                    countryCode = filterState.selectedCountryCode,
                                    languageCode = settings.languageCode,
                                    uhd4kEnabled = settings.uhd4kEnabled
                                )
                            },
                            onGenerateItinerary = { daysCount, travelStyle, weatherSummary, holidayCtx, daylightWindow ->
                                aiStudioVm.generateTripItinerary(
                                    context = context,
                                    countryCode = filterState.selectedCountryCode,
                                    daysCount = daysCount,
                                    travelStyle = travelStyle,
                                    weatherSummary = weatherSummary,
                                    holidayContext = holidayCtx,
                                    daylightWindow = daylightWindow,
                                    languageCode = settings.languageCode
                                )
                            }
                        )
                    }

                    composable(ROUTE_CONTROL) {
                        ControlPanelScreen(
                            settings = settings,
                            copy = copy,
                            currentUser = currentUser,
                            isSigningIn = isSigningIn,
                            authErrorMessage = authErrorMessage,
                            backgroundSyncState = backgroundSyncState,
                            isAdmin = isAdmin,
                            rbacRole = rbacRole,
                            adminRecords = adminRecords,
                            adminMonitoredUsers = adminMonitoredUsers,
                            biometricUnlocked = secureAuthState.biometricSessionVerified,
                            totpStepUpVerified = secureAuthState.mfaStepUpVerified,
                            statusBanner = statusBanner,
                            analyticsSummary = analyticsSummary,
                            bookmarks = bookmarks,
                            sqlDatabaseStats = sqlDatabaseStats,
                            syncSnapshot = syncSnapshot,
                            recentIngestionLogs = recentIngestionLogs,
                            onRunRubricScorer = {
                                dashboardVm.runSortScoreAndDecide(settings.languageCode)
                                controlVm.showStatus("Running Sort, Score & Decide rubric engine into SQLite…")
                            },
                            onGoogleSignIn = triggerGoogleSignIn,
                            onBiometricUnlocked = { unlocked ->
                                controlVm.markBiometricUnlocked(unlocked)
                                secureAuthVm.markBiometricSessionVerified(unlocked)
                            },
                            onTotpStepUpVerified = controlVm::markTotpStepUpVerified,
                            onUpdateSetting = updateProtectedSetting,
                            onSyncNow = {
                                dashboardVm.refreshCurrentCountry(settings, forceRefresh = true)
                                controlVm.triggerBackgroundSyncNow()
                            },
                            onTestNotification = controlVm::sendTestSevereWeatherNotification,
                            onExportCsv = { controlVm.exportCsv(context, bookmarks) },
                            onExportPdf = { controlVm.exportPdf(context, bookmarks) },
                            onSignOut = {
                                controlVm.markBiometricUnlocked(false)
                                controlVm.markTotpStepUpVerified(false)
                                secureAuthVm.signOut(credentialManager)
                            },
                            onSyncCloudVaultNow = {
                                secureAuthVm.runProtectedProfileOrSyncAction(
                                    actionLabel = "Sync Personal Profile, Settings & Bookmarks",
                                    biometricLockEnabled = settings.biometricLockEnabled
                                ) {
                                    controlVm.syncPreferencesToCloudNow()
                                    dashboardVm.reconcileOfflineCacheToCloud { summary ->
                                        controlVm.showStatus(summary)
                                    }
                                }
                            },
                            onOpenSettings = openSettingsScreen,
                            secureAuthState = secureAuthState,
                            onRefreshAccountStatus = secureAuthVm::refreshAccountStatus,
                            onEnableBiometricLogin = { act ->
                                secureAuthVm.enableBiometricLogin(act) {
                                    controlVm.markBiometricUnlocked(true)
                                    controlVm.updateSetting { it.copy(biometricLockEnabled = true) }
                                }
                            },
                            onDisableBiometricLogin = {
                                secureAuthVm.runProtectedProfileOrSyncAction(
                                    actionLabel = "Revoke Biometric Login Binding",
                                    biometricLockEnabled = settings.biometricLockEnabled
                                ) {
                                    secureAuthVm.disableBiometricLogin()
                                    controlVm.markBiometricUnlocked(false)
                                    controlVm.updateSetting { it.copy(biometricLockEnabled = false) }
                                }
                            },
                            onVerifyBiometricsSession = { act, onVerifiedDone ->
                                secureAuthVm.authenticateWithBiometrics(act) {
                                    controlVm.markBiometricUnlocked(true)
                                    onVerifiedDone()
                                }
                            },
                            onBeginTotpEnrollment = secureAuthVm::beginTotpEnrollment,
                            onCompleteTotpEnrollment = { code, label ->
                                secureAuthVm.completeTotpEnrollment(code, label)
                                controlVm.markTotpStepUpVerified(true)
                            },
                            onCancelTotpEnrollment = secureAuthVm::cancelTotpEnrollment,
                            onStartSmsEnrollment = secureAuthVm::startSmsMfaEnrollment,
                            onCompleteSmsEnrollment = { code, label ->
                                secureAuthVm.completeSmsMfaEnrollment(code, label)
                                controlVm.markTotpStepUpVerified(true)
                            },
                            onSelectMfaChallengeHint = secureAuthVm::selectSignInMfaHint,
                            onRequestMfaChallengeSms = secureAuthVm::requestSignInMfaSmsCode,
                            onResolveMfaChallenge = secureAuthVm::resolvePendingMfaChallenge,
                            onCancelMfaChallenge = secureAuthVm::cancelPendingMfaChallenge,
                            onVerifyStepUpTotp = { code ->
                                secureAuthVm.verifyStepUpTotpCode(code) {
                                    controlVm.markTotpStepUpVerified(true)
                                }
                            },
                            onUnenrollMfaFactor = secureAuthVm::unenrollMfaFactor,
                            onToggleMfaProtectSync = secureAuthVm::setMfaProtectProfileAndSync,
                            onGrantAdminRole = { targetUid ->
                                secureAuthVm.runProtectedProfileOrSyncAction(
                                    actionLabel = "Grant Global Admin RBAC Role",
                                    biometricLockEnabled = settings.biometricLockEnabled
                                ) {
                                    controlVm.grantAdminRole(targetUid)
                                }
                            },
                            onRevokeAdminRole = { targetUid ->
                                secureAuthVm.runProtectedProfileOrSyncAction(
                                    actionLabel = "Revoke Global Admin RBAC Role",
                                    biometricLockEnabled = settings.biometricLockEnabled
                                ) {
                                    controlVm.revokeAdminRole(targetUid)
                                }
                            },
                            onLockSessionNow = secureAuthVm::lockSessionNow,
                            onSelectBiometricAuthMode = secureAuthVm::setBiometricAuthMode,
                            onSelectAutoLockMinutes = secureAuthVm::setSessionAutoLockMinutes
                        )
                    }

                    composable(ROUTE_SETTINGS) {
                        val requiresMfaGate = currentUser != null &&
                            secureAuthState.mfaProtectProfileAndSync &&
                            secureAuthState.hasAnyEnrolledMfa
                        val isSettingsUnlocked = if (settings.biometricLockEnabled || requiresMfaGate) {
                            secureAuthState.biometricSessionVerified || secureAuthState.mfaStepUpVerified
                        } else {
                            true
                        }
                        if (!isSettingsUnlocked) {
                            com.example.ui.components.BiometricAndMfaLockGateCard(
                                title = "Settings & Vault Locked",
                                subtitle = "Verify your ${secureAuthState.biometricModalitiesLabel} or MFA authenticator code to edit security settings or manage cached data.",
                                authState = secureAuthState,
                                onVerifyBiometrics = { act ->
                                    secureAuthVm.authenticateWithBiometrics(act) {
                                        controlVm.markBiometricUnlocked(true)
                                    }
                                },
                                onVerifyStepUpTotp = { code ->
                                    secureAuthVm.verifyStepUpTotpCode(code) {
                                        controlVm.markTotpStepUpVerified(true)
                                    }
                                }
                            )
                        } else {
                            SettingsScreen(
                                settings = settings,
                                sqlDatabaseStats = sqlDatabaseStats,
                                bookmarkedCount = bookmarks.size,
                                isClearingCache = isClearingCache,
                                lastCacheClearMessage = lastCacheClearMessage,
                                onUpdateSetting = updateProtectedSetting,
                                onTestNotification = controlVm::sendTestSevereWeatherNotification,
                                onClearRoomCache = { includeBookmarks ->
                                    controlVm.clearRoomDatabaseCache(includeBookmarks = includeBookmarks) {
                                        dashboardVm.refreshOfflineCacheDiagnostics()
                                    }
                                },
                                onNavigateBack = { navController.popBackStack() },
                                offlineCacheDiagnostics = offlineCacheDiagnostics,
                                pendingOutboxCount = syncSnapshot.pendingMutationsCount,
                                onDownloadOfflineBundle = { onDone ->
                                    dashboardVm.downloadComprehensiveOfflineBundle(settings) { msg ->
                                        controlVm.showStatus(msg)
                                        onDone(msg)
                                    }
                                },
                                onClearMediaCache = {
                                    controlVm.clearMediaDiskCache {
                                        dashboardVm.refreshOfflineCacheDiagnostics()
                                    }
                                },
                                onDeliverAlertDigest = controlVm::deliverAlertDigestNow
                            )
                        }
                    }
                }
            }
            if (useNavigationRail) {
                AdMobAdaptiveBannerSlot(
                    adUnitId = activeBannerUnitId,
                    isOnline = isOnline,
                    dataSaverMode = settings.dataSaverMode
                )
            }
            }
        }
        com.example.ui.components.SecureAuthStepUpDialog(
            authState = secureAuthState,
            onVerifyBiometrics = { act ->
                secureAuthVm.authenticateWithBiometrics(act) {
                    controlVm.markBiometricUnlocked(true)
                }
            },
            onVerifyTotpCode = { code ->
                secureAuthVm.verifyStepUpTotpCode(code) {
                    controlVm.markTotpStepUpVerified(true)
                }
            },
            onDismiss = secureAuthVm::dismissStepUpPrompt
        )
        com.example.ui.components.SecureAuthReauthDialog(
            authState = secureAuthState,
            onReauthenticateGoogle = {
                secureAuthVm.reauthenticateWithGoogle(context, credentialManager)
            },
            onDismiss = secureAuthVm::dismissReauthDialog
        )
    }
}
