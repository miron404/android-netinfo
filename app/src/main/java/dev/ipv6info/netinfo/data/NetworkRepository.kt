@file:Suppress("DEPRECATION")

package dev.ipv6info.netinfo.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.RouteInfo
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import dev.ipv6info.netinfo.ip.AddressClass
import dev.ipv6info.netinfo.ip.IidKind
import dev.ipv6info.netinfo.ip.IpAnalysis
import dev.ipv6info.netinfo.ip.IpText
import dev.ipv6info.netinfo.ip.Stability
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * Collects one [Snapshot] from the two sources Android offers a normal app:
 *
 *  * [NetworkInterface] — every interface the kernel exposes, including ones no
 *    [Network] object covers, but with no address flags or lifetimes;
 *  * [LinkProperties] — only the interfaces Android tracks, but with the kernel
 *    `IFA_F_*` flags, scopes and (API 31+) lifetimes that say whether an address
 *    is stable, temporary or deprecated.
 *
 * The two are merged per address so the UI can show whichever is richer.
 */
class NetworkRepository(private val context: Context) {

    private val connectivity: ConnectivityManager? =
        ContextCompat.getSystemService(context, ConnectivityManager::class.java)

    fun capture(): Snapshot {
        val warnings = mutableListOf<String>()
        val networks = collectNetworks(warnings)
        val activeKey = try {
            connectivity?.activeNetwork?.toString()
        } catch (e: SecurityException) {
            warnings += "ACCESS_NETWORK_STATE denied: ${e.message}"
            null
        }

        // interface name -> rich link addresses, so NetworkInterface entries can be upgraded.
        val byInterface = mutableMapOf<String, MutableList<AddressEntry>>()
        val netByInterface = mutableMapOf<String, NetworkInfo>()
        for (net in networks) {
            val iface = net.interfaceName ?: continue
            byInterface.getOrPut(iface) { mutableListOf() } += net.linkAddresses
            netByInterface[iface] = net
        }

        val interfaces = collectInterfaces(byInterface, netByInterface, warnings)
        val wifi = collectWifi(networks, warnings)
        val dhcp = collectDhcpV4()
        val telephony = collectTelephony()
        val autoconf = summariseAutoconf(interfaces, networks)

        return Snapshot(
            capturedAt = System.currentTimeMillis(),
            interfaces = interfaces,
            networks = networks,
            activeNetworkKey = activeKey,
            wifi = wifi,
            dhcpV4 = dhcp,
            telephony = telephony,
            autoconf = autoconf,
            warnings = warnings,
        )
    }

    // ---- interfaces ----------------------------------------------------------------------

