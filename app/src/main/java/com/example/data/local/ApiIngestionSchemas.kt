package com.example.data.local

import java.security.MessageDigest

/**
 * Multi-API Automated Data Ingestion Schemas & Offline Caching Policy definitions
 * for TriGlobe's News, Weather, Hazards, FX, and Travel backend pipeline.
 */
data class ApiConnectorSchemaSpec(
    val id: String,
    val providerName: String,
    val domainCategory: String, // NEWS, WEATHER, HAZARD, FX, HOLIDAYS, AIRPORT
    val protocolAndFormat: String,
    val authAndQuotaModel: String,
    val normalizedRoomTable: String,
    val cacheTtlMinutes: Int,
    val autoSyncCadence: String,
    val deduplicationKey: String
)

data class OfflineCacheTierSpec(
    val tierLabel: String,
    val engine: String,
    val strategy: String,
    val evictionAndRetentionPolicy: String
)

data class NormalizedNewsIngestionEnvelope(
    val ingestionId: String,
    val sourceProvider: String,
    val countryCode: String,
    val languageCode: String,
    val fetchedAtMillis: Long,
    val ttlMillis: Long,
    val contentFingerprintSha256: String,
    val recordCount: Int
)

data class NormalizedWeatherIngestionEnvelope(
    val ingestionId: String,
    val sourceProvider: String,
    val countryCode: String,
    val latitude: Double,
    val longitude: Double,
    val fetchedAtMillis: Long,
    val ttlMillis: Long,
    val severeAlertDetected: Boolean
)

object MultiApiIngestionArchitectureCatalog {

    val connectorSpecs: List<ApiConnectorSchemaSpec> = listOf(
        ApiConnectorSchemaSpec(
            id = "google_news_rss",
            providerName = "Google News RSS + BBC World & NPR Multi-Feed Aggregator",
            domainCategory = "NEWS",
            protocolAndFormat = "HTTPS TLS 1.3 • XML/RSS 2.0 • Automatic Failover",
            authAndQuotaModel = "Localized multi-source RSS aggregation + headline deduplication",
            normalizedRoomTable = "cached_articles + encrypted_ingestion_vault (Room v8)",
            cacheTtlMinutes = 10,
            autoSyncCadence = "5m Wi-Fi / 12m Cellular foreground + 30m WorkManager",
            deduplicationKey = "Normalized 48-char title fingerprint + SHA-256"
        ),
        ApiConnectorSchemaSpec(
            id = "open_meteo_forecast",
            providerName = "Open-Meteo + MET Norway Locationforecast 2.0 Failover",
            domainCategory = "WEATHER",
            protocolAndFormat = "HTTPS TLS 1.3 • JSON REST • Automatic Failover",
            authAndQuotaModel = "Coordinate-keyed global telemetry • Adaptive 3–6 zones",
            normalizedRoomTable = "weather_cache + encrypted_ingestion_vault (Room v8)",
            cacheTtlMinutes = 15,
            autoSyncCadence = "15m SWR TTL + Immediate Offline→Online Reconciler",
            deduplicationKey = "PrimaryKey(countryCode) with fetchedAtMillis watermark"
        ),
        ApiConnectorSchemaSpec(
            id = "usgs_seismic_geojson",
            providerName = "USGS Real-Time Seismic & Hazard Feed",
            domainCategory = "HAZARD",
            protocolAndFormat = "HTTPS TLS 1.3 • GeoJSON",
            authAndQuotaModel = "Rate-bounded regional bounding-box query",
            normalizedRoomTable = "DataStore Hazard Cache + api_ingestion_logs",
            cacheTtlMinutes = 20,
            autoSyncCadence = "Automated WorkManager & Explore refresh",
            deduplicationKey = "USGS Event Feature ID"
        ),
        ApiConnectorSchemaSpec(
            id = "frankfurter_ecb_fx",
            providerName = "Frankfurter ECB Live Foreign Exchange API",
            domainCategory = "FX",
            protocolAndFormat = "HTTPS TLS 1.3 • JSON REST",
            authAndQuotaModel = "Base USD multi-currency snapshot + 6h alert cooldown",
            normalizedRoomTable = "DataStore FX Snapshot + FX Alert Engine",
            cacheTtlMinutes = 60,
            autoSyncCadence = "Automated WorkManager FX Target Rule Evaluator",
            deduplicationKey = "baseCurrency + rateDateIso"
        ),
        ApiConnectorSchemaSpec(
            id = "nager_holidays_airport",
            providerName = "Nager.Date Public Holidays & Airport Delay Radar",
            domainCategory = "HOLIDAYS",
            protocolAndFormat = "HTTPS TLS 1.3 • JSON REST",
            authAndQuotaModel = "ISO country-code scoped • 24h holiday cache",
            normalizedRoomTable = "GlobalTravelSuite DataStore + api_ingestion_logs",
            cacheTtlMinutes = 360,
            autoSyncCadence = "Automated WorkManager background sync (top 3 zones)",
            deduplicationKey = "countryCode + holidayDateIso / airportIata"
        ),
        ApiConnectorSchemaSpec(
            id = "world_clock_offline_tz",
            providerName = "TimeAPI.io / WorldTimeAPI + IANA TzDB",
            domainCategory = "CLOCKS",
            protocolAndFormat = "HTTPS TLS 1.3 • JSON REST + Encrypted Room Vault",
            authAndQuotaModel = "Authoritative drift calibration + instant 1s Compose ticker",
            normalizedRoomTable = "world_clock_cities + encrypted_ingestion_vault (Room v8)",
            cacheTtlMinutes = 30,
            autoSyncCadence = "Immediate AES-256-GCM Vault write + Firestore E2E mirror",
            deduplicationKey = "PrimaryKey(zoneId) with displayOrder & customLabel"
        )
    )

