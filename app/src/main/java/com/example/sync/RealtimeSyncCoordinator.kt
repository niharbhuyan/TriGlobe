package com.example.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Rich connectivity snapshot distinguishing validated Wi-Fi, metered Cellular,
 * Ethernet, and offline states for bandwidth-aware real-time synchronization.
 */
data class NetworkConnectivityState(
    val isOnline: Boolean = true,
    val isValidated: Boolean = true,
    val isUnmetered: Boolean = true,
    val transportLabel: String = "Wi-Fi",
    val downstreamKbps: Int = 10_000,
    val offlineSinceMillis: Long? = null
) {
    val isLowBandwidth: Boolean
        get() = !isOnline || !isUnmetered || (downstreamKbps in 1..1500)

    val recommendedForegroundRefreshIntervalMs: Long
        get() = when {
            !isOnline -> Long.MAX_VALUE
            downstreamKbps in 1..1500 -> 15L * 60L * 1000L // 15 min on constrained low-bandwidth links
            isUnmetered -> 5L * 60L * 1000L // 5 min on unmetered Wi-Fi / Ethernet
            else -> 12L * 60L * 1000L // 12 min on metered Cellular
        }
}

enum class SyncConsistencyStatus(val badgeLabel: String) {
    LIVE_CONSISTENT("Live Synced"),
    SYNCING("Syncing…"),
    RECONNECT_RECONCILING("Reconnecting…"),
    OFFLINE_SSOT_ACTIVE("Offline Room SSOT"),
    PARTIAL_CACHE("Partial Cache")
}

data class RealtimeSyncSnapshot(
    val status: SyncConsistencyStatus = SyncConsistencyStatus.LIVE_CONSISTENT,
    val connectivity: NetworkConnectivityState = NetworkConnectivityState(),
    val lastSuccessfulSyncMillis: Long = 0L,
    val reconciliationCount: Int = 0,
    val pendingOfflineRefresh: Boolean = false,
    val bandwidthTierLabel: String = "High-Speed Unmetered",
    val clockDriftMillis: Long = 0L,
    val clockProviderName: String = "Device Clock",
    val clockLastSyncedMillis: Long = 0L,
    val conditional304Hits: Int = 0,
    val estimatedBytesSaved: Long = 0L,
    val pendingMutationsCount: Int = 0
)

/**
 * Reactive ConnectivityManager.NetworkCallback Flow tracking real-time connectivity
 * transitions, transport type, metering status, downstream bandwidth, and offline duration.
 */
fun observeNetworkConnectivityState(context: Context): Flow<NetworkConnectivityState> = callbackFlow {
    val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    if (cm == null) {
        trySend(NetworkConnectivityState())
        awaitClose { }
        return@callbackFlow
    }
    var lastOfflineTimestamp: Long? = null

    fun snapshotCurrent(): NetworkConnectivityState {
        return runCatching {
            val activeNetwork = cm.activeNetwork
            val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
            val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val isValidated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            val isUnmetered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
            val downstreamKbps = caps?.linkDownstreamBandwidthKbps ?: 0

            val transport = when {
                caps == null || !hasInternet -> "Offline"
                downstreamKbps in 1..1500 -> "Low-Bandwidth (${downstreamKbps} kbps)"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ->
                    if (isUnmetered) "Wi-Fi" else "Metered Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "Connected"
            }

            if (!hasInternet) {
                if (lastOfflineTimestamp == null) {
                    lastOfflineTimestamp = System.currentTimeMillis()
                }
            } else {
                lastOfflineTimestamp = null
            }

            NetworkConnectivityState(
                isOnline = hasInternet,
                isValidated = hasInternet && isValidated,
                isUnmetered = isUnmetered,
                transportLabel = transport,
                downstreamKbps = downstreamKbps,
                offlineSinceMillis = lastOfflineTimestamp
            )
        }.getOrElse { NetworkConnectivityState() }
    }

    trySend(snapshotCurrent())

    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            trySend(snapshotCurrent())
        }

        override fun onLost(network: Network) {
            trySend(snapshotCurrent())
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            trySend(snapshotCurrent())
        }
    }

    val registered = runCatching {
        cm.registerDefaultNetworkCallback(callback)
        true
    }.getOrDefault(false)

    awaitClose {
        if (registered) {
            runCatching { cm.unregisterNetworkCallback(callback) }
        }
    }
}.distinctUntilChanged()
