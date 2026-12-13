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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adi.wlandroid.AppContainer
import dev.adi.wlandroid.ui.components.EmptyStateCard
import dev.adi.wlandroid.ui.components.NetCard
import dev.adi.wlandroid.ui.components.StatusPill
import dev.adi.wlandroid.ui.components.ToolTopBar
import dev.adi.wlandroid.ui.components.copyToClipboard
import dev.adi.wlandroid.ui.theme.NetColors

@Composable
fun ArpTableScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onPingHost: (String) -> Unit,
    onWakeHost: (String) -> Unit
) {
    val context = LocalContext.current
    val stateHolder = container.stateHolder
    val st by stateHolder.arpState.collectAsState()

    LaunchedEffect(Unit) {
        stateHolder.refreshArpTable()
    }

    val filtered = st.entries.filter { entry ->
        val filterMatch = when (st.filter) {
            "IPv4" -> !entry.isIpv6
            "IPv6" -> entry.isIpv6
            "Reachable" -> entry.stateLabel in setOf("REACHABLE", "COMPLETE", "PERMANENT", "DELAY", "GATEWAY")
            else -> true
        }
        val q = st.query.trim().lowercase()
        val queryMatch = q.isEmpty() ||
            entry.ip.lowercase().contains(q) ||
            entry.mac.lowercase().contains(q) ||
            (entry.vendor?.lowercase()?.contains(q) == true) ||
            entry.interfaceName.lowercase().contains(q)
        filterMatch && queryMatch
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        ToolTopBar(title = "ARP Table Viewer", onBack = onBack)

        NetCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = st.query,
                    onValueChange = { stateHolder.setArpQuery(it) },
                    label = { Text("Filter IP, MAC, Vendor, or Iface") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = { stateHolder.refreshArpTable() },
                    enabled = !st.isLoading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NetColors.Cyan,
                        contentColor = NetColors.OnAccent
                    ),
                    modifier = Modifier.height(54.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("All", "IPv4", "IPv6", "Reachable").forEach { f ->
                    FilterChip(
                        selected = st.filter == f,
                        onClick = { stateHolder.setArpFilter(f) },
                        label = { Text(f, fontSize = 12.sp) }
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            OutlinedButton(
                onClick = { stateHolder.probeForArpAndRefresh() },
                enabled = !st.isLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (st.isLoading) "Probing Subnet..." else "Probe Subnet & Refresh Neighbors (${filtered.size})")
            }
            if (st.isLoading) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = NetColors.Cyan,
                    trackColor = NetColors.CyanDim
                )
            }

            st.note?.let { msg ->
                Spacer(Modifier.height(6.dp))
                Text(msg, color = NetColors.Amber, fontSize = 11.sp)
            }
        }

        Spacer(Modifier.height(10.dp))

        if (filtered.isEmpty() && !st.isLoading) {
            EmptyStateCard(
                icon = Icons.Default.TableRows,
                title = "No ARP Entries Found",
                subtitle = "Run a LAN scan or tap 'Probe Gateway & Refresh Neighbors' to resolve reachable neighbors."
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 14.dp)
            ) {
                itemsIndexed(
                    items = filtered,
                    key = { idx, item -> "${idx}_${item.ip}_${item.interfaceName}_${item.mac}" }
                ) { _, entry ->
                    val validMac = entry.mac.matches(Regex("[0-9A-Fa-f:]{17}"))
                    NetCard(
                        modifier = Modifier.clickable {
                            copyToClipboard(context, "Neighbor", if (validMac) "${entry.ip} (${entry.mac})" else entry.ip)
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.ip,
                                    color = NetColors.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = "${entry.mac} • ${entry.interfaceName}",
                                    color = NetColors.Cyan,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp
                                )
                                val sub = buildString {
                                    append(entry.vendor ?: "Unknown Vendor")
                                    append(" • ")
                                    append(entry.source)
                                }
                                Text(sub, color = NetColors.TextSecondary, fontSize = 11.sp)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                val (pillFg, pillBg) = when (entry.stateLabel) {
                                    "REACHABLE", "COMPLETE", "PERMANENT" -> NetColors.Emerald to NetColors.EmeraldDim
                                    "STALE", "DELAY", "CACHED" -> NetColors.Amber to NetColors.AmberDim
                                    "FAILED", "INCOMPLETE" -> NetColors.Rose to NetColors.RoseDim
                                    else -> NetColors.Cyan to NetColors.CyanDim
                                }
                                StatusPill(text = entry.stateLabel, textColor = pillFg, containerColor = pillBg)
                            }
                        }

                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { copyToClipboard(context, if (validMac) "MAC Address" else "IP Address", if (validMac) entry.mac else entry.ip) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy", tint = NetColors.TextSecondary, modifier = Modifier.size(16.dp))
                            }
                            if (!entry.isIpv6) {
                                OutlinedButton(
                                    onClick = { onPingHost(entry.ip) },
                                    modifier = Modifier.height(32.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                                ) { Text("Ping", fontSize = 11.sp) }
                            }
                            if (validMac) {
                                OutlinedButton(
                                    onClick = { onWakeHost(entry.mac) },
                                    modifier = Modifier.height(32.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                                ) {
                                    Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Wake", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
