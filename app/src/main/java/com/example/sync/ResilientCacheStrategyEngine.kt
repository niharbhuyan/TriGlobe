package com.example.sync

import com.example.data.remote.BandwidthTier
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/**
 * Individual real-time data domains managed by the automated synchronization service.
 */
enum class SyncDataDomain(val displayLabel: String, val shortLabel: String) {
    WORLD_CLOCK("World Clock", "Clock"),
    WEATHER("Live Weather", "Weather"),
    WORLD_NEWS("World News", "News")
}

/**
 * Four-tier network quality grading used to scale cache TTLs, payload density,
 * per-source timeouts, and automated sync cadence for poor network conditions.
 */
enum class NetworkQualityLevel(
    val label: String,
    val pollIntervalMs: Long,
    val newsTtlMs: Long,
    val weatherTtlMs: Long,
    val clockTtlMs: Long,
    val perDomainTimeoutMs: Long,
    val bandwidthTier: BandwidthTier
) {
    EXCELLENT_UNMETERED(
        label = "High-Speed Wi-Fi",
        pollIntervalMs = 3L * 60L * 1000L,
        newsTtlMs = 5L * 60L * 1000L,
        weatherTtlMs = 10L * 60L * 1000L,
        clockTtlMs = 30L * 60L * 1000L,
        perDomainTimeoutMs = 24_000L,
        bandwidthTier = BandwidthTier.UNMETERED_HIGH
    ),
    GOOD_METERED(
        label = "Metered Cellular",
        pollIntervalMs = 8L * 60L * 1000L,
        newsTtlMs = 12L * 60L * 1000L,
        weatherTtlMs = 20L * 60L * 1000L,
        clockTtlMs = 60L * 60L * 1000L,
        perDomainTimeoutMs = 18_000L,
        bandwidthTier = BandwidthTier.METERED_ADAPTIVE
    ),
    POOR_CONSTRAINED(
        label = "Poor / Low-Bandwidth",
        pollIntervalMs = 15L * 60L * 1000L,
        newsTtlMs = 30L * 60L * 1000L,
        weatherTtlMs = 45L * 60L * 1000L,
        clockTtlMs = 120L * 60L * 1000L,
        perDomainTimeoutMs = 11_000L,
        bandwidthTier = BandwidthTier.LOW_BANDWIDTH_SAVER
    ),
    OFFLINE(
        label = "Offline Vault Mode",
        pollIntervalMs = Long.MAX_VALUE,
        newsTtlMs = Long.MAX_VALUE,
        weatherTtlMs = Long.MAX_VALUE,
        clockTtlMs = Long.MAX_VALUE,
        perDomainTimeoutMs = 4_000L,
        bandwidthTier = BandwidthTier.LOW_BANDWIDTH_SAVER
    )
}

/**
 * How a domain update was satisfied during a sync pass.
 */
enum class CacheResolutionMode(val label: String) {
    LIVE_IMMEDIATE_RECEIPT("Live Receipt"),
    CONDITIONAL_304_REVALIDATED("304 Saved"),
    FRESH_CACHE_HIT("Fresh Cache"),
    STALE_WHILE_REVALIDATE_ROOM("SWR Room Cache"),
    ENCRYPTED_VAULT_FALLBACK("Offline Vault"),
    CIRCUIT_OPEN_OFFLINE_CACHE("Poor-Net Backoff")
}

/**
 * Event emitted immediately when an individual upstream source responds (or falls back to
 * local Room / encrypted vault storage), without waiting for slower sibling domains.
 */
data class DomainReceiptEvent(
    val domain: SyncDataDomain,
    val countryCode: String,
    val providerName: String,
    val resolutionMode: CacheResolutionMode,
    val recordsProcessed: Int,
    val latencyMs: Long,
    val bytesSaved: Long = 0L,
    val receivedAtMillis: Long = System.currentTimeMillis(),
    val summary: String = ""
)

/**
 * Live per-domain resilience, receipt, and circuit-breaker telemetry.
 */
