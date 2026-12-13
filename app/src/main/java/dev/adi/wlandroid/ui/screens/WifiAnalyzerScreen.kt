package dev.adi.wlandroid.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adi.wlandroid.AppContainer
import dev.adi.wlandroid.core.model.WifiAccessPoint
import dev.adi.wlandroid.core.model.WifiStatus
import dev.adi.wlandroid.core.network.NetworkInfoProvider
import dev.adi.wlandroid.ui.components.KeyValueRow
import dev.adi.wlandroid.ui.components.NetCard
import dev.adi.wlandroid.ui.components.StatusPill
import dev.adi.wlandroid.ui.theme.NetColors
import kotlinx.coroutines.delay

@Composable
fun WifiAnalyzerScreen(container: AppContainer) {
    val stateHolder = container.stateHolder
    val st by stateHolder.wifiState.collectAsState()

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        stateHolder.refreshWifiAndInterfaces(triggerScan = true)
    }

    LaunchedEffect(Unit) {
        while (true) {
            stateHolder.refreshWifiAndInterfaces(triggerScan = false)
            delay(3000L)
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
            SegmentedButton(selected = st.selectedTab == 0, onClick = { stateHolder.setWifiTab(0) }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                Text("Network Info")
            }
            SegmentedButton(selected = st.selectedTab == 1, onClick = { stateHolder.setWifiTab(1) }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
                Text("Wi-Fi & APs")
            }
        }

        Spacer(Modifier.height(10.dp))

        if (!st.hasPermission && st.selectedTab == 1) {
            NetCard(borderColor = NetColors.Amber) {
                Text("Wi-Fi / Location Permission Needed", color = NetColors.Amber, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Android requires Nearby Wi-Fi / Location permission to read your SSID, BSSID, and nearby access point list.",
                    color = NetColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        val perms = buildList {
                            add(Manifest.permission.ACCESS_FINE_LOCATION)
                            add(Manifest.permission.READ_PHONE_STATE)
                            if (Build.VERSION.SDK_INT >= 33) {
                                add(Manifest.permission.NEARBY_WIFI_DEVICES)
                            }
                        }.toTypedArray()
                        permLauncher.launch(perms)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NetColors.Cyan, contentColor = NetColors.OnAccent)
                ) { Text("Grant Permissions") }
            }
            Spacer(Modifier.height(10.dp))
        }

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
                            Column {
                                Text(wifiStatus.ssid, color = NetColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                Text(
                                    text = "${wifiStatus.bandLabel} • Ch ${wifiStatus.channel} (${wifiStatus.frequencyMhz} MHz)",
                                    color = NetColors.Cyan,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            StatusPill("${wifiStatus.rssiDbm} dBm")
                        }
                        Spacer(Modifier.height(8.dp))
                        KeyValueRow("Standard", wifiStatus.standardLabel)
                        KeyValueRow("Link Speed (Rx / Tx)", "${wifiStatus.rxLinkSpeedMbps} / ${wifiStatus.txLinkSpeedMbps} Mbps")
                        KeyValueRow("BSSID", wifiStatus.bssid ?: "--", copyable = true)
                        KeyValueRow("Local IP", wifiStatus.ipAddress ?: "--", copyable = true)
                        KeyValueRow("Gateway", wifiStatus.gatewayIp ?: "--", copyable = true)
                        if (st.hasPermission) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { stateHolder.refreshWifiAndInterfaces(triggerScan = true) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Scan Nearby Access Points")
                            }
                        }
                    }
                }

                item {
                    WifiChannelsVisualizerCard(
                        wifiStatus = wifiStatus,
                        accessPoints = st.accessPoints
                    )
                }

                item {
                    Text(
                        text = "Nearby Access Points (${st.accessPoints.size})",
                        color = NetColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                itemsIndexed(st.accessPoints, key = { idx, ap -> "${idx}_${ap.bssid}_${ap.frequencyMhz}" }) { _, ap ->
                    NetCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ap.ssid, color = NetColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(
                                    text = "Ch ${ap.channel} (${ap.bandLabel}, ${ap.channelWidthMhz}MHz) • ${ap.security} • ${ap.standardLabel}",
                                    color = NetColors.TextSecondary,
                                    fontSize = 11.sp
                                )
                                Text(ap.bssid, color = NetColors.TextMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            }
                            StatusPill(
                                text = "${ap.rssiDbm} dBm",
                                textColor = if (ap.rssiDbm >= -65) NetColors.Emerald else NetColors.Amber,
                                containerColor = if (ap.rssiDbm >= -65) NetColors.EmeraldDim else NetColors.AmberDim
                            )
                        }
                    }
                }
            }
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
                        security = wifiStatus.standardLabel,
                        standardLabel = wifiStatus.standardLabel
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
                .height(178.dp)
        ) {
            val leftPad = 36.dp.toPx()
            val rightPad = 14.dp.toPx()
            val topPad = 16.dp.toPx()
            val bottomPad = 24.dp.toPx()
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

            // Channel baseline & ticks for ALL channels in the selected band
            val tickPaint = android.graphics.Paint().apply {
                color = axisTextArgb
                textSize = 9f * density
                textAlign = android.graphics.Paint.Align.CENTER
                isAntiAlias = true
            }
            channelsAxis.forEachIndexed { idx, ch ->
                val x = xForChannel(ch.toFloat())
                val isPrimary24 = selectedBand == "2.4 GHz" && ch in setOf(1, 6, 11)
                val showLabel = when (selectedBand) {
                    "2.4 GHz" -> true
                    else -> idx % 3 == 0 || ch == wifiStatus.channel || (countsByCh[ch] ?: 0) > 0
                }
                drawLine(
                    color = if (isPrimary24) cyanColor.copy(alpha = 0.45f) else gridColor.copy(alpha = 0.6f),
                    start = Offset(x, bottomY - if (isPrimary24) 5.dp.toPx() else 2.dp.toPx()),
                    end = Offset(x, bottomY + 3.dp.toPx()),
                    strokeWidth = if (isPrimary24) 1.5.dp.toPx() else 1f
                )
                if (showLabel) {
                    drawContext.canvas.nativeCanvas.drawText(
                        ch.toString(),
                        x,
                        bottomY + 14.dp.toPx(),
                        tickPaint
                    )
                }
            }

            // Draw parabolic RF spectrum curves for each AP
            val ssidPaint = android.graphics.Paint().apply {
                color = highlightArgb
                textSize = 9.5f * density
                textAlign = android.graphics.Paint.Align.CENTER
                isAntiAlias = true
            }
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
                    color = apColor.copy(alpha = if (isConnectedAp) 0.28f else 0.14f)
                )
                drawPath(
                    path = strokePath,
                    color = apColor,
                    style = Stroke(width = if (isConnectedAp) 2.5.dp.toPx() else 1.6.dp.toPx(), cap = StrokeCap.Round)
                )

                if (idx < 6 || isConnectedAp) {
                    val label = ap.ssid.take(10)
                    drawContext.canvas.nativeCanvas.drawText(
                        if (isConnectedAp) "*$label" else label,
                        centerX,
                        (peakY - 4.dp.toPx()).coerceAtLeast(10.dp.toPx()),
                        ssidPaint
                    )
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
