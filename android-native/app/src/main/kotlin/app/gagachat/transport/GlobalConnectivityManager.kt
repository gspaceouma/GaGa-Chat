package app.gagachat.transport

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.LinkProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class NetworkKind { NONE, WIFI, CELLULAR, ETHERNET, VPN, OTHER }
enum class LinkQuality { OFFLINE, VERY_POOR, POOR, FAIR, GOOD, UNKNOWN }

/**
 * A conservative snapshot of Android's active default network.
 *
 * Bandwidth values are Android link-capability estimates, not measured
 * throughput. They are suitable for choosing conservative UI/media defaults,
 * not for promising a call bitrate or delivery time.
 */
data class NetworkSnapshot(
    val connected: Boolean,
    val validatedInternet: Boolean,
    val metered: Boolean,
    val kind: NetworkKind,
    val downstreamKbps: Int?,
    val upstreamKbps: Int?,
    val quality: LinkQuality,
    val observedAtMillis: Long = System.currentTimeMillis(),
) {
    val usableForRealtime: Boolean
        get() = validatedInternet && quality !in setOf(LinkQuality.OFFLINE, LinkQuality.VERY_POOR)

    val lowConnectivity: Boolean
        get() = !validatedInternet || metered ||
            quality in setOf(LinkQuality.VERY_POOR, LinkQuality.POOR)

    companion object {
        fun quality(validated: Boolean, downstreamKbps: Int?): LinkQuality = when {
            !validated -> LinkQuality.OFFLINE
            downstreamKbps == null -> LinkQuality.UNKNOWN
            downstreamKbps < 150 -> LinkQuality.VERY_POOR
            downstreamKbps < 512 -> LinkQuality.POOR
            downstreamKbps < 2_000 -> LinkQuality.FAIR
            else -> LinkQuality.GOOD
        }

        fun offline(now: Long = System.currentTimeMillis()) = NetworkSnapshot(
            connected = false,
            validatedInternet = false,
            metered = true,
            kind = NetworkKind.NONE,
            downstreamKbps = null,
            upstreamKbps = null,
            quality = LinkQuality.OFFLINE,
            observedAtMillis = now,
        )
    }
}

@Singleton
class GlobalConnectivityManager @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val connectivity = requireNotNull(context.getSystemService(ConnectivityManager::class.java))

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun snapshots(): Flow<NetworkSnapshot> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(readSnapshot())
            }

            override fun onLost(network: Network) {
                trySend(readSnapshot())
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                trySend(readSnapshot())
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                trySend(readSnapshot())
            }
        }

        trySend(readSnapshot())
        connectivity.registerDefaultNetworkCallback(callback)
        awaitClose {
            runCatching { connectivity.unregisterNetworkCallback(callback) }
        }
    }

    fun readSnapshot(): NetworkSnapshot {
        val network = connectivity.activeNetwork ?: return NetworkSnapshot.offline()
        val capabilities = connectivity.getNetworkCapabilities(network)
            ?: return NetworkSnapshot.offline()

        val connected = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val kind = when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> NetworkKind.VPN
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkKind.WIFI
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkKind.CELLULAR
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkKind.ETHERNET
            else -> NetworkKind.OTHER
        }
        val downstream = capabilities.linkDownstreamBandwidthKbps.takeIf { it > 0 }
        val upstream = capabilities.linkUpstreamBandwidthKbps.takeIf { it > 0 }

        return NetworkSnapshot(
            connected = connected,
            validatedInternet = validated,
            metered = !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
            kind = kind,
            downstreamKbps = downstream,
            upstreamKbps = upstream,
            quality = NetworkSnapshot.quality(validated, downstream),
        )
    }
}
