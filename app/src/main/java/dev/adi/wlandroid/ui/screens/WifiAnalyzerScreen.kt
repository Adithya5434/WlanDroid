package dev.adi.wlandroid.ui.screens

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adi.wlandroid.AppContainer
import dev.adi.wlandroid.core.model.WifiAccessPoint
import dev.adi.wlandroid.core.model.WifiStatus
import dev.adi.wlandroid.core.network.NetworkInfoProvider
import dev.adi.wlandroid.ui.components.EmptyStateCard
import dev.adi.wlandroid.ui.components.KeyValueRow
import dev.adi.wlandroid.ui.components.NetCard
import dev.adi.wlandroid.ui.components.StatusPill
import dev.adi.wlandroid.ui.components.copyToClipboard
import dev.adi.wlandroid.ui.theme.NetColors
import kotlinx.coroutines.delay

@Composable
fun WifiAnalyzerScreen(container: AppContainer) {
    val context = LocalContext.current
    val stateHolder = container.stateHolder
    val st by stateHolder.wifiState.collectAsState()
    val appSettings by container.settings.settings.collectAsState()

    LaunchedEffect(st.selectedTab, appSettings.mobileRefreshIntervalSec) {
        val intervalMs = if (st.selectedTab == 2) {
            appSettings.mobileRefreshIntervalSec.coerceIn(1, 30) * 1000L
        } else {
            3000L
        }
        while (true) {
            stateHolder.refreshWifiAndInterfaces(triggerScan = false)
            delay(intervalMs)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text("Network", color = NetColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)

        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(selected = st.selectedTab == 0, onClick = { stateHolder.setWifiTab(0) }, shape = SegmentedButtonDefaults.itemShape(0, 3)) {
                Text("Network Info", maxLines = 1, fontSize = 12.sp)
            }
            SegmentedButton(selected = st.selectedTab == 1, onClick = { stateHolder.setWifiTab(1) }, shape = SegmentedButtonDefaults.itemShape(1, 3)) {
                Text("Wi-Fi", maxLines = 1, fontSize = 12.sp)
            }
            SegmentedButton(selected = st.selectedTab == 2, onClick = { stateHolder.setWifiTab(2) }, shape = SegmentedButtonDefaults.itemShape(2, 3)) {
                Text("Mobile", maxLines = 1, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(10.dp))

        if (st.selectedTab == 1) {
            val wifiStatus = st.wifiStatus
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                item {
                    NetCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = wifiStatus.ssid,
                                        color = NetColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 17.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (wifiStatus.isHiddenSsid) {
                                        StatusPill(
                                            text = "Hidden",
                                            textColor = NetColors.Amber,
                                            containerColor = NetColors.AmberDim
                                        )
                                    }
                                }
                                Text(
                                    text = "${wifiStatus.bandLabel} • Ch ${wifiStatus.channel} (${wifiStatus.frequencyMhz} MHz) • ${wifiStatus.channelWidthLabel}",
                                    color = NetColors.Cyan,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            StatusPill(
                                text = "${wifiStatus.rssiDbm} dBm",
                                textColor = when {
                                    wifiStatus.rssiDbm >= -60 -> NetColors.Emerald
                                    wifiStatus.rssiDbm >= -75 -> NetColors.Amber
                                    else -> NetColors.Rose
                                },
                                containerColor = when {
                                    wifiStatus.rssiDbm >= -60 -> NetColors.EmeraldDim
                                    wifiStatus.rssiDbm >= -75 -> NetColors.AmberDim
                                    else -> NetColors.RoseDim
                                }
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        KeyValueRow("Signal Quality", wifiStatus.signalQuality)
                        KeyValueRow("Standard", wifiStatus.standardLabel)
                        KeyValueRow("Security", wifiStatus.securityLabel)
                        KeyValueRow("Channel Width", wifiStatus.channelWidthLabel)
                        wifiStatus.bssidVendor?.let { vendor ->
                            KeyValueRow("Router Vendor", vendor, valueColor = NetColors.Cyan, copyable = true)
                        }
                        KeyValueRow("BSSID", wifiStatus.bssid ?: "--", copyable = !wifiStatus.bssid.isNullOrBlank())
                        val maxSuffix = if (wifiStatus.maxRxLinkSpeedMbps != null && wifiStatus.maxTxLinkSpeedMbps != null) {
                            " (Max ${wifiStatus.maxRxLinkSpeedMbps}/${wifiStatus.maxTxLinkSpeedMbps})"
                        } else ""
                        KeyValueRow(
                            "Link Speed (Rx / Tx)",
                            "${wifiStatus.rxLinkSpeedMbps} / ${wifiStatus.txLinkSpeedMbps} Mbps$maxSuffix"
                        )
                        KeyValueRow("Local IPv4", wifiStatus.ipAddress ?: "--", copyable = !wifiStatus.ipAddress.isNullOrBlank())
                        wifiStatus.ipv6Address?.let { v6 ->
                            KeyValueRow("IPv6", v6, copyable = true)
                        }
                        KeyValueRow("Subnet Mask", wifiStatus.subnetMask ?: "--", copyable = !wifiStatus.subnetMask.isNullOrBlank())
                        KeyValueRow("Gateway", wifiStatus.gatewayIp ?: "--", copyable = !wifiStatus.gatewayIp.isNullOrBlank())
                        wifiStatus.dhcpServerIp?.let { dhcp ->
                            KeyValueRow("DHCP Server", dhcp, copyable = true)
                        }
                        wifiStatus.leaseDurationSec?.let { lease ->
                            KeyValueRow("DHCP Lease", formatLeaseDuration(lease))
                        }
                        KeyValueRow(
                            "DNS Servers",
                            wifiStatus.dnsServers.joinToString(", ").ifEmpty { "--" },
                            copyable = wifiStatus.dnsServers.isNotEmpty()
                        )
                        KeyValueRow(
                            "Device MAC",
                            wifiStatus.deviceMacAddress ?: "--",
                            copyable = !wifiStatus.deviceMacAddress.isNullOrBlank() &&
                                !wifiStatus.deviceMacAddress.startsWith("Randomized")
                        )
                    }
                }

                item {
                    WifiChannelsVisualizerCard(
                        wifiStatus = wifiStatus,
                        accessPoints = st.accessPoints
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Nearby Access Points (${st.accessPoints.size})",
                            color = NetColors.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        FilledTonalButton(
                            onClick = { stateHolder.refreshWifiAndInterfaces(triggerScan = true) },
                            enabled = st.hasPermission,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Rescan", fontSize = 12.sp)
                        }
                    }
                }

                if (st.accessPoints.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Default.WifiFind,
                            title = if (st.hasPermission) "No Nearby Access Points Found" else "Permissions Needed",
                            subtitle = if (st.hasPermission) {
                                "Tap Rescan above to scan nearby Wi-Fi networks."
                            } else {
                                "Grant Wi-Fi / Location permissions in Settings to discover nearby access points and MAC vendors."
                            }
                        )
                    }
                }

                itemsIndexed(st.accessPoints, key = { idx, ap -> "${idx}_${ap.bssid}_${ap.frequencyMhz}" }) { _, ap ->
                    NetCard(
                        modifier = Modifier.clickable {
                            if (ap.bssid.isNotBlank()) copyToClipboard(context, "AP BSSID", ap.bssid)
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = ap.ssid,
                                    color = NetColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Ch ${ap.channel} (${ap.bandLabel}, ${ap.channelWidthMhz}MHz) • ${ap.security} • ${ap.standardLabel}",
                                    color = NetColors.TextSecondary,
                                    fontSize = 11.sp
                                )
                                Spacer(Modifier.height(3.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Router,
                                        contentDescription = null,
                                        tint = if (ap.vendor != null) NetColors.Cyan else NetColors.TextMuted,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = ap.vendor ?: "Unknown Vendor",
                                        color = if (ap.vendor != null) NetColors.Cyan else NetColors.TextMuted,
                                        fontSize = 11.sp,
                                        fontWeight = if (ap.vendor != null) FontWeight.Medium else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = ap.bssid.ifBlank { "--" },
                                        color = NetColors.TextMuted,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    if (ap.bssid.isNotBlank()) {
                                        IconButton(
                                            onClick = { copyToClipboard(context, "AP BSSID", ap.bssid) },
                                            modifier = Modifier.size(20.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ContentCopy,
                                                contentDescription = "Copy BSSID",
                                                tint = NetColors.TextMuted,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            StatusPill(
                                text = "${ap.rssiDbm} dBm",
                                textColor = if (ap.rssiDbm >= -65) NetColors.Emerald else if (ap.rssiDbm >= -78) NetColors.Amber else NetColors.Rose,
                                containerColor = if (ap.rssiDbm >= -65) NetColors.EmeraldDim else if (ap.rssiDbm >= -78) NetColors.AmberDim else NetColors.RoseDim
                            )
                        }
                    }
                }
            }
        } else if (st.selectedTab == 2) {
            MobileNetworkTab(
                cell = st.cellularStatus,
                refreshIntervalSec = appSettings.mobileRefreshIntervalSec,
                modifier = Modifier.weight(1f)
            )
        } else {
            val net = st.networkSummary
            val wifi = st.wifiStatus
            val cell = st.cellularStatus
            val maskLong = if (net.cidrPrefix == 0) 0L else (-1L shl (32 - net.cidrPrefix)) and 0xFFFFFFFFL
            val netmask = NetworkInfoProvider.longToIp(maskLong)

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                item {
                    NetCard {
                        Text("Private / Local Network", color = NetColors.Cyan, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Spacer(Modifier.height(6.dp))
                        KeyValueRow("Active Transport", net.transportLabel)
                        KeyValueRow("Interface", net.interfaceName)
                        KeyValueRow("Private IPv4", net.localIpv4, copyable = true)
                        KeyValueRow("Subnet CIDR", net.subnetCidr, copyable = true)
                        KeyValueRow("Netmask", netmask, copyable = true)
                        KeyValueRow("Default Gateway", net.gatewayIp ?: "--", copyable = true)
                        KeyValueRow("DNS Servers", net.dnsServers.joinToString(", ").ifEmpty { "--" }, copyable = net.dnsServers.isNotEmpty())
                        KeyValueRow("Wi-Fi SSID", net.ssid ?: wifi.ssid, copyable = !net.ssid.isNullOrBlank())
                        KeyValueRow("Wi-Fi BSSID", net.bssid ?: wifi.bssid ?: "--", copyable = !(net.bssid ?: wifi.bssid).isNullOrBlank())
                        KeyValueRow("VPN Active", if (net.isVpnActive) "Yes" else "No")
                    }
                }

                item {
                    NetCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Public Network & ISP", color = NetColors.Cyan, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            StatusPill(
                                text = if (st.publicGeoLoading) "Loading..." else "Live",
                                textColor = NetColors.Cyan,
                                containerColor = NetColors.CyanDim
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        if (st.publicGeo.isEmpty() && st.publicGeoLoading) {
                            Text("Fetching public IPv4/IPv6 & ASN details...", color = NetColors.TextSecondary, fontSize = 12.sp)
                        } else {
                            st.publicGeo.forEach { (k, v) ->
                                KeyValueRow(k, v, copyable = v != "Unavailable" && v != "--")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { stateHolder.refreshPublicNetworkInfo() },
                            enabled = !st.publicGeoLoading,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Refresh Public Network Info")
                        }
                    }
                }

                item {
                    NetCard {
                        Text("Cellular Radio", color = NetColors.Cyan, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Spacer(Modifier.height(6.dp))
                        KeyValueRow("Carrier", cell.carrierName)
                        KeyValueRow("Network Type", cell.networkType)
                        KeyValueRow("MCC / MNC", cell.mccMnc)
                        KeyValueRow("Signal", cell.signalDbm?.let { "$it dBm" } ?: "--")
                        KeyValueRow("Roaming", if (cell.isRoaming) "Yes" else "No")
                    }
                }

                item {
                    Text(
                        text = "Active Interfaces (${st.interfaces.count { it.isUp && !it.isLoopback }})",
                        color = NetColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                items(st.interfaces.filter { it.isUp && !it.isLoopback }, key = { it.name }) { iface ->
                    NetCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${iface.name}${if (iface.isVpn) " (VPN)" else ""}",
                                color = NetColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace
                            )
                            StatusPill("UP • MTU ${iface.mtu}")
                        }
                        if (iface.ipv4Addresses.isNotEmpty()) {
                            KeyValueRow("IPv4", iface.ipv4Addresses.joinToString(", "), copyable = true)
                        }
                        if (iface.ipv6Addresses.isNotEmpty()) {
                            KeyValueRow("IPv6", iface.ipv6Addresses.first(), copyable = true)
                        }
                        iface.macAddress?.let { KeyValueRow("MAC", it, copyable = true) }
                    }
                }
            }
        }
    }
}

private fun formatLeaseDuration(seconds: Int): String {
    val hrs = seconds / 3600
    val mins = (seconds % 3600) / 60
    return when {
        hrs > 0 && mins > 0 -> "${hrs}h ${mins}m ($seconds s)"
        hrs > 0 -> "${hrs}h ($seconds s)"
        mins > 0 -> "${mins}m ($seconds s)"
        else -> "$seconds s"
    }
}

private fun formatRateKbps(kbps: Double): String = when {
    kbps >= 1000.0 -> "%.2f Mbps".format(kbps / 1000.0)
    else -> "%.0f Kbps".format(kbps)
}

private fun formatMobileBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> "%.2f GB".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

private fun formatServingTime(sec: Long): String {
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return when {
        h > 0 -> "${h}h ${m}m ${s}s"
        m > 0 -> "${m}m ${s}s"
        else -> "${s}s"
    }
}

@Composable
private fun MobileNetworkTab(
    cell: dev.adi.wlandroid.core.model.CellularStatus,
    refreshIntervalSec: Int,
    modifier: Modifier = Modifier
) {
    val sigColor = when {
        (cell.rsrpDbm ?: cell.signalDbm) == null -> NetColors.TextMuted
        (cell.rsrpDbm ?: cell.signalDbm)!! >= -90 -> NetColors.Emerald
        (cell.rsrpDbm ?: cell.signalDbm)!! >= -105 -> NetColors.Amber
        else -> NetColors.Rose
    }
    val sigBg = when (sigColor) {
        NetColors.Emerald -> NetColors.EmeraldDim
        NetColors.Amber -> NetColors.AmberDim
        NetColors.Rose -> NetColors.RoseDim
        else -> NetColors.SurfaceElevated
    }

    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 12.dp)
    ) {
        // 1. Operator & Network
        item {
            NetCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = cell.carrierName,
                            color = NetColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(cell.networkType)
                                cell.band?.let { append(" • $it") }
                            },
                            color = NetColors.Cyan,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    StatusPill(
                        text = cell.signalDbm?.let { "$it dBm" } ?: "--",
                        textColor = sigColor,
                        containerColor = sigBg
                    )
                }
                Spacer(Modifier.height(10.dp))
                KeyValueRow("Operator", cell.carrierName)
                cell.simOperatorName?.let { KeyValueRow("SIM Operator", it) }
                KeyValueRow("Network Type", cell.networkType, valueColor = NetColors.Cyan)
                KeyValueRow("Country", cell.countryIso)
                KeyValueRow("Roaming", if (cell.isRoaming) "Yes (Roaming)" else "No (Home)")
                KeyValueRow("MCC / MNC", "${cell.mcc} / ${cell.mnc}")
                KeyValueRow("Data State", cell.dataState)
                KeyValueRow("SIM State", cell.simState)
                cell.servingTimeSec?.let { KeyValueRow("Serving Time", formatServingTime(it)) }
                KeyValueRow("Refresh Rate", "Every ${refreshIntervalSec}s (Settings)")
            }
        }

        // 2. Signal Quality Metrics
        item {
            NetCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Signal Quality", color = NetColors.Cyan, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    StatusPill(
                        text = "Level ${cell.signalLevel}/4",
                        textColor = sigColor,
                        containerColor = sigBg
                    )
                }
                Spacer(Modifier.height(6.dp))
                KeyValueRow("RSRP", cell.rsrpDbm?.let { "$it dBm" } ?: "--", valueColor = sigColor)
                KeyValueRow("RSRQ", cell.rsrqDb?.let { "$it dB" } ?: "--")
                KeyValueRow("SNR / SINR", cell.snrDb?.let { "%.1f dB".format(it) } ?: "--")
                KeyValueRow("CQI", cell.cqi?.toString() ?: "--")
                KeyValueRow("RSSI", cell.rssiDbm?.let { "$it dBm" } ?: "--")
                cell.timingAdvance?.let { KeyValueRow("Timing Advance", "$it") }
            }
        }

        // 3. Cell Identity & RF Frequency
        item {
            NetCard {
                Text("Cell Identity & Frequency", color = NetColors.Cyan, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                KeyValueRow("Band", cell.band ?: "--")
                KeyValueRow("Duplex Mode", cell.duplexMode ?: "--")
                KeyValueRow("Bandwidth (BW)", cell.bandwidthMhz ?: "--")
                KeyValueRow("F DL (Downlink)", cell.freqDownlinkMhz?.let { "%.2f MHz".format(it) } ?: "--")
                KeyValueRow("F UL (Uplink)", cell.freqUplinkMhz?.let { "%.2f MHz".format(it) } ?: "--")
                KeyValueRow(cell.arfcnLabel, cell.arfcn?.toString() ?: "--", copyable = cell.arfcn != null)
                KeyValueRow(cell.tacLabel, cell.tac?.toString() ?: "--", copyable = cell.tac != null)
                KeyValueRow("Cell ID", cell.cellId?.toString() ?: "--", copyable = cell.cellId != null)
                KeyValueRow(cell.pciLabel, cell.pci?.toString() ?: "--", copyable = cell.pci != null)
                KeyValueRow(cell.enbLabel, cell.enbOrGnb?.toString() ?: "--", copyable = cell.enbOrGnb != null)
                cell.sectorId?.let { KeyValueRow("Sector ID", it.toString()) }
                KeyValueRow("Neighbor Cells", cell.neighborCellCount.toString())
            }
        }

        // 4. IP & Connection
        item {
            NetCard {
                Text("Mobile IP & Connection", color = NetColors.Cyan, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                KeyValueRow("Interface", cell.interfaceName ?: "--", copyable = !cell.interfaceName.isNullOrBlank())
                KeyValueRow("IPv4 Address", cell.ipv4Address ?: "--", copyable = !cell.ipv4Address.isNullOrBlank())
                KeyValueRow("IPv6 Address", cell.ipv6Address ?: "--", copyable = !cell.ipv6Address.isNullOrBlank())
                KeyValueRow(
                    "DNS Servers",
                    cell.dnsServers.joinToString(", ").ifEmpty { "--" },
                    copyable = cell.dnsServers.isNotEmpty()
                )
            }
        }

        // 5. Throughput & Speed
        item {
            NetCard {
                Text("Throughput & Speed", color = NetColors.Cyan, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                KeyValueRow(
                    "Live DL / UL",
                    if (cell.liveRxKbps != null && cell.liveTxKbps != null) {
                        "${formatRateKbps(cell.liveRxKbps)} / ${formatRateKbps(cell.liveTxKbps)}"
                    } else "Sampling..."
                )
                KeyValueRow(
                    "Link Cap DL / UL",
                    if (cell.linkDownstreamKbps != null && cell.linkUpstreamKbps != null) {
                        "${formatRateKbps(cell.linkDownstreamKbps.toDouble())} / ${formatRateKbps(cell.linkUpstreamKbps.toDouble())}"
                    } else "--"
                )
                KeyValueRow(
                    "Mobile Rx / Tx",
                    "${formatMobileBytes(cell.totalMobileRxBytes)} / ${formatMobileBytes(cell.totalMobileTxBytes)}"
                )
            }
        }
    }
}

private val channels24Ghz = (1..14).toList()
private val channels5Ghz = listOf(36, 40, 44, 48, 52, 56, 60, 64, 100, 104, 108, 112, 116, 120, 124, 128, 132, 136, 140, 144, 149, 153, 157, 161, 165)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WifiChannelsVisualizerCard(
    wifiStatus: WifiStatus,
    accessPoints: List<WifiAccessPoint>
) {
    val has6Ghz = accessPoints.any { it.bandLabel == "6 GHz" } || wifiStatus.bandLabel == "6 GHz"
    val defaultBand = when (wifiStatus.bandLabel) {
        "5 GHz" -> "5 GHz"
        "6 GHz" -> "6 GHz"
        else -> "2.4 GHz"
    }
    var selectedBand by remember { mutableStateOf(defaultBand) }

    val bandOptions = buildList {
        add("2.4 GHz")
        add("5 GHz")
        if (has6Ghz) add("6 GHz")
    }

    val combinedAps = remember(wifiStatus, accessPoints, selectedBand) {
        val list = accessPoints.filter { it.bandLabel == selectedBand }.toMutableList()
        if (wifiStatus.isConnected && wifiStatus.bandLabel == selectedBand && wifiStatus.channel > 0) {
            val alreadyListed = list.any {
                (!wifiStatus.bssid.isNullOrBlank() && it.bssid.equals(wifiStatus.bssid, ignoreCase = true)) ||
                    (it.ssid == wifiStatus.ssid && it.channel == wifiStatus.channel)
            }
            if (!alreadyListed) {
                list.add(
                    0,
                    WifiAccessPoint(
                        ssid = wifiStatus.ssid,
                        bssid = wifiStatus.bssid ?: "Connected",
                        rssiDbm = wifiStatus.rssiDbm,
                        frequencyMhz = wifiStatus.frequencyMhz,
                        channel = wifiStatus.channel,
                        bandLabel = wifiStatus.bandLabel,
                        channelWidthMhz = 20,
                        security = wifiStatus.securityLabel,
                        standardLabel = wifiStatus.standardLabel,
                        vendor = wifiStatus.bssidVendor
                    )
                )
            }
        }
        list.sortedByDescending { it.rssiDbm }
    }

    val channelsAxis: List<Int> = when (selectedBand) {
        "5 GHz" -> channels5Ghz
        "6 GHz" -> listOf(1, 5, 21, 37, 53, 69, 85, 101, 117, 133, 149, 165, 181, 197, 213, 229)
        else -> channels24Ghz
    }

    val paletteColors = listOf(
        NetColors.Cyan,
        NetColors.Emerald,
        NetColors.Amber,
        NetColors.Rose,
        Color(0xFF7C4DFF),
        Color(0xFF00BFA5),
        Color(0xFFFF7043),
        Color(0xFF29B6F6)
    )

    val gridColor = NetColors.Border
    val axisTextArgb = NetColors.TextSecondary.toArgb()
    val cyanColor = NetColors.Cyan
    val emeraldColor = NetColors.Emerald
    val surfaceBgColor = NetColors.Surface
    val highlightArgb = NetColors.TextPrimary.toArgb()

    val countsByCh = remember(combinedAps, channelsAxis) {
        channelsAxis.associateWith { ch -> combinedAps.count { it.channel == ch } }
    }

    val recommendedChannels = remember(selectedBand, countsByCh) {
        val candidates = when (selectedBand) {
            "2.4 GHz" -> listOf(1, 6, 11)
            "5 GHz" -> listOf(36, 40, 44, 48, 149, 153, 157, 161)
            else -> channelsAxis
        }
        val minCount = candidates.minOfOrNull { countsByCh[it] ?: 0 } ?: 0
        candidates.filter { (countsByCh[it] ?: 0) == minCount }
    }

    NetCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Wi-Fi Channels", color = NetColors.Cyan, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    text = "Best $selectedBand channel: ${recommendedChannels.take(3).joinToString(", ")}",
                    color = NetColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
            StatusPill("${combinedAps.size} APs")
        }

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            bandOptions.forEach { band ->
                FilterChip(
                    selected = selectedBand == band,
                    onClick = { selectedBand = band },
                    label = { Text(band, fontSize = 12.sp) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
        ) {
            val leftPad = 38.dp.toPx()
            val rightPad = 18.dp.toPx()
            val topPad = 26.dp.toPx()
            val bottomPad = 28.dp.toPx()
            val plotW = (size.width - leftPad - rightPad).coerceAtLeast(10f)
            val plotH = (size.height - topPad - bottomPad).coerceAtLeast(10f)
            val bottomY = topPad + plotH

            // Horizontal signal dBm grid (-40, -60, -80, -100)
            val dbLevels = listOf(-40, -60, -80, -100)
            val labelPaint = android.graphics.Paint().apply {
                color = axisTextArgb
                textSize = 9.5f * density
                isAntiAlias = true
            }
            dbLevels.forEach { dbm ->
                val norm = ((-dbm - 30).toFloat() / 70f).coerceIn(0f, 1f)
                val y = topPad + norm * plotH
                drawLine(
                    color = gridColor,
                    start = Offset(leftPad, y),
                    end = Offset(leftPad + plotW, y),
                    strokeWidth = 1f
                )
                drawContext.canvas.nativeCanvas.drawText(
                    "$dbm",
                    2.dp.toPx(),
                    y + 3.dp.toPx(),
                    labelPaint
                )
            }

            fun xForChannel(ch: Float): Float {
                return if (selectedBand == "2.4 GHz") {
                    val frac = ((ch - 1f) / 13f).coerceIn(0f, 1f)
                    leftPad + frac * plotW
                } else {
                    val idxMin = channelsAxis.first().toFloat()
                    val idxMax = channelsAxis.last().toFloat()
                    val nearest = channelsAxis.indexOfFirst { it.toFloat() >= ch }
                    val frac = if (channelsAxis.size <= 1) 0.5f else {
                        val pos = when {
                            ch <= idxMin -> 0f
                            ch >= idxMax -> (channelsAxis.size - 1).toFloat()
                            nearest > 0 -> {
                                val c0 = channelsAxis[nearest - 1].toFloat()
                                val c1 = channelsAxis[nearest].toFloat()
                                (nearest - 1) + (ch - c0) / (c1 - c0).coerceAtLeast(1f)
                            }
                            else -> 0f
                        }
                        (pos / (channelsAxis.size - 1).toFloat()).coerceIn(0f, 1f)
                    }
                    leftPad + frac * plotW
                }
            }

            // Channel baseline & collision-free ticks
            val tickPaint = android.graphics.Paint().apply {
                color = axisTextArgb
                textSize = 9f * density
                textAlign = android.graphics.Paint.Align.CENTER
                isAntiAlias = true
            }
            var lastTickRightX = Float.NEGATIVE_INFINITY
            val minTickGap = 6.dp.toPx()

            channelsAxis.forEach { ch ->
                val x = xForChannel(ch.toFloat())
                val isPrimary24 = selectedBand == "2.4 GHz" && ch in setOf(1, 6, 11)
                val isCurrentCh = wifiStatus.isConnected && wifiStatus.bandLabel == selectedBand && wifiStatus.channel == ch
                drawLine(
                    color = when {
                        isCurrentCh -> cyanColor
                        isPrimary24 -> cyanColor.copy(alpha = 0.45f)
                        else -> gridColor.copy(alpha = 0.6f)
                    },
                    start = Offset(x, bottomY - if (isPrimary24 || isCurrentCh) 5.dp.toPx() else 2.dp.toPx()),
                    end = Offset(x, bottomY + 3.dp.toPx()),
                    strokeWidth = if (isPrimary24 || isCurrentCh) 1.5.dp.toPx() else 1f
                )

                val textStr = ch.toString()
                val textHalfW = tickPaint.measureText(textStr) / 2f
                val leftEdge = x - textHalfW
                if (leftEdge >= lastTickRightX + minTickGap) {
                    tickPaint.color = if (isCurrentCh) cyanColor.toArgb() else axisTextArgb
                    drawContext.canvas.nativeCanvas.drawText(
                        textStr,
                        x,
                        bottomY + 15.dp.toPx(),
                        tickPaint
                    )
                    lastTickRightX = x + textHalfW
                }
            }

            // Draw parabolic RF spectrum curves clipped neatly to the plot area
            clipRect(left = leftPad, top = topPad - 2.dp.toPx(), right = leftPad + plotW, bottom = bottomY) {
                combinedAps.forEachIndexed { idx, ap ->
                    val apColor = paletteColors[idx % paletteColors.size]
                    val isConnectedAp = wifiStatus.isConnected &&
                        wifiStatus.channel == ap.channel &&
                        (ap.ssid == wifiStatus.ssid || (!wifiStatus.bssid.isNullOrBlank() && ap.bssid.equals(wifiStatus.bssid, ignoreCase = true)))

                    val halfSpanCh = when {
                        selectedBand == "2.4 GHz" -> if (ap.channelWidthMhz >= 40) 4f else 2f
                        ap.channelWidthMhz >= 160 -> 14f
                        ap.channelWidthMhz >= 80 -> 6f
                        ap.channelWidthMhz >= 40 -> 3f
                        else -> 2f
                    }

                    val centerX = xForChannel(ap.channel.toFloat())
                    val leftX = xForChannel(ap.channel - halfSpanCh).coerceAtLeast(leftPad)
                    val rightX = xForChannel(ap.channel + halfSpanCh).coerceAtMost(leftPad + plotW)

                    val clampedRssi = ap.rssiDbm.coerceIn(-98, -32)
                    val peakY = topPad + ((-clampedRssi - 30).toFloat() / 70f) * plotH
                    val controlY = 2f * peakY - bottomY

                    val fillPath = Path().apply {
                        moveTo(leftX, bottomY)
                        quadraticTo(centerX, controlY, rightX, bottomY)
                        close()
                    }
                    val strokePath = Path().apply {
                        moveTo(leftX, bottomY)
                        quadraticTo(centerX, controlY, rightX, bottomY)
                    }

                    drawPath(
                        path = fillPath,
                        color = apColor.copy(alpha = if (isConnectedAp) 0.28f else 0.13f)
                    )
                    drawPath(
                        path = strokePath,
                        color = apColor,
                        style = Stroke(width = if (isConnectedAp) 2.5.dp.toPx() else 1.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // Place collision-free peak labels on top of curves (skip if colliding rather than overlapping!)
            val ssidPaint = android.graphics.Paint().apply {
                color = highlightArgb
                textSize = 9.5f * density
                textAlign = android.graphics.Paint.Align.CENTER
                isAntiAlias = true
            }
            val placedLabelBoxes = mutableListOf<RectF>()
            val pillH = 14.dp.toPx()
            val pillPadX = 5.dp.toPx()
            val candidateOffsets = listOf(-6.dp.toPx(), -22.dp.toPx(), 14.dp.toPx(), -38.dp.toPx())

            // Draw connected AP first so it always wins label placement
            val labelOrder = combinedAps.mapIndexed { idx, ap -> idx to ap }
                .sortedByDescending { (_, ap) ->
                    wifiStatus.isConnected && wifiStatus.channel == ap.channel &&
                        (ap.ssid == wifiStatus.ssid || (!wifiStatus.bssid.isNullOrBlank() && ap.bssid.equals(wifiStatus.bssid, ignoreCase = true)))
                }

            labelOrder.forEach { (idx, ap) ->
                val apColor = paletteColors[idx % paletteColors.size]
                val isConnectedAp = wifiStatus.isConnected &&
                    wifiStatus.channel == ap.channel &&
                    (ap.ssid == wifiStatus.ssid || (!wifiStatus.bssid.isNullOrBlank() && ap.bssid.equals(wifiStatus.bssid, ignoreCase = true)))

                val labelText = if (isConnectedAp) "*${ap.ssid.take(11)}" else ap.ssid.take(11)
                val textW = ssidPaint.measureText(labelText)
                val pillW = textW + pillPadX * 2f
                val centerX = xForChannel(ap.channel.toFloat())
                    .coerceIn(leftPad + pillW / 2f, leftPad + plotW - pillW / 2f)

                val clampedRssi = ap.rssiDbm.coerceIn(-98, -32)
                val peakY = topPad + ((-clampedRssi - 30).toFloat() / 70f) * plotH

                var chosenRect: RectF? = null
                for (yOff in candidateOffsets) {
                    val baseY = (peakY + yOff).coerceIn(pillH, bottomY - 4.dp.toPx())
                    val rect = RectF(
                        centerX - pillW / 2f - 2.dp.toPx(),
                        baseY - pillH,
                        centerX + pillW / 2f + 2.dp.toPx(),
                        baseY + 2.dp.toPx()
                    )
                    if (placedLabelBoxes.none { RectF.intersects(it, rect) }) {
                        chosenRect = rect
                        break
                    }
                }

                chosenRect?.let { rect ->
                    placedLabelBoxes.add(rect)
                    drawRoundRect(
                        color = surfaceBgColor.copy(alpha = 0.88f),
                        topLeft = Offset(rect.left + 2.dp.toPx(), rect.top),
                        size = Size(pillW, pillH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                    drawRoundRect(
                        color = apColor.copy(alpha = 0.7f),
                        topLeft = Offset(rect.left + 2.dp.toPx(), rect.top),
                        size = Size(pillW, pillH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                        style = Stroke(width = 1.dp.toPx())
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        labelText,
                        centerX,
                        rect.top + pillH - 3.5.dp.toPx(),
                        ssidPaint
                    )
                }
            }
        }

        if (combinedAps.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                combinedAps.take(10).forEachIndexed { idx, ap ->
                    val apColor = paletteColors[idx % paletteColors.size]
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(apColor)
                        )
                        Text(
                            text = "${ap.ssid.take(14)} (Ch ${ap.channel}, ${ap.rssiDbm}dBm)",
                            color = NetColors.TextSecondary,
                            fontSize = 10.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        // Per-channel wrapped grid showing ALL channels at once without horizontal scrolling
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            channelsAxis.forEach { ch ->
                val count = countsByCh[ch] ?: 0
                val isCurrent = wifiStatus.isConnected && wifiStatus.bandLabel == selectedBand && wifiStatus.channel == ch
                val bg = when {
                    isCurrent -> cyanColor.copy(alpha = 0.22f)
                    count == 0 -> emeraldColor.copy(alpha = 0.12f)
                    else -> NetColors.SurfaceElevated
                }
                val fg = when {
                    isCurrent -> cyanColor
                    count == 0 -> emeraldColor
                    else -> NetColors.TextPrimary
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(bg)
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isCurrent) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(cyanColor)
                        )
                    }
                    Text(
                        text = if (count > 0) "Ch $ch ($count)" else "Ch $ch",
                        color = fg,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}
