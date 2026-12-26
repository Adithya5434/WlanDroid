package dev.adi.wlandroid.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.core.content.ContextCompat
import dev.adi.wlandroid.AppContainer
import dev.adi.wlandroid.BuildConfig
import dev.adi.wlandroid.core.model.AppThemeMode
import dev.adi.wlandroid.ui.components.KeyValueRow
import dev.adi.wlandroid.ui.components.LocationOffWarning
import dev.adi.wlandroid.ui.components.NetCard
import dev.adi.wlandroid.ui.components.SettingStepperRow
import dev.adi.wlandroid.ui.components.SettingSwitchRow
import dev.adi.wlandroid.ui.components.SettingsDivider
import dev.adi.wlandroid.ui.components.StatusPill
import dev.adi.wlandroid.ui.theme.NetColors
import dev.adi.wlandroid.ui.theme.paletteForTheme

private enum class ScanProfile(
    val label: String,
    val lanWorkers: Int,
    val lanTimeout: Int,
    val portWorkers: Int,
    val portTimeout: Int
) {
    FAST("Fast", 48, 150, 96, 200),
    BALANCED("Balanced", 24, 200, 48, 350),
    THOROUGH("Thorough", 16, 450, 32, 750)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsTabScreen(container: AppContainer) {
    val context = LocalContext.current
    val cfg by container.settings.settings.collectAsState()
    var themeDropdownExpanded by remember { mutableStateOf(false) }
    var advancedExpanded by remember { mutableStateOf(false) }
    var showTargetDialog by remember { mutableStateOf(false) }
    var pingHostDraft by remember(cfg.defaultPingHost) { mutableStateOf(cfg.defaultPingHost) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var confirmRestoreDefaults by remember { mutableStateOf(false) }
    var permRefreshTick by remember { mutableIntStateOf(0) }
    val wifiState by container.stateHolder.wifiState.collectAsState()

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permRefreshTick++
        container.stateHolder.refreshWifiAndInterfaces(triggerScan = true)
        container.stateHolder.refreshToolsTransport()
    }

    LaunchedEffect(permRefreshTick) {
        container.stateHolder.refreshWifiAndInterfaces(triggerScan = false)
    }

    val hasFineLocation = remember(permRefreshTick, wifiState.hasPermission) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }
    val hasPhoneState = remember(permRefreshTick, wifiState.cellularStatus.hasPermission) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
    }
    val hasNearbyWifi = remember(permRefreshTick, wifiState.hasPermission) {
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            context, Manifest.permission.NEARBY_WIFI_DEVICES
        ) == PackageManager.PERMISSION_GRANTED
    }
    val allPermsGranted = hasFineLocation && hasPhoneState && hasNearbyWifi

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text("Settings", color = NetColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // --- 1. APPEARANCE ---
            CategoryLabel("APPEARANCE")
            NetCard {
                ExposedDropdownMenuBox(
                    expanded = themeDropdownExpanded,
                    onExpandedChange = { themeDropdownExpanded = it }
                ) {
                    val curPalette = paletteForTheme(cfg.themeMode)
                    OutlinedTextField(
                        value = cfg.themeMode.title,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        label = { Text("Color Theme") },
                        leadingIcon = {
                            ThemeSwatchDot(bgColor = curPalette.background, accentColor = curPalette.cyan)
                        },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = themeDropdownExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = themeDropdownExpanded,
                        onDismissRequest = { themeDropdownExpanded = false }
                    ) {
                        AppThemeMode.entries.forEach { mode ->
                            val pal = paletteForTheme(mode)
                            DropdownMenuItem(
                                leadingIcon = { ThemeSwatchDot(bgColor = pal.background, accentColor = pal.cyan) },
                                text = { Text(mode.title) },
                                onClick = {
                                    container.settings.update { it.copy(themeMode = mode) }
                                    themeDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                SettingsDivider()
                SettingSwitchRow(
                    title = "Compact Cards",
                    subtitle = "Fit more hosts and hops on screen",
                    checked = cfg.compactDensity,
                    onCheckedChange = { checked -> container.settings.update { it.copy(compactDensity = checked) } }
                )
                SettingsDivider()
                SettingSwitchRow(
                    title = "Copy Confirmation",
                    subtitle = "Show toast when copying IP or data",
                    checked = cfg.showCopyToast,
                    onCheckedChange = { checked -> container.settings.update { it.copy(showCopyToast = checked) } }
                )
                SettingsDivider()
                SettingSwitchRow(
                    title = "Keep Screen Awake",
                    subtitle = "Prevent sleep during active scans",
                    checked = cfg.keepScreenOn,
                    onCheckedChange = { checked -> container.settings.update { it.copy(keepScreenOn = checked) } }
                )
            }

            // --- 2. DIAGNOSTICS ---
            CategoryLabel("DIAGNOSTICS")
            NetCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            pingHostDraft = cfg.defaultPingHost
                            showTargetDialog = true
                        }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Default Ping Target", color = NetColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Used by Tools monitor & Ping", color = NetColors.TextSecondary, fontSize = 11.sp)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = NetColors.CyanDim,
                        border = BorderStroke(1.dp, NetColors.Cyan.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = cfg.defaultPingHost,
                                color = NetColors.Cyan,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Default.Edit, contentDescription = "Edit", tint = NetColors.Cyan, modifier = Modifier.size(14.dp))
                        }
                    }
                }

                SettingsDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Monitor Interval", color = NetColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Tools graph sample rate", color = NetColors.TextSecondary, fontSize = 11.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 2, 5).forEach { sec ->
                            FilterChip(
                                selected = cfg.dashboardPingIntervalSec == sec,
                                onClick = { container.settings.update { it.copy(dashboardPingIntervalSec = sec) } },
                                label = { Text("${sec}s", fontSize = 12.sp) }
                            )
                        }
                    }
                }

                SettingsDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Mobile Refresh", color = NetColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Network Mobile tab update rate", color = NetColors.TextSecondary, fontSize = 11.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf(1, 2, 5, 10).forEach { sec ->
                            FilterChip(
                                selected = cfg.mobileRefreshIntervalSec == sec,
                                onClick = { container.settings.update { it.copy(mobileRefreshIntervalSec = sec) } },
                                label = { Text("${sec}s", fontSize = 11.sp) }
                            )
                        }
                    }
                }

                SettingsDivider()
                SettingStepperRow(
                    title = "Ping Packets",
                    subtitle = "Default count per run (15–120)",
                    valueText = "${cfg.defaultPingCount}",
                    canDecrement = cfg.defaultPingCount > 15,
                    canIncrement = cfg.defaultPingCount < 120,
                    onDecrement = { container.stateHolder.updateDefaultPingCount(cfg.defaultPingCount - 15) },
                    onIncrement = { container.stateHolder.updateDefaultPingCount(cfg.defaultPingCount + 15) }
                )

                SettingsDivider()
                SettingSwitchRow(
                    title = "Traceroute GeoIP & ASN",
                    subtitle = "Resolve ISP & city on public hops",
                    checked = cfg.lookupTracerouteGeo,
                    onCheckedChange = { checked -> container.settings.update { it.copy(lookupTracerouteGeo = checked) } }
                )
            }

            // --- 3. SCANNERS ---
            CategoryLabel("SCANNERS")
            NetCard {
                Text("Scan Profile", color = NetColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("Balances discovery speed vs reliability", color = NetColors.TextSecondary, fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ScanProfile.entries.forEachIndexed { idx, profile ->
                        val active = cfg.lanConcurrency == profile.lanWorkers &&
                            cfg.lanTimeoutMs == profile.lanTimeout &&
                            cfg.portConcurrency == profile.portWorkers &&
                            cfg.portTimeoutMs == profile.portTimeout
                        SegmentedButton(
                            selected = active,
                            onClick = {
                                container.settings.update {
                                    it.copy(
                                        lanConcurrency = profile.lanWorkers,
                                        lanTimeoutMs = profile.lanTimeout,
                                        portConcurrency = profile.portWorkers,
                                        portTimeoutMs = profile.portTimeout
                                    )
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(idx, ScanProfile.entries.size)
                        ) { Text(profile.label, fontSize = 12.sp) }
                    }
                }

                SettingsDivider()
                SettingSwitchRow(
                    title = "Grab Banners & TLS",
                    subtitle = "Disable for faster 1–65535 sweeps",
                    checked = cfg.grabPortBanners,
                    onCheckedChange = { checked -> container.settings.update { it.copy(grabPortBanners = checked) } }
                )

                SettingsDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { advancedExpanded = !advancedExpanded }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Advanced Tuning", color = NetColors.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "LAN ${cfg.lanConcurrency}/${cfg.lanTimeoutMs}ms • Ports ${cfg.portConcurrency}/${cfg.portTimeoutMs}ms",
                            color = NetColors.TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Icon(
                        imageVector = if (advancedExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = NetColors.Cyan
                    )
                }

                AnimatedVisibility(visible = advancedExpanded) {
                    Column(modifier = Modifier.padding(top = 6.dp)) {
                        SettingsDivider()
                        SettingStepperRow(
                            title = "LAN Workers",
                            subtitle = "Parallel host probes (8–64)",
                            valueText = "${cfg.lanConcurrency}",
                            canDecrement = cfg.lanConcurrency > 8,
                            canIncrement = cfg.lanConcurrency < 64,
                            onDecrement = { container.settings.update { it.copy(lanConcurrency = (it.lanConcurrency - 4).coerceAtLeast(8)) } },
                            onIncrement = { container.settings.update { it.copy(lanConcurrency = (it.lanConcurrency + 4).coerceAtMost(64)) } }
                        )
                        SettingsDivider()
                        SettingStepperRow(
                            title = "LAN Timeout",
                            subtitle = "Socket wait (100–800 ms)",
                            valueText = "${cfg.lanTimeoutMs} ms",
                            canDecrement = cfg.lanTimeoutMs > 100,
                            canIncrement = cfg.lanTimeoutMs < 800,
                            onDecrement = { container.settings.update { it.copy(lanTimeoutMs = (it.lanTimeoutMs - 50).coerceAtLeast(100)) } },
                            onIncrement = { container.settings.update { it.copy(lanTimeoutMs = (it.lanTimeoutMs + 50).coerceAtMost(800)) } }
                        )
                        SettingsDivider()
                        SettingStepperRow(
                            title = "Port Workers",
                            subtitle = "Parallel TCP workers (16–128)",
                            valueText = "${cfg.portConcurrency}",
                            canDecrement = cfg.portConcurrency > 16,
                            canIncrement = cfg.portConcurrency < 128,
                            onDecrement = { container.settings.update { it.copy(portConcurrency = (it.portConcurrency - 8).coerceAtLeast(16)) } },
                            onIncrement = { container.settings.update { it.copy(portConcurrency = (it.portConcurrency + 8).coerceAtMost(128)) } }
                        )
                        SettingsDivider()
                        SettingStepperRow(
                            title = "Port Timeout",
                            subtitle = "TCP connect wait (150–1500 ms)",
                            valueText = "${cfg.portTimeoutMs} ms",
                            canDecrement = cfg.portTimeoutMs > 150,
                            canIncrement = cfg.portTimeoutMs < 1500,
                            onDecrement = { container.settings.update { it.copy(portTimeoutMs = (it.portTimeoutMs - 50).coerceAtLeast(150)) } },
                            onIncrement = { container.settings.update { it.copy(portTimeoutMs = (it.portTimeoutMs + 50).coerceAtMost(1500)) } }
                        )
                    }
                }
            }

            // --- 4. LOCATION TAGGING ---
            CategoryLabel("LOCATION TAGGING")
            NetCard {
                SettingSwitchRow(
                    title = "Save Geolocation with History",
                    subtitle = "Attach GPS/network coords locally to saved scans",
                    checked = cfg.saveLocationEnabled,
                    onCheckedChange = { checked ->
                        container.settings.update { it.copy(saveLocationEnabled = checked) }
                    }
                )
                val locWarn = if (cfg.saveLocationEnabled) {
                    container.stateHolder.locationWarningIfEnabled(true)
                } else null
                locWarn?.let { warn ->
                    Spacer(Modifier.height(6.dp))
                    LocationOffWarning(warn)
                }
                AnimatedVisibility(visible = cfg.saveLocationEnabled) {
                    Column(modifier = Modifier.padding(top = 6.dp)) {
                        SettingsDivider()
                        SettingSwitchRow(
                            title = "LAN Scanner",
                            subtitle = "Save coordinates with subnet snapshots",
                            checked = cfg.saveLocationLanScan,
                            onCheckedChange = { checked ->
                                container.settings.update { it.copy(saveLocationLanScan = checked) }
                            }
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = "Port Scanner",
                            subtitle = "Save coordinates with port scan history",
                            checked = cfg.saveLocationPortScan,
                            onCheckedChange = { checked ->
                                container.settings.update { it.copy(saveLocationPortScan = checked) }
                            }
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = "Traceroute",
                            subtitle = "Save coordinates with route traces",
                            checked = cfg.saveLocationTraceroute,
                            onCheckedChange = { checked ->
                                container.settings.update { it.copy(saveLocationTraceroute = checked) }
                            }
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = "DNS Lookup",
                            subtitle = "Save coordinates with DNS queries",
                            checked = cfg.saveLocationDns,
                            onCheckedChange = { checked ->
                                container.settings.update { it.copy(saveLocationDns = checked) }
                            }
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = "WHOIS / RDAP & GeoIP",
                            subtitle = "Save coordinates with WHOIS & IP lookups",
                            checked = cfg.saveLocationWhois,
                            onCheckedChange = { checked ->
                                container.settings.update { it.copy(saveLocationWhois = checked) }
                            }
                        )
                    }
                }
            }

            // --- 5. PERMISSIONS ---
            CategoryLabel("PERMISSIONS")
            NetCard(borderColor = if (allPermsGranted) NetColors.Border else NetColors.Amber) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Wi-Fi, Location & Cellular Access",
                            color = NetColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Needed for SSID/BSSID details, nearby Wi-Fi scanning, and cellular radio diagnostics.",
                            color = NetColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    StatusPill(
                        text = if (allPermsGranted) "Granted" else "Needed",
                        textColor = if (allPermsGranted) NetColors.Emerald else NetColors.Amber,
                        containerColor = if (allPermsGranted) NetColors.EmeraldDim else NetColors.AmberDim
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NetColors.Cyan,
                            contentColor = NetColors.OnAccent
                        )
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (allPermsGranted) "Recheck" else "Grant Permissions", fontSize = 12.sp, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { context.startActivity(intent) }
                        },
                        modifier = Modifier.weight(0.85f)
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("App Settings", fontSize = 12.sp, maxLines = 1)
                    }
                }
            }

            // --- 5. STORAGE & RESET ---
            CategoryLabel("STORAGE & RESET")
            NetCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { confirmClearHistory = true },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NetColors.Rose)
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear History", fontSize = 12.sp, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { confirmRestoreDefaults = true },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NetColors.Amber)
                    ) {
                        Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Restore Defaults", fontSize = 12.sp, maxLines = 1)
                    }
                }
            }

            // --- 6. ABOUT ---
            CategoryLabel("ABOUT")
            NetCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "WlanDroid",
                        color = NetColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    StatusPill(
                        text = "v${BuildConfig.VERSION_NAME}",
                        textColor = NetColors.Cyan,
                        containerColor = NetColors.CyanDim
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Local network scanner, port scanner, and diagnostics toolkit for Android. All scan history stays on your device.",
                    color = NetColors.TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(8.dp))
                KeyValueRow("Version", "${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})")
                KeyValueRow("Package", context.packageName, copyable = true)
                KeyValueRow("License", "Apache 2.0")
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Adithya5434/WlanDroid")).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { context.startActivity(intent) }
                            .onFailure { Toast.makeText(context, "Could not open browser", Toast.LENGTH_SHORT).show() }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("github.com/Adithya5434/WlanDroid", fontSize = 12.sp, maxLines = 1)
                }
            }

            Spacer(Modifier.height(6.dp))
        }
    }

    if (showTargetDialog) {
        AlertDialog(
            onDismissRequest = { showTargetDialog = false },
            containerColor = NetColors.Surface,
            title = { Text("Default Ping Target", color = NetColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pingHostDraft,
                        onValueChange = { pingHostDraft = it },
                        label = { Text("Host or IPv4 Address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("1.1.1.1", "8.8.8.8", "9.9.9.9").forEach { preset ->
                            FilterChip(
                                selected = pingHostDraft.trim() == preset,
                                onClick = { pingHostDraft = preset },
                                label = { Text(preset, fontSize = 12.sp) }
                            )
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showTargetDialog = false }) { Text("Cancel", color = NetColors.TextSecondary) }
            },
            confirmButton = {
                TextButton(onClick = {
                    container.stateHolder.updateDefaultPingHost(pingHostDraft)
                    showTargetDialog = false
                    Toast.makeText(context, "Default target saved", Toast.LENGTH_SHORT).show()
                }) { Text("Save", color = NetColors.Cyan) }
            }
        )
    }

    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            containerColor = NetColors.Surface,
            title = { Text("Clear Saved History?", color = NetColors.TextPrimary) },
            text = {
                Text(
                    "Deletes all saved LAN snapshots, known hosts, and port scan history from this device.",
                    color = NetColors.TextSecondary
                )
            },
            dismissButton = {
                TextButton(onClick = { confirmClearHistory = false }) { Text("Cancel", color = NetColors.TextSecondary) }
            },
            confirmButton = {
                TextButton(onClick = {
                    container.stateHolder.clearAllHistory()
                    confirmClearHistory = false
                    Toast.makeText(context, "History cleared", Toast.LENGTH_SHORT).show()
                }) { Text("Clear", color = NetColors.Rose) }
            }
        )
    }

    if (confirmRestoreDefaults) {
        AlertDialog(
            onDismissRequest = { confirmRestoreDefaults = false },
            containerColor = NetColors.Surface,
            title = { Text("Restore Default Settings?", color = NetColors.TextPrimary) },
            text = {
                Text(
                    "Resets theme, layout density, ping settings, and scanner tuning back to factory defaults. Scan history is kept.",
                    color = NetColors.TextSecondary
                )
            },
            dismissButton = {
                TextButton(onClick = { confirmRestoreDefaults = false }) { Text("Cancel", color = NetColors.TextSecondary) }
            },
            confirmButton = {
                TextButton(onClick = {
                    container.stateHolder.restoreDefaultSettings()
                    confirmRestoreDefaults = false
                    Toast.makeText(context, "Default settings restored", Toast.LENGTH_SHORT).show()
                }) { Text("Restore", color = NetColors.Cyan) }
            }
        )
    }
}

@Composable
private fun CategoryLabel(text: String) {
    Text(
        text = text,
        color = NetColors.TextMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.1.sp,
        modifier = Modifier.padding(start = 4.dp)
    )
}

@Composable
private fun ThemeSwatchDot(bgColor: Color, accentColor: Color) {
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(bgColor)
            .border(2.dp, accentColor, CircleShape)
    )
}
