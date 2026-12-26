package dev.adi.wlandroid

import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.adi.wlandroid.ui.screens.ArpTableScreen
import dev.adi.wlandroid.ui.screens.DnsLookupScreen
import dev.adi.wlandroid.ui.screens.HttpRedirectsScreen
import dev.adi.wlandroid.ui.screens.OuiLookupScreen
import dev.adi.wlandroid.ui.screens.ProxyTesterScreen
import dev.adi.wlandroid.ui.screens.PingScreen
import dev.adi.wlandroid.ui.screens.ScannerHubScreen
import dev.adi.wlandroid.ui.screens.SettingsTabScreen
import dev.adi.wlandroid.ui.screens.SpeedTestScreen
import dev.adi.wlandroid.ui.screens.SubnetCalculatorScreen
import dev.adi.wlandroid.ui.screens.ToolRoutes
import dev.adi.wlandroid.ui.screens.ToolsHubScreen
import dev.adi.wlandroid.ui.screens.TracerouteScreen
import dev.adi.wlandroid.ui.screens.WhoisGeoIpScreen
import dev.adi.wlandroid.ui.screens.WifiAnalyzerScreen
import dev.adi.wlandroid.ui.screens.WolScreen
import dev.adi.wlandroid.ui.theme.NetColors
import dev.adi.wlandroid.ui.theme.WlanDroidTheme
import dev.adi.wlandroid.ui.theme.paletteForTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as WlanDroidApplication).container
        setContent {
            val appSettings by container.settings.settings.collectAsState()
            val palette = paletteForTheme(appSettings.themeMode)
            val isLight = !palette.isDark
            val navArgb = palette.surface.toArgb()
            LaunchedEffect(isLight, navArgb) {
                if (isLight) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(navArgb, navArgb)
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(navArgb)
                    )
                }
            }
            WlanDroidTheme(
                themeMode = appSettings.themeMode,
                compactDensity = appSettings.compactDensity,
                showCopyToast = appSettings.showCopyToast
            ) {
                WlanDroidApp(container = container)
            }
        }
    }
}

private enum class TopTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    SCANNER("tab_scanner", "Scanner", Icons.Default.Radar),
    TOOLS("tab_tools", "Tools", Icons.Default.Build),
    NETWORK("tab_network", "Network", Icons.Default.Hub),
    SETTINGS("tab_settings", "Settings", Icons.Default.Settings)
}

@Composable
private fun WlanDroidApp(container: AppContainer) {
    val context = LocalContext.current
    val view = LocalView.current
    val navController = rememberNavController()
    val prefs = remember { context.getSharedPreferences("wlandroid_prefs", Context.MODE_PRIVATE) }
    var showNotice by remember { mutableStateOf(!prefs.getBoolean("accepted_notice", false)) }

    val settings by container.settings.settings.collectAsState()
    val lanState by container.stateHolder.lanState.collectAsState()
    val portState by container.stateHolder.portState.collectAsState()
    val traceState by container.stateHolder.tracerouteState.collectAsState()
    val isScanningNow = lanState.isScanning || portState.isScanning || traceState.isRunning

    DisposableEffect(settings.keepScreenOn, isScanningNow, view) {
        view.keepScreenOn = settings.keepScreenOn && isScanningNow
        onDispose { view.keepScreenOn = false }
    }

    if (showNotice) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = NetColors.Surface,
            title = { Text("Authorized Network Use", color = NetColors.TextPrimary) },
            text = {
                Text(
                    "WlanDroid is a network diagnostics & port scanning toolkit. Only scan or probe networks and hosts you own or have explicit permission to test. All local scan results remain on your device.",
                    color = NetColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    prefs.edit().putBoolean("accepted_notice", true).apply()
                    showNotice = false
                }) {
                    Text("I Understand", color = NetColors.Cyan)
                }
            }
        )
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination
    val isTopTab = TopTab.entries.any { tab ->
        currentDest?.hierarchy?.any { it.route == tab.route } == true
    }

    Scaffold(
        containerColor = NetColors.Background,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (isTopTab) {
                Column {
                    HorizontalDivider(color = NetColors.Border)
                    NavigationBar(
                        containerColor = NetColors.Surface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        TopTab.entries.forEach { tab ->
                            val selected = currentDest?.hierarchy?.any { it.route == tab.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = NetColors.Cyan,
                                    selectedTextColor = NetColors.Cyan,
                                    indicatorColor = NetColors.CyanDim,
                                    unselectedIconColor = NetColors.TextSecondary,
                                    unselectedTextColor = NetColors.TextSecondary
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopTab.SCANNER.route,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
        ) {
            composable(TopTab.SCANNER.route) {
                ScannerHubScreen(
                    container = container,
                    onPingHost = { ip ->
                        container.stateHolder.openPingForHost(ip)
                        navController.navigate(ToolRoutes.PING)
                    }
                )
            }
            composable(TopTab.TOOLS.route) {
                ToolsHubScreen(
                    container = container,
                    onNavigateTool = { route -> navController.navigate(route) }
                )
            }
            composable(TopTab.NETWORK.route) {
                WifiAnalyzerScreen(container = container)
            }
            composable(TopTab.SETTINGS.route) {
                SettingsTabScreen(container = container)
            }

            composable(ToolRoutes.PING) {
                PingScreen(container = container, onBack = { navController.popBackStack() })
            }
            composable(ToolRoutes.TRACEROUTE) {
                TracerouteScreen(
                    container = container,
                    onBack = { navController.popBackStack() },
                    onPingHop = { ip ->
                        container.stateHolder.openPingForHost(ip)
                        navController.navigate(ToolRoutes.PING)
                    },
                    onScanHopPorts = { ip ->
                        container.stateHolder.openPortScannerForHost(ip)
                        navController.navigate(TopTab.SCANNER.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                        }
                    }
                )
            }
            composable(ToolRoutes.DNS) {
                DnsLookupScreen(container = container, onBack = { navController.popBackStack() })
            }
            composable(ToolRoutes.WHOIS) {
                WhoisGeoIpScreen(container = container, onBack = { navController.popBackStack() })
            }
            composable(ToolRoutes.ARP) {
                ArpTableScreen(
                    container = container,
                    onBack = { navController.popBackStack() },
                    onPingHost = { ip ->
                        container.stateHolder.openPingForHost(ip)
                        navController.navigate(ToolRoutes.PING)
                    },
                    onWakeHost = { mac ->
                        container.stateHolder.openWolForDevice(mac)
                        navController.navigate(ToolRoutes.WOL)
                    }
                )
            }
            composable(ToolRoutes.WOL) {
                WolScreen(container = container, onBack = { navController.popBackStack() })
            }
            composable(ToolRoutes.SUBNET) {
                SubnetCalculatorScreen(container = container, onBack = { navController.popBackStack() })
            }
            composable(ToolRoutes.OUI) {
                OuiLookupScreen(container = container, onBack = { navController.popBackStack() })
            }
            composable(ToolRoutes.SPEED_TEST) {
                SpeedTestScreen(container = container, onBack = { navController.popBackStack() })
            }
            composable(ToolRoutes.REDIRECTS) {
                HttpRedirectsScreen(container = container, onBack = { navController.popBackStack() })
            }
            composable(ToolRoutes.PROXY) {
                ProxyTesterScreen(container = container, onBack = { navController.popBackStack() })
            }
        }
    }
}
