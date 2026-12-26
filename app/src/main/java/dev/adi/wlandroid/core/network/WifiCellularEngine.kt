package dev.adi.wlandroid.core.network

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellSignalStrengthNr
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import dev.adi.wlandroid.core.model.CellularStatus
import dev.adi.wlandroid.core.model.WifiAccessPoint
import dev.adi.wlandroid.core.model.WifiStatus
import dev.adi.wlandroid.core.oui.OuiLookupEngine
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface

class WifiCellularEngine(private val context: Context) {

    private val wifiManager: WifiManager
        get() = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private var lastMobileSampleMs: Long = 0L
    private var lastMobileRxBytes: Long = -1L
    private var lastMobileTxBytes: Long = -1L
    private var lastServingCellId: Long? = null
    private var servingCellSinceMs: Long = 0L
    private val cellInfoExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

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
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val hasPhoneState = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        val hasLocation = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val carrier = tm.networkOperatorName?.ifBlank { "No SIM / Unavailable" } ?: "Unavailable"
        val simOpName = runCatching { tm.simOperatorName?.takeIf { it.isNotBlank() && it != carrier } }.getOrNull()
        val countryIso = tm.networkCountryIso?.takeIf { it.isNotBlank() }?.uppercase()
            ?: tm.simCountryIso?.takeIf { it.isNotBlank() }?.uppercase()
            ?: "--"
        val rawOp = tm.networkOperator?.takeIf { it.length >= 5 }
            ?: tm.simOperator?.takeIf { it.length >= 5 }
        val mcc = rawOp?.substring(0, 3) ?: "--"
        val mnc = rawOp?.substring(3) ?: "--"
        val mccMnc = if (rawOp != null) "$mcc-$mnc" else "--"
        val roaming = runCatching { tm.isNetworkRoaming }.getOrDefault(false)

        val netType = if (hasPhoneState) {
            runCatching { networkTypeLabel(tm.dataNetworkType) }.getOrDefault("Unknown")
        } else {
            "Permission Needed"
        }

        val dataState = runCatching {
            when (tm.dataState) {
                TelephonyManager.DATA_CONNECTED -> "Connected"
                TelephonyManager.DATA_CONNECTING -> "Connecting"
                TelephonyManager.DATA_DISCONNECTED -> "Disconnected"
                TelephonyManager.DATA_SUSPENDED -> "Suspended"
                else -> "Unknown"
            }
        }.getOrDefault("--")

        val simState = runCatching {
            when (tm.simState) {
                TelephonyManager.SIM_STATE_READY -> "Ready"
                TelephonyManager.SIM_STATE_ABSENT -> "No SIM"
                TelephonyManager.SIM_STATE_PIN_REQUIRED -> "PIN Locked"
                TelephonyManager.SIM_STATE_PUK_REQUIRED -> "PUK Locked"
                TelephonyManager.SIM_STATE_NETWORK_LOCKED -> "Network Locked"
                else -> "Unknown"
            }
        }.getOrDefault("--")

        var dbm: Int? = null
        var level = 0
        var rsrp: Int? = null
        var rsrq: Int? = null
        var snrDb: Double? = null
        var cqi: Int? = null
        var rssiDbm: Int? = null
        var timingAdv: Int? = null
        var band: String? = null
        var duplexMode: String? = null
        var bandwidthMhz: String? = null
        var arfcn: Int? = null
        var arfcnLabel = "ARFCN"
        var freqDl: Double? = null
        var freqUl: Double? = null
        var tac: Int? = null
        var tacLabel = "TAC"
        var cellId: Long? = null
        var pci: Int? = null
        var pciLabel = "PCI"
        var enbOrGnb: Long? = null
        var enbLabel = "eNB"
        var sectorId: Int? = null
        var neighborCount = 0
        var servingTimeSec: Long? = null

