package com.example.sync

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CountryCatalog
import com.example.data.local.MeridianDatabase
import com.example.data.local.OfflineNewsWeatherRepository
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserSettingsState
import com.example.data.local.WeatherCacheEntity
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

private const val FCM_TAG = "TriGlobeFCM"

/**
 * Real-time Firebase Cloud Messaging push receiver for severe weather warnings and breaking news.
 *
 * Every incoming push message:
 * 1. Immediately persists the pushed breaking story or weather alert into local Room storage
 *    so the alert remains readable offline even on poor/lost connections.
 * 2. Routes notification delivery through [AlertNotificationManager] & [AlertFatigueGovernor]
 *    so user-defined daily budgets, cooldowns, severity thresholds, quiet hours, and digest
 *    bundling prevent alert fatigue.
 */
class TriGlobeMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(FCM_TAG, "FCM push token refreshed (length=${token.length})")
        AlertFatigueGovernor.updatePushRegistration(
            context = applicationContext,
            tokenPresent = token.isNotBlank(),
            tokenPreview = token.take(10)
        )
        serviceScope.launch {
            runCatching {
                val settings = PreferencesRepository(applicationContext).settingsFlow.first()
                syncTopicSubscriptions(applicationContext, settings)
            }
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        serviceScope.launch {
            handlePushPayload(
                context = applicationContext,
                data = remoteMessage.data,
                notificationTitle = remoteMessage.notification?.title,
                notificationBody = remoteMessage.notification?.body
            )
        }
    }

    companion object {

        suspend fun handlePushPayload(
            context: Context,
            data: Map<String, String>,
            notificationTitle: String? = null,
            notificationBody: String? = null,
            nowMillis: Long = System.currentTimeMillis()
        ): Boolean {
            val prefsRepo = PreferencesRepository(context.applicationContext)
            val settings = prefsRepo.settingsFlow.first()

            val rawType = data["type"]?.trim()?.lowercase(Locale.US).orEmpty()
            val countryCode = data["countryCode"]?.trim()?.uppercase(Locale.US)
                ?.takeIf { it.isNotBlank() } ?: settings.preferredCountry
            val country = CountryCatalog.byCode(countryCode)
            val severity = data["severity"]?.trim()?.uppercase(Locale.US) ?: "ADVISORY"
            val title = data["title"]?.takeIf { it.isNotBlank() }
                ?: notificationTitle?.takeIf { it.isNotBlank() }
                ?: if (rawType.contains("weather") || rawType.contains("storm")) {
                    "Severe Weather • ${country.capitalCity}"
                } else if (rawType.contains("urgent") || rawType.contains("emergency") || rawType.contains("critical")) {
                    "Urgent Update • ${country.name}"
                } else {
                    "Breaking • ${country.name}"
                }
            val body = data["body"]?.takeIf { it.isNotBlank() }
                ?: notificationBody?.takeIf { it.isNotBlank() }
                ?: data["summary"]?.takeIf { it.isNotBlank() }
                ?: "Tap to open the latest cached update in TriGlobe."
            val dedupeKey = data["dedupeKey"]?.takeIf { it.isNotBlank() }
                ?: data["articleId"]?.takeIf { it.isNotBlank() }?.let { "push_article_$it" }
                ?: "push_${rawType.ifBlank { "breaking" }}_${country.code}_${title.hashCode()}"

            val db = MeridianDatabase.getInstance(context.applicationContext)
            val offlineRepo = OfflineNewsWeatherRepository(
                worldNewsDao = db.worldNewsDao(),
                weatherCacheDao = db.weatherCacheDao(),
                encryptedIngestionDao = db.encryptedIngestionDao(),
                bookmarkedWeatherDao = db.bookmarkedWeatherDao()
            )

            val isWeatherAlert = rawType.contains("weather") || rawType.contains("storm")
            val isUrgentUpdate = !isWeatherAlert && (
                rawType.contains("urgent") || rawType.contains("emergency") || rawType.contains("critical")
            )

            if (isWeatherAlert) {
                // Persist pushed severe alert onto local Room weather snapshot for offline visibility
                val existingWeather = offlineRepo.getWeatherSync(country.code)
                val updatedWeather = (existingWeather ?: WeatherCacheEntity(
                    countryCode = country.code,
                    cityName = country.capitalCity,
                    latitude = country.latitude,
                    longitude = country.longitude,
                    tempCelsius = data["tempC"]?.toDoubleOrNull() ?: 22.0,
                    feelsLikeCelsius = data["tempC"]?.toDoubleOrNull() ?: 22.0,
                    weatherCode = 95,
                    conditionLabel = data["condition"]?.ifBlank { "Storm Alert" } ?: "Storm Alert",
                    humidityPct = 80,
                    windKph = data["windKph"]?.toDoubleOrNull() ?: 55.0,
                    uvIndex = 2.0,
                    severeAlertTitle = body,
                    severeAlertSeverity = severity,
                    hourlyTempsCsv = "",
                    fetchedAtMillis = nowMillis
                )).copy(
                    severeAlertTitle = body,
                    severeAlertSeverity = severity,
                    fetchedAtMillis = nowMillis
                )
                offlineRepo.cacheWeather(updatedWeather)

                return AlertNotificationManager.postSevereWeatherAlert(
                    context = context,
                    settings = settings,
                    title = title,
                    body = body,
                    bypassQuietHours = severity == "CRITICAL",
                    severity = severity,
                    dedupeKey = dedupeKey,
                    nowMillis = nowMillis
                )
            } else {
                // Persist pushed breaking headline or urgent update into Room immediately for offline reading
                val articleId = data["articleId"]?.takeIf { it.isNotBlank() }
                    ?: "push_${country.code.lowercase(Locale.US)}_${Math.abs(title.hashCode())}"
                val offlineBody = data["offlineBody"]?.takeIf { it.isNotBlank() }
                    ?: "$body\n\nCached automatically via TriGlobe real-time push service for instant offline reading."
                val tagsCsv = if (isUrgentUpdate) {
                    "UrgentUpdate,PushAlert,${country.code}"
                } else {
                    "Breaking,PushAlert,${country.code}"
                }
                val article = CachedArticleEntity(
                    id = articleId,
                    countryCode = country.code,
                    title = title,
                    summary = body,
                    offlineBody = offlineBody,
                    category = data["category"]?.ifBlank { if (isUrgentUpdate) "Urgent" else "World" }
                        ?: if (isUrgentUpdate) "Urgent" else "World",
                    tagsCsv = tagsCsv,
                    imageUrl = data["imageUrl"]?.takeIf { it.isNotBlank() },
                    videoUrl = null,
                    sourceName = data["sourceName"]?.ifBlank { "TriGlobe Push Wire" } ?: "TriGlobe Push Wire",
                    sourceUrl = data["sourceUrl"]?.takeIf { it.isNotBlank() },
                    publishedAtMillis = nowMillis,
                    fetchedAtMillis = nowMillis,
                    breaking = true
                )
                offlineRepo.cacheWorldNews(listOf(article))

                return if (isUrgentUpdate) {
                    AlertNotificationManager.postUrgentUpdateAlert(
                        context = context,
                        settings = settings,
                        title = title,
                        body = body,
                        bypassQuietHours = severity == "CRITICAL",
                        severity = severity,
                        dedupeKey = dedupeKey,
                        nowMillis = nowMillis
                    )
                } else {
                    AlertNotificationManager.postBreakingNewsAlert(
                        context = context,
                        settings = settings,
                        title = title,
                        body = body,
                        bypassQuietHours = false,
                        severity = severity,
                        dedupeKey = dedupeKey,
                        nowMillis = nowMillis
                    )
                }
            }
        }

        fun buildDesiredTopicList(
            settings: UserSettingsState,
            watchedCountries: List<String> = emptyList()
        ): List<String> {
            val regions = (listOf(settings.preferredCountry) + watchedCountries)
                .map { it.trim().uppercase(Locale.US) }
                .filter { it.length == 2 }
                .distinct()
                .take(4)

            val topics = mutableListOf<String>()
            regions.forEach { cc ->
                if (settings.severeWeatherAlerts) {
                    topics.add("triglobe_weather_$cc")
                }
                if (settings.urgentUpdatesAlerts) {
                    topics.add("triglobe_urgent_$cc")
                }
                if (settings.breakingNewsAlerts && settings.notificationDeliveryMode != "CRITICAL_ONLY") {
                    topics.add("triglobe_breaking_$cc")
                }
            }
            return topics.distinct()
        }

        fun syncTopicSubscriptions(
            context: Context,
            settings: UserSettingsState,
            watchedCountries: List<String> = emptyList()
        ) {
            val desiredTopics = buildDesiredTopicList(settings, watchedCountries)
            val previousTopics = AlertFatigueGovernor.snapshotFlow.value.fcmSubscribedTopics
            AlertFatigueGovernor.updatePushRegistration(
                context = context,
                subscribedTopics = desiredTopics
            )

            if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
                return
            }

            runCatching {
                val fcm = FirebaseMessaging.getInstance()
                @Suppress("DEPRECATION")
                fcm.token.addOnSuccessListener { token ->
                    if (!token.isNullOrBlank()) {
                        AlertFatigueGovernor.updatePushRegistration(
                            context = context,
                            tokenPresent = true,
                            tokenPreview = token.take(10)
                        )
                    }
                }
                val toSubscribe = desiredTopics.filterNot { it in previousTopics }
                val toUnsubscribe = previousTopics.filterNot { it in desiredTopics }
                toSubscribe.forEach { topic ->
                    runCatching { fcm.subscribeToTopic(topic) }
                }
                toUnsubscribe.forEach { topic ->
                    runCatching { fcm.unsubscribeFromTopic(topic) }
                }
            }.onFailure { err ->
                Log.w(FCM_TAG, "FCM topic sync skipped/deferred: ${err.message}")
            }
        }
    }
}
