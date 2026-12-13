package dev.adi.wlandroid.core.network

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.ScanResult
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

    @Suppress("DEPRECATION")
    fun getCurrentWifiStatus(networkInfoProvider: NetworkInfoProvider): WifiStatus {
        val summary = networkInfoProvider.getNetworkSummary()
        val info = runCatching { wifiManager.connectionInfo }.getOrNull()
        val freq = info?.frequency ?: 0
        val rawSsid = info?.ssid?.removeSurrounding("\"")
        val ssid = when {
            !rawSsid.isNullOrBlank() && rawSsid != "<unknown ssid>" -> rawSsid
            !summary.ssid.isNullOrBlank() -> summary.ssid
            else -> "Not Connected / Permission Needed"
        }
        val bssid = info?.bssid?.takeIf { it != "02:00:00:00:00:00" }
        val rssi = info?.rssi?.takeIf { it in -120..-1 } ?: -100
        val linkSpeed = info?.linkSpeed?.coerceAtLeast(0) ?: 0
        val rxSpeed = if (Build.VERSION.SDK_INT >= 29) info?.rxLinkSpeedMbps?.coerceAtLeast(0) ?: linkSpeed else linkSpeed
        val txSpeed = if (Build.VERSION.SDK_INT >= 29) info?.txLinkSpeedMbps?.coerceAtLeast(0) ?: linkSpeed else linkSpeed
        val stdLabel = if (Build.VERSION.SDK_INT >= 30) {
            wifiStandardName(info?.wifiStandard ?: ScanResult.WIFI_STANDARD_UNKNOWN)
        } else "Wi-Fi"

        val (channel, band) = frequencyToChannelAndBand(freq)

        return WifiStatus(
            isConnected = (info != null && info.networkId != -1) || summary.transportLabel == "Wi-Fi",
            ssid = ssid,
            bssid = bssid,
            rssiDbm = rssi,
            linkSpeedMbps = linkSpeed,
            rxLinkSpeedMbps = rxSpeed,
            txLinkSpeedMbps = txSpeed,
            frequencyMhz = freq,
            channel = channel,
            bandLabel = band,
            channelWidthLabel = "Auto",
            standardLabel = stdLabel,
            ipAddress = summary.localIpv4.takeIf { it != "0.0.0.0" },
            gatewayIp = summary.gatewayIp
        )
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun scanNearbyAccessPoints(triggerFreshScan: Boolean = true): List<WifiAccessPoint> {
        if (!hasWifiScanPermission()) return emptyList()
        if (triggerFreshScan) {
            runCatching { wifiManager.startScan() }
        }
        val results = runCatching { wifiManager.scanResults }.getOrDefault(emptyList())
        return results.map { sr ->
            val (ch, band) = frequencyToChannelAndBand(sr.frequency)
            val widthMhz = when (sr.channelWidth) {
                ScanResult.CHANNEL_WIDTH_20MHZ -> 20
                ScanResult.CHANNEL_WIDTH_40MHZ -> 40
                ScanResult.CHANNEL_WIDTH_80MHZ -> 80
                ScanResult.CHANNEL_WIDTH_160MHZ -> 160
                else -> if (Build.VERSION.SDK_INT >= 33 && sr.channelWidth == ScanResult.CHANNEL_WIDTH_320MHZ) 320 else 20
            }
            val std = if (Build.VERSION.SDK_INT >= 30) wifiStandardName(sr.wifiStandard) else "Wi-Fi"
            val ssidStr = if (Build.VERSION.SDK_INT >= 33) {
                sr.wifiSsid?.toString()?.removeSurrounding("\"")?.ifBlank { "<Hidden SSID>" } ?: "<Hidden SSID>"
            } else {
                sr.SSID?.ifBlank { "<Hidden SSID>" } ?: "<Hidden SSID>"
            }
            WifiAccessPoint(
                ssid = ssidStr,
                bssid = sr.BSSID ?: "",
                rssiDbm = sr.level,
                frequencyMhz = sr.frequency,
                channel = ch,
                bandLabel = band,
                channelWidthMhz = widthMhz,
                security = parseSecurityCapabilities(sr.capabilities ?: ""),
                standardLabel = std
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
