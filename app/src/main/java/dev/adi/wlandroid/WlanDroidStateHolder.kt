package dev.adi.wlandroid

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dev.adi.wlandroid.core.model.ArpEntry
import dev.adi.wlandroid.core.model.CellularStatus
import dev.adi.wlandroid.core.model.DiscoveredHost
import dev.adi.wlandroid.core.model.DnsRecordItem
import dev.adi.wlandroid.core.model.GeneratedSubnet
import dev.adi.wlandroid.core.model.HttpRedirectResult
import dev.adi.wlandroid.core.model.ProxyTestResult
import dev.adi.wlandroid.core.model.ProxyType
import dev.adi.wlandroid.core.model.InterfaceInfo
import dev.adi.wlandroid.core.model.NetworkSummary
import dev.adi.wlandroid.core.model.PingSample
import dev.adi.wlandroid.core.model.PortPreset
import dev.adi.wlandroid.core.model.PortResult
import dev.adi.wlandroid.core.model.SavedWolDevice
import dev.adi.wlandroid.core.model.SpeedTestResult
import dev.adi.wlandroid.core.model.SubnetCalculation
import dev.adi.wlandroid.core.model.TracerouteHop
import dev.adi.wlandroid.core.model.WifiAccessPoint
import dev.adi.wlandroid.core.model.WifiStatus
import dev.adi.wlandroid.core.network.DiagnosticsEngine
import dev.adi.wlandroid.core.network.GeoStamp
import dev.adi.wlandroid.core.network.LanScanEvent
import dev.adi.wlandroid.core.network.LanScannerEngine
import dev.adi.wlandroid.core.network.LocationSnapshotProvider
import dev.adi.wlandroid.core.network.NetworkInfoProvider
import dev.adi.wlandroid.core.network.PortScanEvent
import dev.adi.wlandroid.core.network.PortScannerEngine
import dev.adi.wlandroid.core.network.TracerouteEvent
import dev.adi.wlandroid.core.network.UtilitiesEngine
import dev.adi.wlandroid.core.network.WebDnsEngine
import dev.adi.wlandroid.core.network.WifiCellularEngine
import dev.adi.wlandroid.core.oui.OuiEntry
import dev.adi.wlandroid.core.oui.OuiLookupEngine
import dev.adi.wlandroid.data.local.DnsHistoryEntity
import dev.adi.wlandroid.data.local.KnownHostEntity
import dev.adi.wlandroid.data.local.WlanDroidDatabase
import dev.adi.wlandroid.data.local.PortScanHistoryEntity
import dev.adi.wlandroid.data.local.ScanSnapshotEntity
import dev.adi.wlandroid.data.local.SettingsRepository
import dev.adi.wlandroid.data.local.TracerouteHistoryEntity
import dev.adi.wlandroid.data.local.WhoisHistoryEntity
import dev.adi.wlandroid.service.ScanForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

data class LanUiState(
    val availableNetworks: List<NetworkSummary> = emptyList(),
    val selectedNetwork: NetworkSummary? = null,
    val hostsByNetKey: Map<String, List<DiscoveredHost>> = emptyMap(),
    val hosts: List<DiscoveredHost> = emptyList(),
    val isScanning: Boolean = false,
    val progress: Float = 0f,
    val scannedText: String = "",
    val errorMsg: String? = null
)

data class PortUiState(
    val targetHost: String = "",
    val selectedPreset: PortPreset = PortPreset.TOP_100,
    val customPorts: String = "22,80,443,3000-3010,8080",
    val isScanning: Boolean = false,
    val progress: Float = 0f,
    val scannedPorts: Int = 0,
    val totalPorts: Int = 0,
    val openPorts: List<PortResult> = emptyList(),
    val errorMsg: String? = null
)

data class PingUiState(
    val host: String = "1.1.1.1",
    val useTcp: Boolean = false,
    val tcpPortText: String = "443",
    val packetCount: Int = 60,
    val samples: List<PingSample> = emptyList(),
    val isRunning: Boolean = false
)

data class TracerouteUiState(
    val host: String = "",
    val resolvedIp: String? = null,
    val isIpv6: Boolean = false,
    val hops: List<TracerouteHop> = emptyList(),
    val isRunning: Boolean = false,
    val completed: Boolean = false,
    val errorMsg: String? = null
)

data class ArpUiState(
    val query: String = "",
    val filter: String = "All",
    val entries: List<ArpEntry> = emptyList(),
    val isLoading: Boolean = false,
    val note: String? = null
)

data class WolDeviceCandidate(
    val ip: String,
    val mac: String,
    val label: String,
    val vendor: String?,
    val broadcastIp: String = "255.255.255.255",
    val port: Int = 9,
    val isSaved: Boolean = false
)

data class WolUiState(
    val mac: String = "",
    val label: String = "",
    val broadcastIp: String = "255.255.255.255",
    val portText: String = "9",
    val isSending: Boolean = false,
    val statusMsg: String? = null,
    val isError: Boolean = false,
    val candidates: List<WolDeviceCandidate> = emptyList()
)

data class DnsUiState(
    val domain: String = "example.com",
    val selectedType: String = "A",
    val customDns: String = "",
    val records: List<DnsRecordItem> = emptyList(),
    val errorMsg: String? = null,
    val isLoading: Boolean = false
)

data class WhoisUiState(
    val query: String = "",
    val rdapOutput: String = "",
    val geoMap: Map<String, String> = emptyMap(),
    val loading: Boolean = false
)

data class RedirectUiState(
    val url: String = "",
    val isLoading: Boolean = false,
    val result: HttpRedirectResult? = null,
    val errorMsg: String? = null
)

data class ProxyUiState(
    val host: String = "",
    val portText: String = "8080",
    val proxyType: ProxyType = ProxyType.HTTP,
    val username: String = "",
    val password: String = "",
    val testUrl: String = WebDnsEngine.DEFAULT_PROXY_TEST_URL,
    val isTesting: Boolean = false,
    val result: ProxyTestResult? = null,
    val errorMsg: String? = null,
    val authExpanded: Boolean = false
)

data class SpeedUiState(
    val result: SpeedTestResult = SpeedTestResult(),
    val running: Boolean = false
)

data class WifiUiState(
    val selectedTab: Int = 0,
    val networkSummary: NetworkSummary,
    val wifiStatus: WifiStatus,
    val accessPoints: List<WifiAccessPoint>,
    val cellularStatus: CellularStatus,
    val interfaces: List<InterfaceInfo>,
    val hasPermission: Boolean,
    val publicGeo: Map<String, String> = emptyMap(),
    val publicGeoLoading: Boolean = false
)

data class ToolsSummaryUiState(
    val activeSummary: NetworkSummary,
    val wifiStatus: WifiStatus,
    val cellularStatus: CellularStatus,
    val pingTargetHost: String = "1.1.1.1",
    val rollingPingSamples: List<Double> = emptyList()
)

data class SubnetUiState(
    val input: String = "192.168.1.45/24",
    val calc: SubnetCalculation? = UtilitiesEngine.calculateIpv4Subnet("192.168.1.45/24").getOrNull(),
    val error: String? = null,
    val splitPrefix: Int = 26,
    val generatedSubnets: List<GeneratedSubnet> = UtilitiesEngine.generateSubnets("192.168.1.45/24", 26).getOrDefault(emptyList()),
    val generatorError: String? = null
)

data class OuiUiState(
    val query: String = "",
    val results: List<OuiEntry> = emptyList(),
    val totalPrefixes: Int = 0
)