        if (hasLocation) {
            runCatching {
                val allCells = if (Build.VERSION.SDK_INT >= 29) {
                    var fresh: List<android.telephony.CellInfo>? = null
                    val latch = java.util.concurrent.CountDownLatch(1)
                    runCatching {
                        tm.requestCellInfoUpdate(
                            cellInfoExecutor,
                            object : TelephonyManager.CellInfoCallback() {
                                override fun onCellInfo(cellInfo: MutableList<android.telephony.CellInfo>) {
                                    fresh = cellInfo
                                    latch.countDown()
                                }
                                override fun onError(errorCode: Int, detail: Throwable?) {
                                    latch.countDown()
                                }
                            }
                        )
                        latch.await(250, java.util.concurrent.TimeUnit.MILLISECONDS)
                    }
                    fresh?.takeIf { it.isNotEmpty() } ?: tm.allCellInfo.orEmpty()
                } else {
                    tm.allCellInfo.orEmpty()
                }
                neighborCount = allCells.count { !it.isRegistered }
                val cell = allCells.firstOrNull { it.isRegistered } ?: allCells.firstOrNull()
                when {
                    Build.VERSION.SDK_INT >= 29 && cell is CellInfoNr -> {
                        val id = cell.cellIdentity as? CellIdentityNr
                        val ss = cell.cellSignalStrength as? CellSignalStrengthNr
                        rsrp = ss?.ssRsrp?.takeIf { it != Int.MAX_VALUE && it in -156..-31 }
                        rsrq = ss?.ssRsrq?.takeIf { it != Int.MAX_VALUE && it in -43..20 }
                        snrDb = ss?.ssSinr?.takeIf { it != Int.MAX_VALUE && it in -30..50 }?.toDouble()
                        dbm = rsrp ?: ss?.dbm?.takeIf { it != Int.MAX_VALUE }
                        level = ss?.level ?: 0
                        if (Build.VERSION.SDK_INT >= 31) {
                            cqi = runCatching { ss?.csiCqiReport?.firstOrNull()?.takeIf { it in 0..15 } }.getOrNull()
                        }
                        arfcnLabel = "NRARFCN"
                        tacLabel = "TAC"
                        pciLabel = "PCI"
                        enbLabel = "gNB"
                        val nrArfcn = id?.nrarfcn?.takeIf { it != Int.MAX_VALUE && it >= 0 }
                        arfcn = nrArfcn
                        tac = id?.tac?.takeIf { it != Int.MAX_VALUE && it >= 0 }
                        pci = id?.pci?.takeIf { it != Int.MAX_VALUE && it >= 0 }
                        val nci = id?.nci?.takeIf { it != Long.MAX_VALUE && it >= 0L }
                        cellId = nci
                        if (nci != null) {
                            enbOrGnb = nci shr 14
                            sectorId = (nci and 0x3FFFL).toInt()
                        }
                        if (nrArfcn != null) {
                            val info = lookupNrBandInfo(nrArfcn)
                            band = info?.band
                            duplexMode = info?.duplex
                            freqDl = info?.freqDlMhz
                            freqUl = info?.freqUlMhz
                        }
                    }
                    cell is CellInfoLte -> {
                        val id: CellIdentityLte = cell.cellIdentity
                        val ss = cell.cellSignalStrength
                        rsrp = ss.rsrp.takeIf { it != Int.MAX_VALUE && it in -150..-30 }
                        rsrq = ss.rsrq.takeIf { it != Int.MAX_VALUE && it in -34..10 }
                        val rawSnr = ss.rssnr.takeIf { it != Int.MAX_VALUE }
                        snrDb = if (rawSnr != null) {
                            // Android 10+ reports RSSNR in dB (-20..30), older versions in 0.1 dB (-200..300)
                            if (rawSnr in -30..40 && Build.VERSION.SDK_INT >= 29) rawSnr.toDouble()
                            else rawSnr / 10.0
                        } else null
                        cqi = ss.cqi.takeIf { it != Int.MAX_VALUE && it in 0..15 }
                        rssiDbm = if (Build.VERSION.SDK_INT >= 29) {
                            ss.rssi.takeIf { it != Int.MAX_VALUE && it in -120..-20 }
                        } else null
                        timingAdv = ss.timingAdvance.takeIf { it != Int.MAX_VALUE && it in 0..1282 }
                        dbm = rsrp ?: rssiDbm ?: ss.dbm.takeIf { it != Int.MAX_VALUE }
                        level = ss.level
                        arfcnLabel = "EARFCN"
                        tacLabel = "TAC"
                        pciLabel = "PCI"
                        enbLabel = "eNB"
                        val earfcn = id.earfcn.takeIf { it != Int.MAX_VALUE && it >= 0 }
                        arfcn = earfcn
                        tac = id.tac.takeIf { it != Int.MAX_VALUE && it >= 0 }
                        pci = id.pci.takeIf { it != Int.MAX_VALUE && it >= 0 }
                        val ci = id.ci.takeIf { it != Int.MAX_VALUE && it >= 0 }
                        cellId = ci?.toLong()
                        if (ci != null) {
                            enbOrGnb = (ci shr 8).toLong()
                            sectorId = ci and 0xFF
                        }
                        if (Build.VERSION.SDK_INT >= 28) {
                            val bwKhz = id.bandwidth.takeIf { it != Int.MAX_VALUE && it > 0 }
                            if (bwKhz != null) {
                                val bwMhz = bwKhz / 1000.0
                                bandwidthMhz = if (bwMhz % 1.0 == 0.0) "${bwMhz.toInt()} MHz" else "%.1f MHz".format(bwMhz)
                            }
                        }
                        if (earfcn != null) {
                            val info = lookupLteBandInfo(earfcn)
                            band = info?.band
                            duplexMode = info?.duplex
                            freqDl = info?.freqDlMhz
                            freqUl = info?.freqUlMhz
                        }
                    }
                    cell is CellInfoWcdma -> {
                        val id = cell.cellIdentity
                        val ss = cell.cellSignalStrength
                        dbm = ss.dbm.takeIf { it != Int.MAX_VALUE }
                        rssiDbm = dbm
                        level = ss.level
                        arfcnLabel = "UARFCN"
                        tacLabel = "LAC"
                        pciLabel = "PSC"
                        enbLabel = "RNC"
                        arfcn = id.uarfcn.takeIf { it != Int.MAX_VALUE && it >= 0 }
                        tac = id.lac.takeIf { it != Int.MAX_VALUE && it >= 0 }
                        pci = id.psc.takeIf { it != Int.MAX_VALUE && it >= 0 }
                        val cid = id.cid.takeIf { it != Int.MAX_VALUE && it >= 0 }
                        cellId = cid?.toLong()
                        if (cid != null) {
                            enbOrGnb = (cid shr 16).toLong()
                            sectorId = cid and 0xFFFF
                        }
                    }
                    cell is CellInfoGsm -> {
                        val id = cell.cellIdentity
                        val ss = cell.cellSignalStrength
                        dbm = ss.dbm.takeIf { it != Int.MAX_VALUE }
                        rssiDbm = dbm
                        level = ss.level
                        arfcnLabel = "ARFCN"
                        tacLabel = "LAC"
                        arfcn = id.arfcn.takeIf { it != Int.MAX_VALUE && it >= 0 }
                        tac = id.lac.takeIf { it != Int.MAX_VALUE && it >= 0 }
                        cellId = id.cid.takeIf { it != Int.MAX_VALUE && it >= 0 }?.toLong()
                    }
                }
            }
        }

