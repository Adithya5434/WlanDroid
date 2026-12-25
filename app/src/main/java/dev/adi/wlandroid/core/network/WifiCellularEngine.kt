package dev.adi.wlandroid.core.network

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthNr
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import dev.adi.wlandroid.core.model.CellularStatus
import dev.adi.wlandroid.core.model.WifiAccessPoint
import dev.adi.wlandroid.core.model.WifiStatus
import dev.adi.wlandroid.core.oui.OuiLookupEngine
import java.net.Inet6Address
import java.net.NetworkInterface

class WifiCellularEngine(private val context: Context) {

    private val wifiManager: WifiManager
        get() = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    fun hasWifiScanPermission(): Boolean {
        val fineLoc = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return if (Build.VERSION.SDK_INT >= 33) {
            val nearby = ContextCompat.checkSelfPermission(
                context, Manifest.permission.NEARBY_WIFI_DEVICES
            ) == PackageManager.PERMISSION_GRANTED
            nearby || fineLoc
        } else {
            fineLoc
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun getCurrentWifiStatus(
        networkInfoProvider: NetworkInfoProvider,
        ouiLookup: OuiLookupEngine? = null
    ): WifiStatus {
        val summary = networkInfoProvider.getNetworkSummary()
        val info = runCatching { wifiManager.connectionInfo }.getOrNull()
        val dhcp = runCatching { wifiManager.dhcpInfo }.getOrNull()
        val freq = info?.frequency ?: 0
        val rawSsid = info?.ssid?.removeSurrounding("\"")
        val ssid = when {
            !rawSsid.isNullOrBlank() && rawSsid != "<unknown ssid>" -> rawSsid
            !summary.ssid.isNullOrBlank() -> summary.ssid
            !hasWifiScanPermission() -> "Permission Needed in Settings"
            else -> "Not Connected"
        }
        val bssid = info?.bssid?.takeIf { it != "02:00:00:00:00:00" && it != "00:00:00:00:00:00" }
            ?: summary.bssid
        val bssidVendor = resolveMacVendor(bssid, ouiLookup)
        val rssi = info?.rssi?.takeIf { it in -120..-1 } ?: -100
        val signalPct = if (rssi <= -100) 0 else ((rssi + 100) * 100 / 65).coerceIn(0, 100)
        val signalQual = when {
            rssi <= -100 -> "No Signal"
            rssi >= -55 -> "Excellent ($signalPct%)"
            rssi >= -67 -> "Good ($signalPct%)"
            rssi >= -78 -> "Fair ($signalPct%)"
            else -> "Weak ($signalPct%)"
        }

        val linkSpeed = info?.linkSpeed?.coerceAtLeast(0) ?: 0
        val rxSpeed = if (Build.VERSION.SDK_INT >= 29) info?.rxLinkSpeedMbps?.takeIf { it >= 0 } ?: linkSpeed else linkSpeed
        val txSpeed = if (Build.VERSION.SDK_INT >= 29) info?.txLinkSpeedMbps?.takeIf { it >= 0 } ?: linkSpeed else linkSpeed
        val maxRx = if (Build.VERSION.SDK_INT >= 30) info?.maxSupportedRxLinkSpeedMbps?.takeIf { it > 0 } else null
        val maxTx = if (Build.VERSION.SDK_INT >= 30) info?.maxSupportedTxLinkSpeedMbps?.takeIf { it > 0 } else null

        val stdLabel = if (Build.VERSION.SDK_INT >= 30) {
            wifiStandardName(info?.wifiStandard ?: ScanResult.WIFI_STANDARD_UNKNOWN)
        } else "Wi-Fi"

        val (channel, band) = frequencyToChannelAndBand(freq)

        // Match connected BSSID against cached scanResults for channel width & security fallback
        val matchedScan = if (hasWifiScanPermission() && !bssid.isNullOrBlank()) {
            runCatching { wifiManager.scanResults }.getOrDefault(emptyList())
                .firstOrNull { it.BSSID.equals(bssid, ignoreCase = true) }
        } else null

        val chWidthMhz = matchedScan?.let { scanWidthMhz(it) }
        val channelWidthLabel = chWidthMhz?.let { "$it MHz" } ?: "Auto"

        val securityLabel = resolveConnectedSecurity(info, matchedScan)

        val maskFromCidr = summary.cidrPrefix.takeIf { it in 1..32 }?.let { prefix ->
            val maskLong = (-1L shl (32 - prefix)) and 0xFFFFFFFFL
            NetworkInfoProvider.longToIp(maskLong)
        }
        val subnetMask = dhcp?.netmask?.takeIf { it != 0 }?.let {
            NetworkInfoProvider.intToIpLittleEndian(it)
        } ?: maskFromCidr

        val dhcpServer = dhcp?.serverAddress?.takeIf { it != 0 }?.let {
            NetworkInfoProvider.intToIpLittleEndian(it)
        }
        val leaseSec = dhcp?.leaseDuration?.takeIf { it > 0 }

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val wifiIpv6 = runCatching {
            val active = cm.activeNetwork
            val caps = active?.let { cm.getNetworkCapabilities(it) }
            val lp = if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                cm.getLinkProperties(active)
            } else {
                @Suppress("DEPRECATION")
                cm.allNetworks.firstOrNull { net ->
                    cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                }?.let { cm.getLinkProperties(it) }
            }
            lp?.linkAddresses
                ?.mapNotNull { it.address as? Inet6Address }
                ?.firstOrNull { !it.isLinkLocalAddress && !it.isLoopbackAddress }
                ?.hostAddress
                ?.substringBefore("%")
                ?: lp?.linkAddresses
                    ?.mapNotNull { it.address as? Inet6Address }
                    ?.firstOrNull()
                    ?.hostAddress
                    ?.substringBefore("%")
        }.getOrNull()

        val hwMac = runCatching {
            info?.macAddress?.takeIf { it != "02:00:00:00:00:00" && it.isNotBlank() }
                ?: summary.interfaceName.takeIf { it.startsWith("wlan") }?.let { ifName ->
                    NetworkInterface.getByName(ifName)?.hardwareAddress
                        ?.joinToString(":") { "%02X".format(it) }
                }
        }.getOrNull() ?: "Randomized (Android Privacy)"

        val connected = (info != null && info.networkId != -1 && freq > 0) ||
            summary.transportLabel.startsWith("Wi-Fi")

        return WifiStatus(
            isConnected = connected,
            ssid = ssid,
            bssid = bssid,
            bssidVendor = bssidVendor,
            rssiDbm = rssi,
            signalPercent = signalPct,
            signalQuality = signalQual,
            linkSpeedMbps = linkSpeed,
            rxLinkSpeedMbps = rxSpeed,
            txLinkSpeedMbps = txSpeed,
            maxRxLinkSpeedMbps = maxRx,
            maxTxLinkSpeedMbps = maxTx,
            frequencyMhz = freq,
            channel = channel,
            bandLabel = band,
            channelWidthLabel = channelWidthLabel,
            standardLabel = stdLabel,
            securityLabel = securityLabel,
            ipAddress = summary.localIpv4.takeIf { it != "0.0.0.0" },
            subnetMask = subnetMask,
            gatewayIp = summary.gatewayIp ?: dhcp?.gateway?.takeIf { it != 0 }?.let {
                NetworkInfoProvider.intToIpLittleEndian(it)
            },
            dnsServers = summary.dnsServers,
            dhcpServerIp = dhcpServer,
            leaseDurationSec = leaseSec,
            ipv6Address = wifiIpv6,
            deviceMacAddress = hwMac,
            isHiddenSsid = info?.hiddenSSID == true
        )
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun scanNearbyAccessPoints(
        triggerFreshScan: Boolean = true,
        ouiLookup: OuiLookupEngine? = null
    ): List<WifiAccessPoint> {
        if (!hasWifiScanPermission()) return emptyList()
        if (triggerFreshScan) {
            runCatching { wifiManager.startScan() }
        }
        val results = runCatching { wifiManager.scanResults }.getOrDefault(emptyList())
        return results.map { sr ->
            val (ch, band) = frequencyToChannelAndBand(sr.frequency)
            val widthMhz = scanWidthMhz(sr)
            val std = if (Build.VERSION.SDK_INT >= 30) wifiStandardName(sr.wifiStandard) else "Wi-Fi"
            val ssidStr = if (Build.VERSION.SDK_INT >= 33) {
                sr.wifiSsid?.toString()?.removeSurrounding("\"")?.ifBlank { "<Hidden SSID>" } ?: "<Hidden SSID>"
            } else {
                sr.SSID?.ifBlank { "<Hidden SSID>" } ?: "<Hidden SSID>"
            }
            val bssidStr = sr.BSSID ?: ""
            WifiAccessPoint(
                ssid = ssidStr,
                bssid = bssidStr,
                rssiDbm = sr.level,
                frequencyMhz = sr.frequency,
                channel = ch,
                bandLabel = band,
                channelWidthMhz = widthMhz,
                security = parseSecurityCapabilities(sr.capabilities ?: ""),
                standardLabel = std,
                vendor = resolveMacVendor(bssidStr, ouiLookup)
            )
        }.sortedByDescending { it.rssiDbm }
    }

    @SuppressLint("MissingPermission")
    fun getCellularStatus(): CellularStatus {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        val hasPhoneState = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        val hasLocation = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val carrier = tm.networkOperatorName?.ifBlank { "No SIM / Unavailable" } ?: "Unavailable"
        val mccMnc = tm.networkOperator?.ifBlank { "--" } ?: "--"
        val roaming = runCatching { tm.isNetworkRoaming }.getOrDefault(false)

        val netType = if (hasPhoneState) {
            runCatching { networkTypeLabel(tm.dataNetworkType) }.getOrDefault("Unknown")
        } else {
            "Permission Needed"
        }

        var dbm: Int? = null
        var level = 0
        if (hasLocation) {
            runCatching {
                val cell = tm.allCellInfo?.firstOrNull { it.isRegistered }
                when {
                    Build.VERSION.SDK_INT >= 29 && cell is CellInfoNr -> {
                        val strength = cell.cellSignalStrength as? CellSignalStrengthNr
                        dbm = strength?.ssRsrp ?: strength?.dbm
                        level = strength?.level ?: 0
                    }
                    cell is CellInfoLte -> {
                        dbm = cell.cellSignalStrength.rsrp.takeIf { it != Int.MAX_VALUE }
                            ?: cell.cellSignalStrength.dbm
                        level = cell.cellSignalStrength.level
                    }
                    cell is CellInfoWcdma -> {
                        dbm = cell.cellSignalStrength.dbm
                        level = cell.cellSignalStrength.level
                    }
                }
            }
        }

        return CellularStatus(
            hasPermission = hasPhoneState || hasLocation,
            carrierName = carrier,
            mccMnc = mccMnc,
            networkType = netType,
            signalDbm = dbm,
            signalLevel = level,
            isRoaming = roaming
        )
    }

    private fun resolveMacVendor(mac: String?, ouiLookup: OuiLookupEngine?): String? {
        if (mac.isNullOrBlank()) return null
        val vendor = ouiLookup?.lookupVendor(mac)
        if (!vendor.isNullOrBlank()) return vendor
        val hex = mac.replace(":", "").replace("-", "").uppercase()
        if (hex.length >= 2) {
            val firstOctet = hex.substring(0, 2).toIntOrNull(16)
            if (firstOctet != null && (firstOctet and 0x02) != 0) {
                return "Virtual / Randomized MAC"
            }
        }
        return null
    }

    private fun resolveConnectedSecurity(info: WifiInfo?, matchedScan: ScanResult?): String {
        if (Build.VERSION.SDK_INT >= 31 && info != null) {
            val label = when (info.currentSecurityType) {
                WifiInfo.SECURITY_TYPE_OPEN -> "Open"
                WifiInfo.SECURITY_TYPE_WEP -> "WEP"
                WifiInfo.SECURITY_TYPE_PSK -> "WPA2-PSK"
                WifiInfo.SECURITY_TYPE_EAP -> "WPA2-EAP"
                WifiInfo.SECURITY_TYPE_SAE -> "WPA3-SAE"
                WifiInfo.SECURITY_TYPE_OWE -> "Enhanced Open (OWE)"
                WifiInfo.SECURITY_TYPE_WAPI_PSK -> "WAPI-PSK"
                WifiInfo.SECURITY_TYPE_WAPI_CERT -> "WAPI-CERT"
                WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE -> "WPA3-Enterprise"
                WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE_192_BIT -> "WPA3-Enterprise 192-bit"
                else -> null
            }
            if (label != null) return label
        }
        return matchedScan?.capabilities?.let { parseSecurityCapabilities(it) } ?: "--"
    }

    private fun scanWidthMhz(sr: ScanResult): Int = when (sr.channelWidth) {
        ScanResult.CHANNEL_WIDTH_20MHZ -> 20
        ScanResult.CHANNEL_WIDTH_40MHZ -> 40
        ScanResult.CHANNEL_WIDTH_80MHZ -> 80
        ScanResult.CHANNEL_WIDTH_160MHZ -> 160
        else -> if (Build.VERSION.SDK_INT >= 33 && sr.channelWidth == ScanResult.CHANNEL_WIDTH_320MHZ) 320 else 20
    }

    private fun parseSecurityCapabilities(caps: String): String = when {
        "SAE" in caps || "WPA3" in caps -> "WPA3"
        "WPA2" in caps || "PSK" in caps -> "WPA2"
        "WPA" in caps -> "WPA"
        "WEP" in caps -> "WEP"
        "OWE" in caps -> "OWE"
        else -> "Open"
    }

    private fun wifiStandardName(standard: Int): String = when (standard) {
        ScanResult.WIFI_STANDARD_LEGACY -> "802.11a/b/g"
        ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4 (11n)"
        ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5 (11ac)"
        ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6 (11ax)"
        else -> if (Build.VERSION.SDK_INT >= 33 && standard == ScanResult.WIFI_STANDARD_11BE) {
            "Wi-Fi 7 (11be)"
        } else "Wi-Fi"
    }

    private fun networkTypeLabel(type: Int): String = when (type) {
        TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
        TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
        TelephonyManager.NETWORK_TYPE_HSPAP,
        TelephonyManager.NETWORK_TYPE_HSPA,
        TelephonyManager.NETWORK_TYPE_HSDPA,
        TelephonyManager.NETWORK_TYPE_HSUPA -> "3G HSPA+"
        TelephonyManager.NETWORK_TYPE_UMTS -> "3G UMTS"
        TelephonyManager.NETWORK_TYPE_EDGE -> "2G EDGE"
        TelephonyManager.NETWORK_TYPE_GPRS -> "2G GPRS"
        TelephonyManager.NETWORK_TYPE_UNKNOWN -> "Unknown"
        else -> "Cellular ($type)"
    }

    companion object {
        fun frequencyToChannelAndBand(freqMhz: Int): Pair<Int, String> {
            return when (freqMhz) {
                in 2412..2472 -> ((freqMhz - 2407) / 5) to "2.4 GHz"
                2484 -> 14 to "2.4 GHz"
                in 5160..5885 -> ((freqMhz - 5000) / 5) to "5 GHz"
                in 5955..7115 -> ((freqMhz - 5950) / 5) to "6 GHz"
                else -> 0 to "--"
            }
        }
    }
}
