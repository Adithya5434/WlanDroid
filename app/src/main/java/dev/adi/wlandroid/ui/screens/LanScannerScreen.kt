package dev.adi.wlandroid.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DevicesOther
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adi.wlandroid.AppContainer
import dev.adi.wlandroid.core.model.DeviceType
import dev.adi.wlandroid.core.model.DiscoveredHost
import dev.adi.wlandroid.core.network.UtilitiesEngine
import dev.adi.wlandroid.data.local.ScanSnapshotEntity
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanScannerScreen(
    container: AppContainer,
    onScanPorts: (String) -> Unit,
    onPingHost: (String) -> Unit,
    embedded: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stateHolder = container.stateHolder
    val uiState by stateHolder.lanState.collectAsState()
    val appSettings by container.settings.settings.collectAsState()
    val locationWarning = if (appSettings.saveLocationEnabled && appSettings.saveLocationLanScan) {
        stateHolder.locationWarningIfEnabled(appSettings.saveLocationLanScan)
    } else null
    val lanSnapshots by container.database.dao().observeScanSnapshots().collectAsState(initial = emptyList())
    val dateFmt = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }

    var selectedHost by remember { mutableStateOf<DiscoveredHost?>(null) }
    var selectedSnapshot by remember { mutableStateOf<ScanSnapshotEntity?>(null) }
    var dropdownExpanded by remember { mutableStateOf(false) }
    var subTab by remember { mutableIntStateOf(0) } // 0 = Devices, 1 = Network Scan History

    LaunchedEffect(Unit) {
        stateHolder.refreshAvailableNetworks()
    }
    LaunchedEffect(uiState.isScanning) {
        if (uiState.isScanning) dropdownExpanded = false
    }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LAN Scanner",
                    color = NetColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                val canScanTop = uiState.selectedNetwork != null && uiState.availableNetworks.isNotEmpty()
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                uiState.isScanning -> NetColors.Rose
                                canScanTop -> NetColors.Cyan
                                else -> NetColors.TextMuted.copy(alpha = 0.25f)
                            }
                        )
                        .clickable(enabled = uiState.isScanning || canScanTop) {
                            if (uiState.isScanning) stateHolder.stopLanScan()
                            else {
                                subTab = 0
                                stateHolder.startLanScan()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (uiState.isScanning) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = if (uiState.isScanning) "Stop Scan" else "Start Scan",
                        tint = if (uiState.isScanning || canScanTop) NetColors.OnAccent else NetColors.TextMuted
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        val activeNet = uiState.selectedNetwork
        val canScan = activeNet != null && uiState.availableNetworks.isNotEmpty()
        val dropdownLocked = uiState.isScanning
        NetCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExposedDropdownMenuBox(
                    expanded = dropdownExpanded && !dropdownLocked,
                    onExpandedChange = { open ->
                        if (!uiState.isScanning) {
                            if (open) stateHolder.refreshAvailableNetworks()
                            dropdownExpanded = open
                        } else {
                            dropdownExpanded = false
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    val displayText = activeNet?.let {
                        "${it.ssid ?: it.transportLabel} • ${it.localIpv4}"
                    } ?: "No Wi-Fi / LAN connected"
                    // Non-selectable Surface anchor so long-press NEVER highlights/selects text
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = NetColors.Background.copy(alpha = 0.55f),
                        border = BorderStroke(
                            1.dp,
                            if (dropdownExpanded && !dropdownLocked) NetColors.Cyan else NetColors.Border
                        ),
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = !dropdownLocked)
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .alpha(if (uiState.isScanning) 0.55f else 1f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (uiState.isScanning) "Active Network Interface (Locked)" else "Active Network Interface",
                                    color = NetColors.TextMuted,
                                    fontSize = 10.sp
                                )
                                Text(
                                    text = displayText,
                                    color = NetColors.TextPrimary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownExpanded && !dropdownLocked)
                        }
                    }
                    ExposedDropdownMenu(
                        expanded = dropdownExpanded && !dropdownLocked,
                        onDismissRequest = { dropdownExpanded = false }
                    ) {
                        if (uiState.availableNetworks.isEmpty()) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "No Wi-Fi / LAN connected (Tap to refresh)",
                                        fontSize = 12.sp,
                                        color = NetColors.TextSecondary
                                    )
                                },
                                onClick = {
                                    stateHolder.refreshAvailableNetworks()
                                    dropdownExpanded = false
                                }
                            )
                        } else {
                            uiState.availableNetworks.forEach { net ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "${net.ssid ?: net.transportLabel} (${net.localIpv4})",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 13.sp
                                        )
                                    },
                                    onClick = {
                                        stateHolder.selectNetwork(net)
                                        dropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
                if (embedded) {
                    Button(
                        onClick = {
                            if (uiState.isScanning) stateHolder.stopLanScan()
                            else if (canScan) {
                                subTab = 0
                                stateHolder.startLanScan()
                            }
                        },
                        enabled = uiState.isScanning || canScan,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (uiState.isScanning) NetColors.Rose else NetColors.Cyan,
                            contentColor = NetColors.OnAccent,
                            disabledContainerColor = NetColors.TextMuted.copy(alpha = 0.25f),
                            disabledContentColor = NetColors.TextMuted
                        ),
                        modifier = Modifier.height(54.dp)
                    ) {
                        Icon(
                            imageVector = if (uiState.isScanning) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = if (uiState.isScanning) "Stop Scan" else "Start Scan"
                        )
                    }
                }
            }

            if (!canScan && !uiState.isScanning) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Connect to Wi-Fi, Hotspot, or Ethernet to scan LAN (mobile data scanning is disabled).",
                    color = NetColors.TextMuted,
                    fontSize = 11.sp
                )
            }
            uiState.errorMsg?.let { err ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = err,
                    color = NetColors.Rose,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            locationWarning?.let { warn ->
                Spacer(Modifier.height(6.dp))
                LocationOffWarning(warn)
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    activeNet?.gatewayIp?.let { gw ->
                        Text(
                            text = "Gateway $gw",
                            color = NetColors.TextSecondary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.clickable { copyToClipboard(context, "Gateway IP", gw) }
                        )
                    }
                    activeNet?.localIpv4?.let { local ->
                        Text(
                            text = "This Device $local",
                            color = NetColors.TextSecondary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.clickable { copyToClipboard(context, "Local IP", local) }
                        )
                    }
                }
                StatusPill(text = "${uiState.hosts.size} Online")
            }

            if (uiState.isScanning) {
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
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Scanning network in background (${uiState.scannedText} hosts)...",
                    color = NetColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = subTab == 0,
                onClick = { subTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 2)
            ) { Text("Devices (${uiState.hosts.size})") }
            SegmentedButton(
                selected = subTab == 1,
                onClick = { subTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 2)
            ) { Text("History (${lanSnapshots.size})") }
        }

        Spacer(Modifier.height(10.dp))

        if (subTab == 0) {
            if (uiState.hosts.isEmpty() && !uiState.isScanning) {
                EmptyStateCard(
                    icon = Icons.Default.Lan,
                    title = "Ready to Scan Network",
                    subtitle = "Choose a Wi-Fi or Hotspot interface above and tap Play to discover connected devices."
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(uiState.hosts, key = { it.ip }) { host ->
                        HostItemCard(
                            host = host,
                            onCopyIp = { copyToClipboard(context, "Device IP", host.ip) },
                            onClick = { selectedHost = host }
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                if (lanSnapshots.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Default.History,
                            title = "No Network Scans Yet",
                            subtitle = "Completed LAN scans are automatically archived here by subnet."
                        )
                    }
                }
                items(lanSnapshots, key = { it.id }) { snap ->
                    NetCard(
                        modifier = Modifier.clickable {
                            selectedSnapshot = snap
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = snap.subnetCidr,
                                    color = NetColors.Cyan,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 15.sp
                                )
                                Text(
                                    text = "${snap.ssid ?: "LAN"} • ${snap.hostCount} IPs found • ${dateFmt.format(Date(snap.timestampMs))}",
                                    color = NetColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                                snap.statusNote?.let { note ->
                                    Text(
                                        text = note,
                                        color = NetColors.Rose,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                            IconButton(onClick = {
                                scope.launch { container.database.dao().deleteScanSnapshot(snap.id) }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = NetColors.TextMuted)
                            }
                        }
                    }
                }
            }
        }
    }

    selectedSnapshot?.let { snap ->
        val savedHosts = remember(snap.id) { UtilitiesEngine.parseHostsFromJson(snap.summaryJson) }
        ModalBottomSheet(
            onDismissRequest = { selectedSnapshot = null },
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = snap.subnetCidr,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = NetColors.Cyan
                        )
                        Text(
                            text = "${snap.ssid ?: "LAN"} • ${savedHosts.size} IPs • ${dateFmt.format(Date(snap.timestampMs))}",
                            fontSize = 12.sp,
                            color = NetColors.TextSecondary
                        )
                        snap.statusNote?.let { note ->
                            Text(
                                text = note,
                                fontSize = 11.sp,
                                color = NetColors.Rose,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    IconButton(onClick = { copyToClipboard(context, "Subnet", snap.subnetCidr) }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy Subnet", tint = NetColors.TextSecondary)
                    }
                }
                if (snap.latitude != null && snap.longitude != null) {
                    Spacer(Modifier.height(6.dp))
                    SavedLocationRow(snap.latitude, snap.longitude, snap.locationAccuracyM)
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(savedHosts, key = { it.ip }) { h ->
                        NetCard(
                            modifier = Modifier.clickable { selectedHost = h }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = h.ip,
                                        color = NetColors.TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    val sub = buildString {
                                        append(h.hostname ?: h.deviceType.label)
                                        if (!h.vendor.isNullOrBlank()) append(" (${h.vendor})")
                                        if (h.openPorts.isNotEmpty()) append(" • Ports: ${h.openPorts.joinToString(",")}")
                                    }
                                    Text(sub, color = NetColors.TextSecondary, fontSize = 12.sp)
                                    if (!h.mac.isNullOrBlank() || h.rttMs != null) {
                                        val meta = listOfNotNull(
                                            h.mac,
                                            h.rttMs?.let { "$it ms" },
                                            h.discoverySource.takeIf { it.isNotBlank() }
                                        ).joinToString(" • ")
                                        Text(
                                            text = meta,
                                            color = NetColors.TextMuted,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { copyToClipboard(context, "IP", h.ip) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy IP",
                                        tint = NetColors.TextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    selectedHost?.let { host ->
        ModalBottomSheet(
            onDismissRequest = { selectedHost = null },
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
                    Column(
                        modifier = Modifier.clickable { copyToClipboard(context, "Device IP", host.ip) }
                    ) {
                        Text(
                            text = host.hostname ?: host.deviceType.label,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = NetColors.TextPrimary
                        )
                        Text(
                            text = host.ip,
                            fontSize = 14.sp,
                            fontFamily = FontFamily.Monospace,
                            color = NetColors.Cyan
                        )
                    }
                    if (host.isNew) {
                        StatusPill("NEW", textColor = NetColors.Cyan, containerColor = NetColors.CyanDim)
                    }
                }
                Spacer(Modifier.height(12.dp))
                KeyValueRow("IP Address", host.ip, copyable = true)
                KeyValueRow("Hostname", host.hostname ?: "--", copyable = !host.hostname.isNullOrBlank())
                KeyValueRow("Category", host.deviceType.label)
                KeyValueRow("MAC Address", host.mac ?: "Hidden (Android 11+ privacy)", copyable = !host.mac.isNullOrBlank())
                KeyValueRow("Vendor", host.vendor ?: "--")
                KeyValueRow("Latency", host.rttMs?.let { "$it ms" } ?: "--")
                KeyValueRow("Open Quick Ports", host.openPorts.joinToString(", ").ifEmpty { "None detected" })
                if (host.services.isNotEmpty()) {
                    KeyValueRow("Services", host.services.joinToString(", "))
                }
                KeyValueRow("Discovery Source", host.discoverySource)

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            selectedHost = null
                            selectedSnapshot = null
                            onScanPorts(host.ip)
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = NetColors.Cyan, contentColor = NetColors.OnAccent)
                    ) { Text("Scan Ports") }

                    FilledTonalButton(
                        onClick = {
                            selectedHost = null
                            selectedSnapshot = null
                            onPingHost(host.ip)
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Ping") }
                }

                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { copyToClipboard(context, "Device IP", host.ip) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy IP Address")
                }

                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun HostItemCard(
    host: DiscoveredHost,
    onCopyIp: () -> Unit,
    onClick: () -> Unit
) {
    NetCard(
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(NetColors.SurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = iconForDeviceType(host.deviceType),
                    contentDescription = host.deviceType.label,
                    tint = if (host.isGateway) NetColors.Cyan else NetColors.TextPrimary
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = host.ip,
                    color = NetColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                )
                val subtitle = buildString {
                    append(host.hostname ?: host.deviceType.label)
                    if (!host.vendor.isNullOrBlank()) append(" (${host.vendor})")
                }
                Text(
                    text = subtitle,
                    color = NetColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1
                )
                if (host.openPorts.isNotEmpty()) {
                    Text(
                        text = "Ports: ${host.openPorts.take(5).joinToString(", ")}",
                        color = NetColors.TextMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            IconButton(onClick = onCopyIp) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Copy IP",
                    tint = NetColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (host.isNew) {
                    StatusPill("NEW", textColor = NetColors.Cyan, containerColor = NetColors.CyanDim)
                } else if (host.isLocalDevice) {
                    StatusPill("THIS DEVICE", textColor = NetColors.Cyan, containerColor = NetColors.CyanDim)
                }
                host.rttMs?.let {
                    StatusPill("${it} ms")
                }
            }
        }
    }
}

private fun iconForDeviceType(type: DeviceType): ImageVector = when (type) {
    DeviceType.ROUTER -> Icons.Default.Router
    DeviceType.NAS -> Icons.Default.Storage
    DeviceType.PC -> Icons.Default.Computer
    DeviceType.PHONE -> Icons.Default.PhoneAndroid
    DeviceType.TV -> Icons.Default.Tv
    DeviceType.PRINTER -> Icons.Default.Print
    DeviceType.IOT -> Icons.Default.Memory
    DeviceType.UNKNOWN -> Icons.Default.DevicesOther
}