        // Track serving cell duration (matches G-NetTrack Lite "Serving time")
        val nowForCell = System.currentTimeMillis()
        if (cellId != null) {
            if (cellId != lastServingCellId) {
                lastServingCellId = cellId
                servingCellSinceMs = nowForCell
            }
            servingTimeSec = ((nowForCell - servingCellSinceMs) / 1000L).coerceAtLeast(0L)
        } else {
            lastServingCellId = null
            servingCellSinceMs = 0L
        }

        // Gather cellular IPv4/IPv6, DNS, interface name & link speeds from ConnectivityManager
        // Prefer the active INTERNET cellular APN over IMS/VoLTE-only interfaces (e.g. rmnet5)
        var ifaceName: String? = null
        var ipv4: String? = null
        var ipv6: String? = null
        var dnsServers: List<String> = emptyList()
        var linkDownKbps: Int? = null
        var linkUpKbps: Int? = null
        runCatching {
            @Suppress("DEPRECATION")
            val cellNets = cm.allNetworks.filter { net ->
                val caps = cm.getNetworkCapabilities(net)
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true &&
                    !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            }
            val cellNet = cellNets.firstOrNull { net ->
                cm.getNetworkCapabilities(net)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            } ?: cellNets.firstOrNull()
            if (cellNet != null) {
                val lp = cm.getLinkProperties(cellNet)
                val caps = cm.getNetworkCapabilities(cellNet)
                ifaceName = lp?.interfaceName
                ipv4 = lp?.linkAddresses?.firstOrNull { it.address is Inet4Address }?.address?.hostAddress
                ipv6 = lp?.linkAddresses
                    ?.mapNotNull { it.address as? Inet6Address }
                    ?.firstOrNull { !it.isLinkLocalAddress && !it.isLoopbackAddress }
                    ?.hostAddress
                    ?.substringBefore("%")
                    ?: lp?.linkAddresses
                        ?.mapNotNull { it.address as? Inet6Address }
                        ?.firstOrNull()
                        ?.hostAddress
                        ?.substringBefore("%")
                dnsServers = lp?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
                linkDownKbps = caps?.linkDownstreamBandwidthKbps?.takeIf { it > 0 }
                linkUpKbps = caps?.linkUpstreamBandwidthKbps?.takeIf { it > 0 }
            }
        }

