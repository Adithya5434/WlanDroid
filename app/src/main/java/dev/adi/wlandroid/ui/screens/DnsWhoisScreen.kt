package dev.adi.wlandroid.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adi.wlandroid.AppContainer
import dev.adi.wlandroid.ui.components.EmptyStateCard
import dev.adi.wlandroid.ui.components.KeyValueRow
import dev.adi.wlandroid.ui.components.LocationOffWarning
import dev.adi.wlandroid.ui.components.NetCard
import dev.adi.wlandroid.ui.components.SavedLocationRow
import dev.adi.wlandroid.ui.components.StatusPill
import dev.adi.wlandroid.ui.components.ToolTopBar
import dev.adi.wlandroid.ui.components.copyToClipboard
import dev.adi.wlandroid.ui.theme.NetColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DnsLookupScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stateHolder = container.stateHolder
    val st by stateHolder.dnsState.collectAsState()
    val appSettings by container.settings.settings.collectAsState()
    val locationWarning = if (appSettings.saveLocationEnabled && appSettings.saveLocationDns) {
        stateHolder.locationWarningIfEnabled(appSettings.saveLocationDns)
    } else null
    val dnsHistory by container.database.dao().observeDnsHistory().collectAsState(initial = emptyList())
    val dateFmt = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }
    var subTab by remember { mutableIntStateOf(0) } // 0 = Records, 1 = History
    val recordTypes = listOf("A", "AAAA", "MX", "TXT", "CNAME", "NS", "SOA", "PTR", "SRV", "CAA")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        ToolTopBar(title = "DNS Lookup", onBack = onBack)

        NetCard {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = st.domain,
                    onValueChange = { stateHolder.setDnsDomain(it) },
                    label = { Text("Domain / Reverse IP") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        subTab = 0
                        stateHolder.runDnsLookup()
                    },
                    enabled = !st.isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = NetColors.Cyan, contentColor = NetColors.OnAccent),
                    modifier = Modifier.height(54.dp)
                ) {
                    Icon(Icons.Default.Search, contentDescription = "Lookup DNS")
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                recordTypes.forEach { t ->
                    FilterChip(
                        selected = st.selectedType == t,
                        onClick = { stateHolder.setDnsType(t) },
                        label = { Text(t) }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = st.customDns,
                onValueChange = { stateHolder.setDnsCustomServer(it) },
                label = { Text("Optional Custom DNS IP (e.g. 192.168.1.1)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            st.errorMsg?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, color = NetColors.Amber, fontSize = 12.sp)
            }
            locationWarning?.let { warn ->
                Spacer(Modifier.height(6.dp))
                LocationOffWarning(warn)
            }
        }

        Spacer(Modifier.height(10.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = subTab == 0,
                onClick = { subTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 2)
            ) { Text("Records (${st.records.size})") }
            SegmentedButton(
                selected = subTab == 1,
                onClick = { subTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 2)
            ) { Text("History (${dnsHistory.size})") }
        }

        Spacer(Modifier.height(10.dp))
        if (subTab == 0) {
            if (st.records.isEmpty() && !st.isLoading) {
                EmptyStateCard(
                    icon = Icons.Default.Dns,
                    title = "No DNS Records Yet",
                    subtitle = "Choose a record type and tap Search to query Cloudflare, Google, and Quad9 resolvers."
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(st.records) { item ->
                        NetCard(
                            modifier = Modifier.clickable {
                                copyToClipboard(context, "DNS ${item.type}", item.value)
                            }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(item.resolverName, textColor = NetColors.Cyan, containerColor = NetColors.CyanDim)
                                Text(
                                    text = "${item.type} • TTL ${item.ttl}s • ${item.queryTimeMs}ms",
                                    color = NetColors.TextSecondary,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.value,
                                    color = NetColors.TextPrimary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = "Copy",
                                    tint = NetColors.TextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            if (dnsHistory.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Default.History,
                    title = "No DNS History",
                    subtitle = "Your completed DNS queries will appear here for quick replay and inspection."
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(dnsHistory, key = { it.id }) { item ->
                        NetCard(
                            modifier = Modifier.clickable {
                                stateHolder.loadDnsFromHistory(item)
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
                                        text = "${item.domain} • ${item.recordType}",
                                        color = NetColors.Cyan,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.recordCount} record(s) • ${item.summaryText}",
                                        color = NetColors.TextPrimary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = dateFmt.format(Date(item.timestampMs)),
                                        color = NetColors.TextSecondary,
                                        fontSize = 11.sp
                                    )
                                    if (item.latitude != null && item.longitude != null) {
                                        SavedLocationRow(item.latitude, item.longitude, item.locationAccuracyM)
                                    }
                                }
                                IconButton(onClick = {
                                    scope.launch { container.database.dao().deleteDnsHistory(item.id) }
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
fun WhoisGeoIpScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stateHolder = container.stateHolder
    val st by stateHolder.whoisState.collectAsState()
    val appSettings by container.settings.settings.collectAsState()
    val locationWarning = if (appSettings.saveLocationEnabled && appSettings.saveLocationWhois) {
        stateHolder.locationWarningIfEnabled(appSettings.saveLocationWhois)
    } else null
    val whoisHistory by container.database.dao().observeWhoisHistory().collectAsState(initial = emptyList())
    val dateFmt = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }
    var subTab by remember { mutableIntStateOf(0) } // 0 = Results, 1 = History

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        ToolTopBar(title = "WHOIS / RDAP & GeoIP", onBack = onBack)

        NetCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = st.query,
                    onValueChange = { stateHolder.setWhoisQuery(it) },
                    enabled = !st.loading,
                    label = { Text("Domain or IP Address") },
                    trailingIcon = {
                        Row {
                            if (st.query.isNotBlank()) {
                                IconButton(onClick = { copyToClipboard(context, "Query", st.query) }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
                                }
                                if (!st.loading) {
                                    IconButton(onClick = { stateHolder.setWhoisQuery("") }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = {
                        subTab = 0
                        stateHolder.runGeoIpLookup(useMyIp = true)
                    },
                    enabled = !st.loading,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.height(54.dp)
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("My IP", fontSize = 12.sp, maxLines = 1)
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        subTab = 0
                        stateHolder.runRdapWhois()
                    },
                    enabled = !st.loading,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = NetColors.Cyan, contentColor = NetColors.OnAccent)
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("WHOIS / RDAP", maxLines = 1, fontSize = 13.sp)
                }

                OutlinedButton(
                    onClick = {
                        subTab = 0
                        stateHolder.runGeoIpLookup(useMyIp = false)
                    },
                    enabled = !st.loading,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("GeoIP / ASN", maxLines = 1, fontSize = 13.sp)
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = "WHOIS/RDAP checks owner & registrar • GeoIP checks ISP & city • My IP queries both",
                color = NetColors.TextMuted,
                fontSize = 11.sp
            )
            locationWarning?.let { warn ->
                Spacer(Modifier.height(6.dp))
                LocationOffWarning(warn)
            }
            if (st.loading) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp),
                    color = NetColors.Cyan,
                    trackColor = NetColors.SurfaceElevated
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = subTab == 0,
                onClick = { subTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 2)
            ) { Text("Results") }
            SegmentedButton(
                selected = subTab == 1,
                onClick = { subTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 2)
            ) { Text("History (${whoisHistory.size})") }
        }

        Spacer(Modifier.height(10.dp))
        if (subTab == 0) {
            if (st.geoMap.isEmpty() && st.rdapOutput.isBlank() && !st.loading) {
                EmptyStateCard(
                    icon = Icons.Default.Public,
                    title = "Enter Domain or IP Above",
                    subtitle = "Run WHOIS / RDAP for registration ownership, GeoIP / ASN for network location, or tap My IP to fill your public IP."
                )
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (st.geoMap.isNotEmpty()) {
                        NetCard {
                            Text("IP Geolocation & ASN (Tap row to copy)", color = NetColors.Cyan, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Spacer(Modifier.height(6.dp))
                            st.geoMap.forEach { (k, v) -> KeyValueRow(k, v, copyable = true) }
                        }
                    }
                    if (st.rdapOutput.isNotBlank()) {
                        NetCard(
                            modifier = Modifier.clickable { copyToClipboard(context, "RDAP Record", st.rdapOutput) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("RDAP / WHOIS Record", color = NetColors.Cyan, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy", tint = NetColors.TextMuted, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = st.rdapOutput,
                                color = NetColors.TextPrimary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        } else {
            if (whoisHistory.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Default.History,
                    title = "No WHOIS / GeoIP History",
                    subtitle = "Lookups via WHOIS / RDAP, GeoIP / ASN, and My IP are saved here."
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(whoisHistory, key = { it.id }) { item ->
                        NetCard(
                            modifier = Modifier.clickable {
                                stateHolder.loadWhoisFromHistory(item)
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
                                        text = item.query,
                                        color = NetColors.Cyan,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.lookupKind} • ${dateFmt.format(Date(item.timestampMs))}",
                                        color = NetColors.TextSecondary,
                                        fontSize = 11.sp
                                    )
                                    if (item.latitude != null && item.longitude != null) {
                                        SavedLocationRow(item.latitude, item.longitude, item.locationAccuracyM)
                                    }
                                }
                                IconButton(onClick = {
                                    scope.launch { container.database.dao().deleteWhoisHistory(item.id) }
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