class WlanDroidStateHolder(
    private val context: Context,
    private val database: WlanDroidDatabase,
    private val settingsRepo: SettingsRepository,
    private val networkInfo: NetworkInfoProvider,
    private val lanScanner: LanScannerEngine,
    private val portScanner: PortScannerEngine,
    private val diagnostics: DiagnosticsEngine,
    private val wifiCellular: WifiCellularEngine,
    private val webDns: WebDnsEngine,
    private val ouiLookup: OuiLookupEngine
) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val locationProvider = LocationSnapshotProvider(context)

    fun locationWarningIfEnabled(perToolEnabled: Boolean): String? {
        val cfg = settingsRepo.settings.value
        if (!cfg.saveLocationEnabled || !perToolEnabled) return null
        return locationProvider.unavailableReason()
    }

    private suspend fun captureGeoIfEnabled(perToolEnabled: Boolean): GeoStamp? {
        val cfg = settingsRepo.settings.value
        if (!cfg.saveLocationEnabled || !perToolEnabled) return null
        return locationProvider.captureCurrentLocation()
    }

    private val _scannerTab = MutableStateFlow(0) // 0 = LAN Scanner, 1 = Port Scanner
    val scannerTab: StateFlow<Int> = _scannerTab.asStateFlow()

    private val _lanState = MutableStateFlow(LanUiState())
    val lanState: StateFlow<LanUiState> = _lanState.asStateFlow()

    private val _portState = MutableStateFlow(PortUiState())
    val portState: StateFlow<PortUiState> = _portState.asStateFlow()

    private val _pingState = MutableStateFlow(
        PingUiState(
            host = settingsRepo.settings.value.defaultPingHost,
            packetCount = settingsRepo.settings.value.defaultPingCount
        )
    )
    val pingState: StateFlow<PingUiState> = _pingState.asStateFlow()

    private val _tracerouteState = MutableStateFlow(TracerouteUiState())
    val tracerouteState: StateFlow<TracerouteUiState> = _tracerouteState.asStateFlow()

    private val _arpState = MutableStateFlow(ArpUiState())
    val arpState: StateFlow<ArpUiState> = _arpState.asStateFlow()

    private val _wolState = MutableStateFlow(WolUiState())
    val wolState: StateFlow<WolUiState> = _wolState.asStateFlow()

    private val _dnsState = MutableStateFlow(DnsUiState())
    val dnsState: StateFlow<DnsUiState> = _dnsState.asStateFlow()

    private val _whoisState = MutableStateFlow(WhoisUiState())
    val whoisState: StateFlow<WhoisUiState> = _whoisState.asStateFlow()

    private val _redirectState = MutableStateFlow(RedirectUiState())
    val redirectState: StateFlow<RedirectUiState> = _redirectState.asStateFlow()

    private val _proxyState = MutableStateFlow(ProxyUiState())
    val proxyState: StateFlow<ProxyUiState> = _proxyState.asStateFlow()

    private val _speedState = MutableStateFlow(SpeedUiState())
    val speedState: StateFlow<SpeedUiState> = _speedState.asStateFlow()

    private val _wifiState = MutableStateFlow(
        WifiUiState(
            networkSummary = networkInfo.getNetworkSummary(),
            wifiStatus = wifiCellular.getCurrentWifiStatus(networkInfo),
            accessPoints = wifiCellular.scanNearbyAccessPoints(false),
            cellularStatus = wifiCellular.getCellularStatus(),
            interfaces = networkInfo.getAllInterfaces(),
            hasPermission = wifiCellular.hasWifiScanPermission()
        )
    )
    val wifiState: StateFlow<WifiUiState> = _wifiState.asStateFlow()

    private val _toolsSummary = MutableStateFlow(
        ToolsSummaryUiState(
            activeSummary = networkInfo.getNetworkSummary(),
            wifiStatus = wifiCellular.getCurrentWifiStatus(networkInfo),
            cellularStatus = wifiCellular.getCellularStatus(),
            pingTargetHost = settingsRepo.settings.value.defaultPingHost
        )
    )
    val toolsSummary: StateFlow<ToolsSummaryUiState> = _toolsSummary.asStateFlow()

    private val _subnetState = MutableStateFlow(SubnetUiState())
    val subnetState: StateFlow<SubnetUiState> = _subnetState.asStateFlow()

    private val _ouiState = MutableStateFlow(OuiUiState())
    val ouiState: StateFlow<OuiUiState> = _ouiState.asStateFlow()

    private var lanJob: Job? = null
    private var portJob: Job? = null
    private var pingJob: Job? = null
    private var tracerouteJob: Job? = null
    private var speedJob: Job? = null
    private var redirectJob: Job? = null
    private var proxyJob: Job? = null
    private var ouiSearchJob: Job? = null
    private var activeScanSummary: NetworkSummary? = null
    private var activeScanStartMs: Long = 0L
    private var activeLanScanToken: Long = 0L
    private var activePortScanToken: Long = 0L
    private var activePortTargetHost: String = ""
    private var activePortPresetName: String = ""
    private var activePortResolvedIp: String = ""
    private var activePortStartMs: Long = 0L

    init {
        refreshAvailableNetworks()
        val initialTarget = _lanState.value.selectedNetwork?.gatewayIp ?: "192.168.1.1"
        _portState.update { it.copy(targetHost = initialTarget) }
        val defaultBcast = defaultBroadcastForNetwork(_lanState.value.selectedNetwork)
        _wolState.update { it.copy(broadcastIp = defaultBcast) }
        refreshWolCandidates()
        appScope.launch(Dispatchers.IO) {
            ouiLookup.preload()
            val total = ouiLookup.totalPrefixCount()
            val curQuery = _ouiState.value.query
            _ouiState.value = OuiUiState(
                query = curQuery,
                results = if (curQuery.isBlank()) emptyList() else ouiLookup.search(curQuery),
                totalPrefixes = total
            )
            refreshWifiAndInterfaces(triggerScan = false)
        }
        refreshPublicNetworkInfo()
        startToolsRollingMonitor()
        startInterfaceMonitor()
    }

    private fun startInterfaceMonitor() {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null) {
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    appScope.launch { runCatching { onSystemInterfacesChanged() } }
                }
                override fun onLost(network: Network) {
                    appScope.launch { runCatching { onSystemInterfacesChanged() } }
                }
                override fun onLinkPropertiesChanged(network: Network, linkProperties: android.net.LinkProperties) {
                    appScope.launch { runCatching { onSystemInterfacesChanged() } }
                }
                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    appScope.launch { runCatching { onSystemInterfacesChanged() } }
                }
            }
            val req = NetworkRequest.Builder()
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            runCatching { cm.registerNetworkCallback(req, callback) }
            runCatching { cm.registerDefaultNetworkCallback(callback) }
        }
        appScope.launch {
            while (true) {
                delay(if (_lanState.value.isScanning) 800L else 2000L)
                runCatching { onSystemInterfacesChanged() }
            }
        }
    }

    private fun onSystemInterfacesChanged() {
        val nets = networkInfo.getAvailableScanNetworks()
        val scanningNow = _lanState.value.isScanning
        val scannedNet = activeScanSummary

        if (scanningNow && scannedNet != null) {
            val stillPresent = nets.any {
                it.interfaceName == scannedNet.interfaceName && it.localIpv4 == scannedNet.localIpv4
            }
            if (!stillPresent) {
                handleLanInterfaceDisconnected(scannedNet, nets)
                return
            }
        }

        val curList = _lanState.value.availableNetworks
        val curSel = _lanState.value.selectedNetwork
        val changed = nets.size != curList.size ||
            nets.zip(curList).any { (a, b) ->
                a.interfaceName != b.interfaceName || a.localIpv4 != b.localIpv4 || a.ssid != b.ssid || a.subnetCidr != b.subnetCidr
            }
        val selectionInvalid = if (nets.isNotEmpty()) {
            curSel == null || nets.none { it.interfaceName == curSel.interfaceName && it.localIpv4 == curSel.localIpv4 }
        } else {
            curSel != null
        }

        if (changed || (!scanningNow && selectionInvalid)) {
            if (scanningNow && curSel != null) {
                // Keep currently scanning interface pinned until scan finishes or disconnects
                _lanState.update { it.copy(availableNetworks = nets) }
            } else {
                val matched = curSel?.let { sel ->
                    nets.firstOrNull { it.interfaceName == sel.interfaceName && it.localIpv4 == sel.localIpv4 }
                } ?: nets.firstOrNull()
                _lanState.update { state ->
                    state.copy(
                        availableNetworks = nets,
                        selectedNetwork = matched,
                        hosts = if (matched == null) emptyList() else (state.hostsByNetKey[netKey(matched)] ?: emptyList())
                    )
                }
            }
        }
    }

    private fun handleLanInterfaceDisconnected(disconnectedNet: NetworkSummary, remainingNets: List<NetworkSummary>) {
        activeScanSummary = null
        activeLanScanToken = 0L
        lanJob?.cancel()
        lanJob = null
        val scanKey = netKey(disconnectedNet)
        val partialHosts = _lanState.value.hostsByNetKey[scanKey] ?: _lanState.value.hosts
        val durationMs = (System.currentTimeMillis() - activeScanStartMs).coerceAtLeast(0L)
        val label = disconnectedNet.ssid ?: disconnectedNet.transportLabel
        val note = "Disconnected: $label went offline during scan"
        val nextSel = remainingNets.firstOrNull()

        _lanState.update { st ->
            st.copy(
                availableNetworks = remainingNets,
                selectedNetwork = nextSel,
                hosts = if (nextSel == null) emptyList() else (st.hostsByNetKey[netKey(nextSel)] ?: partialHosts),
                isScanning = false,
                errorMsg = "$note (${partialHosts.size} partial IPs saved to history)"
            )
        }

        appScope.launch {
            val now = System.currentTimeMillis()
            val dao = database.dao()
            if (partialHosts.isNotEmpty()) {
                dao.upsertKnownHosts(
                    partialHosts.map { h ->
                        KnownHostEntity(
                            ip = h.ip,
                            customLabel = null,
                            lastHostname = h.hostname,
                            lastMac = h.mac,
                            lastVendor = h.vendor,
                            lastSeenMs = now
                        )
                    }
                )
            }
            val geo = captureGeoIfEnabled(settingsRepo.settings.value.saveLocationLanScan)
            dao.insertScanSnapshot(
                ScanSnapshotEntity(
                    timestampMs = now,
                    subnetCidr = disconnectedNet.subnetCidr,
                    ssid = label,
                    hostCount = partialHosts.size,
                    durationMs = durationMs,
                    summaryJson = UtilitiesEngine.exportHostsAsJson(disconnectedNet.subnetCidr, partialHosts),
                    statusNote = note,
                    latitude = geo?.latitude,
                    longitude = geo?.longitude,
                    locationAccuracyM = geo?.accuracyM
                )
            )
        }
    }

    private fun startToolsRollingMonitor() {
        appScope.launch {
            while (true) {
                refreshToolsTransport()
                val cfg = settingsRepo.settings.value
                val target = cfg.defaultPingHost.ifBlank { "1.1.1.1" }
                diagnostics.pingIcmp(target, count = 1)
                    .catch { }
                    .collect { sample ->
                        sample.rttMs?.let { rtt ->
                            _toolsSummary.update { st ->
                                val base = if (st.pingTargetHost == target) st.rollingPingSamples else emptyList()
                                st.copy(
                                    pingTargetHost = target,
                                    rollingPingSamples = (base + rtt).takeLast(45)
                                )
                            }
                        }
                    }
                delay(cfg.dashboardPingIntervalSec.coerceIn(1, 5) * 1000L)
            }
        }
    }

    fun updateDefaultPingHost(host: String) {
        val clean = host.trim().ifBlank { "1.1.1.1" }
        settingsRepo.update { it.copy(defaultPingHost = clean) }
        _toolsSummary.update { it.copy(pingTargetHost = clean, rollingPingSamples = emptyList()) }
        _pingState.update { it.copy(host = clean) }
    }

    fun updateDefaultPingCount(count: Int) {
        val clamped = count.coerceIn(15, 120)
        settingsRepo.update { it.copy(defaultPingCount = clamped) }
        _pingState.update { it.copy(packetCount = clamped) }
    }

    fun restoreDefaultSettings() {
        val defaults = settingsRepo.resetToDefaults()
        _toolsSummary.update { it.copy(pingTargetHost = defaults.defaultPingHost, rollingPingSamples = emptyList()) }
        _pingState.update { it.copy(host = defaults.defaultPingHost, packetCount = defaults.defaultPingCount) }
    }

    fun refreshToolsTransport() {
        _toolsSummary.update {
            it.copy(
                activeSummary = networkInfo.getNetworkSummary(),
                wifiStatus = wifiCellular.getCurrentWifiStatus(networkInfo),
                cellularStatus = wifiCellular.getCellularStatus(),
                pingTargetHost = settingsRepo.settings.value.defaultPingHost
            )
        }
    }

    // --- LAN Scanner ---
    private fun netKey(summary: NetworkSummary?): String =
        summary?.let { "${it.interfaceName}:${it.subnetCidr}" } ?: "default"

    fun refreshAvailableNetworks() {
        val nets = networkInfo.getAvailableScanNetworks()
        val currentSelected = _lanState.value.selectedNetwork
        val matched = currentSelected?.let { sel ->
            nets.firstOrNull { it.interfaceName == sel.interfaceName && it.localIpv4 == sel.localIpv4 }
        } ?: nets.firstOrNull()
        _lanState.update { state ->
            state.copy(
                availableNetworks = nets,
                selectedNetwork = matched,
                hosts = if (matched == null) emptyList() else (state.hostsByNetKey[netKey(matched)] ?: emptyList())
            )
        }
    }

    fun selectNetwork(summary: NetworkSummary) {
        if (_lanState.value.isScanning) return
        val key = netKey(summary)
        _lanState.update { st ->
            st.copy(
                selectedNetwork = summary,
                hosts = st.hostsByNetKey[key].orEmpty(),
                errorMsg = null
            )
        }
    }

    fun startLanScan() {
        lanJob?.cancel()
        val nets = networkInfo.getAvailableScanNetworks()
        val currentSel = _lanState.value.selectedNetwork?.let { sel ->
            nets.firstOrNull { it.interfaceName == sel.interfaceName && it.localIpv4 == sel.localIpv4 }
        } ?: nets.firstOrNull()
        if (currentSel == null) {
            activeScanSummary = null
            _lanState.update {
                it.copy(
                    availableNetworks = nets,
                    selectedNetwork = null,
                    hosts = emptyList(),
                    isScanning = false,
                    progress = 0f,
                    scannedText = "0/0",
                    errorMsg = null
                )
            }
            return
        }
        val cidr = currentSel.subnetCidr
        val scanKey = netKey(currentSel)
        val cfg = settingsRepo.settings.value
        val myScanToken = System.nanoTime()
        activeScanSummary = currentSel
        activeScanStartMs = System.currentTimeMillis()
        activeLanScanToken = myScanToken

        _lanState.update { st ->
            val updatedMap = st.hostsByNetKey + (scanKey to emptyList())
            st.copy(
                availableNetworks = nets,
                selectedNetwork = currentSel,
                hostsByNetKey = updatedMap,
                hosts = emptyList(),
                isScanning = true,
                progress = 0f,
                scannedText = "0/?",
                errorMsg = null
            )
        }

        lanJob = appScope.launch {
            try {
                val prevIps = database.dao().getAllKnownHosts().map { it.ip }.toSet()
                lanScanner.scanSubnet(
                    targetCidr = cidr,
                    summary = currentSel,
                    previousKnownIps = prevIps,
                    concurrency = cfg.lanConcurrency,
                    probeTimeoutMs = cfg.lanTimeoutMs
                ).collect { ev ->
                    when (ev) {
                        is LanScanEvent.Progress -> {
                            val p = if (ev.total > 0) ev.scanned.toFloat() / ev.total else 0f
                            _lanState.update { it.copy(progress = p, scannedText = "${ev.scanned}/${ev.total}") }
                        }
                        is LanScanEvent.HostFound -> {
                            _lanState.update { st ->
                                val prevList = st.hostsByNetKey[scanKey].orEmpty()
                                val updated = (prevList.filterNot { it.ip == ev.host.ip } + ev.host)
                                    .sortedBy { NetworkInfoProvider.ipToLong(it.ip) }
                                val updatedMap = st.hostsByNetKey + (scanKey to updated)
                                st.copy(
                                    hostsByNetKey = updatedMap,
                                    hosts = if (netKey(st.selectedNetwork) == scanKey) updated else st.hosts
                                )
                            }
                        }
                        is LanScanEvent.Completed -> {
                            _lanState.update { st ->
                                val updatedMap = st.hostsByNetKey + (scanKey to ev.hosts)
                                st.copy(
                                    hostsByNetKey = updatedMap,
                                    hosts = if (netKey(st.selectedNetwork) == scanKey) ev.hosts else st.hosts,
                                    isScanning = false,
                                    progress = 1f
                                )
                            }
                            val now = System.currentTimeMillis()
                            val dao = database.dao()
                            dao.upsertKnownHosts(
                                ev.hosts.map { h ->
                                    KnownHostEntity(
                                        ip = h.ip,
                                        customLabel = null,
                                        lastHostname = h.hostname,
                                        lastMac = h.mac,
                                        lastVendor = h.vendor,
                                        lastSeenMs = now
                                    )
                                }
                            )
                            val geo = captureGeoIfEnabled(settingsRepo.settings.value.saveLocationLanScan)
                            dao.insertScanSnapshot(
                                ScanSnapshotEntity(
                                    timestampMs = now,
                                    subnetCidr = cidr,
                                    ssid = currentSel.ssid ?: currentSel.transportLabel,
                                    hostCount = ev.hosts.size,
                                    durationMs = ev.durationMs,
                                    summaryJson = UtilitiesEngine.exportHostsAsJson(cidr, ev.hosts),
                                    latitude = geo?.latitude,
                                    longitude = geo?.longitude,
                                    locationAccuracyM = geo?.accuracyM
                                )
                            )
                        }
                    }
                }
            } finally {
                if (activeLanScanToken == myScanToken) {
                    activeScanSummary = null
                    activeLanScanToken = 0L
                    _lanState.update { it.copy(isScanning = false) }
                }
            }
        }
    }

    fun stopLanScan() {
        val wasScanning = _lanState.value.isScanning
        val stoppedNet = activeScanSummary ?: _lanState.value.selectedNetwork
        val scannedProgress = _lanState.value.scannedText
        val durationMs = (System.currentTimeMillis() - activeScanStartMs).coerceAtLeast(0L)
        val partialHosts = if (stoppedNet != null) {
            _lanState.value.hostsByNetKey[netKey(stoppedNet)] ?: _lanState.value.hosts
        } else {
            _lanState.value.hosts
        }
        activeScanSummary = null
        activeLanScanToken = 0L
        lanJob?.cancel()
        lanJob = null
        _lanState.update { it.copy(isScanning = false) }

        if (wasScanning && stoppedNet != null) {
            val label = stoppedNet.ssid ?: stoppedNet.transportLabel
            val note = if (scannedProgress.isNotBlank()) {
                "Stopped by user ($scannedProgress hosts)"
            } else {
                "Stopped by user"
            }
            appScope.launch {
                val now = System.currentTimeMillis()
                val dao = database.dao()
                if (partialHosts.isNotEmpty()) {
                    dao.upsertKnownHosts(
                        partialHosts.map { h ->
                            KnownHostEntity(
                                ip = h.ip,
                                customLabel = null,
                                lastHostname = h.hostname,
                                lastMac = h.mac,
                                lastVendor = h.vendor,
                                lastSeenMs = now
                            )
                        }
                    )
                }
                val geo = captureGeoIfEnabled(settingsRepo.settings.value.saveLocationLanScan)
                dao.insertScanSnapshot(
                    ScanSnapshotEntity(
                        timestampMs = now,
                        subnetCidr = stoppedNet.subnetCidr,
                        ssid = label,
                        hostCount = partialHosts.size,
                        durationMs = durationMs,
                        summaryJson = UtilitiesEngine.exportHostsAsJson(stoppedNet.subnetCidr, partialHosts),
                        statusNote = note,
                        latitude = geo?.latitude,
                        longitude = geo?.longitude,
                        locationAccuracyM = geo?.accuracyM
                    )
                )
            }
        }
    }

    // --- Scanner Hub ---
    fun setScannerTab(tab: Int) {
        _scannerTab.value = tab.coerceIn(0, 1)
    }

    fun openPortScannerForHost(host: String) {
        activePortScanToken = 0L
        portJob?.cancel()
        portJob = null
        ScanForegroundService.stop(context)
        _portState.update {
            it.copy(
                targetHost = host.trim(),
                isScanning = false,
                progress = 0f,
                scannedPorts = 0,
                totalPorts = 0,
                openPorts = emptyList(),
                errorMsg = null
            )
        }
        _scannerTab.value = 1
    }

    // --- Port Scanner ---
    fun setPortTarget(host: String) {
        if (!_portState.value.isScanning) {
            _portState.update { it.copy(targetHost = host) }
        }
    }
    fun setPortPreset(preset: PortPreset) {
        if (!_portState.value.isScanning) {
            _portState.update { it.copy(selectedPreset = preset) }
        }
    }
    fun setCustomPorts(spec: String) {
        if (!_portState.value.isScanning) {
            _portState.update { it.copy(customPorts = spec) }
        }
    }

    fun startPortScan() {
        val st = _portState.value
        val host = st.targetHost.trim()
        if (host.isEmpty()) {
            _portState.update { it.copy(errorMsg = "Enter a target IP or domain name.") }
            return
        }
        val myPortToken = System.nanoTime()
        activePortScanToken = myPortToken
        activePortTargetHost = host
        activePortPresetName = st.selectedPreset.title
        activePortResolvedIp = ""
        activePortStartMs = System.currentTimeMillis()
        portJob?.cancel()
        val cfg = settingsRepo.settings.value

        _portState.update {
            it.copy(
                isScanning = true,
                progress = 0f,
                scannedPorts = 0,
                totalPorts = 0,
                openPorts = emptyList(),
                errorMsg = null
            )
        }

        portJob = appScope.launch {
            ScanForegroundService.start(context, "Port Scan: $host", "Scanning ${st.selectedPreset.title}...")
            activePortResolvedIp = runCatching {
                withContext(Dispatchers.IO) { java.net.InetAddress.getByName(host).hostAddress }
            }.getOrNull() ?: ""
            try {
                portScanner.scanPorts(
                    targetHost = host,
                    preset = st.selectedPreset,
                    customPortsSpec = st.customPorts,
                    timeoutMs = cfg.portTimeoutMs,
                    concurrency = cfg.portConcurrency,
                    grabBanners = cfg.grabPortBanners
                ).collect { ev ->
                    when (ev) {
                        is PortScanEvent.Progress -> {
                            val p = if (ev.total > 0) ev.scanned.toFloat() / ev.total else 0f
                            _portState.update {
                                it.copy(scannedPorts = ev.scanned, totalPorts = ev.total, progress = p)
                            }
                            val pct = (p * 100).toInt().coerceIn(0, 100)
                            if (ev.scanned % 150 == 0 || ev.scanned == ev.total) {
                                ScanForegroundService.updateProgress(
                                    context,
                                    "Port Scan: $host",
                                    "${ev.scanned}/${ev.total} • ${_portState.value.openPorts.size} Open",
                                    pct
                                )
                            }
                        }
                        is PortScanEvent.OpenPort -> {
                            _portState.update { cur ->
                                cur.copy(openPorts = (cur.openPorts + ev.result).sortedBy { it.port })
                            }
                        }
                        is PortScanEvent.Failed -> {
                            if (activePortScanToken == myPortToken) activePortScanToken = 0L
                            _portState.update { it.copy(isScanning = false, errorMsg = ev.message) }
                        }
                        is PortScanEvent.Completed -> {
                            if (activePortScanToken == myPortToken) activePortScanToken = 0L
                            _portState.update {
                                it.copy(openPorts = ev.results, isScanning = false, progress = 1f)
                            }
                            val geo = captureGeoIfEnabled(settingsRepo.settings.value.saveLocationPortScan)
                            database.dao().insertPortHistory(
                                PortScanHistoryEntity(
                                    timestampMs = System.currentTimeMillis(),
                                    targetHost = host,
                                    resolvedIp = ev.resolvedIp,
                                    presetName = st.selectedPreset.title,
                                    openCount = ev.results.size,
                                    openPortsSummary = ev.results.take(30).joinToString(", ") { "${it.port}/${it.serviceName}" },
                                    resultsJson = UtilitiesEngine.exportPortsAsJson(ev.results),
                                    durationMs = ev.durationMs,
                                    statusNote = null,
                                    latitude = geo?.latitude,
                                    longitude = geo?.longitude,
                                    locationAccuracyM = geo?.accuracyM
                                )
                            )
                        }
                    }
                }
            } catch (t: Throwable) {
                if (t !is kotlinx.coroutines.CancellationException && activePortScanToken == myPortToken) {
                    _portState.update { it.copy(isScanning = false, errorMsg = t.message ?: "Port scan error") }
                }
            } finally {
                if (activePortScanToken == myPortToken) {
                    activePortScanToken = 0L
                    _portState.update { it.copy(isScanning = false) }
                    ScanForegroundService.stop(context)
                }
            }
        }
    }

    fun stopPortScan() {
        val wasScanning = _portState.value.isScanning
        val host = activePortTargetHost.ifBlank { _portState.value.targetHost.trim() }
        val resolved = activePortResolvedIp.ifBlank { host }
        val presetName = activePortPresetName.ifBlank { _portState.value.selectedPreset.title }
        val openList = _portState.value.openPorts
        val scanned = _portState.value.scannedPorts
        val total = _portState.value.totalPorts
        val durationMs = (System.currentTimeMillis() - activePortStartMs).coerceAtLeast(0L)

        activePortScanToken = 0L
        portJob?.cancel()
        portJob = null
        _portState.update { it.copy(isScanning = false) }
        ScanForegroundService.stop(context)

        if (wasScanning && host.isNotBlank()) {
            val note = if (total > 0) "Stopped by user ($scanned/$total ports scanned)" else "Stopped by user"
            appScope.launch {
                val geo = captureGeoIfEnabled(settingsRepo.settings.value.saveLocationPortScan)
                database.dao().insertPortHistory(
                    PortScanHistoryEntity(
                        timestampMs = System.currentTimeMillis(),
                        targetHost = host,
                        resolvedIp = resolved,
                        presetName = presetName,
                        openCount = openList.size,
                        openPortsSummary = openList.take(30).joinToString(", ") { "${it.port}/${it.serviceName}" },
                        resultsJson = UtilitiesEngine.exportPortsAsJson(openList),
                        durationMs = durationMs,
                        statusNote = note,
                        latitude = geo?.latitude,
                        longitude = geo?.longitude,
                        locationAccuracyM = geo?.accuracyM
                    )
                )
            }
        }
    }

    // --- Ping ---
    fun setPingHost(host: String) = _pingState.update { it.copy(host = host) }
    fun openPingForHost(host: String) {
        pingJob?.cancel()
        pingJob = null
        _pingState.update {
            it.copy(
                host = host.trim(),
                samples = emptyList(),
                isRunning = false
            )
        }
    }
    fun setPingMode(useTcp: Boolean) {
        if (!_pingState.value.isRunning) {
            _pingState.update { it.copy(useTcp = useTcp) }
        }
    }
    fun setPingTcpPort(port: String) = _pingState.update { it.copy(tcpPortText = port) }

    fun startPing() {
        val st = _pingState.value
        val host = st.host.trim()
        if (host.isEmpty()) {
            _pingState.update {
                it.copy(samples = listOf(PingSample(1, null, error = "Enter a host or IP")), isRunning = false)
            }
            return
        }
        pingJob?.cancel()
        _pingState.update { it.copy(samples = emptyList(), isRunning = true) }
        pingJob = appScope.launch {
            try {
                val flow = if (st.useTcp) {
                    diagnostics.pingTcp(
                        host = st.host,
                        port = st.tcpPortText.toIntOrNull()?.coerceIn(1, 65535) ?: 443,
                        count = st.packetCount
                    )
                } else {
                    diagnostics.pingIcmp(host = st.host, count = st.packetCount)
                }
                flow.catch { e ->
                    _pingState.update {
                        it.copy(samples = it.samples + PingSample(1, null, error = e.message))
                    }
                }.collect { s ->
                    _pingState.update { it.copy(samples = it.samples + s) }
                }
            } finally {
                _pingState.update { it.copy(isRunning = false) }
            }
        }
    }

    fun stopPing() {
        pingJob?.cancel()
        _pingState.update { it.copy(isRunning = false) }
    }

    // --- Traceroute ---
    fun setTracerouteHost(host: String) = _tracerouteState.update { it.copy(host = host) }

    fun loadTracerouteFromHistory(entry: TracerouteHistoryEntity) {
        stopTraceroute()
        val parsedHops = UtilitiesEngine.parseTracerouteHopsFromJson(entry.resultsJson)
        _tracerouteState.update {
            it.copy(
                host = entry.targetHost,
                resolvedIp = entry.resolvedIp,
                isIpv6 = entry.isIpv6,
                hops = parsedHops,
                isRunning = false,
                completed = true,
                errorMsg = null
            )
        }
    }

    fun startTraceroute() {
        val st = _tracerouteState.value
        val host = st.host.trim()
        if (host.isEmpty()) return
        tracerouteJob?.cancel()
        _tracerouteState.update {
            it.copy(
                resolvedIp = null,
                hops = emptyList(),
                isRunning = true,
                completed = false,
                errorMsg = null
            )
        }
        tracerouteJob = appScope.launch {
            var latestResolvedIp = host
            var latestIsIpv6 = false
            var latestHops: List<TracerouteHop> = emptyList()
            var savedHistory = false
            try {
                diagnostics.traceroute(
                    host = host,
                    lookupPublicGeo = settingsRepo.settings.value.lookupTracerouteGeo
                )
                    .catch { err ->
                        _tracerouteState.update {
                            it.copy(isRunning = false, errorMsg = err.message ?: "Traceroute error")
                        }
                    }
                    .collect { ev ->
                        when (ev) {
                            is TracerouteEvent.Resolved -> {
                                latestResolvedIp = ev.resolvedIp
                                latestIsIpv6 = ev.isIpv6
                                _tracerouteState.update {
                                    it.copy(resolvedIp = ev.resolvedIp, isIpv6 = ev.isIpv6)
                                }
                            }
                            is TracerouteEvent.WaveCompleted -> {
                                latestHops = ev.hops
                                _tracerouteState.update {
                                    it.copy(
                                        hops = ev.hops,
                                        completed = ev.completed,
                                        isRunning = !ev.completed
                                    )
                                }
                                if (ev.completed && !savedHistory && ev.hops.isNotEmpty()) {
                                    savedHistory = true
                                    val geo = captureGeoIfEnabled(settingsRepo.settings.value.saveLocationTraceroute)
                                    database.dao().insertTracerouteHistory(
                                        TracerouteHistoryEntity(
                                            timestampMs = System.currentTimeMillis(),
                                            targetHost = host,
                                            resolvedIp = latestResolvedIp,
                                            isIpv6 = latestIsIpv6,
                                            hopCount = ev.hops.size,
                                            responderCount = ev.hops.count { it.ip != null },
                                            reachedDestination = ev.hops.any { it.isDestination },
                                            resultsJson = UtilitiesEngine.exportTracerouteHopsAsJson(ev.hops),
                                            latitude = geo?.latitude,
                                            longitude = geo?.longitude,
                                            locationAccuracyM = geo?.accuracyM
                                        )
                                    )
                                }
                            }
                            is TracerouteEvent.Error -> {
                                _tracerouteState.update {
                                    it.copy(isRunning = false, errorMsg = ev.message)
                                }
                            }
                        }
                    }
                if (!savedHistory && latestHops.isNotEmpty()) {
                    val geo = captureGeoIfEnabled(settingsRepo.settings.value.saveLocationTraceroute)
                    database.dao().insertTracerouteHistory(
                        TracerouteHistoryEntity(
                            timestampMs = System.currentTimeMillis(),
                            targetHost = host,
                            resolvedIp = latestResolvedIp,
                            isIpv6 = latestIsIpv6,
                            hopCount = latestHops.size,
                            responderCount = latestHops.count { it.ip != null },
                            reachedDestination = latestHops.any { it.isDestination },
                            resultsJson = UtilitiesEngine.exportTracerouteHopsAsJson(latestHops),
                            latitude = geo?.latitude,
                            longitude = geo?.longitude,
                            locationAccuracyM = geo?.accuracyM
                        )
                    )
                }
            } finally {
                _tracerouteState.update { it.copy(isRunning = false) }
            }
        }
    }

    fun stopTraceroute() {
        tracerouteJob?.cancel()
        _tracerouteState.update { it.copy(isRunning = false) }
    }

    fun clearTracerouteIfCompleted() {
        if (!_tracerouteState.value.isRunning) {
            _tracerouteState.update {
                it.copy(
                    resolvedIp = null,
                    isIpv6 = false,
                    hops = emptyList(),
                    completed = false,
                    errorMsg = null
                )
            }
        }
    }

    // --- DNS ---
    fun setDnsDomain(domain: String) = _dnsState.update { it.copy(domain = domain) }
    fun setDnsType(type: String) = _dnsState.update { it.copy(selectedType = type) }
    fun setDnsCustomServer(ip: String) = _dnsState.update { it.copy(customDns = ip) }

    fun loadDnsFromHistory(entry: DnsHistoryEntity) {
        val parsed = UtilitiesEngine.parseDnsRecordsFromJson(entry.resultsJson)
        _dnsState.update {
            it.copy(
                domain = entry.domain,
                selectedType = entry.recordType,
                customDns = entry.customDns,
                records = parsed,
                errorMsg = if (parsed.isEmpty()) "No ${entry.recordType} records were returned." else null,
                isLoading = false
            )
        }
    }

    fun runDnsLookup() {
        val st = _dnsState.value
        val target = st.domain.trim()
        if (target.isEmpty()) return
        _dnsState.update { it.copy(isLoading = true, errorMsg = null, records = emptyList()) }
        appScope.launch {
            runCatching {
                val jobs = mutableListOf(
                    async {
                        runCatching {
                            webDns.lookupDnsDoh(target, st.selectedType, "Cloudflare DoH", "https://cloudflare-dns.com/dns-query")
                        }.getOrDefault(emptyList())
                    },
                    async {
                        runCatching {
                            webDns.lookupDnsDoh(target, st.selectedType, "Google DoH", "https://dns.google/resolve")
                        }.getOrDefault(emptyList())
                    },
                    async {
                        runCatching {
                            webDns.lookupDnsUdp(target, st.selectedType, "Quad9 UDP (9.9.9.9)", "9.9.9.9")
                        }.getOrDefault(emptyList())
                    }
                )
                if (st.customDns.isNotBlank()) {
                    jobs.add(
                        async {
                            runCatching {
                                webDns.lookupDnsUdp(target, st.selectedType, "Custom (${st.customDns})", st.customDns.trim())
                            }.getOrDefault(emptyList())
                        }
                    )
                }
                val res = jobs.awaitAll().flatten()
                _dnsState.update {
                    it.copy(
                        records = res,
                        errorMsg = if (res.isEmpty()) "No ${st.selectedType} records returned." else null
                    )
                }
                val summary = res.map { it.value }.distinct().take(2).joinToString(", ").ifBlank { "No records" }
                val geo = captureGeoIfEnabled(settingsRepo.settings.value.saveLocationDns)
                database.dao().insertDnsHistory(
                    DnsHistoryEntity(
                        timestampMs = System.currentTimeMillis(),
                        domain = target,
                        recordType = st.selectedType,
                        customDns = st.customDns.trim(),
                        recordCount = res.size,
                        summaryText = summary,
                        resultsJson = UtilitiesEngine.exportDnsRecordsAsJson(res),
                        latitude = geo?.latitude,
                        longitude = geo?.longitude,
                        locationAccuracyM = geo?.accuracyM
                    )
                )
            }.onFailure { err ->
                _dnsState.update { it.copy(errorMsg = err.message ?: "DNS query failed") }
            }
            _dnsState.update { it.copy(isLoading = false) }
        }
    }

    // --- WHOIS & GeoIP ---
    fun setWhoisQuery(q: String) {
        if (!_whoisState.value.loading) {
            _whoisState.update { it.copy(query = q) }
        }
    }

    fun loadWhoisFromHistory(entry: WhoisHistoryEntity) {
        _whoisState.update {
            it.copy(
                query = entry.query,
                geoMap = UtilitiesEngine.parseStringMapFromJson(entry.geoJson),
                rdapOutput = entry.rdapOutput,
                loading = false
            )
        }
    }

    fun runRdapWhois() {
        val q = _whoisState.value.query.trim()
        if (q.isEmpty()) {
            _whoisState.update {
                it.copy(geoMap = emptyMap(), rdapOutput = "Enter a domain or IP address first.", loading = false)
            }
            return
        }
        _whoisState.update { it.copy(geoMap = emptyMap(), rdapOutput = "", loading = true) }
        appScope.launch {
            val out = runCatching { webDns.lookupRdapOrWhois(q) }
                .getOrElse { "Lookup failed: ${it.message}" }
            _whoisState.update { it.copy(rdapOutput = out, loading = false) }
            val geo = captureGeoIfEnabled(settingsRepo.settings.value.saveLocationWhois)
            database.dao().insertWhoisHistory(
                WhoisHistoryEntity(
                    timestampMs = System.currentTimeMillis(),
                    query = q,
                    lookupKind = "RDAP / WHOIS",
                    geoJson = UtilitiesEngine.exportStringMapAsJson(emptyMap()),
                    rdapOutput = out,
                    latitude = geo?.latitude,
                    longitude = geo?.longitude,
                    locationAccuracyM = geo?.accuracyM
                )
            )
        }
    }

    fun runGeoIpLookup(useMyIp: Boolean) {
        val q = if (useMyIp) "" else _whoisState.value.query.trim()
        if (!useMyIp && q.isEmpty()) {
            _whoisState.update {
                it.copy(
                    geoMap = mapOf("Error" to "Enter a domain or IP address, or tap My IP."),
                    rdapOutput = "",
                    loading = false
                )
            }
            return
        }
        _whoisState.update { it.copy(geoMap = emptyMap(), rdapOutput = "", loading = true) }
        appScope.launch {
            val map = runCatching { webDns.lookupPublicIpAndGeo(q) }
                .getOrElse { mapOf("Error" to (it.message ?: "Failed")) }
            val detectedIp = if (useMyIp) {
                map["Public IPv4"]?.takeIf { it.isNotBlank() && it != "Unavailable" && !it.startsWith("--") }
                    ?: map["Public IPv6"]?.takeIf { it.isNotBlank() && it != "Unavailable" && !it.startsWith("--") }
            } else null
            val finalQuery = detectedIp ?: q

            if (useMyIp && !detectedIp.isNullOrBlank()) {
                _whoisState.update {
                    it.copy(query = detectedIp, geoMap = map, loading = true)
                }
                val rdapOut = runCatching { webDns.lookupRdapOrWhois(detectedIp) }
                    .getOrElse { "Lookup failed: ${it.message}" }
                _whoisState.update {
                    it.copy(rdapOutput = rdapOut, loading = false)
                }
                val geo = captureGeoIfEnabled(settingsRepo.settings.value.saveLocationWhois)
                database.dao().insertWhoisHistory(
                    WhoisHistoryEntity(
                        timestampMs = System.currentTimeMillis(),
                        query = finalQuery,
                        lookupKind = "My Public IP (WHOIS + GeoIP)",
                        geoJson = UtilitiesEngine.exportStringMapAsJson(map),
                        rdapOutput = rdapOut,
                        latitude = geo?.latitude,
                        longitude = geo?.longitude,
                        locationAccuracyM = geo?.accuracyM
                    )
                )
            } else {
                _whoisState.update {
                    it.copy(
                        query = detectedIp ?: it.query,
                        geoMap = map,
                        loading = false
                    )
                }
                if (finalQuery.isNotBlank() && !map.containsKey("Error")) {
                    val geo = captureGeoIfEnabled(settingsRepo.settings.value.saveLocationWhois)
                    database.dao().insertWhoisHistory(
                        WhoisHistoryEntity(
                            timestampMs = System.currentTimeMillis(),
                            query = finalQuery,
                            lookupKind = if (useMyIp) "My Public IP" else "GeoIP / ASN",
                            geoJson = UtilitiesEngine.exportStringMapAsJson(map),
                            rdapOutput = "",
                            latitude = geo?.latitude,
                            longitude = geo?.longitude,
                            locationAccuracyM = geo?.accuracyM
                        )
                    )
                }
            }
        }
    }

    // --- HTTP Redirects ---
    fun setRedirectUrl(url: String) {
        if (!_redirectState.value.isLoading) {
            _redirectState.update { it.copy(url = url) }
        }
    }

    fun startRedirectTrace() {
        val raw = _redirectState.value.url.trim()
        if (raw.isEmpty()) {
            _redirectState.update {
                it.copy(result = null, errorMsg = "Enter a URL or domain name first.", isLoading = false)
            }
            return
        }
        redirectJob?.cancel()
        _redirectState.update { it.copy(isLoading = true, result = null, errorMsg = null) }
        redirectJob = appScope.launch {
            try {
                val res = webDns.traceHttpRedirects(raw)
                _redirectState.update {
                    it.copy(result = res, errorMsg = res.errorMsg, isLoading = false)
                }
            } finally {
                _redirectState.update { it.copy(isLoading = false) }
            }
        }
    }

    fun stopRedirectTrace() {
        redirectJob?.cancel()
        redirectJob = null
        _redirectState.update { it.copy(isLoading = false) }
    }

    // --- Proxy Tester ---
    fun setProxyHost(raw: String) {
        if (_proxyState.value.isTesting) return
        val shouldParseUrl = raw.contains("://") || raw.contains("@") ||
            (raw.count { it == ':' } == 1 &&
                raw.substringAfter(':').isNotEmpty() &&
                raw.substringAfter(':').all { it.isDigit() })
        if (shouldParseUrl) {
            val parsed = WebDnsEngine.parseProxyInput(raw)
            val hasCreds = !parsed.username.isNullOrBlank() || !parsed.password.isNullOrBlank()
            _proxyState.update { st ->
                st.copy(
                    host = parsed.host,
                    portText = parsed.port?.toString() ?: st.portText,
                    proxyType = parsed.type ?: st.proxyType,
                    username = parsed.username ?: st.username,
                    password = parsed.password ?: st.password,
                    authExpanded = if (hasCreds) true else st.authExpanded
                )
            }
        } else {
            _proxyState.update { it.copy(host = raw) }
        }
    }

    fun setProxyAuthExpanded(expanded: Boolean) {
        _proxyState.update { it.copy(authExpanded = expanded) }
    }

    fun setProxyPort(port: String) {
        if (!_proxyState.value.isTesting) {
            _proxyState.update { it.copy(portText = port.filter { ch -> ch.isDigit() }.take(5)) }
        }
    }

    fun setProxyType(type: ProxyType) {
        if (!_proxyState.value.isTesting) {
            _proxyState.update { st ->
                val isSocks = type == ProxyType.SOCKS4 || type == ProxyType.SOCKS5
                val defaultPort = when {
                    isSocks && st.portText == "8080" -> "1080"
                    !isSocks && st.portText == "1080" -> "8080"
                    else -> st.portText
                }
                st.copy(proxyType = type, portText = defaultPort)
            }
        }
    }

    fun setProxyUsername(user: String) {
        if (!_proxyState.value.isTesting) {
            _proxyState.update { it.copy(username = user) }
        }
    }

    fun setProxyPassword(pass: String) {
        if (!_proxyState.value.isTesting) {
            _proxyState.update { it.copy(password = pass) }
        }
    }

    fun setProxyTestUrl(url: String) {
        if (!_proxyState.value.isTesting) {
            _proxyState.update { it.copy(testUrl = url) }
        }
    }

    fun startProxyTest() {
        val st = _proxyState.value
        val host = st.host.trim()
        val port = st.portText.toIntOrNull()
        if (host.isEmpty() || port == null || port !in 1..65535) {
            _proxyState.update {
                it.copy(result = null, errorMsg = "Enter a valid proxy host and port (1–65535).", isTesting = false)
            }
            return
        }
        proxyJob?.cancel()
        _proxyState.update { it.copy(isTesting = true, result = null, errorMsg = null) }
        proxyJob = appScope.launch {
            try {
                val res = webDns.testProxy(
                    host = host,
                    port = port,
                    type = st.proxyType,
                    username = st.username,
                    password = st.password,
                    testUrl = st.testUrl
                )
                _proxyState.update { it.copy(result = res, errorMsg = res.errorMsg, isTesting = false) }
            } finally {
                _proxyState.update { it.copy(isTesting = false) }
            }
        }
    }

    fun stopProxyTest() {
        proxyJob?.cancel()
        proxyJob = null
        _proxyState.update { it.copy(isTesting = false) }
    }

    // --- Speed Test ---
    fun toggleSpeedTest() {
        if (_speedState.value.running) {
            speedJob?.cancel()
            _speedState.update { it.copy(running = false) }
            return
        }
        _speedState.update { it.copy(running = true) }
        speedJob = appScope.launch {
            try {
                diagnostics.runSpeedTest().collect { res ->
                    _speedState.update { it.copy(result = res) }
                }
            } finally {
                _speedState.update { it.copy(running = false) }
            }
        }
    }

    // --- Network & Wi-Fi Info ---
    fun setWifiTab(tab: Int) {
        val clamped = tab.coerceIn(0, 2)
        _wifiState.update { it.copy(selectedTab = clamped) }
        if (clamped == 0 && _wifiState.value.publicGeo.isEmpty() && !_wifiState.value.publicGeoLoading) {
            refreshPublicNetworkInfo()
        }
    }

    fun refreshWifiAndInterfaces(triggerScan: Boolean = false) {
        appScope.launch(Dispatchers.IO) {
            val hasPerm = wifiCellular.hasWifiScanPermission()
            val summary = networkInfo.getNetworkSummary()
            val status = wifiCellular.getCurrentWifiStatus(networkInfo, ouiLookup)
            val aps = wifiCellular.scanNearbyAccessPoints(triggerScan, ouiLookup)
            val cell = wifiCellular.getCellularStatus()
            val ifaces = networkInfo.getAllInterfaces()
            _wifiState.update {
                it.copy(
                    hasPermission = hasPerm,
                    networkSummary = summary,
                    wifiStatus = status,
                    accessPoints = aps,
                    cellularStatus = cell,
                    interfaces = ifaces
                )
            }
        }
    }

    fun refreshPublicNetworkInfo() {
        _wifiState.update { it.copy(publicGeoLoading = true) }
        appScope.launch {
            val map = runCatching { webDns.lookupPublicIpAndGeo("") }
                .getOrElse { mapOf("Error" to (it.message ?: "Unavailable")) }
            _wifiState.update { it.copy(publicGeo = map, publicGeoLoading = false) }
        }
    }

    // --- Subnet & OUI ---
    fun updateSubnetInput(input: String) {
        val res = UtilitiesEngine.calculateIpv4Subnet(input)
        val calc = res.getOrNull()
        val desiredPrefix = if (calc != null) {
            _subnetState.value.splitPrefix.coerceIn(calc.cidrPrefix, 32).let { cur ->
                if (cur == calc.cidrPrefix && calc.cidrPrefix < 32) (calc.cidrPrefix + 2).coerceAtMost(32) else cur
            }
        } else {
            _subnetState.value.splitPrefix
        }
        val genRes = if (calc != null) {
            UtilitiesEngine.generateSubnets(input, desiredPrefix)
        } else {
            Result.success(emptyList())
        }
        _subnetState.value = SubnetUiState(
            input = input,
            calc = calc,
            error = res.exceptionOrNull()?.message,
            splitPrefix = desiredPrefix,
            generatedSubnets = genRes.getOrDefault(emptyList()),
            generatorError = genRes.exceptionOrNull()?.message
        )
    }

    fun updateSubnetSplitPrefix(prefix: Int) {
        val cur = _subnetState.value
        val basePrefix = cur.calc?.cidrPrefix ?: 0
        val clamped = prefix.coerceIn(basePrefix, 32)
        val genRes = UtilitiesEngine.generateSubnets(cur.input, clamped)
        _subnetState.value = cur.copy(
            splitPrefix = clamped,
            generatedSubnets = genRes.getOrDefault(emptyList()),
            generatorError = genRes.exceptionOrNull()?.message
        )
    }

    fun splitSubnetByCount(subnetCount: Int) {
        val basePrefix = _subnetState.value.calc?.cidrPrefix ?: 24
        val prefix = UtilitiesEngine.prefixForSubnetCount(basePrefix, subnetCount)
        updateSubnetSplitPrefix(prefix)
    }

    fun updateOuiQuery(query: String) {
        _ouiState.update { it.copy(query = query) }
        ouiSearchJob?.cancel()
        if (query.isBlank()) {
            _ouiState.update { it.copy(results = emptyList(), totalPrefixes = ouiLookup.totalPrefixCount()) }
            return
        }
        ouiSearchJob = appScope.launch {
            val res = withContext(Dispatchers.IO) { ouiLookup.search(query) }
            val total = ouiLookup.totalPrefixCount()
            _ouiState.update { cur ->
                if (cur.query == query) cur.copy(results = res, totalPrefixes = total) else cur
            }
        }
    }

    fun clearOuiSearch() {
        ouiSearchJob?.cancel()
        ouiSearchJob = null
        _ouiState.update { it.copy(query = "", results = emptyList()) }
    }

    fun clearAllHistory() {
        appScope.launch {
            val dao = database.dao()
            dao.clearScanSnapshots()
            dao.clearPortHistory()
            dao.clearKnownHosts()
            dao.clearTracerouteHistory()
            dao.clearDnsHistory()
            dao.clearWhoisHistory()
        }
    }

    // --- ARP Table Viewer ---
    fun setArpQuery(query: String) = _arpState.update { it.copy(query = query) }
    fun setArpFilter(filter: String) = _arpState.update { it.copy(filter = filter) }

    private suspend fun buildMergedArpState(readResult: LanScannerEngine.ArpReadResult, probed: Boolean): Pair<List<ArpEntry>, String?> {
        val merged = linkedMapOf<String, ArpEntry>()
        readResult.entries.forEach { e ->
            merged[e.ip] = e
        }
        val net = _lanState.value.selectedNetwork ?: networkInfo.getNetworkSummary()
        val cached = withContext(Dispatchers.IO) { database.dao().getAllKnownHosts() }
        cached.forEach { kh ->
            val cachedMac = kh.lastMac?.takeIf { it.isNotBlank() }?.uppercase()
            val existing = merged[kh.ip]
            if (existing == null && cachedMac != null) {
                merged[kh.ip] = ArpEntry(
                    ip = kh.ip,
                    mac = cachedMac,
                    vendor = kh.lastVendor ?: ouiLookup.lookupVendor(cachedMac),
                    interfaceName = net.interfaceName,
                    stateLabel = "CACHED",
                    isIpv6 = kh.ip.contains(":"),
                    source = "History DB"
                )
            } else if (existing != null && !existing.mac.contains(":") && cachedMac != null) {
                merged[kh.ip] = existing.copy(
                    mac = cachedMac,
                    vendor = existing.vendor ?: kh.lastVendor ?: ouiLookup.lookupVendor(cachedMac)
                )
            }
        }
        _lanState.value.hosts.forEach { h ->
            val existing = merged[h.ip]
            if (existing == null) {
                merged[h.ip] = ArpEntry(
                    ip = h.ip,
                    mac = h.mac?.uppercase() ?: "MAC Masked (OS)",
                    vendor = h.vendor ?: h.hostname,
                    interfaceName = net.interfaceName,
                    stateLabel = if (h.isGateway) "GATEWAY" else "REACHABLE",
                    isIpv6 = false,
                    source = "LAN Scan"
                )
            } else if (!existing.mac.contains(":") && !h.mac.isNullOrBlank()) {
                merged[h.ip] = existing.copy(mac = h.mac.uppercase(), vendor = existing.vendor ?: h.vendor)
            }
        }

        val sorted = merged.values.sortedWith(
            compareBy<ArpEntry> { it.isIpv6 }.thenBy {
                if (it.isIpv6) Long.MAX_VALUE else NetworkInfoProvider.ipToLong(it.ip)
            }.thenBy { it.ip }
        )

        val macCount = sorted.count { it.mac.contains(":") }
        val note = when {
            sorted.isEmpty() ->
                "Tap 'Probe Subnet & Refresh' to sweep ${net.subnetCidr} (Android 11+ restricts raw /proc/net/arp; NetBIOS & Wi-Fi BSSID are used automatically)."
            readResult.kernelRestricted && macCount == 0 ->
                "Android OS blocks kernel ARP/netlink for non-root apps; showing ${sorted.size} active LAN neighbors found via subnet probes."
            readResult.kernelRestricted ->
                "OS restricts kernel ARP table; showing ${sorted.size} neighbors ($macCount with MAC via Wi-Fi BSSID / NetBIOS / Saved)."
            probed -> "Subnet probe complete: ${sorted.size} neighbor(s) listed."
            else -> null
        }
        return sorted to note
    }

    fun refreshArpTable() {
        _arpState.update { it.copy(isLoading = true, note = null) }
        appScope.launch {
            val summary = _lanState.value.selectedNetwork ?: networkInfo.getNetworkSummary()
            val kernelResult = withContext(Dispatchers.IO) {
                lanScanner.readArpTableWithDiagnostics(summary)
            }
            val (finalEntries, note) = buildMergedArpState(kernelResult, probed = false)
            _arpState.update { it.copy(entries = finalEntries, isLoading = false, note = note) }
        }
    }

    fun probeForArpAndRefresh() {
        val summary = _lanState.value.selectedNetwork ?: networkInfo.getNetworkSummary()
        _arpState.update { it.copy(isLoading = true, note = "Probing ${summary.subnetCidr} & reading neighbors...") }
        appScope.launch {
            val probeResult = lanScanner.probeSubnetNeighborsForArp(summary)
            val (finalEntries, note) = buildMergedArpState(probeResult, probed = true)
            _arpState.update { it.copy(entries = finalEntries, isLoading = false, note = note) }
        }
    }

    // --- Wake on LAN ---
    private fun defaultBroadcastForNetwork(summary: NetworkSummary?): String {
        val cidr = summary?.subnetCidr ?: return "255.255.255.255"
        return UtilitiesEngine.calculateIpv4Subnet(cidr).getOrNull()?.broadcastAddress ?: "255.255.255.255"
    }

    fun refreshWolCandidates() {
        appScope.launch {
            val defaultBcast = defaultBroadcastForNetwork(_lanState.value.selectedNetwork)
            val savedDevices = withContext(Dispatchers.IO) { settingsRepo.getSavedWolDevices() }
            val savedList = savedDevices.map { sd ->
                WolDeviceCandidate(
                    ip = sd.broadcastIp,
                    mac = sd.mac.uppercase(),
                    label = sd.label,
                    vendor = sd.vendor ?: ouiLookup.lookupVendor(sd.mac),
                    broadcastIp = sd.broadcastIp,
                    port = sd.port,
                    isSaved = true
                )
            }
            val fromLan = _lanState.value.hosts
                .filter { !it.mac.isNullOrBlank() && it.mac.contains(":") }
                .map { h ->
                    WolDeviceCandidate(
                        ip = h.ip,
                        mac = h.mac!!.uppercase(),
                        label = h.hostname ?: h.deviceType.label,
                        vendor = h.vendor,
                        broadcastIp = defaultBcast,
                        port = 9,
                        isSaved = false
                    )
                }
            val fromArp = _arpState.value.entries
                .filter { it.mac.contains(":") && !it.mac.equals("Incomplete", ignoreCase = true) }
                .map { a ->
                    WolDeviceCandidate(
                        ip = a.ip,
                        mac = a.mac.uppercase(),
                        label = a.vendor ?: "ARP Neighbor (${a.ip})",
                        vendor = a.vendor,
                        broadcastIp = defaultBcast,
                        port = 9,
                        isSaved = false
                    )
                }
            val fromDb = withContext(Dispatchers.IO) { database.dao().getAllKnownHosts() }
                .filter { !it.lastMac.isNullOrBlank() && it.lastMac.contains(":") }
                .map { kh ->
                    WolDeviceCandidate(
                        ip = kh.ip,
                        mac = kh.lastMac!!.uppercase(),
                        label = kh.customLabel ?: kh.lastHostname ?: "Discovered Host",
                        vendor = kh.lastVendor ?: ouiLookup.lookupVendor(kh.lastMac),
                        broadcastIp = defaultBcast,
                        port = 9,
                        isSaved = false
                    )
                }
            val merged = (savedList + fromLan + fromArp + fromDb).distinctBy { it.mac }
            _wolState.update { st ->
                st.copy(
                    broadcastIp = if (st.broadcastIp.isBlank() || st.broadcastIp == "255.255.255.255") defaultBcast else st.broadcastIp,
                    candidates = merged
                )
            }
        }
    }

    fun setWolMac(mac: String) = _wolState.update { it.copy(mac = mac, statusMsg = null) }
    fun setWolLabel(label: String) = _wolState.update { it.copy(label = label, statusMsg = null) }
    fun setWolBroadcastIp(ip: String) = _wolState.update { it.copy(broadcastIp = ip, statusMsg = null) }
    fun setWolPortText(port: String) = _wolState.update { it.copy(portText = port, statusMsg = null) }

    fun selectWolCandidate(cand: WolDeviceCandidate) {
        _wolState.update {
            it.copy(
                mac = cand.mac,
                label = cand.label,
                broadcastIp = if (cand.isSaved) cand.broadcastIp else it.broadcastIp,
                portText = if (cand.isSaved) cand.port.toString() else it.portText,
                statusMsg = null,
                isError = false
            )
        }
    }

    fun saveCurrentWolDevice() {
        val st = _wolState.value
        val normalized = UtilitiesEngine.normalizeMac(st.mac)
        if (normalized == null) {
            _wolState.update {
                it.copy(isError = true, statusMsg = "Enter a valid MAC address (AA:BB:CC:DD:EE:FF) before saving.")
            }
            return
        }
        val bcast = st.broadcastIp.trim().ifBlank { "255.255.255.255" }
        val port = st.portText.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: 9
        val vendor = ouiLookup.lookupVendor(normalized)
        val label = st.label.trim().ifBlank { vendor ?: "Wake Device (${normalized.takeLast(8)})" }
        settingsRepo.upsertSavedWolDevice(
            SavedWolDevice(
                mac = normalized,
                label = label,
                broadcastIp = bcast,
                port = port,
                vendor = vendor,
                lastSentMs = System.currentTimeMillis()
            )
        )
        _wolState.update {
            it.copy(
                mac = normalized,
                label = label,
                broadcastIp = bcast,
                portText = port.toString(),
                isError = false,
                statusMsg = "Saved '$label' ($normalized) to Wake on LAN devices."
            )
        }
        refreshWolCandidates()
    }

    fun deleteSavedWolDevice(mac: String) {
        settingsRepo.deleteSavedWolDevice(mac)
        _wolState.update { it.copy(statusMsg = "Removed $mac from saved devices.", isError = false) }
        refreshWolCandidates()
    }

    fun lookupVendorForMac(mac: String): String? =
        UtilitiesEngine.normalizeMac(mac)?.let { ouiLookup.lookupVendor(it) }

    fun openWolForDevice(mac: String) {
        val normalized = UtilitiesEngine.normalizeMac(mac) ?: mac
        val defaultBcast = defaultBroadcastForNetwork(_lanState.value.selectedNetwork)
        _wolState.update {
            it.copy(
                mac = normalized,
                label = ouiLookup.lookupVendor(normalized) ?: "",
                broadcastIp = defaultBcast,
                statusMsg = null,
                isError = false
            )
        }
    }

    fun sendWolPacket() {
        val st = _wolState.value
        val port = st.portText.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: 9
        _wolState.update { it.copy(isSending = true, statusMsg = null, isError = false) }
        appScope.launch {
            val res = diagnostics.sendWakeOnLan(
                mac = st.mac,
                broadcastIp = st.broadcastIp,
                port = port
            )
            if (res.isSuccess) {
                val normalized = UtilitiesEngine.normalizeMac(st.mac)
                if (normalized != null) {
                    val vendor = ouiLookup.lookupVendor(normalized)
                    val devLabel = st.label.trim().ifBlank { vendor ?: "Wake Device (${normalized.takeLast(8)})" }
                    val bcast = st.broadcastIp.trim().ifBlank { "255.255.255.255" }
                    settingsRepo.upsertSavedWolDevice(
                        SavedWolDevice(
                            mac = normalized,
                            label = devLabel,
                            broadcastIp = bcast,
                            port = port,
                            vendor = vendor,
                            lastSentMs = System.currentTimeMillis()
                        )
                    )
                    refreshWolCandidates()
                }
            }
            _wolState.update {
                it.copy(
                    isSending = false,
                    isError = res.isFailure,
                    statusMsg = res.getOrNull() ?: (res.exceptionOrNull()?.message ?: "Failed to send magic packet")
                )
            }
        }
    }
}