        // Live mobile Rx/Tx throughput via TrafficStats delta
        val nowMs = System.currentTimeMillis()
        val rxNow = TrafficStats.getMobileRxBytes().coerceAtLeast(0L)
        val txNow = TrafficStats.getMobileTxBytes().coerceAtLeast(0L)
        var liveRxKbps: Double? = null
        var liveTxKbps: Double? = null
        if (lastMobileRxBytes >= 0L && lastMobileTxBytes >= 0L && nowMs > lastMobileSampleMs) {
            val dtSec = (nowMs - lastMobileSampleMs) / 1000.0
            if (dtSec >= 0.4) {
                liveRxKbps = ((rxNow - lastMobileRxBytes).coerceAtLeast(0L) * 8.0 / 1000.0) / dtSec
                liveTxKbps = ((txNow - lastMobileTxBytes).coerceAtLeast(0L) * 8.0 / 1000.0) / dtSec
            }
        }
        lastMobileSampleMs = nowMs
        lastMobileRxBytes = rxNow
        lastMobileTxBytes = txNow

        return CellularStatus(
            hasPermission = hasPhoneState || hasLocation,
            carrierName = carrier,
            simOperatorName = simOpName,
            countryIso = countryIso,
            mcc = mcc,
            mnc = mnc,
            mccMnc = mccMnc,
            networkType = netType,
            dataState = dataState,
            simState = simState,
            isRoaming = roaming,
            signalDbm = dbm,
            signalLevel = level,
            rsrpDbm = rsrp,
            rsrqDb = rsrq,
            snrDb = snrDb,
            cqi = cqi,
            rssiDbm = rssiDbm,
            timingAdvance = timingAdv,
            band = band,
            duplexMode = duplexMode,
            bandwidthMhz = bandwidthMhz,
            arfcn = arfcn,
            arfcnLabel = arfcnLabel,
            freqDownlinkMhz = freqDl,
            freqUplinkMhz = freqUl,
            tac = tac,
            tacLabel = tacLabel,
            cellId = cellId,
            pci = pci,
            pciLabel = pciLabel,
            enbOrGnb = enbOrGnb,
            enbLabel = enbLabel,
            sectorId = sectorId,
            neighborCellCount = neighborCount,
            servingTimeSec = servingTimeSec,
            interfaceName = ifaceName,
            ipv4Address = ipv4,
            ipv6Address = ipv6,
            dnsServers = dnsServers,
            linkDownstreamKbps = linkDownKbps,
            linkUpstreamKbps = linkUpKbps,
            liveRxKbps = liveRxKbps,
            liveTxKbps = liveTxKbps,
            totalMobileRxBytes = rxNow,
            totalMobileTxBytes = txNow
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
        data class CellularBandInfo(
            val band: String,
            val duplex: String,
            val freqDlMhz: Double,
            val freqUlMhz: Double
        )

        private data class LteBandRange(
            val band: String,
            val duplex: String,
            val dlStart: Int,
            val dlEnd: Int,
            val fDlLow: Double,
            val fUlLow: Double?
        )

        private val lteBands = listOf(
            LteBandRange("B1 (2100 MHz)", "FDD", 0, 599, 2110.0, 1920.0),
            LteBandRange("B2 (1900 MHz)", "FDD", 600, 1199, 1930.0, 1850.0),
            LteBandRange("B3 (1800 MHz)", "FDD", 1200, 1949, 1805.0, 1710.0),
            LteBandRange("B4 (AWS)", "FDD", 1950, 2399, 2110.0, 1710.0),
            LteBandRange("B5 (850 MHz)", "FDD", 2400, 2649, 869.0, 824.0),
            LteBandRange("B7 (2600 MHz)", "FDD", 2750, 3449, 2620.0, 2500.0),
            LteBandRange("B8 (900 MHz)", "FDD", 3450, 3799, 925.0, 880.0),
            LteBandRange("B12 (700 MHz)", "FDD", 5010, 5179, 729.0, 699.0),
            LteBandRange("B13 (700 MHz)", "FDD", 5180, 5279, 746.0, 777.0),
            LteBandRange("B17 (700 MHz)", "FDD", 5730, 5849, 734.0, 704.0),
            LteBandRange("B20 (800 MHz)", "FDD", 6150, 6449, 791.0, 832.0),
            LteBandRange("B28 (700 MHz)", "FDD", 9210, 9659, 758.0, 703.0),
            LteBandRange("B32 (1500 MHz)", "SDL", 9920, 10359, 1452.0, null),
            LteBandRange("B38 (2600 MHz)", "TDD", 37750, 38249, 2570.0, null),
            LteBandRange("B39 (1900 MHz)", "TDD", 38250, 38649, 1880.0, null),
            LteBandRange("B40 (2300 MHz)", "TDD", 38650, 39649, 2300.0, null),
            LteBandRange("B41 (2500 MHz)", "TDD", 39650, 41589, 2496.0, null),
            LteBandRange("B42 (3500 MHz)", "TDD", 41590, 43589, 3400.0, null),
            LteBandRange("B43 (3700 MHz)", "TDD", 43590, 45589, 3600.0, null),
            LteBandRange("B66 (AWS-3)", "FDD", 66436, 67335, 2110.0, 1710.0)
        )

        fun lookupLteBandInfo(earfcn: Int): CellularBandInfo? {
            val r = lteBands.firstOrNull { earfcn in it.dlStart..it.dlEnd } ?: return null
            val offset = (earfcn - r.dlStart) * 0.1
            val fDl = r.fDlLow + offset
            val fUl = if (r.fUlLow != null) r.fUlLow + offset else fDl
            return CellularBandInfo(r.band, r.duplex, fDl, fUl)
        }

        fun lookupNrBandInfo(nrarfcn: Int): CellularBandInfo? {
            val fRef = when {
                nrarfcn in 0..599999 -> nrarfcn * 0.005
                nrarfcn in 600000..2016666 -> 3000.0 + (nrarfcn - 600000) * 0.015
                nrarfcn in 2016667..3279165 -> 24250.08 + (nrarfcn - 2016667) * 0.06
                else -> return null
            }
            val (band, duplex, ulShift) = when (fRef) {
                in 617.0..652.0 -> Triple("n71 (600 MHz)", "FDD", 46.0)
                in 758.0..803.0 -> Triple("n28 (700 MHz)", "FDD", -55.0)
                in 791.0..821.0 -> Triple("n20 (800 MHz)", "FDD", 41.0)
                in 869.0..894.0 -> Triple("n5 (850 MHz)", "FDD", -45.0)
                in 925.0..960.0 -> Triple("n8 (900 MHz)", "FDD", -45.0)
                in 1805.0..1880.0 -> Triple("n3 (1800 MHz)", "FDD", -95.0)
                in 2110.0..2170.0 -> Triple("n1 (2100 MHz)", "FDD", -190.0)
                in 2300.0..2400.0 -> Triple("n40 (2300 MHz)", "TDD", 0.0)
                in 2496.0..2690.0 -> Triple("n41 (2500 MHz)", "TDD", 0.0)
                in 3300.0..3800.0 -> Triple("n78 (3500 MHz)", "TDD", 0.0)
                in 3800.0..4200.0 -> Triple("n77 (3700 MHz)", "TDD", 0.0)
                in 4400.0..5000.0 -> Triple("n79 (4700 MHz)", "TDD", 0.0)
                in 24250.0..27500.0 -> Triple("n258 (26 GHz)", "TDD", 0.0)
                in 26500.0..29500.0 -> Triple("n257 (28 GHz)", "TDD", 0.0)
                in 37000.0..40000.0 -> Triple("n260 (39 GHz)", "TDD", 0.0)
                else -> Triple("NR", "TDD", 0.0)
            }
            return CellularBandInfo(band, duplex, fRef, fRef + ulShift)
        }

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