data class DomainCircuitState(
    val domain: SyncDataDomain,
    val consecutiveFailures: Int = 0,
    val circuitOpenUntilMillis: Long = 0L,
    val lastSuccessMillis: Long = 0L,
    val lastReceiptMillis: Long = 0L,
    val lastLatencyMs: Long = 0L,
    val lastResolutionMode: CacheResolutionMode = CacheResolutionMode.STALE_WHILE_REVALIDATE_ROOM,
    val lastProviderName: String = "Local Room Cache",
    val lastSummary: String = "Ready",
    val totalLiveReceipts: Int = 0,
    val totalOfflineFallbacks: Int = 0
) {
    fun isCircuitOpen(nowMillis: Long = System.currentTimeMillis()): Boolean =
        circuitOpenUntilMillis > nowMillis

    fun remainingBackoffSeconds(nowMillis: Long = System.currentTimeMillis()): Long =
        ((circuitOpenUntilMillis - nowMillis) / 1000L).coerceAtLeast(0L)
}

/**
 * Resilient Offline Caching & Poor-Network Circuit-Breaker Engine.
 *
 * Coordinates:
 * - Adaptive Stale-While-Revalidate (SWR) TTL scaling across 4 network quality tiers
 * - Per-domain circuit breakers with capped exponential backoff so flaky/poor links
 *   never stall the UI or drain battery with repeated timeouts
 * - Immediate-upon-receipt event emission as Clock, Weather, and News payloads arrive
 * - Automatic circuit reset when connectivity recovers from Offline/Poor to Healthy
 */
class ResilientCacheStrategyEngine {

    private val circuitMap = ConcurrentHashMap<SyncDataDomain, DomainCircuitState>().apply {
        SyncDataDomain.entries.forEach { domain ->
            put(domain, DomainCircuitState(domain = domain))
        }
    }

    private val _domainStates = MutableStateFlow(snapshotStates())
    val domainStates: StateFlow<Map<SyncDataDomain, DomainCircuitState>> = _domainStates.asStateFlow()

    private val _recentReceipts = MutableStateFlow<List<DomainReceiptEvent>>(emptyList())
    val recentReceipts: StateFlow<List<DomainReceiptEvent>> = _recentReceipts.asStateFlow()

    private val _receiptEvents = MutableSharedFlow<DomainReceiptEvent>(extraBufferCapacity = 32)
    val receiptEvents: SharedFlow<DomainReceiptEvent> = _receiptEvents.asSharedFlow()

    fun classifyNetworkQuality(
        connectivity: NetworkConnectivityState,
        dataSaverMode: Boolean
    ): NetworkQualityLevel {
        if (!connectivity.isOnline) return NetworkQualityLevel.OFFLINE
        if (dataSaverMode) return NetworkQualityLevel.POOR_CONSTRAINED
        if (!connectivity.isValidated) return NetworkQualityLevel.POOR_CONSTRAINED
        if (connectivity.downstreamKbps in 1..1500) return NetworkQualityLevel.POOR_CONSTRAINED
        return if (connectivity.isUnmetered) {
            NetworkQualityLevel.EXCELLENT_UNMETERED
        } else {
            NetworkQualityLevel.GOOD_METERED
        }
    }

    fun effectiveCacheTtlMs(
        domain: SyncDataDomain,
        quality: NetworkQualityLevel
    ): Long = when (domain) {
        SyncDataDomain.WORLD_NEWS -> quality.newsTtlMs
        SyncDataDomain.WEATHER -> quality.weatherTtlMs
        SyncDataDomain.WORLD_CLOCK -> quality.clockTtlMs
    }

    fun shouldDeferToCacheDueToCircuitBreaker(
        domain: SyncDataDomain,
        nowMillis: Long = System.currentTimeMillis(),
        forceRefresh: Boolean = false
    ): Boolean {
        if (forceRefresh) return false
        val state = circuitMap[domain] ?: return false
        return state.isCircuitOpen(nowMillis)
    }

