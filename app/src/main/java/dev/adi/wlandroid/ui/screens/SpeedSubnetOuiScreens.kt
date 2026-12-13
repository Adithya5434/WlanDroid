package dev.adi.wlandroid.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adi.wlandroid.AppContainer
import dev.adi.wlandroid.ui.components.EmptyStateCard
import dev.adi.wlandroid.ui.components.KeyValueRow
import dev.adi.wlandroid.ui.components.NetCard
import dev.adi.wlandroid.ui.components.StatusPill
import dev.adi.wlandroid.ui.components.ToolTopBar
import dev.adi.wlandroid.ui.components.copyToClipboard
import dev.adi.wlandroid.ui.theme.NetColors
import kotlinx.coroutines.delay

@Composable
fun SpeedTestScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val stateHolder = container.stateHolder
    val st by stateHolder.speedState.collectAsState()
    var liveRxKbps by remember { mutableLongStateOf(0L) }
    var liveTxKbps by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        var (prevRx, prevTx) = container.networkInfo.getTrafficBytes()
        while (true) {
            delay(1000L)
            val (rx, tx) = container.networkInfo.getTrafficBytes()
            liveRxKbps = ((rx - prevRx).coerceAtLeast(0L) * 8) / 1000
            liveTxKbps = ((tx - prevTx).coerceAtLeast(0L) * 8) / 1000
            prevRx = rx
            prevTx = tx
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ToolTopBar(title = "Speed Test & Traffic", onBack = onBack)

        NetCard {
            val isErrorPhase = st.result.phase.startsWith("Unable")
            Text(
                text = st.result.phase,
                color = if (isErrorPhase) NetColors.Rose else NetColors.Cyan,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { st.result.progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = NetColors.Cyan,
                trackColor = NetColors.SurfaceElevated
            )
            Spacer(Modifier.height(12.dp))
            KeyValueRow("Download", "${"%.2f".format(st.result.downloadMbps)} Mbps", NetColors.Emerald)
            KeyValueRow("Upload", "${"%.2f".format(st.result.uploadMbps)} Mbps", NetColors.Cyan)
            KeyValueRow("Idle Latency", st.result.idleLatencyMs?.let { "${"%.1f".format(it)} ms" } ?: "--")
            KeyValueRow("Loaded Latency", st.result.loadedLatencyMs?.let { "${"%.1f".format(it)} ms" } ?: "--")
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { stateHolder.toggleSpeedTest() },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (st.running) NetColors.Rose else NetColors.Cyan,
                    contentColor = NetColors.OnAccent
                )
            ) { Text(if (st.running) "Cancel Test" else "Start Speed Test") }
        }

        NetCard {
            Text("Live Device Bandwidth (All Interfaces)", color = NetColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            KeyValueRow("Current Rx Rate", "$liveRxKbps Kbps", NetColors.Emerald)
            KeyValueRow("Current Tx Rate", "$liveTxKbps Kbps", NetColors.Cyan)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubnetCalculatorScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val stateHolder = container.stateHolder
    val st by stateHolder.subnetState.collectAsState()
    var modeTab by remember { mutableIntStateOf(0) } // 0 = Details, 1 = Subnet Generator

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ToolTopBar(title = "Subnet Calculator & Generator", onBack = onBack)

        NetCard {
            OutlinedTextField(
                value = st.input,
                onValueChange = { stateHolder.updateSubnetInput(it) },
                label = { Text("Base IPv4 / CIDR (e.g. 192.168.1.0/24)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            st.error?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, color = NetColors.Rose, fontSize = 12.sp)
            }
        }

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = modeTab == 0,
                onClick = { modeTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 2)
            ) { Text("Calculator") }
            SegmentedButton(
                selected = modeTab == 1,
                onClick = { modeTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 2)
            ) { Text("Subnet Generator") }
        }

        val calc = st.calc
        if (calc != null) {
            if (modeTab == 0) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NetCard {
                        KeyValueRow("Network Address", "${calc.networkAddress}/${calc.cidrPrefix}", NetColors.Cyan, copyable = true)
                        KeyValueRow("Broadcast Address", calc.broadcastAddress, copyable = true)
                        KeyValueRow("Netmask", calc.netmask, copyable = true)
                        KeyValueRow("Wildcard Mask", calc.wildcardMask, copyable = true)
                        KeyValueRow("First Usable Host", calc.firstUsable, NetColors.Emerald, copyable = true)
                        KeyValueRow("Last Usable Host", calc.lastUsable, NetColors.Emerald, copyable = true)
                        KeyValueRow("Usable Hosts", "${calc.usableHosts} (Total ${calc.totalAddresses})")
                        KeyValueRow("IP Class / Scope", "${calc.ipClass} • ${if (calc.isPrivate) "Private (RFC1918/6598)" else "Public"}")
                        KeyValueRow("Binary Network", calc.binaryNetwork, NetColors.Cyan, copyable = true)
                    }
                }
            } else {
                NetCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Split Prefix Mask", color = NetColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                text = "/${calc.cidrPrefix} -> /${st.splitPrefix} • ${st.generatedSubnets.size} subnet(s) listed",
                                color = NetColors.Cyan,
                                fontSize = 11.sp
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            OutlinedButton(
                                onClick = { stateHolder.updateSubnetSplitPrefix(st.splitPrefix - 1) },
                                enabled = st.splitPrefix > calc.cidrPrefix,
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.Remove, contentDescription = "Larger Subnets", modifier = Modifier.size(16.dp))
                            }
                            StatusPill("/${st.splitPrefix}")
                            OutlinedButton(
                                onClick = { stateHolder.updateSubnetSplitPrefix(st.splitPrefix + 1) },
                                enabled = st.splitPrefix < 32,
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Smaller Subnets", modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(2, 4, 8, 16, 32).forEach { cnt ->
                            val targetP = dev.adi.wlandroid.core.network.UtilitiesEngine.prefixForSubnetCount(calc.cidrPrefix, cnt)
                            FilterChip(
                                selected = st.splitPrefix == targetP,
                                onClick = { stateHolder.splitSubnetByCount(cnt) },
                                label = { Text("${cnt}x (/$targetP)", fontSize = 11.sp) }
                            )
                        }
                    }
                    st.generatorError?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, color = NetColors.Rose, fontSize = 11.sp)
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 14.dp)
                ) {
                    items(st.generatedSubnets, key = { it.cidr }) { sub ->
                        NetCard(
                            modifier = Modifier.clickable {
                                copyToClipboard(context, "Subnet", sub.cidr)
                            }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "#${sub.index}  ${sub.cidr}",
                                        color = NetColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "Range: ${sub.firstUsable} – ${sub.lastUsable}",
                                        color = NetColors.Emerald,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp
                                    )
                                    Text(
                                        text = "Broadcast: ${sub.broadcastAddress} • Mask: ${sub.netmask}",
                                        color = NetColors.TextSecondary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    StatusPill("${sub.usableHosts} hosts")
                                    Icon(
                                        Icons.Default.ContentCopy,
                                        contentDescription = "Copy Subnet",
                                        tint = NetColors.TextMuted,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OuiLookupScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val stateHolder = container.stateHolder
    val st by stateHolder.ouiState.collectAsState()

    DisposableEffect(Unit) {
        onDispose {
            stateHolder.clearOuiSearch()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        ToolTopBar(
            title = "MAC / OUI Vendor Lookup",
            onBack = {
                stateHolder.clearOuiSearch()
                onBack()
            }
        )

        NetCard {
            OutlinedTextField(
                value = st.query,
                onValueChange = { stateHolder.updateOuiQuery(it) },
                label = { Text("Search MAC / full address (e.g. B8:27:EB) or Vendor") },
                trailingIcon = {
                    if (st.query.isNotBlank()) {
                        IconButton(onClick = { stateHolder.clearOuiSearch() }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear Search", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (st.totalPrefixes > 0) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (st.query.isBlank()) {
                        "${st.totalPrefixes} IEEE OUI MAC prefixes loaded"
                    } else {
                        "${st.totalPrefixes} IEEE OUI MAC prefixes loaded • Showing ${st.results.size} match(es)"
                    },
                    color = NetColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        if (st.query.isBlank()) {
            EmptyStateCard(
                icon = Icons.Default.Search,
                title = "Search MAC or Vendor",
                subtitle = "Enter any MAC prefix, full MAC address (AA:BB:CC:DD:EE:FF), or manufacturer name to query the IEEE OUI database."
            )
        } else if (st.results.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Default.Search,
                title = "No Matching OUI Found",
                subtitle = "Try a shorter prefix (first 6 hex chars) or another vendor keyword."
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(st.results, key = { it.prefixHex }) { item ->
                    NetCard(
                        modifier = Modifier.clickable {
                            copyToClipboard(context, "OUI Prefix", "${item.formattedPrefix} (${item.vendor})")
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.vendor,
                                color = NetColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            StatusPill(item.formattedPrefix, textColor = NetColors.Cyan, containerColor = NetColors.CyanDim)
                        }
                    }
                }
            }
        }
    }
}
