package dev.adi.wlandroid.core.model

enum class AppThemeMode(val title: String) {
    LIGHT("Clean Light"),
    WARM_PAPER("Warm Paper Light"),
    MINT_BREEZE("Mint Light"),
    CYBER_DARK("Cyber Dark"),
    AMOLED_BLACK("AMOLED Black"),
    MIDNIGHT_INDIGO("Midnight Indigo"),
    NORD_SLATE("Nordic Slate"),
    FOREST_EMERALD("Forest Emerald"),
    CRIMSON_OBSIDIAN("Crimson Dark")
}

data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.LIGHT,
    val compactDensity: Boolean = false,
    val showCopyToast: Boolean = true,
    val keepScreenOn: Boolean = false,
    val defaultPingHost: String = "1.1.1.1",
    val dashboardPingIntervalSec: Int = 1,
    val mobileRefreshIntervalSec: Int = 2,
    val defaultPingCount: Int = 60,
    val lookupTracerouteGeo: Boolean = true,
    val lanConcurrency: Int = 24,
    val lanTimeoutMs: Int = 200,
    val portConcurrency: Int = 48,
    val portTimeoutMs: Int = 350,
    val grabPortBanners: Boolean = true,
    val saveLocationEnabled: Boolean = false,
    val saveLocationLanScan: Boolean = true,
    val saveLocationPortScan: Boolean = true,
    val saveLocationTraceroute: Boolean = true,
    val saveLocationDns: Boolean = true,
    val saveLocationWhois: Boolean = true
)

data class ArpEntry(
    val ip: String,
    val mac: String,
    val vendor: String? = null,
    val interfaceName: String = "",
    val stateLabel: String = "COMPLETE",
    val isIpv6: Boolean = false,
    val source: String = "ARP"
)

data class SavedWolDevice(
    val mac: String,
    val label: String,
    val broadcastIp: String = "255.255.255.255",
    val port: Int = 9,
    val vendor: String? = null,
    val lastSentMs: Long = 0L
)

enum class DeviceType(val label: String) {
    ROUTER("Router / Gateway"),
    NAS("NAS / Server"),
    PC("PC / Workstation"),
    PHONE("Phone / Tablet"),
    TV("Smart TV / Media"),
    PRINTER("Printer"),
    IOT("Smart Home / IoT"),
    UNKNOWN("Network Device")
}

data class InterfaceInfo(
    val name: String,
    val displayName: String,
    val isUp: Boolean,
    val isLoopback: Boolean,
    val isVpn: Boolean,
    val mtu: Int,
    val macAddress: String?,
    val ipv4Addresses: List<String>,
    val ipv6Addresses: List<String>
)

data class NetworkSummary(
    val interfaceName: String,
    val transportLabel: String,
    val ssid: String?,
    val bssid: String?,
    val localIpv4: String,
    val cidrPrefix: Int,
    val subnetCidr: String,
    val gatewayIp: String?,
    val dnsServers: List<String>,
    val isVpnActive: Boolean
)

data class DiscoveredHost(
    val ip: String,
    val hostname: String? = null,
    val mac: String? = null,
    val vendor: String? = null,
    val rttMs: Long? = null,
    val openPorts: List<Int> = emptyList(),
    val services: List<String> = emptyList(),
    val deviceType: DeviceType = DeviceType.UNKNOWN,
    val isGateway: Boolean = false,
    val isLocalDevice: Boolean = false,
    val isNew: Boolean = false,
    val discoverySource: String = "Probe"
)

enum class PortPreset(val title: String, val description: String) {
    TOP_20("Top 20", "Most common services"),
    TOP_100("Top 100", "Standard infrastructure ports"),
    TOP_1000("Top 1000", "Broad service sweep"),
    WELL_KNOWN("1–1023", "All well-known ports"),
    FULL("1–65535", "Complete TCP range"),
    CUSTOM("Custom", "User-defined ports/ranges")
}

data class TlsCertInfo(
    val protocol: String,
    val cipherSuite: String,
    val subjectCn: String,
    val issuerCn: String,
    val daysRemaining: Long,
    val sans: List<String>,
    val sha256Fingerprint: String
)

data class PortResult(
    val port: Int,
    val protocol: String = "TCP",
    val serviceName: String,
    val banner: String? = null,
    val rttMs: Long,
    val tlsInfo: TlsCertInfo? = null
)

data class PingSample(
    val sequence: Int,
    val rttMs: Double?,
    val ttl: Int? = null,
    val error: String? = null
)

data class TracerouteHop(
    val hop: Int,
    val ip: String?,
    val hostname: String? = null,
    val probeRttsMs: List<Double?> = emptyList(),
    val avgRttMs: Double? = null,
    val minRttMs: Double? = null,
    val maxRttMs: Double? = null,
    val jitterMs: Double? = null,
    val lossPercent: Int = 100,
    val directEchoFiltered: Boolean = false,
    val asn: String? = null,
    val ispOrOrg: String? = null,
    val location: String? = null,
    val isPrivateOrLocal: Boolean = false,
    val isDestination: Boolean = false,
    val statusNote: String = "Timeout"
)

data class WifiAccessPoint(
    val ssid: String,
    val bssid: String,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val channel: Int,
    val bandLabel: String,
    val channelWidthMhz: Int,
    val security: String,
    val standardLabel: String,
    val vendor: String? = null
)

