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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adi.wlandroid.AppContainer
import dev.adi.wlandroid.core.model.PortPreset
import dev.adi.wlandroid.core.network.UtilitiesEngine
import dev.adi.wlandroid.data.local.PortScanHistoryEntity
import dev.adi.wlandroid.ui.components.EmptyStateCard
import dev.adi.wlandroid.ui.components.KeyValueRow
import dev.adi.wlandroid.ui.components.LocationOffWarning
import dev.adi.wlandroid.ui.components.NetCard
import dev.adi.wlandroid.ui.components.SavedLocationRow
import dev.adi.wlandroid.ui.components.StatusPill
import dev.adi.wlandroid.ui.components.copyToClipboard
import dev.adi.wlandroid.ui.theme.NetColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PortScannerScreen(
    container: AppContainer,
    embedded: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stateHolder = container.stateHolder
    val uiState by stateHolder.portState.collectAsState()
    val appSettings by container.settings.settings.collectAsState()
    val locationWarning = if (appSettings.saveLocationEnabled && appSettings.saveLocationPortScan) {
        stateHolder.locationWarningIfEnabled(appSettings.saveLocationPortScan)
    } else null
    val portHistory by container.database.dao().observePortHistory().collectAsState(initial = emptyList())
    val dateFmt = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }

    var expandedPort by remember { mutableStateOf<Int?>(null) }
    var selectedHistoryItem by remember { mutableStateOf<PortScanHistoryEntity?>(null) }
    var subTab by remember { mutableIntStateOf(0) } // 0 = Open Ports, 1 = Port Scan History

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (embedded) Modifier
                else Modifier
                    .background(NetColors.Background)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            )
    ) {
        if (!embedded) {
            Text(
                text = "Port Scanner",
                color = NetColors.TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
        }

        NetCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = uiState.targetHost,
                    onValueChange = { stateHolder.setPortTarget(it) },
                    enabled = !uiState.isScanning,
                    label = { Text("Target IP or Domain") },
                    trailingIcon = {
                        if (uiState.targetHost.isNotBlank()) {
                            IconButton(onClick = { copyToClipboard(context, "Target", uiState.targetHost) }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy Target", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (uiState.isScanning) stateHolder.stopPortScan()
                        else {
                            subTab = 0
                            stateHolder.startPortScan()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (uiState.isScanning) NetColors.Rose else NetColors.Cyan,
                        contentColor = NetColors.OnAccent
                    ),
                    modifier = Modifier.height(54.dp)
                ) {
                    Icon(
                        imageVector = if (uiState.isScanning) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = null
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                PortPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = uiState.selectedPreset == preset,
                        onClick = { stateHolder.setPortPreset(preset) },
                        enabled = !uiState.isScanning,
                        label = { Text(preset.title, fontSize = 12.sp) }
                    )
                }
            }

            if (uiState.selectedPreset == PortPreset.CUSTOM) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = uiState.customPorts,
                    onValueChange = { stateHolder.setCustomPorts(it) },
                    enabled = !uiState.isScanning,
                    label = { Text("Custom Ports (e.g. 22,80,443,8000-8100)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            uiState.errorMsg?.let { err ->
                Spacer(Modifier.height(8.dp))
                Text(err, color = NetColors.Rose, fontSize = 12.sp)
            }
            locationWarning?.let { warn ->
                Spacer(Modifier.height(6.dp))
                LocationOffWarning(warn)
            }

            if (uiState.isScanning || uiState.totalPorts > 0) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { uiState.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = NetColors.Cyan,
                    trackColor = NetColors.SurfaceElevated
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (uiState.isScanning) {
                        "Scanning ${uiState.scannedPorts}/${uiState.totalPorts} ports • ${uiState.openPorts.size} Open"
                    } else {
                        "Scanned ${uiState.totalPorts} ports • ${uiState.openPorts.size} Open"
                    },
                    color = NetColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = subTab == 0,
                onClick = { subTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 2)
            ) { Text("Open Ports (${uiState.openPorts.size})") }
            SegmentedButton(
                selected = subTab == 1,
                onClick = { subTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 2)
            ) { Text("History (${portHistory.size})") }
        }

        Spacer(Modifier.height(10.dp))

        if (subTab == 0) {
            if (uiState.openPorts.isEmpty() && !uiState.isScanning && uiState.totalPorts == 0) {
                EmptyStateCard(
                    icon = Icons.Default.Radar,
                    title = "Ready for Port Scan",
                    subtitle = "Enter an IP or domain, choose a port preset above, and tap Play."
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(uiState.openPorts, key = { it.port }) { result ->
                    val expanded = expandedPort == result.port
                    NetCard(
                        modifier = Modifier.clickable {
                            expandedPort = if (expanded) null else result.port
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "${result.port} / ${result.protocol} • ${result.serviceName}",
                                        color = NetColors.TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    if (result.tlsInfo != null) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = "TLS",
                                            tint = NetColors.Emerald,
                                            modifier = Modifier.padding(start = 6.dp)
                                        )
                                    }
                                }
                                val subtitle = buildString {
                                    if (!result.banner.isNullOrBlank()) append(result.banner)
                                    if (result.tlsInfo != null) {
                                        if (isNotEmpty()) append(" • ")
                                        append("${result.tlsInfo.protocol} • Cert (${result.tlsInfo.daysRemaining}d)")
                                    }
                                    if (isEmpty()) append("TCP handshake succeeded (${result.rttMs} ms)")
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = subtitle,
                                    color = NetColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            IconButton(onClick = {
                                copyToClipboard(context, "Endpoint", "${uiState.targetHost}:${result.port}")
                            }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy Port", tint = NetColors.TextSecondary, modifier = Modifier.size(18.dp))
                            }
                            StatusPill("OPEN")
                        }

                        if (expanded && result.tlsInfo != null) {
                            Spacer(Modifier.height(10.dp))
                            KeyValueRow("Subject CN", result.tlsInfo.subjectCn, copyable = true)
                            KeyValueRow("Issuer", result.tlsInfo.issuerCn)
                            KeyValueRow("Protocol", result.tlsInfo.protocol)
                            KeyValueRow("Cipher", result.tlsInfo.cipherSuite)
                            KeyValueRow("Valid Days", "${result.tlsInfo.daysRemaining} days")
                            if (result.tlsInfo.sans.isNotEmpty()) {
                                KeyValueRow("SANs", result.tlsInfo.sans.joinToString(", "))
                            }
                        }
                    }
                }
            }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                if (portHistory.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Default.History,
                            title = "No Port Scans Yet",
                            subtitle = "Completed port scans are saved here for quick review."
                        )
                    }
                }
                items(portHistory, key = { it.id }) { item ->
                    NetCard(
                        modifier = Modifier.clickable {
                            selectedHistoryItem = item
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (item.resolvedIp != item.targetHost && item.resolvedIp.isNotBlank()) {
                                        "${item.resolvedIp} (${item.targetHost})"
                                    } else {
                                        item.targetHost
                                    },
                                    color = NetColors.Cyan,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 15.sp
                                )
                                Text(
                                    text = "${item.presetName} • ${item.openCount} open • ${dateFmt.format(Date(item.timestampMs))}",
                                    color = NetColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                                item.statusNote?.let { note ->
                                    Text(
                                        text = note,
                                        color = NetColors.Rose,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                if (item.latitude != null && item.longitude != null) {
                                    SavedLocationRow(item.latitude, item.longitude, item.locationAccuracyM)
                                }
                            }
                            IconButton(onClick = {
                                scope.launch { container.database.dao().deletePortHistory(item.id) }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = NetColors.TextMuted)
                            }
                        }
                    }
                }
            }
        }
    }

    selectedHistoryItem?.let { item ->
        val savedPorts = remember(item.id) { UtilitiesEngine.parsePortsFromJson(item.resultsJson) }
        val displayIp = item.resolvedIp.ifBlank { item.targetHost }
        ModalBottomSheet(
            onDismissRequest = { selectedHistoryItem = null },
            containerColor = NetColors.Surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = displayIp,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = NetColors.Cyan
                        )
                        Text(
                            text = "${item.targetHost} • ${item.presetName} • ${savedPorts.size} open",
                            fontSize = 12.sp,
                            color = NetColors.TextSecondary
                        )
                        item.statusNote?.let { note ->
                            Text(
                                text = note,
                                fontSize = 11.sp,
                                color = NetColors.Rose,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        if (item.latitude != null && item.longitude != null) {
                            SavedLocationRow(item.latitude, item.longitude, item.locationAccuracyM)
                        }
                    }
                    IconButton(onClick = { copyToClipboard(context, "IP", displayIp) }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy IP", tint = NetColors.TextSecondary)
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (savedPorts.isEmpty()) {
                    NetCard {
                        Text(
                            text = item.openPortsSummary.ifBlank { "No open ports discovered." },
                            color = NetColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().height(340.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(savedPorts, key = { it.port }) { p ->
                            NetCard(
                                modifier = Modifier.clickable {
                                    copyToClipboard(context, "Endpoint", "$displayIp:${p.port}")
                                }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${p.port} / ${p.protocol} • ${p.serviceName}",
                                            color = NetColors.TextPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        val extra = listOfNotNull(
                                            p.banner,
                                            p.tlsInfo?.let { "${it.protocol} • ${it.subjectCn} (${it.daysRemaining}d)" }
                                        ).joinToString(" • ").ifEmpty { "RTT ${p.rttMs} ms" }
                                        Text(extra, color = NetColors.TextSecondary, fontSize = 12.sp)
                                    }
                                    StatusPill("OPEN")
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
