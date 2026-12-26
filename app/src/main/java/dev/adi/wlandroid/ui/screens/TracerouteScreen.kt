package dev.adi.wlandroid.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adi.wlandroid.AppContainer
import dev.adi.wlandroid.core.model.TracerouteHop
import dev.adi.wlandroid.ui.components.EmptyStateCard
import dev.adi.wlandroid.ui.components.KeyValueRow
import dev.adi.wlandroid.ui.components.LocationOffWarning
import dev.adi.wlandroid.ui.components.NetCard
import dev.adi.wlandroid.ui.components.SavedLocationRow
import dev.adi.wlandroid.ui.components.StatusPill
import dev.adi.wlandroid.ui.components.ToolTopBar
import dev.adi.wlandroid.ui.components.copyToClipboard
import dev.adi.wlandroid.ui.theme.NetColors

@Composable
fun TracerouteScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onPingHop: (String) -> Unit,
    onScanHopPorts: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stateHolder = container.stateHolder
    val st by stateHolder.tracerouteState.collectAsState()
    val appSettings by container.settings.settings.collectAsState()
    val locationWarning = if (appSettings.saveLocationEnabled && appSettings.saveLocationTraceroute) {
        stateHolder.locationWarningIfEnabled(appSettings.saveLocationTraceroute)
    } else null
    val traceHistory by container.database.dao().observeTracerouteHistory().collectAsState(initial = emptyList())
    val dateFmt = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }
    var expandedHop by remember { mutableStateOf<Int?>(null) }
    var subTab by remember { mutableIntStateOf(0) } // 0 = Route Hops, 1 = History
    var navigatingToHopAction by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        navigatingToHopAction = false
    }

    DisposableEffect(Unit) {
        onDispose {
            if (!navigatingToHopAction) {
                stateHolder.clearTracerouteIfCompleted()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        ToolTopBar(title = "Traceroute", onBack = onBack)

        NetCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = st.host,
                    onValueChange = { stateHolder.setTracerouteHost(it) },
                    label = { Text("Host / Domain / IP") },
                    trailingIcon = {
                        if (st.host.isNotBlank()) {
                            IconButton(onClick = { copyToClipboard(context, "Target", st.host) }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (st.isRunning) stateHolder.stopTraceroute()
                        else {
                            expandedHop = null
                            subTab = 0
                            stateHolder.startTraceroute()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (st.isRunning) NetColors.Rose else NetColors.Cyan,
                        contentColor = NetColors.OnAccent
                    ),
                    modifier = Modifier.height(54.dp)
                ) {
                    Icon(if (st.isRunning) Icons.Default.Stop else Icons.Default.PlayArrow, null)
                }
            }

            st.errorMsg?.let { err ->
                Spacer(Modifier.height(6.dp))
                Text(err, color = NetColors.Rose, fontSize = 12.sp)
            }
            locationWarning?.let { warn ->
                Spacer(Modifier.height(6.dp))
                LocationOffWarning(warn)
            }

            if (st.resolvedIp != null || st.isRunning) {
                Spacer(Modifier.height(8.dp))
                if (st.isRunning) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = NetColors.Cyan,
                        trackColor = NetColors.SurfaceElevated
                    )
                    Spacer(Modifier.height(6.dp))
                }
                val resolved = st.resolvedIp ?: "--"
                val responderCount = st.hops.count { it.ip != null }
                val destHop = st.hops.lastOrNull { it.isDestination }
                KeyValueRow(
                    label = if (st.isIpv6) "Resolved IPv6" else "Resolved IP",
                    value = resolved,
                    valueColor = NetColors.Cyan,
                    copyable = st.resolvedIp != null
                )
                KeyValueRow(
                    label = "Route Status",
                    value = when {
                        st.isRunning -> "Tracing hops (${st.hops.size} probed)..."
                        destHop != null -> "Reached in ${destHop.hop} hops ($responderCount active)"
                        st.hops.isNotEmpty() -> "${st.hops.size} hops probed ($responderCount active)"
                        else -> "Idle"
                    }
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = subTab == 0,
                onClick = { subTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 2)
            ) { Text("Route Hops (${st.hops.size})") }
            SegmentedButton(
                selected = subTab == 1,
                onClick = { subTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 2)
            ) { Text("History (${traceHistory.size})") }
        }

        Spacer(Modifier.height(10.dp))

        if (subTab == 0) {
            if (st.hops.isEmpty() && !st.isRunning) {
                EmptyStateCard(
                    icon = Icons.Default.Route,
                    title = "Ready to Trace Route",
                    subtitle = "Tap Play to trace router hops, probe latency, ASN, and ISP details. Tap any hop card to expand."
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 14.dp)
                ) {
                    items(st.hops, key = { it.hop }) { hop ->
                        TracerouteHopCard(
                            hop = hop,
                            expanded = expandedHop == hop.hop,
                            onToggleExpand = {
                                expandedHop = if (expandedHop == hop.hop) null else hop.hop
                            },
                            onCopyIp = { ip -> copyToClipboard(context, "Hop #${hop.hop} IP", ip) },
                            onPingHop = { ip ->
                                navigatingToHopAction = true
                                onPingHop(ip)
                            },
                            onScanHopPorts = { ip ->
                                navigatingToHopAction = true
                                onScanHopPorts(ip)
                            }
                        )
                    }
                }
            }
        } else {
            if (traceHistory.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Default.History,
                    title = "No Traceroute History",
                    subtitle = "Completed traceroutes are saved here so you can reopen hops and latency details later."
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 14.dp)
                ) {
                    items(traceHistory, key = { it.id }) { item ->
                        NetCard(
                            modifier = Modifier.clickable {
                                expandedHop = null
                                stateHolder.loadTracerouteFromHistory(item)
                                subTab = 0
                            }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${item.targetHost} (${item.resolvedIp})",
                                        color = NetColors.Cyan,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.hopCount} hops (${item.responderCount} active) • ${if (item.reachedDestination) "Reached" else "Partial"} • ${dateFmt.format(Date(item.timestampMs))}",
                                        color = NetColors.TextSecondary,
                                        fontSize = 11.sp
                                    )
                                    if (item.latitude != null && item.longitude != null) {
                                        SavedLocationRow(item.latitude, item.longitude, item.locationAccuracyM)
                                    }
                                }
                                IconButton(onClick = {
                                    scope.launch { container.database.dao().deleteTracerouteHistory(item.id) }
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = NetColors.TextMuted)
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
private fun TracerouteHopCard(
    hop: TracerouteHop,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onCopyIp: (String) -> Unit,
    onPingHop: (String) -> Unit,
    onScanHopPorts: (String) -> Unit
) {
    val borderColor = when {
        hop.isDestination -> NetColors.Emerald
        hop.ip == null -> NetColors.Border
        expanded -> NetColors.Cyan
        else -> NetColors.Border
    }

    NetCard(
        borderColor = borderColor,
        modifier = Modifier.clickable { onToggleExpand() }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            hop.isDestination -> NetColors.EmeraldDim
                            hop.ip != null -> NetColors.CyanDim
                            else -> NetColors.SurfaceElevated
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${hop.hop}",
                    color = when {
                        hop.isDestination -> NetColors.Emerald
                        hop.ip != null -> NetColors.Cyan
                        else -> NetColors.TextMuted
                    },
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = hop.hostname ?: hop.ip ?: "* * * Request Timed Out",
                    color = if (hop.ip != null) NetColors.TextPrimary else NetColors.TextMuted,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val metaParts = buildList {
                    if (hop.ip != null && hop.hostname != null) add(hop.ip)
                    hop.asn?.let { add(it) }
                    hop.ispOrOrg?.let { add(it) }
                    if (hop.ispOrOrg == null && hop.ip != null) {
                        add(if (hop.isPrivateOrLocal) "Private / Carrier Net" else "Public Router")
                    }
                    hop.location?.let { add(it) }
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" • "),
                        color = NetColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (hop.avgRttMs != null) {
                val (pillTextColor, pillBg) = when {
                    hop.avgRttMs < 40.0 -> NetColors.Emerald to NetColors.EmeraldDim
                    hop.avgRttMs < 120.0 -> NetColors.Cyan to NetColors.CyanDim
                    else -> NetColors.Amber to NetColors.AmberDim
                }
                StatusPill(
                    text = "${"%.1f".format(hop.avgRttMs)} ms",
                    textColor = pillTextColor,
                    containerColor = pillBg
                )
            } else {
                StatusPill(
                    text = "TIMEOUT",
                    textColor = NetColors.Rose,
                    containerColor = NetColors.RoseDim
                )
            }

            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = NetColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(top = 10.dp)) {
                KeyValueRow("Hop Number", "#${hop.hop}")
                KeyValueRow("Hop IP Address", hop.ip ?: "No response (*)", copyable = hop.ip != null)
                KeyValueRow("Reverse DNS (rDNS)", hop.hostname ?: "--", copyable = !hop.hostname.isNullOrBlank())
                KeyValueRow("Status", hop.statusNote)

                val probeText = if (hop.probeRttsMs.isEmpty()) "--" else {
                    hop.probeRttsMs.joinToString("  /  ") { r ->
                        r?.let { "${"%.1f".format(it)} ms" } ?: "*"
                    }
                }
                KeyValueRow("Probe Timings", probeText)
                KeyValueRow(
                    "Min / Avg / Max",
                    if (hop.minRttMs != null && hop.avgRttMs != null && hop.maxRttMs != null) {
                        "${"%.1f".format(hop.minRttMs)} / ${"%.1f".format(hop.avgRttMs)} / ${"%.1f".format(hop.maxRttMs)} ms"
                    } else "--"
                )
                KeyValueRow("Jitter (stddev)", hop.jitterMs?.let { "${"%.2f".format(it)} ms" } ?: "--")
                KeyValueRow("Packet Loss", "${hop.lossPercent}%")
                KeyValueRow(
                    "Network Scope",
                    when {
                        hop.ip == null -> "--"
                        hop.isPrivateOrLocal -> "Private / CGNAT"
                        else -> "Public Internet"
                    }
                )
                hop.asn?.let { KeyValueRow("ASN", it, copyable = true) }
                hop.ispOrOrg?.let { KeyValueRow("ISP / Organization", it) }
                hop.location?.let { KeyValueRow("Location", it) }

                if (hop.ip != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onCopyIp(hop.ip) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy", fontSize = 12.sp)
                        }
                        FilledTonalButton(
                            onClick = { onPingHop(hop.ip) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Ping", fontSize = 12.sp)
                        }
                        Button(
                            onClick = { onScanHopPorts(hop.ip) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NetColors.Cyan,
                                contentColor = NetColors.OnAccent
                            )
                        ) {
                            Text("Ports", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
