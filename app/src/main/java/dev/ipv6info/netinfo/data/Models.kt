package dev.ipv6info.netinfo.data

import dev.ipv6info.netinfo.ip.AddressAnalysis

/** Everything the app knows at one instant. Immutable, so Compose can diff it cheaply. */
data class Snapshot(
    val capturedAt: Long,
    val interfaces: List<InterfaceInfo>,
    val networks: List<NetworkInfo>,
    val activeNetworkKey: String?,
    val wifi: WifiSummary?,
    val dhcpV4: DhcpV4Lease?,
    val telephony: TelephonySummary?,
    val autoconf: AutoconfSummary,
    val warnings: List<String>,
) {
    val activeNetwork: NetworkInfo? get() = networks.firstOrNull { it.key == activeNetworkKey }

    val allAddresses: List<AddressEntry> get() = interfaces.flatMap { it.addresses }
}

data class InterfaceInfo(
    val name: String,
    val displayName: String,
    val index: Int,
    val mtu: Int,
    val isUp: Boolean,
    val isLoopback: Boolean,
    val isPointToPoint: Boolean,
    val isVirtual: Boolean,
    val supportsMulticast: Boolean,
    val hardwareAddress: String?,
    val addresses: List<AddressEntry>,
    /** Key of the [NetworkInfo] this interface belongs to, when Android admits to one. */
    val networkKey: String?,
    val networkLabel: String?,
) {
    val v6Count get() = addresses.count { it.isV6 }
    val v4Count get() = addresses.count { !it.isV6 }
}

data class AddressEntry(
    val interfaceName: String,
    val text: String,
    val prefixLength: Int,
    val isV6: Boolean,
    val scopeId: Int,
    /** Kernel IFA_F_* flags; null when the address was only seen via NetworkInterface. */
    val flags: Int?,
    /** RT_SCOPE_* from LinkAddress; null below API 29. */
    val rtScope: Int?,
    /** Epoch millis, or null / [LIFETIME_PERMANENT] / [LIFETIME_UNKNOWN]. */
    val deprecationTime: Long?,
    val expirationTime: Long?,
    val analysis: AddressAnalysis,
) {
    val id: String get() = "$interfaceName|$text/$prefixLength"

    companion object {
        const val LIFETIME_UNKNOWN = -1L
        const val LIFETIME_PERMANENT = 0L
    }
}

data class NetworkInfo(
    val key: String,
    val label: String,
    val transports: List<String>,
    val capabilities: List<String>,
    val missingCapabilities: List<String>,
    val downstreamKbps: Int,
    val upstreamKbps: Int,
    val signalStrength: Int?,
    val isMetered: Boolean,
    val isValidated: Boolean,
    val isCaptivePortal: Boolean,
    val isVpn: Boolean,
    val isDefault: Boolean,
    val interfaceName: String?,
    val mtu: Int,
    val linkAddresses: List<AddressEntry>,
    val dnsServers: List<String>,
    val privateDnsActive: Boolean,
    val privateDnsServer: String?,
    val domains: String?,
    val routes: List<RouteEntry>,
    val nat64Prefix: String?,
    val httpProxy: String?,
    val stackType: StackType,
)

enum class StackType { NONE, V4_ONLY, V6_ONLY, DUAL_STACK }

data class RouteEntry(
    val destination: String,
    val gateway: String?,
    val interfaceName: String?,
    val isDefault: Boolean,
    val type: String?,
    val mtu: Int?,
)

data class WifiSummary(
    val ssid: String?,
    val bssid: String?,
    val hidden: Boolean,
    val frequencyMhz: Int,
    val band: String,
    val channel: Int?,
    val rssiDbm: Int,
    val linkSpeedMbps: Int,
    val txLinkSpeedMbps: Int?,
    val rxLinkSpeedMbps: Int?,
    val standard: String?,
    val macRandomisationNote: String,
    val locationPermissionGranted: Boolean,
)

/** IPv4 lease as reported by the (deprecated but still the only) `WifiManager.getDhcpInfo()`. */
data class DhcpV4Lease(
    val ipAddress: String,
    val gateway: String,
    val netmask: String,
    val prefixLength: Int,
    val dns1: String,
    val dns2: String,
    val serverAddress: String,
    val leaseDurationSeconds: Int,
)

data class TelephonySummary(
    val operatorName: String?,
    val simOperator: String?,
    val dataNetworkType: String?,
    val roaming: Boolean?,
    val permissionGranted: Boolean,
)

/**
 * What can be said about how the IPv6 addresses were obtained. Android has no DHCPv6
 * client at all, so "IPv6 config" always means SLAAC driven by Router Advertisements.
 */
data class AutoconfSummary(
    val slaacPrefixes: List<String>,
    val routerLinkLocal: List<String>,
    val hasTemporaryAddresses: Boolean,
    val hasStableAddresses: Boolean,
    val hasEui64Addresses: Boolean,
    val rdnssServers: List<String>,
    val nat64Prefixes: List<String>,
    val findings: List<Finding>,
)

data class Finding(val title: String, val detail: String, val level: Level)

enum class Level { OK, INFO, WARN, ERROR }