    fun recordDomainSuccess(
        domain: SyncDataDomain,
        countryCode: String,
        providerName: String,
        resolutionMode: CacheResolutionMode,
        recordsProcessed: Int,
        latencyMs: Long,
        bytesSaved: Long = 0L,
        summary: String,
        nowMillis: Long = System.currentTimeMillis()
    ): DomainReceiptEvent {
        val prev = circuitMap[domain] ?: DomainCircuitState(domain = domain)
        val isLiveOr304 = resolutionMode == CacheResolutionMode.LIVE_IMMEDIATE_RECEIPT ||
            resolutionMode == CacheResolutionMode.CONDITIONAL_304_REVALIDATED
        val updated = prev.copy(
            consecutiveFailures = 0,
            circuitOpenUntilMillis = 0L,
            lastSuccessMillis = if (isLiveOr304) nowMillis else prev.lastSuccessMillis,
            lastReceiptMillis = nowMillis,
            lastLatencyMs = latencyMs.coerceAtLeast(1L),
            lastResolutionMode = resolutionMode,
            lastProviderName = providerName,
            lastSummary = summary,
            totalLiveReceipts = if (isLiveOr304) prev.totalLiveReceipts + 1 else prev.totalLiveReceipts
        )
        circuitMap[domain] = updated
        _domainStates.value = snapshotStates()

        val event = DomainReceiptEvent(
            domain = domain,
            countryCode = countryCode,
            providerName = providerName,
            resolutionMode = resolutionMode,
            recordsProcessed = recordsProcessed,
            latencyMs = latencyMs.coerceAtLeast(1L),
            bytesSaved = bytesSaved,
            receivedAtMillis = nowMillis,
            summary = summary
        )
        emitReceipt(event)
        return event
    }

    fun recordDomainFailureFallback(
        domain: SyncDataDomain,
        countryCode: String,
        providerName: String,
        quality: NetworkQualityLevel,
        latencyMs: Long,
        fallbackMode: CacheResolutionMode = CacheResolutionMode.STALE_WHILE_REVALIDATE_ROOM,
        fallbackSummary: String,
        nowMillis: Long = System.currentTimeMillis()
    ): DomainReceiptEvent {
        val prev = circuitMap[domain] ?: DomainCircuitState(domain = domain)
        val failures = prev.consecutiveFailures + 1
        val openThreshold = if (quality == NetworkQualityLevel.POOR_CONSTRAINED) 2 else 3
        val backoffMs = if (failures >= openThreshold) {
            val exponent = (failures - openThreshold).coerceIn(0, 4)
            val baseMs = if (quality == NetworkQualityLevel.POOR_CONSTRAINED) 30_000L else 15_000L
            min(baseMs * (1L shl exponent), MAX_CIRCUIT_BACKOFF_MS)
        } else {
            0L
        }

        val updated = prev.copy(
            consecutiveFailures = failures,
            circuitOpenUntilMillis = if (backoffMs > 0L) nowMillis + backoffMs else 0L,
            lastReceiptMillis = nowMillis,
            lastLatencyMs = latencyMs.coerceAtLeast(1L),
            lastResolutionMode = if (backoffMs > 0L) CacheResolutionMode.CIRCUIT_OPEN_OFFLINE_CACHE else fallbackMode,
            lastProviderName = providerName,
            lastSummary = fallbackSummary,
            totalOfflineFallbacks = prev.totalOfflineFallbacks + 1
        )
        circuitMap[domain] = updated
        _domainStates.value = snapshotStates()

        val event = DomainReceiptEvent(
            domain = domain,
            countryCode = countryCode,
            providerName = providerName,
            resolutionMode = updated.lastResolutionMode,
            recordsProcessed = 0,
            latencyMs = latencyMs.coerceAtLeast(1L),
            receivedAtMillis = nowMillis,
            summary = fallbackSummary
        )
        emitReceipt(event)
        return event
    }

    fun resetAllCircuitsOnNetworkRecovery() {
        SyncDataDomain.entries.forEach { domain ->
            val prev = circuitMap[domain] ?: DomainCircuitState(domain = domain)
            circuitMap[domain] = prev.copy(
                consecutiveFailures = 0,
                circuitOpenUntilMillis = 0L
            )
        }
        _domainStates.value = snapshotStates()
    }

    fun getDomainState(domain: SyncDataDomain): DomainCircuitState =
        circuitMap[domain] ?: DomainCircuitState(domain = domain)

    private fun emitReceipt(event: DomainReceiptEvent) {
        _receiptEvents.tryEmit(event)
        _recentReceipts.update { current ->
            (listOf(event) + current).take(MAX_RECENT_RECEIPTS)
        }
    }

    private fun snapshotStates(): Map<SyncDataDomain, DomainCircuitState> =
        SyncDataDomain.entries.associateWith { domain ->
            circuitMap[domain] ?: DomainCircuitState(domain = domain)
        }

    companion object {
        private const val MAX_CIRCUIT_BACKOFF_MS = 5L * 60L * 1000L
        private const val MAX_RECENT_RECEIPTS = 18

        val Default: ResilientCacheStrategyEngine by lazy { ResilientCacheStrategyEngine() }
    }
}
