package dev.adi.wlandroid.core.network

import android.content.Context
import android.net.wifi.WifiManager
import dev.adi.wlandroid.core.model.ArpEntry
import dev.adi.wlandroid.core.model.DeviceType
import dev.adi.wlandroid.core.model.DiscoveredHost
import dev.adi.wlandroid.core.model.NetworkSummary
import dev.adi.wlandroid.core.oui.OuiLookupEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

sealed class LanScanEvent {
    data class Progress(val scanned: Int, val total: Int) : LanScanEvent()
    data class HostFound(val host: DiscoveredHost) : LanScanEvent()
    data class Completed(val hosts: List<DiscoveredHost>, val durationMs: Long) : LanScanEvent()
}

class LanScannerEngine(
    private val context: Context,
    private val ouiLookup: OuiLookupEngine
) {
    private val primaryProbePorts = intArrayOf(80, 443)
    private val extraProbePorts = intArrayOf(22, 445, 135, 53, 8080, 62078, 5000, 9100)

    private enum class TcpProbeOutcome { OPEN, REFUSED, TIMEOUT }

    fun scanSubnet(
        targetCidr: String,
        summary: NetworkSummary,
        previousKnownIps: Set<String> = emptySet(),
        concurrency: Int = 48,
        probeTimeoutMs: Int = 250
    ): Flow<LanScanEvent> = channelFlow {
        val startTime = System.currentTimeMillis()
        val targets = NetworkInfoProvider.expandTargetHosts(targetCidr, maxHosts = 1024)
        val total = targets.size
        val scannedCount = AtomicInteger(0)
        val nextIndex = AtomicInteger(0)
        val foundMap = ConcurrentHashMap<String, DiscoveredHost>()
        val sourceIp = summary.localIpv4.takeIf { it != "0.0.0.0" }
        val bindAddress = runCatching { sourceIp?.let { InetAddress.getByName(it) } }.getOrNull()

        val multicastHints = ConcurrentHashMap<String, String>()
        val multicastJob = launch(Dispatchers.IO) {
            discoverMulticastHints(multicastHints)
        }

        val workerCount = concurrency.coerceIn(8, 64).coerceAtMost(total.coerceAtLeast(1))
        coroutineScope {
            (0 until workerCount).map {
                async(Dispatchers.IO) {
                    while (true) {
                        val idx = nextIndex.getAndIncrement()
                        if (idx >= total) break
                        val ip = targets[idx]
                        val host = probeSingleHost(
                            ip = ip,
                            sourceIp = sourceIp,
                            bindAddress = bindAddress,
                            summary = summary,
                            previousKnownIps = previousKnownIps,
                            multicastHints = multicastHints,
                            probeTimeoutMs = probeTimeoutMs
                        )
                        if (host != null) {
                            foundMap[ip] = host
                            send(LanScanEvent.HostFound(host))
                        }
                        val done = scannedCount.incrementAndGet()
                        if (done % 4 == 0 || done == total) {
                            send(LanScanEvent.Progress(done, total))
                        }
                    }
                }
            }.awaitAll()
        }

        multicastJob.cancel()

        val arpMap = readBestEffortArpTable()
        val subnetPrefix = targetCidr.substringBeforeLast(".") + "."
        (multicastHints.keys + arpMap.keys).distinct().forEach { extraIp ->
            if (extraIp.startsWith(subnetPrefix) && !foundMap.containsKey(extraIp)) {
                val rtt = pingOnce(extraIp, sourceIp) ?: 5L
                val mac = arpMap[extraIp]
                val vendor = ouiLookup.lookupVendor(mac)
                foundMap[extraIp] = DiscoveredHost(
                    ip = extraIp,
                    hostname = multicastHints[extraIp],
                    mac = mac,
                    vendor = vendor,
                    rttMs = rtt,
                    deviceType = classifyDevice(
                        hostname = multicastHints[extraIp],
                        vendor = vendor,
                        openPorts = emptyList(),
                        isGateway = extraIp == summary.gatewayIp && extraIp != summary.localIpv4,
                        isLocal = extraIp == summary.localIpv4
                    ),
                    isGateway = extraIp == summary.gatewayIp && extraIp != summary.localIpv4,
                    isLocalDevice = extraIp == summary.localIpv4,
                    isNew = extraIp != summary.localIpv4 && previousKnownIps.isNotEmpty() && extraIp !in previousKnownIps,
                    discoverySource = if (multicastHints.containsKey(extraIp)) "mDNS/SSDP" else "ARP"
                )
            }
        }

        val enriched = foundMap.values.map { host ->
            val mac = host.mac ?: arpMap[host.ip]
            val vendor = host.vendor ?: ouiLookup.lookupVendor(mac)
            val mHint = multicastHints[host.ip]
            val mergedHostname = host.hostname ?: mHint
            val finalType = classifyDevice(
                hostname = mergedHostname,
                vendor = vendor,
                openPorts = host.openPorts,
                isGateway = host.isGateway,
                isLocal = host.isLocalDevice
            )
            host.copy(
                mac = mac,
                vendor = vendor,
                hostname = mergedHostname,
                deviceType = finalType
            )
        }.sortedBy { NetworkInfoProvider.ipToLong(it.ip) }

        send(LanScanEvent.Completed(enriched, System.currentTimeMillis() - startTime))
    }.flowOn(Dispatchers.IO)

    private fun probeSingleHost(
        ip: String,
        sourceIp: String?,
        bindAddress: InetAddress?,
        summary: NetworkSummary,
        previousKnownIps: Set<String>,
        multicastHints: Map<String, String>,
        probeTimeoutMs: Int
    ): DiscoveredHost? {
        val isLocal = ip == summary.localIpv4
        val isGw = ip == summary.gatewayIp && !isLocal
        val openPorts = mutableListOf<Int>()
        var minRtt: Long? = null
        var gotTcpRst = false
        var source = "TCP"

        if (isLocal) {
            minRtt = 0L
            source = "Local"
        } else {
            // 1. Fast TCP connect / RST detection on primary ports
            for (port in primaryProbePorts) {
                val t0 = System.nanoTime()
                when (tryTcpProbe(ip, port, probeTimeoutMs, bindAddress)) {
                    TcpProbeOutcome.OPEN -> {
                        val rtt = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                        openPorts.add(port)
                        if (minRtt == null || rtt < minRtt) minRtt = rtt
                    }
                    TcpProbeOutcome.REFUSED -> {
                        val rtt = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                        gotTcpRst = true
                        if (minRtt == null || rtt < minRtt) minRtt = rtt
                        source = "TCP-RST"
                    }
                    TcpProbeOutcome.TIMEOUT -> Unit
                }
            }

            // 2. If TCP didn't respond, run 3-packet ICMP ping bound to source IP (catches sleeping Wi-Fi phones!)
            if (openPorts.isEmpty() && !gotTcpRst) {
                val pingRtt = pingOnce(ip, sourceIp)
                if (pingRtt != null) {
                    minRtt = pingRtt
                    source = "ICMP"
                }
            }

            val isAlive = openPorts.isNotEmpty() || gotTcpRst || minRtt != null
            if (isAlive) {
                // Probe extra common service ports now that we know the host is awake
                val fastTimeout = probeTimeoutMs.coerceAtMost(140)
                for (port in extraProbePorts) {
                    if (tryTcpProbe(ip, port, fastTimeout, bindAddress) == TcpProbeOutcome.OPEN) {
                        openPorts.add(port)
                    }
                }
                if (openPorts.isNotEmpty() && source == "TCP-RST") {
                    source = "TCP"
                }
            } else {
                // 3. Fallback: NetBIOS UDP 137 or mDNS/SSDP hint
                val nbInfo = queryNetBiosInfo(ip)
                if (nbInfo != null) {
                    val nbMac = nbInfo.mac
                    val nbVendor = ouiLookup.lookupVendor(nbMac)
                    return DiscoveredHost(
                        ip = ip,
                        hostname = nbInfo.name ?: ip,
                        mac = nbMac,
                        vendor = nbVendor,
                        rttMs = 10L,
                        deviceType = classifyDevice(nbInfo.name, nbVendor, emptyList(), isGw, isLocal),
                        isGateway = isGw,
                        isNew = previousKnownIps.isNotEmpty() && ip !in previousKnownIps,
                        discoverySource = if (nbMac != null) "NetBIOS+MAC" else "NetBIOS"
                    )
                } else if (multicastHints.containsKey(ip)) {
                    minRtt = 8L
                    source = "mDNS/SSDP"
                } else if (!isGw) {
                    return null
                }
            }
        }

        val rdns = runCatching {
            val addr = InetAddress.getByName(ip)
            val canonical = addr.canonicalHostName
            if (canonical != ip) canonical else null
        }.getOrNull()

        val netBiosInfo = if (!isLocal) queryNetBiosInfo(ip) else null

        val hostname = when {
            isLocal -> android.os.Build.MODEL
            !netBiosInfo?.name.isNullOrBlank() -> netBiosInfo?.name
            !rdns.isNullOrBlank() -> rdns
            else -> multicastHints[ip]
        }
        val nbMac = netBiosInfo?.mac
        val nbVendor = ouiLookup.lookupVendor(nbMac)

        val type = classifyDevice(hostname, nbVendor, openPorts, isGw, isLocal)
        return DiscoveredHost(
            ip = ip,
            hostname = hostname,
            mac = nbMac,
            vendor = nbVendor,
            rttMs = minRtt,
            openPorts = openPorts,
            deviceType = type,
            isGateway = isGw,
            isLocalDevice = isLocal,
            isNew = !isLocal && previousKnownIps.isNotEmpty() && ip !in previousKnownIps,
            discoverySource = source
        )
    }

    private fun tryTcpProbe(
        ip: String,
        port: Int,
        timeoutMs: Int,
        bindAddress: InetAddress?
    ): TcpProbeOutcome {
        return try {
            Socket().use { socket ->
                if (bindAddress != null) {
                    runCatching { socket.bind(InetSocketAddress(bindAddress, 0)) }
                }
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
                TcpProbeOutcome.OPEN
            }
        } catch (ce: ConnectException) {
            if (ce.message?.contains("refused", ignoreCase = true) == true) {
                TcpProbeOutcome.REFUSED
            } else {
                TcpProbeOutcome.TIMEOUT
            }
        } catch (_: Exception) {
            TcpProbeOutcome.TIMEOUT
        }
    }

    /**
     * Note: Android non-root apps cannot use `-I <ifaceName>` (SO_BINDTODEVICE fails with EPERM),
     * but binding to `-I <sourceIpv4>` works unprivileged and routes out the selected interface.
     * Only fall back without `-I` if ping itself failed to execute (exitCode >= 2), never on normal timeout (exitCode == 1).
     */
    private fun pingOnce(ip: String, sourceIp: String?): Long? {
        fun execPing(withSourceIp: Boolean): Pair<Int, Long?> {
            return runCatching {
                val cmd = buildList {
                    add("/system/bin/ping")
                    if (withSourceIp && !sourceIp.isNullOrBlank()) {
                        add("-I")
                        add(sourceIp)
                    }
                    addAll(listOf("-c", "2", "-W", "1", "-i", "0.4", ip))
                }
                val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
                try {
                    val output = proc.inputStream.bufferedReader().use { it.readText() }
                    val exit = proc.waitFor()
                    val rtts = Regex("time=([0-9.]+)\\s*ms")
                        .findAll(output)
                        .mapNotNull { it.groupValues[1].toDoubleOrNull() }
                        .toList()
                    val minRtt = if (rtts.isNotEmpty()) rtts.min().toLong().coerceAtLeast(1L) else null
                    exit to minRtt
                } finally {
                    runCatching { proc.destroy() }
                }
            }.getOrElse { 2 to null }
        }

        val (exitCode, rtt) = execPing(withSourceIp = true)
        if (rtt != null) return rtt
        if (exitCode >= 2 && !sourceIp.isNullOrBlank()) {
            return execPing(withSourceIp = false).second
        }
        return null
    }

    data class NetBiosInfo(val name: String?, val mac: String?)

    private fun queryNetBiosInfo(ip: String): NetBiosInfo? {
        return runCatching {
            val request = byteArrayOf(
                0x13, 0x37, 0x00, 0x00, 0x00, 0x01, 0x00, 0x00,
                0x00, 0x00, 0x00, 0x00, 0x20, 0x43, 0x4B, 0x41,
                0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
                0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
                0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
                0x41, 0x41, 0x41, 0x41, 0x41, 0x00, 0x00, 0x21,
                0x00, 0x01
            )
            DatagramSocket().use { socket ->
                socket.soTimeout = 180
                val address = InetAddress.getByName(ip)
                socket.send(DatagramPacket(request, request.size, address, 137))
                val buf = ByteArray(512)
                val resp = DatagramPacket(buf, buf.size)
                socket.receive(resp)
                parseNetBiosNbstat(buf, resp.length)
            }
        }.getOrNull()
    }

    companion object {
        private val ipv4Regex = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

        fun isValidNeighborIp(raw: String): Boolean {
            if (raw.isBlank()) return false
            if (ipv4Regex.matches(raw)) return true
            return raw.contains(":") && raw.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '%' || it.isLetterOrDigit() }
        }

        fun parseNetBiosNbstat(buf: ByteArray, length: Int): NetBiosInfo? {
            if (length < 25 || length > buf.size) return null
            var pos = 12
            var safety = 0
            while (pos < length && safety++ < 64) {
                val len = buf[pos].toInt() and 0xFF
                if ((len and 0xC0) == 0xC0) {
                    pos += 2
                    break
                } else if (len == 0) {
                    pos += 1
                    break
                } else {
                    pos += 1 + len
                }
            }
            val rrDataStart = pos + 10 // Type(2) + Class(2) + TTL(4) + RDLen(2)
            if (rrDataStart >= length) return null
            val numNames = buf[rrDataStart].toInt() and 0xFF
            val nameStart = rrDataStart + 1
            var name: String? = null
            if (numNames > 0 && nameStart + 15 <= length) {
                val rawName = String(buf, nameStart, 15, Charsets.US_ASCII).trim()
                if (rawName.isNotBlank() && rawName.all { ch -> ch.code in 32..126 }) {
                    name = rawName
                }
            }
            val unitIdOffset = nameStart + (numNames * 18)
            var mac: String? = null
            if (unitIdOffset + 6 <= length) {
                val bytes = (0 until 6).map { buf[unitIdOffset + it].toInt() and 0xFF }
                val formatted = bytes.joinToString(":") { "%02X".format(it) }
                if (formatted != "00:00:00:00:00:00") {
                    mac = formatted
                }
            }
            return if (name != null || mac != null) NetBiosInfo(name, mac) else null
        }
    }

    private suspend fun discoverMulticastHints(hints: ConcurrentHashMap<String, String>) = withContext(Dispatchers.IO) {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = runCatching { wm.createMulticastLock("wlandroid_disc").apply { acquire() } }.getOrNull()
        try {
            coroutineScope {
                launch {
                    runCatching {
                        val payload = (
                            "M-SEARCH * HTTP/1.1\r\n" +
                                "HOST: 239.255.255.250:1900\r\n" +
                                "MAN: \"ssdp:discover\"\r\n" +
                                "MX: 1\r\n" +
                                "ST: ssdp:all\r\n\r\n"
                            ).toByteArray()
                        DatagramSocket().use { socket ->
                            socket.soTimeout = 900
                            socket.send(DatagramPacket(payload, payload.size, InetAddress.getByName("239.255.255.250"), 1900))
                            val buf = ByteArray(1024)
                            val endAt = System.currentTimeMillis() + 1500
                            while (System.currentTimeMillis() < endAt) {
                                val pkt = DatagramPacket(buf, buf.size)
                                val ok = runCatching { socket.receive(pkt); true }.getOrDefault(false)
                                if (!ok) break
                                val senderIp = pkt.address.hostAddress ?: continue
                                val msg = String(pkt.data, 0, pkt.length)
                                val server = msg.lineSequence()
                                    .firstOrNull { it.startsWith("SERVER:", ignoreCase = true) }
                                    ?.substringAfter(":")?.trim()
                                if (!server.isNullOrBlank()) {
                                    hints.putIfAbsent(senderIp, server.substringBefore(" UPnP").take(36))
                                } else {
                                    hints.putIfAbsent(senderIp, "UPnP Device")
                                }
                            }
                        }
                    }
                }
                launch {
                    runCatching {
                        val query = buildMdnsPtrQuery("_services._dns-sd._udp.local")
                        DatagramSocket().use { socket ->
                            socket.soTimeout = 900
                            socket.send(DatagramPacket(query, query.size, InetAddress.getByName("224.0.0.251"), 5353))
                            val buf = ByteArray(1024)
                            val endAt = System.currentTimeMillis() + 1500
                            while (System.currentTimeMillis() < endAt) {
                                val pkt = DatagramPacket(buf, buf.size)
                                val ok = runCatching { socket.receive(pkt); true }.getOrDefault(false)
                                if (!ok) break
                                val senderIp = pkt.address.hostAddress ?: continue
                                hints.putIfAbsent(senderIp, "mDNS Device")
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { lock?.release() }
        }
    }

    private fun buildMdnsPtrQuery(name: String): ByteArray {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        dos.writeShort(0)
        dos.writeShort(0)
        dos.writeShort(1)
        dos.writeShort(0)
        dos.writeShort(0)
        dos.writeShort(0)
        name.split('.').forEach { part ->
            val b = part.toByteArray(Charsets.UTF_8)
            dos.writeByte(b.size)
            dos.write(b)
        }
        dos.writeByte(0)
        dos.writeShort(12)
        dos.writeShort(1)
        dos.flush()
        return baos.toByteArray()
    }

    private fun readBestEffortArpTable(): Map<String, String> {
        val map = mutableMapOf<String, String>()
        readArpTableEntries().forEach { entry ->
            if (!entry.isIpv6 && entry.mac.matches(Regex("[0-9A-F:]{17}"))) {
                map.putIfAbsent(entry.ip, entry.mac)
            }
        }
        return map
    }

    data class ArpReadResult(
        val entries: List<ArpEntry>,
        val kernelRestricted: Boolean = false
    )

    @Suppress("DEPRECATION")
    private fun getConnectedGatewayBssid(summary: NetworkSummary): String? {
        if (summary.transportLabel != "Wi-Fi") return summary.bssid
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val bssid = runCatching { wm?.connectionInfo?.bssid }.getOrNull() ?: summary.bssid
        return bssid?.uppercase()?.takeIf {
            it.matches(Regex("[0-9A-F:]{17}")) && it != "02:00:00:00:00:00" && it != "00:00:00:00:00:00"
        }
    }

    fun readArpTableEntries(): List<ArpEntry> = readArpTableWithDiagnostics(null).entries

    fun readArpTableWithDiagnostics(summary: NetworkSummary?): ArpReadResult {
        val byKey = linkedMapOf<String, ArpEntry>()
        var kernelBlocked = false
        var kernelReadable = false

        // 1. /system/bin/ip neigh (gives IPv4 & IPv6 neighbors plus state labels on permissive kernels)
        listOf(
            listOf("/system/bin/ip", "neigh", "show"),
            listOf("ip", "neigh", "show")
        ).forEach { cmd ->
            if (kernelReadable && byKey.isNotEmpty()) return@forEach
            runCatching {
                val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
                try {
                    val lines = proc.inputStream.bufferedReader().use { it.readLines() }
                    val exit = proc.waitFor()
                    val combined = lines.joinToString(" ")
                    if (combined.contains("Permission denied", ignoreCase = true) ||
                        combined.contains("Cannot bind", ignoreCase = true) ||
                        exit != 0
                    ) {
                        kernelBlocked = true
                    } else {
                        kernelReadable = true
                    }
                    lines.forEach { line ->
                        val trimmed = line.trim()
                        val ip = trimmed.substringBefore(' ').trim()
                        if (!isValidNeighborIp(ip)) return@forEach
                        val iface = Regex("\\bdev\\s+(\\S+)").find(trimmed)?.groupValues?.get(1) ?: "--"
                        val macMatch = Regex("\\blladdr\\s+([0-9a-fA-F:]{17})").find(trimmed)
                        val mac = macMatch?.groupValues?.get(1)?.uppercase() ?: "Incomplete"
                        val knownStates = listOf("REACHABLE", "STALE", "DELAY", "PROBE", "PERMANENT", "FAILED", "INCOMPLETE", "NOARP")
                        val state = knownStates.firstOrNull { trimmed.contains(it, ignoreCase = true) } ?: "NEIGH"
                        if (mac == "00:00:00:00:00:00") return@forEach
                        val vendor = if (mac != "Incomplete") ouiLookup.lookupVendor(mac) else null
                        byKey["$ip|$iface"] = ArpEntry(
                            ip = ip,
                            mac = mac,
                            vendor = vendor,
                            interfaceName = iface,
                            stateLabel = state,
                            isIpv6 = ip.contains(":"),
                            source = "ip neigh"
                        )
                    }
                } finally {
                    runCatching { proc.destroy() }
                }
            }
        }

        // 2. /proc/net/arp (supplement IPv4 entries & fallback when ip neigh is absent)
        runCatching {
            val arpFile = File("/proc/net/arp")
            if (arpFile.exists() && arpFile.canRead()) {
                kernelReadable = true
                arpFile.readLines().drop(1).forEach { line ->
                    val cols = line.trim().split(Regex("\\s+"))
                    if (cols.size >= 6 && isValidNeighborIp(cols[0])) {
                        val ip = cols[0]
                        val flags = cols[2]
                        val mac = cols[3].uppercase()
                        val iface = cols[5]
                        if (mac == "00:00:00:00:00:00") return@forEach
                        val key = "$ip|$iface"
                        if (!byKey.containsKey(key)) {
                            val stateLabel = when (flags.lowercase()) {
                                "0x2" -> "COMPLETE"
                                "0x6" -> "PERMANENT"
                                "0x0" -> "INCOMPLETE"
                                else -> flags
                            }
                            byKey[key] = ArpEntry(
                                ip = ip,
                                mac = mac,
                                vendor = ouiLookup.lookupVendor(mac),
                                interfaceName = iface,
                                stateLabel = stateLabel,
                                isIpv6 = false,
                                source = "/proc/net/arp"
                            )
                        }
                    }
                }
            } else {
                kernelBlocked = true
            }
        }.onFailure { kernelBlocked = true }

        // 3. Wi-Fi Gateway BSSID (always works when Location / Wi-Fi permission is granted on Android 11+)
        if (summary != null && !summary.gatewayIp.isNullOrBlank()) {
            val gwIp = summary.gatewayIp
            val hasGwMac = byKey.values.any { it.ip == gwIp && it.mac.contains(":") }
            if (!hasGwMac) {
                val bssid = getConnectedGatewayBssid(summary)
                if (!bssid.isNullOrBlank()) {
                    byKey["$gwIp|${summary.interfaceName}"] = ArpEntry(
                        ip = gwIp,
                        mac = bssid,
                        vendor = ouiLookup.lookupVendor(bssid),
                        interfaceName = summary.interfaceName,
                        stateLabel = "GATEWAY",
                        isIpv6 = false,
                        source = "Wi-Fi BSSID"
                    )
                }
            }
        }

        val sorted = byKey.values.sortedWith(
            compareBy<ArpEntry> { it.isIpv6 }.thenBy {
                if (it.isIpv6) Long.MAX_VALUE else NetworkInfoProvider.ipToLong(it.ip)
            }.thenBy { it.ip }
        )
        return ArpReadResult(
            entries = sorted,
            kernelRestricted = kernelBlocked && !kernelReadable
        )
    }

    /**
     * Active LAN neighbor probe for Android 11+ where /proc/net/arp and `ip neigh` are restricted:
     * sweeps the local subnet via fast TCP + NetBIOS NBSTAT (UDP 137 returns hardware MACs directly!)
     * + mDNS/SSDP, and merges kernel ARP / Wi-Fi BSSID / reachable neighbors.
     */
    suspend fun probeSubnetNeighborsForArp(summary: NetworkSummary): ArpReadResult = withContext(Dispatchers.IO) {
        val cidr = summary.subnetCidr
        val targets = NetworkInfoProvider.expandTargetHosts(cidr, maxHosts = 254)
        val sourceIp = summary.localIpv4.takeIf { it != "0.0.0.0" }
        val bindAddress = runCatching { sourceIp?.let { InetAddress.getByName(it) } }.getOrNull()
        val discovered = ConcurrentHashMap<String, ArpEntry>()

        val multicastHints = ConcurrentHashMap<String, String>()
        val multicastJob = launch { discoverMulticastHints(multicastHints) }

        val idxCounter = AtomicInteger(0)
        val workers = 40.coerceAtMost(targets.size.coerceAtLeast(1))
        coroutineScope {
            (0 until workers).map {
                async {
                    while (true) {
                        val idx = idxCounter.getAndIncrement()
                        if (idx >= targets.size) break
                        val ip = targets[idx]
                        if (ip == summary.localIpv4) continue
                        val nbInfo = queryNetBiosInfo(ip)
                        val tcpAlive = listOf(80, 443, 445, 22).any { port ->
                            tryTcpProbe(ip, port, 120, bindAddress) != TcpProbeOutcome.TIMEOUT
                        }
                        if (nbInfo != null || tcpAlive || ip == summary.gatewayIp) {
                            val mac = nbInfo?.mac ?: "MAC Masked (OS)"
                            val vendor = nbInfo?.mac?.let { ouiLookup.lookupVendor(it) } ?: nbInfo?.name
                            val src = if (nbInfo?.mac != null) "NetBIOS MAC" else "Subnet Probe"
                            discovered[ip] = ArpEntry(
                                ip = ip,
                                mac = mac,
                                vendor = vendor,
                                interfaceName = summary.interfaceName,
                                stateLabel = if (nbInfo?.mac != null || tcpAlive) "REACHABLE" else "GATEWAY",
                                isIpv6 = false,
                                source = src
                            )
                        }
                    }
                }
            }.awaitAll()
        }
        multicastJob.cancel()

        // Wait briefly for multicast responders to enter discovered list too
        multicastHints.forEach { (ip, hint) ->
            discovered.putIfAbsent(
                ip,
                ArpEntry(
                    ip = ip,
                    mac = "MAC Masked (OS)",
                    vendor = hint,
                    interfaceName = summary.interfaceName,
                    stateLabel = "REACHABLE",
                    isIpv6 = ip.contains(":"),
                    source = "mDNS/SSDP"
                )
            )
        }

        val kernel = readArpTableWithDiagnostics(summary)
        val merged = linkedMapOf<String, ArpEntry>()
        kernel.entries.forEach { entry ->
            merged["${entry.ip}|${entry.interfaceName}"] = entry
        }
        discovered.values.forEach { active ->
            val existing = merged.entries.firstOrNull { it.value.ip == active.ip }
            if (existing == null) {
                merged["${active.ip}|${active.interfaceName}"] = active
            } else if (!existing.value.mac.contains(":") && active.mac.contains(":")) {
                merged[existing.key] = active
            }
        }

        val sorted = merged.values.sortedWith(
            compareBy<ArpEntry> { it.isIpv6 }.thenBy {
                if (it.isIpv6) Long.MAX_VALUE else NetworkInfoProvider.ipToLong(it.ip)
            }.thenBy { it.ip }
        )
        ArpReadResult(entries = sorted, kernelRestricted = kernel.kernelRestricted)
    }

    private fun classifyDevice(
        hostname: String?,
        vendor: String?,
        openPorts: List<Int>,
        isGateway: Boolean,
        isLocal: Boolean = false
    ): DeviceType {
        if (isGateway) return DeviceType.ROUTER
        val h = (hostname ?: "").lowercase()
        val v = (vendor ?: "").lowercase()
        return when {
            isLocal -> DeviceType.PHONE
            5000 in openPorts || "synology" in h || "synology" in v || "qnap" in h || "qnap" in v || "nas" in h -> DeviceType.NAS
            9100 in openPorts || "printer" in h || "epson" in h || "canon" in h || "brother" in v -> DeviceType.PRINTER
            62078 in openPorts || "iphone" in h || "ipad" in h || "android" in h || "pixel" in h || "galaxy" in h -> DeviceType.PHONE
            "tv" in h || "roku" in h || "chromecast" in h || "bravia" in h || "lgwebos" in h || "sonos" in v -> DeviceType.TV
            "esp" in v || "tuya" in v || "hue" in v || "nest" in v || "amazon" in v -> DeviceType.IOT
            445 in openPorts || 135 in openPorts || 22 in openPorts || "desktop" in h || "macbook" in h || "workstation" in h || "pc" in h -> DeviceType.PC
            else -> DeviceType.UNKNOWN
        }
    }
}