    private fun collectInterfaces(
        rich: Map<String, List<AddressEntry>>,
        netByInterface: Map<String, NetworkInfo>,
        warnings: MutableList<String>,
    ): List<InterfaceInfo> {
        val result = mutableListOf<InterfaceInfo>()
        val ifaces = try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        } catch (e: Exception) {
            warnings += "Could not enumerate interfaces: ${e.message}"
            emptyList()
        }
        for (nif in ifaces) {
            val name = nif.name ?: continue
            val richForIface = rich[name].orEmpty()
            val addresses = mutableListOf<AddressEntry>()
            for (ia in nif.interfaceAddresses.orEmpty()) {
                val addr = ia.address ?: continue
                val prefix = ia.networkPrefixLength.toInt()
                val text = addressText(addr)
                val match = richForIface.firstOrNull { it.text == text }
                addresses += match ?: buildEntry(name, addr, prefix, null, null, null, null)
            }
            // Addresses Android knows about but NetworkInterface did not report (rare, but
            // happens on VPN stacks) still deserve a row.
            for (extra in richForIface) {
                if (addresses.none { it.text == extra.text }) addresses += extra
            }
            result += InterfaceInfo(
                name = name,
                displayName = nif.displayName ?: name,
                index = runCatching { nif.index }.getOrDefault(-1),
                mtu = runCatching { nif.mtu }.getOrDefault(-1),
                isUp = runCatching { nif.isUp }.getOrDefault(false),
                isLoopback = runCatching { nif.isLoopback }.getOrDefault(false),
                isPointToPoint = runCatching { nif.isPointToPoint }.getOrDefault(false),
                isVirtual = runCatching { nif.isVirtual }.getOrDefault(false),
                supportsMulticast = runCatching { nif.supportsMulticast() }.getOrDefault(false),
                hardwareAddress = runCatching { nif.hardwareAddress?.let(IpText::macText) }.getOrNull(),
                addresses = addresses.distinctBy { it.id }.sortedWith(addressOrder),
                networkKey = netByInterface[name]?.key,
                networkLabel = netByInterface[name]?.label,
            )
        }
        // Interfaces that only exist inside LinkProperties (e.g. some VPN tunnels).
        for ((iface, entries) in rich) {
            if (result.none { it.name == iface }) {
                result += InterfaceInfo(
                    name = iface,
                    displayName = iface,
                    index = -1,
                    mtu = netByInterface[iface]?.mtu ?: -1,
                    isUp = true,
                    isLoopback = false,
                    isPointToPoint = false,
                    isVirtual = true,
                    supportsMulticast = false,
                    hardwareAddress = null,
                    addresses = entries.sortedWith(addressOrder),
                    networkKey = netByInterface[iface]?.key,
                    networkLabel = netByInterface[iface]?.label,
                )
            }
        }
        return result.sortedWith(
            compareByDescending<InterfaceInfo> { it.networkKey != null }
                .thenByDescending { it.isUp }
                .thenBy { it.isLoopback }
                .thenBy { it.name },
        )
    }

    private val addressOrder = compareByDescending<AddressEntry> { it.isV6 }
        .thenBy { it.analysis.addressClass.ordinal }
        .thenBy { it.text }

    private fun buildEntry(
        iface: String,
        addr: InetAddress,
        prefixLength: Int,
        flags: Int?,
        rtScope: Int?,
        deprecationTime: Long?,
        expirationTime: Long?,
    ): AddressEntry {
        val bytes = addr.address
        val analysis = IpAnalysis.analyze(bytes, prefixLength, flags)
        return AddressEntry(
            interfaceName = iface,
            text = analysis.canonical,
            prefixLength = analysis.prefixLength,
            isV6 = addr is Inet6Address,
            scopeId = (addr as? Inet6Address)?.scopeId ?: 0,
            flags = flags,
            rtScope = rtScope,
            deprecationTime = deprecationTime,
            expirationTime = expirationTime,
            analysis = analysis,
        )
    }

    private fun addressText(addr: InetAddress): String =
        IpText.format(addr.address)

    // ---- networks ------------------------------------------------------------------------

    private fun collectNetworks(warnings: MutableList<String>): List<NetworkInfo> {
        val cm = connectivity ?: run {
            warnings += "ConnectivityManager is unavailable."
            return emptyList()
        }
        val active = try {
            cm.activeNetwork
        } catch (_: SecurityException) {
            null
        }
        val all = try {
            cm.allNetworks
        } catch (e: SecurityException) {
            warnings += "ACCESS_NETWORK_STATE denied — only interface-level data is available."
            emptyArray<Network>()
        }
        return all.mapNotNull { net -> describeNetwork(cm, net, net == active) }
            .sortedWith(compareByDescending<NetworkInfo> { it.isDefault }.thenBy { it.label })
    }

    private fun describeNetwork(cm: ConnectivityManager, net: Network, isDefault: Boolean): NetworkInfo? {
        val caps = cm.getNetworkCapabilities(net)
        val lp = cm.getLinkProperties(net)
        if (caps == null && lp == null) return null

        val transports = caps?.let { c -> TRANSPORTS.filter { it.supported() && c.hasTransport(it.value) }.map { it.name } }.orEmpty()
        val present = mutableListOf<String>()
        val absent = mutableListOf<String>()
        caps?.let { c ->
            for (cap in CAPABILITIES) {
                if (!cap.supported()) continue
                val has = runCatching { c.hasCapability(cap.value) }.getOrNull() ?: continue
                if (has) present += cap.name else absent += cap.name
            }
        }

        val iface = lp?.interfaceName
        val addresses = lp?.linkAddresses.orEmpty().mapNotNull { la -> linkAddressEntry(iface ?: "?", la) }
        val hasV4 = addresses.any { !it.isV6 && it.analysis.addressClass != AddressClass.LINK_LOCAL }
        val hasV6 = addresses.any {
            it.isV6 && (it.analysis.addressClass == AddressClass.GLOBAL || it.analysis.addressClass == AddressClass.PRIVATE)
        }

        return NetworkInfo(
            key = net.toString(),
            label = buildLabel(transports, iface),
            transports = transports,
            capabilities = present,
            missingCapabilities = absent,
            downstreamKbps = caps?.linkDownstreamBandwidthKbps ?: 0,
            upstreamKbps = caps?.linkUpstreamBandwidthKbps ?: 0,
            signalStrength = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching { caps?.signalStrength }.getOrNull()?.takeIf { it != Int.MIN_VALUE }
            } else {
                null
            },
            isMetered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false,
            isValidated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
            isCaptivePortal = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true,
            isVpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true,
            isDefault = isDefault,
            interfaceName = iface,
            mtu = lp?.mtu ?: 0,
            linkAddresses = addresses.sortedWith(addressOrder),
            dnsServers = lp?.dnsServers.orEmpty().map { addressText(it) },
            privateDnsActive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && lp?.isPrivateDnsActive == true,
            privateDnsServer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) lp?.privateDnsServerName else null,
            domains = lp?.domains,
            routes = lp?.routes.orEmpty().map(::routeEntry),
            nat64Prefix = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) lp?.nat64Prefix?.toString() else null,
            httpProxy = lp?.httpProxy?.let { "${it.host}:${it.port}" },
            stackType = when {
                hasV4 && hasV6 -> StackType.DUAL_STACK
                hasV6 -> StackType.V6_ONLY
                hasV4 -> StackType.V4_ONLY
                else -> StackType.NONE
            },
        )
    }

    private fun buildLabel(transports: List<String>, iface: String?): String {
        val t = transports.firstOrNull()?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "Network"
        return if (iface != null) "$t · $iface" else t
    }

    private fun linkAddressEntry(iface: String, la: LinkAddress): AddressEntry? {
        val addr = la.address ?: return null
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) runCatching { la.flags }.getOrNull() else null
        val scope = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) runCatching { la.scope }.getOrNull() else null
        val dep = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) runCatching { la.deprecationTime }.getOrNull() else null
        val exp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) runCatching { la.expirationTime }.getOrNull() else null
        return buildEntry(iface, addr, la.prefixLength, flags, scope, toWallClock(dep), toWallClock(exp))
    }

    /**
     * `LinkAddress` reports lifetimes on the `SystemClock.elapsedRealtime()` timebase.
     * Shift them onto the wall clock so the UI can print a date.
     */
    private fun toWallClock(t: Long?): Long? = when (t) {
        null, AddressEntry.LIFETIME_UNKNOWN, AddressEntry.LIFETIME_PERMANENT -> t
        else -> System.currentTimeMillis() + (t - SystemClock.elapsedRealtime())
    }

    private fun routeEntry(route: RouteInfo) = RouteEntry(
        destination = route.destination?.toString() ?: "default",
        gateway = route.gateway?.let { if (it.isAnyLocalAddress) null else addressText(it) },
        interfaceName = route.`interface`,
        isDefault = route.isDefaultRoute,
        type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Linux RTN_* values; only UNICAST/UNREACHABLE/THROW are ever surfaced by Android.
            when (runCatching { route.type }.getOrDefault(1)) {
                1 -> "unicast"
                7 -> "unreachable"
                9 -> "throw"
                else -> null
            }
        } else {
            null
        },
        mtu = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { route.mtu }.getOrNull()?.takeIf { it > 0 }
        } else {
            null
        },
    )

    // ---- Wi-Fi, DHCPv4, cellular ---------------------------------------------------------

    private fun collectWifi(networks: List<NetworkInfo>, warnings: MutableList<String>): WifiSummary? {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
        val onWifi = networks.any { it.transports.contains("WIFI") }
        if (!onWifi) return null
        val info: WifiInfo = runCatching { wm.connectionInfo }.getOrNull() ?: return null
        val hasLocation = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasLocation) {
            warnings += "SSID/BSSID are hidden until location permission is granted (an Android rule, not an app choice)."
        }
        val rawSsid = runCatching { info.ssid }.getOrNull()?.trim('"')
        // WifiManager.UNKNOWN_SSID only exists from API 29; the literal is stable across versions.
        val ssid = rawSsid?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
        val freq = runCatching { info.frequency }.getOrDefault(0)
        return WifiSummary(
            ssid = ssid,
            bssid = runCatching { info.bssid }.getOrNull()?.takeIf { it != "02:00:00:00:00:00" },
            hidden = runCatching { info.hiddenSSID }.getOrDefault(false),
            frequencyMhz = freq,
            band = bandOf(freq),
            channel = channelOf(freq),
            rssiDbm = runCatching { info.rssi }.getOrDefault(0),
            linkSpeedMbps = runCatching { info.linkSpeed }.getOrDefault(-1),
            txLinkSpeedMbps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching { info.txLinkSpeedMbps }.getOrNull()
            } else {
                null
            },
            rxLinkSpeedMbps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching { info.rxLinkSpeedMbps }.getOrNull()
            } else {
                null
            },
            standard = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                when (runCatching { info.wifiStandard }.getOrDefault(0)) {
                    1 -> "802.11a/b/g (legacy)"
                    4 -> "802.11n (Wi-Fi 4)"
                    5 -> "802.11ac (Wi-Fi 5)"
                    6 -> "802.11ax (Wi-Fi 6)"
                    7 -> "802.11ad"
                    8 -> "802.11be (Wi-Fi 7)"
                    else -> null
                }
            } else {
                null
            },
            macRandomisationNote = "Apps cannot read the real Wi-Fi MAC since Android 6; " +
                "Android 10+ also uses a per-SSID randomised MAC by default. " +
                "If an address below is EUI-64 derived, its MAC is the randomised one.",
            locationPermissionGranted = hasLocation,
        )
    }

    private fun bandOf(freq: Int) = when (freq) {
        in 2400..2500 -> "2.4 GHz"
        in 4900..5900 -> "5 GHz"
        in 5925..7125 -> "6 GHz"
        in 57000..71000 -> "60 GHz"
        else -> "unknown"
    }

    private fun channelOf(freq: Int): Int? = when {
        freq == 2484 -> 14
        freq in 2412..2472 -> (freq - 2412) / 5 + 1
        freq in 5160..5885 -> (freq - 5000) / 5
        freq in 5955..7115 -> (freq - 5955) / 5 + 1
        else -> null
    }

    private fun collectDhcpV4(): DhcpV4Lease? {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
        val d = runCatching { wm.dhcpInfo }.getOrNull() ?: return null
        if (d.ipAddress == 0 && d.gateway == 0 && d.serverAddress == 0) return null
        val mask = intToIpv4(d.netmask)
        return DhcpV4Lease(
            ipAddress = intToIpv4(d.ipAddress),
            gateway = intToIpv4(d.gateway),
            netmask = mask,
            prefixLength = Integer.bitCount(d.netmask),
            dns1 = intToIpv4(d.dns1),
            dns2 = intToIpv4(d.dns2),
            serverAddress = intToIpv4(d.serverAddress),
            leaseDurationSeconds = d.leaseDuration,
        )
    }

    /** `DhcpInfo` stores addresses little-endian, exactly like `WifiInfo.getIpAddress()`. */
    private fun intToIpv4(value: Int): String =
        "${value and 0xFF}.${(value shr 8) and 0xFF}.${(value shr 16) and 0xFF}.${(value shr 24) and 0xFF}"

    private fun collectTelephony(): TelephonySummary? {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return null
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
        val type = if (granted) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) dataNetworkTypeName(tm.dataNetworkType) else null
            }.getOrNull()
        } else {
            null
        }
        val operator = runCatching { tm.networkOperatorName }.getOrNull()?.takeIf { it.isNotBlank() }
        val simOperator = runCatching { tm.simOperator }.getOrNull()?.takeIf { it.isNotBlank() }
        if (operator == null && simOperator == null && type == null) return null
        return TelephonySummary(
            operatorName = operator,
            simOperator = simOperator,
            dataNetworkType = type,
            roaming = runCatching { tm.isNetworkRoaming }.getOrNull(),
            permissionGranted = granted,
        )
    }

    private fun dataNetworkTypeName(type: Int) = when (type) {
        TelephonyManager.NETWORK_TYPE_LTE -> "LTE"
        TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
        TelephonyManager.NETWORK_TYPE_HSPAP -> "HSPA+"
        TelephonyManager.NETWORK_TYPE_HSPA -> "HSPA"
        TelephonyManager.NETWORK_TYPE_UMTS -> "UMTS"
        TelephonyManager.NETWORK_TYPE_EDGE -> "EDGE"
        TelephonyManager.NETWORK_TYPE_GPRS -> "GPRS"
        TelephonyManager.NETWORK_TYPE_IWLAN -> "IWLAN (Wi-Fi calling)"
        TelephonyManager.NETWORK_TYPE_UNKNOWN -> null
        else -> "type $type"
    }

    // ---- autoconfiguration summary -------------------------------------------------------

    private fun summariseAutoconf(interfaces: List<InterfaceInfo>, networks: List<NetworkInfo>): AutoconfSummary {
        val v6 = interfaces.flatMap { it.addresses }.filter { it.isV6 }
        val routable = v6.filter {
            it.analysis.addressClass == AddressClass.GLOBAL || it.analysis.addressClass == AddressClass.PRIVATE
        }
        val prefixes = routable.map { it.analysis.networkPrefix }.distinct()
        val routers = networks.flatMap { it.routes }
            .filter { it.isDefault && it.gateway?.contains(':') == true }
            .mapNotNull { it.gateway }
            .distinct()
        val rdnss = networks.flatMap { it.dnsServers }.filter { it.contains(':') }.distinct()
        val nat64 = networks.mapNotNull { it.nat64Prefix }.distinct()

        val hasTemp = routable.any { it.analysis.stability == Stability.TEMPORARY }
        val hasStable = routable.any { it.analysis.stability == Stability.STABLE }
        val hasEui64 = v6.any { it.analysis.iid?.kind == IidKind.EUI64_UNIVERSAL }

        val findings = mutableListOf<Finding>()
        if (routable.isEmpty()) {
            findings += Finding(
                "No usable IPv6 address",
                "Only link-local addresses are present. Either no router is sending Router Advertisements " +
                    "with a prefix, or the RA carries no autonomous (A) flag.",
                Level.WARN,
            )
        } else {
            findings += Finding(
                "IPv6 prefixes configured",
                prefixes.joinToString(", "),
                Level.OK,
            )
        }
        if (routers.isEmpty() && routable.isNotEmpty()) {
            findings += Finding(
                "No IPv6 default route",
                "Addresses exist but there is no ::/0 route, so nothing off-link is reachable over IPv6.",
                Level.ERROR,
            )
        } else if (routers.isNotEmpty()) {
            findings += Finding(
                "Default router (from Router Advertisements)",
                routers.joinToString(", ") + " — a link-local next hop is normal and correct for IPv6.",
                Level.OK,
            )
        }
        findings += Finding(
            "DHCPv6",
            "Android has never shipped a DHCPv6 client (AOSP issue 32621): there is no IA_NA address " +
                "assignment and no DHCPv6 options. Every IPv6 address here came from SLAAC, and DNS " +
                "servers came from the RA's RDNSS option (RFC 8106)." +
                if (rdnss.isEmpty()) " No IPv6 DNS server was learned, which usually means the RA has no RDNSS option." else "",
            if (rdnss.isEmpty() && routable.isNotEmpty()) Level.WARN else Level.INFO,
        )
        if (hasTemp && hasStable) {
            findings += Finding(
                "Privacy addressing active",
                "Both a stable RFC 7217 address (used for inbound and for listening sockets) and a rotating " +
                    "RFC 8981 temporary address (used as the source for outbound connections) are present.",
                Level.OK,
            )
        } else if (routable.isNotEmpty() && !hasTemp) {
            findings += Finding(
                "No temporary address",
                "Outbound connections will use a long-lived source address, which lets remote servers " +
                    "correlate your traffic over time.",
                Level.WARN,
            )
        }
        if (hasEui64) {
            findings += Finding(
                "MAC-derived address present",
                "A modified EUI-64 identifier exposes the interface's hardware address in every packet.",
                Level.WARN,
            )
        }
        if (nat64.isNotEmpty()) {
            findings += Finding(
                "NAT64/464XLAT",
                "Android reports a NAT64 prefix: " + nat64.joinToString(", ") +
                    ". IPv4 traffic is translated over an IPv6-only link, and the CLAT interface below is the local translator.",
                Level.INFO,
            )
        }
        val ulaOnly = routable.isNotEmpty() && routable.all { it.analysis.addressClass == AddressClass.PRIVATE }
        if (ulaOnly) {
            findings += Finding(
                "ULA only",
                "Only fc00::/7 addresses are configured. ULA is not routed on the Internet, so this gives " +
                    "internal IPv6 connectivity only.",
                Level.WARN,
            )
        }
        return AutoconfSummary(prefixes, routers, hasTemp, hasStable, hasEui64, rdnss, nat64, findings)
    }

    // ---- capability tables ---------------------------------------------------------------

    private class Def(val value: Int, val name: String, val minSdk: Int = Build.VERSION_CODES.O) {
        fun supported() = Build.VERSION.SDK_INT >= minSdk
    }

    private val TRANSPORTS = buildList {
        add(Def(NetworkCapabilities.TRANSPORT_CELLULAR, "CELLULAR"))
        add(Def(NetworkCapabilities.TRANSPORT_WIFI, "WIFI"))
        add(Def(NetworkCapabilities.TRANSPORT_BLUETOOTH, "BLUETOOTH"))
        add(Def(NetworkCapabilities.TRANSPORT_ETHERNET, "ETHERNET"))
        add(Def(NetworkCapabilities.TRANSPORT_VPN, "VPN"))
        add(Def(NetworkCapabilities.TRANSPORT_WIFI_AWARE, "WIFI_AWARE"))
        add(Def(NetworkCapabilities.TRANSPORT_LOWPAN, "LOWPAN", Build.VERSION_CODES.O_MR1))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Def(NetworkCapabilities.TRANSPORT_USB, "USB", Build.VERSION_CODES.S))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            add(Def(NetworkCapabilities.TRANSPORT_THREAD, "THREAD", Build.VERSION_CODES.UPSIDE_DOWN_CAKE))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            add(Def(NetworkCapabilities.TRANSPORT_SATELLITE, "SATELLITE", Build.VERSION_CODES.VANILLA_ICE_CREAM))
        }
    }

    private val CAPABILITIES = buildList {
        add(Def(NetworkCapabilities.NET_CAPABILITY_INTERNET, "INTERNET"))
        add(Def(NetworkCapabilities.NET_CAPABILITY_VALIDATED, "VALIDATED"))
        add(Def(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL, "CAPTIVE_PORTAL"))
        add(Def(NetworkCapabilities.NET_CAPABILITY_NOT_METERED, "NOT_METERED"))
        add(Def(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED, "NOT_RESTRICTED"))
        add(Def(NetworkCapabilities.NET_CAPABILITY_NOT_VPN, "NOT_VPN"))
        add(Def(NetworkCapabilities.NET_CAPABILITY_TRUSTED, "TRUSTED"))
        add(Def(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING, "NOT_ROAMING", Build.VERSION_CODES.P))
        add(Def(NetworkCapabilities.NET_CAPABILITY_NOT_CONGESTED, "NOT_CONGESTED", Build.VERSION_CODES.P))
        add(Def(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED, "NOT_SUSPENDED", Build.VERSION_CODES.P))
        add(Def(NetworkCapabilities.NET_CAPABILITY_FOREGROUND, "FOREGROUND", Build.VERSION_CODES.P))
        add(Def(NetworkCapabilities.NET_CAPABILITY_MMS, "MMS"))
        add(Def(NetworkCapabilities.NET_CAPABILITY_SUPL, "SUPL"))
        add(Def(NetworkCapabilities.NET_CAPABILITY_DUN, "DUN"))
        add(Def(NetworkCapabilities.NET_CAPABILITY_IMS, "IMS"))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            add(Def(NetworkCapabilities.NET_CAPABILITY_TEMPORARILY_NOT_METERED, "TEMPORARILY_NOT_METERED", Build.VERSION_CODES.R))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Def(NetworkCapabilities.NET_CAPABILITY_ENTERPRISE, "ENTERPRISE", Build.VERSION_CODES.S))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Def(NetworkCapabilities.NET_CAPABILITY_PRIORITIZE_LATENCY, "PRIORITIZE_LATENCY", Build.VERSION_CODES.TIRAMISU))
            add(Def(NetworkCapabilities.NET_CAPABILITY_PRIORITIZE_BANDWIDTH, "PRIORITIZE_BANDWIDTH", Build.VERSION_CODES.TIRAMISU))
        }
    }

    companion object {
        /** True when the address is one Android would pick as a source for Internet traffic. */
        fun isInternetCapable(entry: AddressEntry): Boolean =
            entry.analysis.addressClass == AddressClass.GLOBAL &&
                entry.flags?.let { it and dev.ipv6info.netinfo.ip.AddressFlags.DEPRECATED == 0 } != false

        fun isIpv4(addr: InetAddress) = addr is Inet4Address
    }
}
