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

    val sims: List<SimInfo> get() = telephony?.sims.orEmpty()

    /**
     * Narrows the snapshot to one subscription. Non-cellular networks are always kept — the
     * filter exists to separate the two SIMs from each other, not to hide Wi-Fi.
     */
    fun filterBySubscription(subscriptionId: Int?): Snapshot {
        if (subscriptionId == null) return this
        val keptNetworks = networks.filter { it.subscriptionId == null || it.subscriptionId == subscriptionId }
        val keptKeys = keptNetworks.map { it.key }.toSet()
        val droppedKeys = networks.map { it.key }.toSet() - keptKeys
        val keptInterfaces = interfaces.filter { it.networkKey == null || it.networkKey in keptKeys }
        return copy(
            networks = keptNetworks,
            interfaces = keptInterfaces,
            activeNetworkKey = activeNetworkKey?.takeIf { it !in droppedKeys },
            autoconf = Autoconf.summarise(keptInterfaces, keptNetworks),
        )
    }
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
    val analysis: AddressAnalysis,
) {
    val id: String get() = "$interfaceName|$text/$prefixLength"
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
    /** From NetworkCapabilities.getSubscriptionIds() — Android 12+ only. */
    val subscriptionIds: List<Int>,
    /** Below Android 12 the SIM can only be inferred; null when even that is impossible. */
    val guessedSubscriptionId: Int?,
    val simLabel: String?,
) {
    /** The subscription this network belongs to, however it was determined. */
    val subscriptionId: Int? get() = subscriptionIds.firstOrNull() ?: guessedSubscriptionId

    val subscriptionIsGuess: Boolean get() = subscriptionIds.isEmpty() && guessedSubscriptionId != null

    /**
     * What the PDN is actually for. A second SIM usually keeps an IMS bearer up even when it
     * carries no data, which is why an address belonging to it appears out of nowhere.
     */
    val purposes: List<String>
        get() = PURPOSE_ORDER.filter { it.first in capabilities }.map { it.second }

    private companion object {
        val PURPOSE_ORDER = listOf(
            "INTERNET" to "internet",
            "IMS" to "IMS / VoLTE",
            "MMS" to "MMS",
            "SUPL" to "SUPL (assisted GPS)",
            "DUN" to "tethering",
            "FOTA" to "firmware updates",
            "CBS" to "cell broadcast",
            "IA" to "initial attach",
        )
    }
}

enum class StackType { NONE, V4_ONLY, V6_ONLY, DUAL_STACK }

data class RouteEntry(
    val destination: String,
    val gateway: String?,
    val interfaceName: String?,
    val isDefault: Boolean,
    val type: String?,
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
    val sims: List<SimInfo>,
    val defaultDataSubscriptionId: Int?,
    val permissionGranted: Boolean,
)

/** One active subscription. On a dual-SIM device there are two of these, with two PDN sets. */
data class SimInfo(
    val subscriptionId: Int,
    val slotIndex: Int,
    val displayName: String?,
    val carrierName: String?,
    val mccMnc: String?,
    val countryIso: String?,
    val isEmbedded: Boolean,
    val isDefaultData: Boolean,
    val isDefaultVoice: Boolean,
    val isDefaultSms: Boolean,
    val networkOperatorName: String?,
    val dataNetworkType: String?,
    val roaming: Boolean?,
) {
    /** Short, stable label for chips and network titles: `SIM 1 · Carrier`. */
    val label: String
        get() {
            val slot = if (slotIndex >= 0) "SIM ${slotIndex + 1}" else "SIM"
            val name = displayName?.takeIf { it.isNotBlank() }
                ?: carrierName?.takeIf { it.isNotBlank() }
                ?: networkOperatorName?.takeIf { it.isNotBlank() }
            return if (name != null) "$slot · $name" else slot
        }
}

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