data class WifiStatus(
    val isConnected: Boolean,
    val ssid: String,
    val bssid: String?,
    val bssidVendor: String? = null,
    val rssiDbm: Int,
    val signalPercent: Int = 0,
    val signalQuality: String = "--",
    val linkSpeedMbps: Int,
    val rxLinkSpeedMbps: Int,
    val txLinkSpeedMbps: Int,
    val maxRxLinkSpeedMbps: Int? = null,
    val maxTxLinkSpeedMbps: Int? = null,
    val frequencyMhz: Int,
    val channel: Int,
    val bandLabel: String,
    val channelWidthLabel: String,
    val standardLabel: String,
    val securityLabel: String = "--",
    val ipAddress: String?,
    val subnetMask: String? = null,
    val gatewayIp: String?,
    val dnsServers: List<String> = emptyList(),
    val dhcpServerIp: String? = null,
    val leaseDurationSec: Int? = null,
    val ipv6Address: String? = null,
    val deviceMacAddress: String? = null,
    val isHiddenSsid: Boolean = false
)

data class CellularStatus(
    val hasPermission: Boolean,
    val carrierName: String,
    val simOperatorName: String? = null,
    val countryIso: String = "--",
    val mcc: String = "--",
    val mnc: String = "--",
    val mccMnc: String,
    val networkType: String,
    val dataState: String = "--",
    val simState: String = "--",
    val isRoaming: Boolean,
    val signalDbm: Int?,
    val signalLevel: Int,
    val rsrpDbm: Int? = null,
    val rsrqDb: Int? = null,
    val snrDb: Double? = null,
    val cqi: Int? = null,
    val rssiDbm: Int? = null,
    val timingAdvance: Int? = null,
    val band: String? = null,
    val duplexMode: String? = null,
    val bandwidthMhz: String? = null,
    val arfcn: Int? = null,
    val arfcnLabel: String = "ARFCN",
    val freqDownlinkMhz: Double? = null,
    val freqUplinkMhz: Double? = null,
    val tac: Int? = null,
    val tacLabel: String = "TAC",
    val cellId: Long? = null,
    val pci: Int? = null,
    val pciLabel: String = "PCI",
    val enbOrGnb: Long? = null,
    val enbLabel: String = "eNB",
    val sectorId: Int? = null,
    val neighborCellCount: Int = 0,
    val servingTimeSec: Long? = null,
    val interfaceName: String? = null,
    val ipv4Address: String? = null,
    val ipv6Address: String? = null,
    val dnsServers: List<String> = emptyList(),
    val linkDownstreamKbps: Int? = null,
    val linkUpstreamKbps: Int? = null,
    val liveRxKbps: Double? = null,
    val liveTxKbps: Double? = null,
    val totalMobileRxBytes: Long = 0L,
    val totalMobileTxBytes: Long = 0L
)

data class DnsRecordItem(
    val resolverName: String,
    val name: String,
    val type: String,
    val ttl: Int,
    val value: String,
    val queryTimeMs: Long
)

data class SpeedTestResult(
    val idleLatencyMs: Double? = null,
    val downloadMbps: Double = 0.0,
    val uploadMbps: Double = 0.0,
    val loadedLatencyMs: Double? = null,
    val phase: String = "Idle",
    val progress: Float = 0f
)

data class SubnetCalculation(
    val input: String,
    val networkAddress: String,
    val broadcastAddress: String,
    val netmask: String,
    val wildcardMask: String,
    val firstUsable: String,
    val lastUsable: String,
    val totalAddresses: Long,
    val usableHosts: Long,
    val cidrPrefix: Int,
    val ipClass: String,
    val isPrivate: Boolean,
    val binaryNetwork: String
)

data class GeneratedSubnet(
    val index: Int,
    val cidr: String,
    val networkAddress: String,
    val broadcastAddress: String,
    val netmask: String,
    val firstUsable: String,
    val lastUsable: String,
    val usableHosts: Long
)

data class HttpRedirectHop(
    val step: Int,
    val url: String,
    val statusCode: Int,
    val statusMessage: String,
    val locationHeader: String? = null,
    val nextUrl: String? = null,
    val serverHeader: String? = null,
    val contentType: String? = null,
    val contentLength: Long? = null,
    val httpProtocol: String? = null,
    val tlsVersion: String? = null,
    val tlsCipher: String? = null,
    val resolvedIp: String? = null,
    val cacheControl: String? = null,
    val hsts: String? = null,
    val poweredBy: String? = null,
    val setCookieCount: Int = 0,
    val isHttpsUpgrade: Boolean = false,
    val isCrossDomain: Boolean = false,
    val allHeaders: List<Pair<String, String>> = emptyList(),
    val responseTimeMs: Long = 0L,
    val isRedirect: Boolean = false
)

data class HttpRedirectResult(
    val initialUrl: String,
    val finalUrl: String,
    val hops: List<HttpRedirectHop> = emptyList(),
    val totalTimeMs: Long = 0L,
    val reachedFinal: Boolean = false,
    val loopDetected: Boolean = false,
    val maxHopsReached: Boolean = false,
    val errorMsg: String? = null
)

enum class ProxyType(val title: String) {
    HTTP("HTTP"),
    SOCKS4("SOCKS4"),
    SOCKS5("SOCKS5")
}

data class ProxyTestResult(
    val proxyAddress: String,
    val proxyType: ProxyType,
    val testUrl: String,
    val reachable: Boolean = false,
    val working: Boolean = false,
    val tcpLatencyMs: Long? = null,
    val totalTimeMs: Long? = null,
    val httpStatusCode: Int? = null,
    val exitIp: String? = null,
    val exitLocation: String? = null,
    val exitIsp: String? = null,
    val anonymityHint: String? = null,
    val errorMsg: String? = null
)
