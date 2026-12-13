package dev.adi.wlandroid.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SignalCellularOff
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adi.wlandroid.AppContainer
import dev.adi.wlandroid.ui.components.NetCard
import dev.adi.wlandroid.ui.components.SparklineChart
import dev.adi.wlandroid.ui.components.copyToClipboard
import dev.adi.wlandroid.ui.theme.NetColors

object ToolRoutes {
    const val PING = "tool_ping"
    const val TRACEROUTE = "tool_traceroute"
    const val DNS = "tool_dns"
    const val WHOIS = "tool_whois"
    const val ARP = "tool_arp"
    const val WOL = "tool_wol"
    const val SUBNET = "tool_subnet"
    const val OUI = "tool_oui"
    const val SPEED_TEST = "tool_speed"
}

private data class ToolTile(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val route: String
)

@Composable
fun ToolsHubScreen(
    container: AppContainer,
    onNavigateTool: (String) -> Unit
) {
    val context = LocalContext.current
    val summaryState by container.stateHolder.toolsSummary.collectAsState()

    LaunchedEffect(Unit) {
        container.stateHolder.refreshToolsTransport()
    }

    val samples = summaryState.rollingPingSamples
    val active = summaryState.activeSummary
    val wifi = summaryState.wifiStatus
    val cell = summaryState.cellularStatus
    val isCellular = active.transportLabel.startsWith("Mobile Data") || active.transportLabel.startsWith("Cellular")
    val isWifi = active.transportLabel.startsWith("Wi-Fi")
    val isVpn = active.transportLabel.startsWith("VPN")
    val isOffline = active.transportLabel == "Offline"

    val tiles = remember {
        listOf(
            ToolTile("Ping", "ICMP & TCP RTT", Icons.Default.NetworkPing, ToolRoutes.PING),
            ToolTile("Traceroute", "Unlimited hops & ASN", Icons.Default.Route, ToolRoutes.TRACEROUTE),
            ToolTile("DNS Lookup", "DoH & UDP compare", Icons.Default.Dns, ToolRoutes.DNS),
            ToolTile("WHOIS / RDAP", "Domain, IP & GeoIP", Icons.Default.Public, ToolRoutes.WHOIS),
            ToolTile("ARP Table", "IP ↔ MAC neighbors", Icons.Default.TableRows, ToolRoutes.ARP),
            ToolTile("Wake on LAN", "Magic packet sender", Icons.Default.PowerSettingsNew, ToolRoutes.WOL),
            ToolTile("Subnet Calc", "CIDR & VLSM", Icons.Default.Calculate, ToolRoutes.SUBNET),
            ToolTile("OUI Lookup", "MAC Vendor DB", Icons.Default.Search, ToolRoutes.OUI),
            ToolTile("Speed Test", "Throughput & Rx/Tx", Icons.Default.Speed, ToolRoutes.SPEED_TEST)
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = "Tools",
            color = NetColors.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(10.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            item(span = { GridItemSpan(2) }) {
                NetCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1.7f)
                        ) {
                            SparklineChart(
                                values = samples,
                                maxSlots = 45,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(74.dp)
                            )
                            Spacer(Modifier.height(4.dp))
                            val avg = if (samples.isNotEmpty()) "%.0f ms".format(samples.average()) else "--"
                            Text(
                                text = "Ping ${summaryState.pingTargetHost} • Avg $avg (${samples.size}/45s)",
                                color = NetColors.TextSecondary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = NetColors.SurfaceElevated,
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    if (active.localIpv4 != "0.0.0.0") {
                                        copyToClipboard(context, "Local IP", active.localIpv4)
                                    }
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                val (icon, topText, bottomText, tint) = when {
                                    isCellular -> Quad(
                                        Icons.Default.SignalCellularAlt,
                                        cell.signalDbm?.let { "$it dBm" } ?: cell.networkType,
                                        "${cell.carrierName}\n${cell.networkType}",
                                        NetColors.Cyan
                                    )
                                    isWifi -> Quad(
                                        Icons.Default.Wifi,
                                        "${wifi.rssiDbm} dBm",
                                        "${wifi.bandLabel}\nCh ${wifi.channel}",
                                        NetColors.Emerald
                                    )
                                    isVpn -> Quad(
                                        Icons.Default.VpnLock,
                                        "VPN Active",
                                        active.localIpv4,
                                        NetColors.Cyan
                                    )
                                    isOffline -> Quad(
                                        Icons.Default.SignalCellularOff,
                                        "Offline",
                                        "No Link",
                                        NetColors.Rose
                                    )
                                    else -> Quad(
                                        Icons.Default.Lan,
                                        active.interfaceName,
                                        active.localIpv4,
                                        NetColors.Cyan
                                    )
                                }
                                Text(
                                    text = topText,
                                    color = NetColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(4.dp))
                                Icon(
                                    imageVector = icon,
                                    contentDescription = active.transportLabel,
                                    tint = tint,
                                    modifier = Modifier.size(26.dp)
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = bottomText,
                                    color = NetColors.TextSecondary,
                                    fontSize = 10.sp,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                }
            }

            items(
                items = tiles,
                span = { tile ->
                    if (tile.route == ToolRoutes.SPEED_TEST) GridItemSpan(2) else GridItemSpan(1)
                }
            ) { tile ->
                val isWide = tile.route == ToolRoutes.SPEED_TEST
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = NetColors.Surface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, NetColors.Border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isWide) 76.dp else 86.dp)
                        .clickable { onNavigateTool(tile.route) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = NetColors.CyanDim,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = tile.icon,
                                    contentDescription = tile.title,
                                    tint = NetColors.Cyan,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tile.title,
                                color = NetColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            Text(
                                text = tile.subtitle,
                                color = NetColors.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
                        if (isWide) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = NetColors.TextMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