    val offlineCacheTiers: List<OfflineCacheTierSpec> = listOf(
        OfflineCacheTierSpec(
            tierLabel = "L1 • Reactive Memory Cache",
            engine = "Kotlin StateFlow + Compose Lifecycle (WhileSubscribed 5s)",
            strategy = "Zero-flicker UI observation backed directly by Room Flow streams",
            evictionAndRetentionPolicy = "Auto-disposed 5s after backgrounding; re-hydrated instantly from L2 Room"
        ),
        OfflineCacheTierSpec(
            tierLabel = "L2 • Room SQLite v8 + Encrypted Ingestion Vault",
            engine = "7 Relational Tables (incl. encrypted_ingestion_vault AES-256-GCM+AAD, cached_articles, weather_cache, world_clock_cities)",
            strategy = "Stale-While-Revalidate (SWR): serves cached data immediately while encrypting every incoming News, Weather & Clock payload upon receipt",
            evictionAndRetentionPolicy = "News TTL 10m / Weather TTL 15m; 24h ephemeral pruning preserves bookmarked articles, notes, AI briefs & pinned clocks"
        ),
        OfflineCacheTierSpec(
            tierLabel = "L3 • Media Vault, Encrypted DataStore & Cross-Device Cloud Sync",
            engine = "Coil 75 MB Cache + AES-256-GCM Settings Envelope + CloudVaultCrypto HKDF-SHA256",
            strategy = "Adaptive prefetch (Wi-Fi: 6 images, Cellular: 2, Data Saver: 0) + UID-bound E2E encrypted Firestore profile/bookmark sync",
            evictionAndRetentionPolicy = "LRU 75 MB image eviction; encrypted vault & cloud records persist until explicit user deletion"
        )
    )

    fun sha256ShortDigest(raw: String): String {
        return runCatching {
            val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            bytes.take(8).joinToString("") { "%02x".format(it) }
        }.getOrDefault("local-digest")
    }
}
