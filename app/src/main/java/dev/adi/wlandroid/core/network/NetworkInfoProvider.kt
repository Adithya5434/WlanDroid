package dev.adi.wlandroid.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.WifiManager
import dev.adi.wlandroid.core.model.InterfaceInfo
import dev.adi.wlandroid.core.model.NetworkSummary
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface
import kotlin.math.min

class NetworkInfoProvider(private val context: Context) {

    private fun isMobileOrTunInterface(name: String): Boolean {
        val n = name.lowercase()
        return n.startsWith("rmnet") ||
            n.startsWith("v4-rmnet") ||
            n.startsWith("ccmni") ||
            n.startsWith("pdp") ||
            n.startsWith("wwan") ||
            n.startsWith("mobile") ||
            n.startsWith("seth") ||
            n.startsWith("clat") ||
            n.startsWith("dummy")
    }

    fun getAvailableScanNetworks(): List<NetworkSummary> {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeSummary = getNetworkSummary()
        val summaries = mutableListOf<NetworkSummary>()
        val seenKeys = mutableSetOf<String>()

        // Gather LinkProperties & cellular flags from all registered ConnectivityManager networks
        val linkPropsByIface = mutableMapOf<String, LinkProperties>()
        val cellularIfaces = mutableSetOf<String>()
        runCatching {
            @Suppress("DEPRECATION")
            cm.allNetworks.forEach { net ->
                val lp = cm.getLinkProperties(net) ?: return@forEach
                val caps = cm.getNetworkCapabilities(net)
                lp.interfaceName?.let { ifName ->
                    linkPropsByIface[ifName] = lp
                    if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true &&
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI).not() &&
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET).not()
                    ) {
                        cellularIfaces.add(ifName)
                    }
                }
            }
        }

        val activeAllowed = activeSummary.localIpv4 != "0.0.0.0" &&
            !activeSummary.transportLabel.startsWith("Mobile Data") &&
            !activeSummary.transportLabel.startsWith("Offline") &&
            !activeSummary.transportLabel.startsWith("VPN") &&
            !isMobileOrTunInterface(activeSummary.interfaceName) &&
            activeSummary.interfaceName !in cellularIfaces

        if (activeAllowed) {
            summaries.add(activeSummary)
            seenKeys.add("${activeSummary.interfaceName}:${activeSummary.localIpv4}")
        }

        val enumIfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull()
        if (enumIfaces != null) {
            while (enumIfaces.hasMoreElements()) {
                val nif = enumIfaces.nextElement()
                val name = nif.name ?: continue
                if (!runCatching { nif.isUp }.getOrDefault(false) || runCatching { nif.isLoopback }.getOrDefault(false)) {
                    continue
                }
                if (isMobileOrTunInterface(name) || name in cellularIfaces) continue
                if (name.startsWith("tun") || name.startsWith("wg") || name.startsWith("ppp")) continue

                val ifaceAddr = nif.interfaceAddresses.firstOrNull { it.address is Inet4Address } ?: continue
                val ip = ifaceAddr.address.hostAddress ?: continue
                val key = "$name:$ip"
                if (!seenKeys.add(key)) continue

                val rawPrefix = ifaceAddr.networkPrefixLength.toInt().takeIf { it in 8..32 } ?: 24
                val scanPrefix = rawPrefix.coerceAtLeast(20)
                val lp = linkPropsByIface[name]
                val gw = extractGateway(lp) ?: if (name.startsWith("swlan") || name.startsWith("ap")) ip else null
                val dns = lp?.dnsServers?.mapNotNull { it.hostAddress } ?: emptyList()

                val label = when {
                    name.startsWith("wlan") -> "Wi-Fi ($name)"
                    name.startsWith("swlan") || name.startsWith("ap") -> "Hotspot ($name)"
                    name.startsWith("rndis") || name.startsWith("usb") -> "USB Tether ($name)"
                    name.startsWith("eth") -> "Ethernet ($name)"
                    name.startsWith("tun") || name.startsWith("wg") || name.startsWith("ppp") -> "VPN ($name)"
                    else -> name
                }

                summaries.add(
                    NetworkSummary(
                        interfaceName = name,
                        transportLabel = label,
                        ssid = if (name == activeSummary.interfaceName) activeSummary.ssid else null,
                        bssid = if (name == activeSummary.interfaceName) activeSummary.bssid else null,
                        localIpv4 = ip,
                        cidrPrefix = scanPrefix,
                        subnetCidr = computeNetworkAddress(ip, scanPrefix) + "/$scanPrefix",
                        gatewayIp = gw,
                        dnsServers = dns,
                        isVpnActive = name.startsWith("tun") || name.startsWith("wg")
                    )
                )
            }
        }

        return summaries
    }

    fun getNetworkSummary(): NetworkSummary {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val linkProps = activeNetwork?.let { cm.getLinkProperties(it) }

        val isVpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val ifaceName = linkProps?.interfaceName ?: "wlan0"
        val transportLabel = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi ($ifaceName)"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet ($ifaceName)"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data ($ifaceName)"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN ($ifaceName)"
            else -> "Network ($ifaceName)"
        }

        val (localIp, prefix) = extractLocalIpv4(linkProps)
        val gateway = extractGateway(linkProps)
        val dnsList = linkProps?.dnsServers?.mapNotNull { it.hostAddress } ?: emptyList()

        val wifiInfo = runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            wm.connectionInfo
        }.getOrNull()

        val rawSsid = wifiInfo?.ssid?.removeSurrounding("\"")
        val ssid = if (rawSsid.isNullOrBlank() || rawSsid == "<unknown ssid>") null else rawSsid
        val bssid = wifiInfo?.bssid?.takeIf { it != "02:00:00:00:00:00" }

        val effectiveIp = localIp ?: findFallbackLocalIpv4() ?: "0.0.0.0"
        val effectivePrefix = if (localIp != null) prefix.coerceIn(20, 32) else 24
        val subnetCidr = computeNetworkAddress(effectiveIp, effectivePrefix) + "/$effectivePrefix"

        return NetworkSummary(
            interfaceName = ifaceName,
            transportLabel = transportLabel,
            ssid = ssid,
            bssid = bssid,
            localIpv4 = effectiveIp,
            cidrPrefix = effectivePrefix,
            subnetCidr = subnetCidr,
            gatewayIp = gateway,
            dnsServers = dnsList,
            isVpnActive = isVpn
        )
    }

    fun getAllInterfaces(): List<InterfaceInfo> {
        val result = mutableListOf<InterfaceInfo>()
        val enumIfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull()
            ?: return emptyList()
        while (enumIfaces.hasMoreElements()) {
            val nif = enumIfaces.nextElement()
            val ipv4 = mutableListOf<String>()
            val ipv6 = mutableListOf<String>()
            val addrs = nif.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                when (addr) {
                    is Inet4Address -> addr.hostAddress?.let { ipv4.add(it) }
                    is Inet6Address -> addr.hostAddress?.substringBefore("%")?.let { ipv6.add(it) }
                }
            }
            val macBytes = runCatching { nif.hardwareAddress }.getOrNull()
            val macStr = macBytes?.joinToString(":") { "%02X".format(it) }
            val name = nif.name ?: "unknown"
            result.add(
                InterfaceInfo(
                    name = name,
                    displayName = nif.displayName ?: name,
                    isUp = runCatching { nif.isUp }.getOrDefault(false),
                    isLoopback = runCatching { nif.isLoopback }.getOrDefault(false),
                    isVpn = name.startsWith("tun") || name.startsWith("ppp") || name.startsWith("wg"),
                    mtu = runCatching { nif.mtu }.getOrDefault(0),
                    macAddress = macStr,
                    ipv4Addresses = ipv4,
                    ipv6Addresses = ipv6
                )
            )
        }
        return result.sortedWith(compareByDescending<InterfaceInfo> { it.isUp }.thenBy { it.name })
    }

    fun getTrafficBytes(): Pair<Long, Long> {
        val rx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
        val tx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
        return rx to tx
    }

    private fun extractLocalIpv4(linkProps: LinkProperties?): Pair<String?, Int> {
        val linkAddr = linkProps?.linkAddresses?.firstOrNull { it.address is Inet4Address }
        val ip = linkAddr?.address?.hostAddress
        val prefix = linkAddr?.prefixLength ?: 24
        return ip to prefix
    }

    private fun extractGateway(linkProps: LinkProperties?): String? {
        val routeGateway = linkProps?.routes?.firstOrNull { route ->
            route.isDefaultRoute && route.gateway is Inet4Address
        }?.gateway?.hostAddress
        if (!routeGateway.isNullOrBlank()) return routeGateway

        return runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val gwInt = wm.dhcpInfo?.gateway ?: 0
            if (gwInt == 0) null else intToIpLittleEndian(gwInt)
        }.getOrNull()
    }

    private fun findFallbackLocalIpv4(): String? {
        val enumIfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull()
            ?: return null
        while (enumIfaces.hasMoreElements()) {
            val nif = enumIfaces.nextElement()
            val name = nif.name ?: ""
            if (!runCatching { nif.isUp }.getOrDefault(false) || nif.isLoopback || isMobileOrTunInterface(name)) continue
            val addrs = nif.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    return addr.hostAddress
                }
            }
        }
        return null
    }

    companion object {
        fun ipToLong(ip: String): Long {
            val parts = ip.trim().split(".")
            if (parts.size != 4) return 0L
            var res = 0L
            for (p in parts) {
                val octet = p.toIntOrNull()?.coerceIn(0, 255) ?: return 0L
                res = (res shl 8) or octet.toLong()
            }
            return res
        }

        fun longToIp(value: Long): String {
            return "${(value shr 24) and 0xFF}.${(value shr 16) and 0xFF}.${(value shr 8) and 0xFF}.${value and 0xFF}"
        }

        fun intToIpLittleEndian(value: Int): String {
            return "${value and 0xFF}.${(value shr 8) and 0xFF}.${(value shr 16) and 0xFF}.${(value shr 24) and 0xFF}"
        }

        fun computeNetworkAddress(ip: String, prefix: Int): String {
            val safePrefix = prefix.coerceIn(0, 32)
            val mask = if (safePrefix == 0) 0L else (-1L shl (32 - safePrefix)) and 0xFFFFFFFFL
            val net = ipToLong(ip) and mask
            return longToIp(net)
        }

        fun expandTargetHosts(input: String, maxHosts: Int = 1024): List<String> {
            val trimmed = input.trim()
            if (trimmed.contains("/")) {
                val parts = trimmed.split("/", limit = 2)
                val baseIp = parts[0].trim()
                val prefix = parts[1].trim().toIntOrNull()?.coerceIn(8, 32) ?: 24
                val mask = if (prefix == 0) 0L else (-1L shl (32 - prefix)) and 0xFFFFFFFFL
                val net = ipToLong(baseIp) and mask
                val hostBits = 32 - prefix
                val total = if (hostBits >= 31) maxHosts.toLong() else (1L shl hostBits)
                if (prefix >= 31) {
                    return (0 until total.toInt()).map { longToIp(net + it) }
                }
                val usableCount = min((total - 2).coerceAtLeast(1L), maxHosts.toLong()).toInt()
                return (1..usableCount).map { longToIp(net + it) }
            } else if (trimmed.contains("-")) {
                val parts = trimmed.split("-", limit = 2)
                val start = ipToLong(parts[0].trim())
                val endPart = parts[1].trim()
                val end = if (endPart.contains(".")) {
                    ipToLong(endPart)
                } else {
                    val lastOctet = endPart.toIntOrNull()?.coerceIn(0, 255) ?: 255
                    (start and 0xFFFFFF00L) or lastOctet.toLong()
                }
                if (end < start) return listOf(parts[0].trim())
                val count = min((end - start + 1), maxHosts.toLong()).toInt()
                return (0 until count).map { longToIp(start + it) }
            }
            return listOf(trimmed)
        }
    }
}
