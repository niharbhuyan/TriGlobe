package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.work.WorkInfo
import com.example.data.cloud.AnalyticsEvent
import com.example.data.cloud.CloudSyncRepository
import com.example.data.local.CachedArticleEntity
import com.example.data.local.MeridianDatabase
import com.example.data.local.OfflineNewsWeatherRepository
import com.example.data.local.PreferencesRepository
import com.example.data.local.RoomCacheClearSummary
import com.example.data.local.UserSettingsState
import com.example.security.EnterpriseSecurityAndArchitectureEngine
import com.example.security.RbacRole
import com.example.sync.AlertNotificationManager
import com.example.sync.AutoSyncWorker
import com.example.util.ReportExporter
import com.example.widget.TriGlobeWidgetProvider
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val CTRL_TAG = "ControlVM"

data class AnalyticsSummary(
    val totalEvents: Int = 0,
    val totalActiveMinutes: Int = 0,
    val categoryBreakdown: List<Pair<String, Int>> = emptyList(),
    val countryBreakdown: List<Pair<String, Int>> = emptyList(),
    val recentEvents: List<AnalyticsEvent> = emptyList()
)

class ControlViewModel(
    private val appContext: Context,
    private val prefsRepo: PreferencesRepository,
    private val cloudSync: CloudSyncRepository,
    private val currentUserId: String
) : ViewModel() {

    private val outboxManager by lazy {
        val db = MeridianDatabase.getInstance(appContext.applicationContext)
        com.example.sync.OfflineSyncOutboxManager(
            pendingSyncDao = db.pendingSyncDao(),
            cloudSync = cloudSync,
            meridianDao = db.meridianDao(),
            worldClockDao = db.worldClockDao()
        )
    }

    private val isSignedIn: Boolean
        get() = currentUserId.isNotBlank()

    private val _isSettingsLoaded = MutableStateFlow(false)
    val isSettingsLoaded: StateFlow<Boolean> = _isSettingsLoaded.asStateFlow()

    val settings: StateFlow<UserSettingsState> = prefsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UserSettingsState())

    val backgroundSyncStateLabel: StateFlow<String> = AutoSyncWorker.observeWorkState(appContext)
        .map { info ->
            when (info?.state) {
                WorkInfo.State.ENQUEUED -> "Scheduled (Background Ready)"
                WorkInfo.State.RUNNING -> "Syncing Offline Cache…"
                WorkInfo.State.SUCCEEDED -> "Synced"
                WorkInfo.State.BLOCKED -> "Waiting for Network"
                WorkInfo.State.CANCELLED -> "Paused"
                WorkInfo.State.FAILED -> "Retry Queued"
                null -> "Not Scheduled"
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), "Scheduled (Background Ready)")

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _adminMonitoredUsers = MutableStateFlow(1)
    val adminMonitoredUsers: StateFlow<Int> = _adminMonitoredUsers.asStateFlow()

    private val _adminRecords = MutableStateFlow<List<CloudSyncRepository.AdminRoleRecord>>(emptyList())
    val adminRecords: StateFlow<List<CloudSyncRepository.AdminRoleRecord>> = _adminRecords.asStateFlow()

    private val _biometricUnlocked = MutableStateFlow(false)
    val biometricUnlocked: StateFlow<Boolean> = _biometricUnlocked.asStateFlow()

    private val _totpStepUpVerified = MutableStateFlow(false)
    val totpStepUpVerified: StateFlow<Boolean> = _totpStepUpVerified.asStateFlow()

    private val _cloudSyncLocked = MutableStateFlow(true)
    val cloudSyncLocked: StateFlow<Boolean> = _cloudSyncLocked.asStateFlow()

    @Volatile
    private var profileSyncStarted = false

    val rbacRole: StateFlow<RbacRole> = combine(
        _isAdmin,
        _biometricUnlocked,
        _totpStepUpVerified
    ) { admin, bio, totp ->
        val user = runCatching { Firebase.auth.currentUser }.getOrNull()
        if (!isSignedIn && user == null) {
            RbacRole.GUEST_OFFLINE
        } else if (admin) {
            RbacRole.GLOBAL_ADMIN
        } else if (bio || totp) {
            RbacRole.REGIONAL_ANALYST
        } else {
            RbacRole.AUTHENTICATED_READER
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000L),
        if (isSignedIn) RbacRole.AUTHENTICATED_READER else RbacRole.GUEST_OFFLINE
    )

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isClearingCache = MutableStateFlow(false)
    val isClearingCache: StateFlow<Boolean> = _isClearingCache.asStateFlow()

    private val _lastCacheClearMessage = MutableStateFlow<String?>(null)
    val lastCacheClearMessage: StateFlow<String?> = _lastCacheClearMessage.asStateFlow()

    private val _analyticsEvents = MutableStateFlow<List<AnalyticsEvent>>(emptyList())
    val analyticsEvents: StateFlow<List<AnalyticsEvent>> = _analyticsEvents.asStateFlow()

    val analyticsSummary: StateFlow<AnalyticsSummary> = _analyticsEvents
        .map { events ->
            val catCounts = events.groupingBy { it.category }.eachCount()
                .entries.sortedByDescending { it.value }.take(6).map { it.key to it.value }
            val countryCounts = events.groupingBy { it.countryCode }.eachCount()
                .entries.sortedByDescending { it.value }.take(6).map { it.key to it.value }
            AnalyticsSummary(
                totalEvents = events.size,
                totalActiveMinutes = (events.sumOf { it.durationSeconds } / 60L).toInt(),
                categoryBreakdown = catCounts,
                countryBreakdown = countryCounts,
                recentEvents = events.take(15)
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AnalyticsSummary())

    init {
        viewModelScope.launch {
            val local = prefsRepo.settingsFlow.first()
            val vault = runCatching {
                com.example.security.SecureAuthVaultStore(appContext.applicationContext).vaultFlow.first()
            }.getOrNull()
            _isSettingsLoaded.value = true
            val requiresSecurityGate = local.biometricLockEnabled ||
                (isSignedIn && vault?.mfaProtectProfileAndSync == true && vault.hardwareTotpEnrolled)
            if (isSignedIn && !requiresSecurityGate) {
                _cloudSyncLocked.value = false
                syncInitialProfileFromCloud()
            }
        }
        if (isSignedIn) {
            observeAnalyticsStream()
            verifyAdminRole()
        }
    }

    private fun syncInitialProfileFromCloud() {
        if (profileSyncStarted || _cloudSyncLocked.value || !isSignedIn) return
        profileSyncStarted = true
        viewModelScope.launch {
            val local = prefsRepo.settingsFlow.first()
            val pendingProfiles = outboxManager.getPendingUpsertEntityIds(
                ownerUid = currentUserId,
                entityType = com.example.sync.OfflineSyncOutboxManager.TYPE_PROFILE
            )
            if (pendingProfiles.isNotEmpty()) {
                // Local offline profile edits take precedence: push queued changes first
                if (cloudSync.ensureAndSyncProfile(local).isSuccess) {
                    outboxManager.clearOperation("${com.example.sync.OfflineSyncOutboxManager.TYPE_PROFILE}:$currentUserId")
                    prefsRepo.recordLastSync()
                }
            } else {
                val existingRemote = cloudSync.fetchProfileOnce(currentUserId).getOrNull()
                if (existingRemote != null) {
                    applyRemoteProfile(existingRemote)
                } else {
                    cloudSync.ensureAndSyncProfile(local)
                }
            }

            cloudSync.observeProfile(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(CTRL_TAG, "Profile sync stream warning", firestoreError ?: error)
                }
                .collect { remoteProfile ->
                    if (remoteProfile != null) {
                        val hasPendingLocalEdit = outboxManager.getPendingUpsertEntityIds(
                            ownerUid = currentUserId,
                            entityType = com.example.sync.OfflineSyncOutboxManager.TYPE_PROFILE
                        ).isNotEmpty()
                        if (!hasPendingLocalEdit) {
                            applyRemoteProfile(remoteProfile)
                        }
                    }
                }
        }
    }

    private suspend fun applyRemoteProfile(remoteProfile: com.example.data.cloud.UserProfile) {
        val decryptedEnvelope = remoteProfile.encryptedVaultBlob
            ?.takeIf { it.isNotBlank() && currentUserId.isNotBlank() }
            ?.let { com.example.security.CloudVaultCrypto.decryptUserSettingsEnvelope(currentUserId, it) }
        prefsRepo.updateSettings { current ->
            current.copy(
                preferredCountry = remoteProfile.preferredCountry,
                preferredState = remoteProfile.preferredState ?: current.preferredState,
                languageCode = remoteProfile.languageCode,
                themeMode = remoteProfile.themeMode,
                biometricLockEnabled = remoteProfile.biometricLockEnabled,
                severeWeatherAlerts = remoteProfile.severeWeatherAlerts,
                breakingNewsAlerts = remoteProfile.breakingNewsAlerts,
                urgentUpdatesAlerts = decryptedEnvelope?.urgentUpdatesAlerts ?: current.urgentUpdatesAlerts,
                dataSaverMode = remoteProfile.dataSaverMode,
                temperatureUnit = remoteProfile.temperatureUnit,
                quietHoursStart = remoteProfile.quietHoursStart.toInt(),
                quietHoursEnd = remoteProfile.quietHoursEnd.toInt(),
                watchlistKeywordsCsv = remoteProfile.watchlistKeywordsCsv?.takeIf { it.isNotBlank() }
                    ?: current.watchlistKeywordsCsv,
                fxAlertsEnabled = decryptedEnvelope?.fxAlertsEnabled ?: current.fxAlertsEnabled,
                travelRemindersEnabled = decryptedEnvelope?.travelRemindersEnabled ?: current.travelRemindersEnabled,
                preferredNewsCategoriesCsv = decryptedEnvelope?.preferredNewsCategoriesCsv
                    ?: current.preferredNewsCategoriesCsv,
                preferredDistrict = decryptedEnvelope?.preferredDistrict ?: current.preferredDistrict,
                maxAlertsPerDay = decryptedEnvelope?.maxAlertsPerDay ?: current.maxAlertsPerDay,
                alertCooldownMinutes = decryptedEnvelope?.alertCooldownMinutes ?: current.alertCooldownMinutes,
                weatherAlertMinSeverity = decryptedEnvelope?.weatherAlertMinSeverity ?: current.weatherAlertMinSeverity,
                notificationDeliveryMode = decryptedEnvelope?.notificationDeliveryMode ?: current.notificationDeliveryMode
            )
        }
        val synced = prefsRepo.settingsFlow.first()
        com.example.sync.AlertFatigueGovernor.refreshSnapshot(appContext, synced)
        com.example.sync.TriGlobeMessagingService.syncTopicSubscriptions(appContext, synced)
        AutoSyncWorker.schedule(
            context = appContext,
            intervalMinutes = synced.autoSyncIntervalMinutes,
            enabled = synced.autoSyncEnabled,
            batteryNotLow = synced.dataSaverMode,
            replaceExisting = false
        )
        TriGlobeWidgetProvider.refreshAllWidgets(appContext)
    }

    fun syncPreferencesToCloudNow(onResult: ((Boolean) -> Unit)? = null) {
        if (!isSignedIn) {
            _statusBanner.value = "Sign in with Google first to sync preferences across devices."
            onResult?.invoke(false)
            return
        }
        if (_cloudSyncLocked.value) {
            _statusBanner.value = "Verify fingerprint, face, or MFA to unlock cloud profile sync."
            onResult?.invoke(false)
            return
        }
        viewModelScope.launch {
            val current = prefsRepo.settingsFlow.first()
            outboxManager.enqueueProfileSync(currentUserId)
            val res = cloudSync.ensureAndSyncProfile(current)
            if (res.isSuccess) {
                outboxManager.clearOperation("${com.example.sync.OfflineSyncOutboxManager.TYPE_PROFILE}:$currentUserId")
                prefsRepo.recordLastSync()
                _statusBanner.value = "Personal preferences & offline vault synced to Google account."
            } else {
                _statusBanner.value = "Saved locally — queued for automatic sync when online."
            }
            onResult?.invoke(res.isSuccess)
        }
    }

    private fun observeAnalyticsStream() {
        viewModelScope.launch {
            cloudSync.observeAnalytics(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(CTRL_TAG, "Analytics stream warning", firestoreError ?: error)
                }
                .collect { events ->
                    _analyticsEvents.value = events
                }
        }
    }

    private fun verifyAdminRole() {
        viewModelScope.launch {
            val admin = cloudSync.checkIsAdmin()
            _isAdmin.value = admin
            if (admin) {
                _adminMonitoredUsers.value = cloudSync.fetchAdminUserCount()
                observeAdminRegistry()
            }
        }
    }

    private fun observeAdminRegistry() {
        viewModelScope.launch {
            cloudSync.observeAdminRecords()
                .catch { /* Handled inside repository */ }
                .collect { records ->
                    _adminRecords.value = records
                }
        }
    }

    fun grantAdminRole(targetUid: String) {
        if (!_isAdmin.value) {
            _statusBanner.value = "RBAC Denied: Only verified Global Admins can grant administrator roles."
            return
        }
        viewModelScope.launch {
            cloudSync.grantAdminRole(targetUid).fold(
                onSuccess = {
                    _statusBanner.value = "RBAC updated: Granted Global Admin role to ${targetUid.trim()}."
                },
                onFailure = { err ->
                    _statusBanner.value = "Failed to grant admin role: ${err.localizedMessage ?: "Permission denied"}"
                }
            )
        }
    }

    fun revokeAdminRole(targetUid: String) {
        if (!_isAdmin.value) {
            _statusBanner.value = "RBAC Denied: Only verified Global Admins can revoke administrator roles."
            return
        }
        viewModelScope.launch {
            cloudSync.revokeAdminRole(targetUid).fold(
                onSuccess = {
                    _statusBanner.value = "RBAC updated: Revoked Global Admin role from ${targetUid.trim()}."
                },
                onFailure = { err ->
                    _statusBanner.value = "Failed to revoke admin role: ${err.localizedMessage ?: "Permission denied"}"
                }
            )
        }
    }

    fun markBiometricUnlocked(unlocked: Boolean) {
        _biometricUnlocked.value = unlocked
    }

    fun markTotpStepUpVerified(verified: Boolean) {
        _totpStepUpVerified.value = verified
    }

    fun setCloudSyncLocked(locked: Boolean) {
        val wasLocked = _cloudSyncLocked.value
        _cloudSyncLocked.value = locked
        if (!locked && isSignedIn) {
            if (!profileSyncStarted) {
                syncInitialProfileFromCloud()
            } else if (wasLocked) {
                viewModelScope.launch {
                    val pendingProfiles = outboxManager.getPendingUpsertEntityIds(
                        ownerUid = currentUserId,
                        entityType = com.example.sync.OfflineSyncOutboxManager.TYPE_PROFILE
                    )
                    if (pendingProfiles.isNotEmpty()) {
                        val current = prefsRepo.settingsFlow.first()
                        if (cloudSync.ensureAndSyncProfile(current).isSuccess) {
                            outboxManager.clearOperation("${com.example.sync.OfflineSyncOutboxManager.TYPE_PROFILE}:$currentUserId")
                            prefsRepo.recordLastSync()
                        }
                    }
                }
            }
        }
    }

    fun showStatus(message: String) {
        _statusBanner.value = message
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun clearRoomDatabaseCache(
        includeBookmarks: Boolean = false,
        includeMediaCache: Boolean = includeBookmarks,
        onCompleted: ((RoomCacheClearSummary) -> Unit)? = null
    ) {
        if (_isClearingCache.value) return
        viewModelScope.launch {
            _isClearingCache.value = true
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val db = MeridianDatabase.getInstance(appContext)
                    val offlineRepo = OfflineNewsWeatherRepository(
                        worldNewsDao = db.worldNewsDao(),
                        weatherCacheDao = db.weatherCacheDao(),
                        bookmarkedWeatherDao = db.bookmarkedWeatherDao()
                    )
                    val baseClear = offlineRepo.clearCachedNewsAndWeather(includeBookmarks = includeBookmarks)
                    val digestsCleared = db.meridianDao().clearAllDailyNewsDigests()
                    val evalsCleared = db.meridianDao().clearAllDecisionEvaluations()
                    if (includeMediaCache) {
                        com.example.data.remote.CoilCacheProvider.clearAllMediaCache(appContext)
                    }
                    RoomCacheClearSummary(
                        articlesCleared = baseClear.articlesCleared,
                        weatherCleared = baseClear.weatherCleared,
                        digestsCleared = digestsCleared,
                        evaluationsCleared = evalsCleared
                    )
                }
            }
            _isClearingCache.value = false
            result.fold(
                onSuccess = { summary ->
                    val message = if (summary.totalCleared == 0 && !includeMediaCache) {
                        "Room database cache is already clean."
                    } else {
                        buildString {
                            append("Cleared ")
                            append(summary.articlesCleared)
                            append(" cached news, ")
                            append(summary.weatherCleared)
                            append(" weather, ")
                            append(summary.digestsCleared)
                            append(" digest & ")
                            append(summary.evaluationsCleared)
                            append(" rubric rows from Room.")
                            if (includeMediaCache) {
                                append(" Media disk cache cleared.")
                            }
                            if (!includeBookmarks) {
                                append(" Bookmarks preserved.")
                            }
                        }
                    }
                    _lastCacheClearMessage.value = message
                    _statusBanner.value = message
                    TriGlobeWidgetProvider.refreshAllWidgets(appContext)
                    onCompleted?.invoke(summary)
                },
                onFailure = { err ->
                    val errorMsg = "Failed to clear Room cache: ${err.localizedMessage ?: "Unknown error"}"
                    _lastCacheClearMessage.value = errorMsg
                    _statusBanner.value = errorMsg
                }
            )
        }
    }

    fun clearMediaDiskCache(onCompleted: () -> Unit = {}) {
        if (_isClearingCache.value) return
        viewModelScope.launch {
            _isClearingCache.value = true
            runCatching {
                withContext(Dispatchers.IO) {
                    com.example.data.remote.CoilCacheProvider.clearAllMediaCache(appContext)
                }
            }.onSuccess {
                val msg = "Cleared offline image & media disk cache."
                _lastCacheClearMessage.value = msg
                _statusBanner.value = msg
                onCompleted()
            }.onFailure { err ->
                val errorMsg = "Failed to clear media cache: ${err.localizedMessage ?: "Unknown error"}"
                _lastCacheClearMessage.value = errorMsg
                _statusBanner.value = errorMsg
            }
            _isClearingCache.value = false
        }
    }

    fun triggerBackgroundSyncNow() {
        com.example.sync.AutomatedDataSyncService.triggerImmediateSync(appContext)
        AutoSyncWorker.enqueueImmediateSync(appContext)
        _statusBanner.value = "Live data sync service & WorkManager triggered for news, weather & clock."
    }

    fun updateSetting(transform: (UserSettingsState) -> UserSettingsState) {
        viewModelScope.launch {
            prefsRepo.updateSettings(transform)
            val updated = prefsRepo.settingsFlow.first()
            AutoSyncWorker.schedule(
                context = appContext,
                intervalMinutes = updated.autoSyncIntervalMinutes,
                enabled = updated.autoSyncEnabled,
                batteryNotLow = updated.dataSaverMode,
                replaceExisting = true
            )
            if (updated.autoSyncEnabled) {
                com.example.sync.AutomatedDataSyncService.startMonitoring(appContext)
            } else {
                com.example.sync.AutomatedDataSyncService.stopMonitoring(appContext)
            }
            TriGlobeWidgetProvider.refreshAllWidgets(appContext)
            com.example.sync.AlertFatigueGovernor.refreshSnapshot(appContext, updated)
            com.example.sync.TriGlobeMessagingService.syncTopicSubscriptions(appContext, updated)
            if (isSignedIn) {
                outboxManager.enqueueProfileSync(currentUserId)
                if (_cloudSyncLocked.value) {
                    _statusBanner.value = "Saved locally — unlock biometrics or MFA to sync profile changes."
                } else {
                    val syncResult = cloudSync.ensureAndSyncProfile(updated)
                    if (syncResult.isSuccess) {
                        outboxManager.clearOperation("${com.example.sync.OfflineSyncOutboxManager.TYPE_PROFILE}:$currentUserId")
                        _statusBanner.value = "Preferences encrypted & synced to cloud."
                    } else {
                        _statusBanner.value = "Saved locally — queued to sync when online."
                    }
                }
            } else {
                _statusBanner.value = "Saved locally. Sign in with Google to sync across devices."
            }
        }
    }

    fun sendTestSevereWeatherNotification() {
        val current = settings.value
        val posted = AlertNotificationManager.postSevereWeatherAlert(
            context = appContext,
            settings = current,
            title = "Severe Weather Alert • ${current.preferredCountry}",
            body = "Real-time alert channel verified. Anti-fatigue rules & push topics active.",
            bypassQuietHours = true,
            severity = "CRITICAL",
            dedupeKey = "manual_test_${current.preferredCountry}",
            bypassFatigueGuard = true
        )
        _statusBanner.value = if (posted) {
            "Urgent alert notification dispatched."
        } else {
            "Enable notification permission and Severe Weather alerts first."
        }
        if (isSignedIn) {
            viewModelScope.launch {
                cloudSync.logAnalyticsEvent(
                    eventType = "ALERT_OPENED",
                    category = "Alerts",
                    countryCode = current.preferredCountry,
                    durationSeconds = 2,
                    detailLabel = "Alert Verification"
                )
            }
        }
    }

    fun deliverAlertDigestNow() {
        val count = AlertNotificationManager.postBundledAlertDigest(appContext, settings.value)
        _statusBanner.value = if (count > 0) {
            "Delivered Smart Digest with $count bundled alert${if (count == 1) "" else "s"}."
        } else {
            "No bundled alerts waiting in queue."
        }
    }

    fun exportCsv(context: Context, bookmarks: List<CachedArticleEntity>) {
        val res = ReportExporter.exportCsvAndShare(context, _analyticsEvents.value, bookmarks)
        _statusBanner.value = res.fold(
            onSuccess = { "CSV report exported (${it.name})." },
            onFailure = { "CSV export failed: ${it.localizedMessage}" }
        )
        if (isSignedIn) {
            viewModelScope.launch {
                cloudSync.logAnalyticsEvent(
                    eventType = "REPORT_EXPORT",
                    category = "Analytics",
                    countryCode = settings.value.preferredCountry,
                    durationSeconds = 5,
                    detailLabel = "CSV Export"
                )
            }
        }
    }

    fun exportPdf(context: Context, bookmarks: List<CachedArticleEntity>) {
        val userName = runCatching { Firebase.auth.currentUser?.displayName }.getOrNull() ?: "TriGlobe Reader"
        val res = ReportExporter.exportPdfAndShare(
            context = context,
            userName = userName,
            isAdmin = _isAdmin.value,
            events = _analyticsEvents.value,
            bookmarks = bookmarks
        )
        _statusBanner.value = res.fold(
            onSuccess = { "PDF report exported (${it.name})." },
            onFailure = { "PDF export failed: ${it.localizedMessage}" }
        )
        if (isSignedIn) {
            viewModelScope.launch {
                cloudSync.logAnalyticsEvent(
                    eventType = "REPORT_EXPORT",
                    category = "Analytics",
                    countryCode = settings.value.preferredCountry,
                    durationSeconds = 5,
                    detailLabel = "PDF Export"
                )
            }
        }
    }

    companion object {
        fun provideFactory(
            appContext: Context,
            prefsRepo: PreferencesRepository,
            cloudSync: CloudSyncRepository,
            currentUserId: String
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ControlViewModel(
                    appContext = appContext.applicationContext,
                    prefsRepo = prefsRepo,
                    cloudSync = cloudSync,
                    currentUserId = currentUserId
                )
            }
        }
    }
}
