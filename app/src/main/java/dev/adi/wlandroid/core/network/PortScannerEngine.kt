package dev.adi.wlandroid.core.network

import dev.adi.wlandroid.core.model.PortPreset
import dev.adi.wlandroid.core.model.PortResult
import dev.adi.wlandroid.core.model.TlsCertInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.Collections
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

sealed class PortScanEvent {
    data class Progress(val scanned: Int, val total: Int) : PortScanEvent()
    data class OpenPort(val result: PortResult) : PortScanEvent()
    data class Completed(val resolvedIp: String, val results: List<PortResult>, val durationMs: Long) : PortScanEvent()
    data class Failed(val message: String) : PortScanEvent()
}

class PortScannerEngine {

    fun scanPorts(
        targetHost: String,
        preset: PortPreset,
        customPortsSpec: String = "",
        timeoutMs: Int = 350,
        concurrency: Int = 48,
        grabBanners: Boolean = true
    ): Flow<PortScanEvent> = channelFlow {
        val start = System.currentTimeMillis()
        val sanitizedHost = sanitizeTargetHost(targetHost)
        if (sanitizedHost.isEmpty()) {
            send(PortScanEvent.Failed("Please enter a valid IP or domain name."))
            return@channelFlow
        }

        val ports = resolvePortList(preset, customPortsSpec)
        if (ports.isEmpty()) {
            send(PortScanEvent.Completed(sanitizedHost, emptyList(), 0L))
            return@channelFlow
        }

        val resolvedIp = withContext(Dispatchers.IO) {
            runCatching { InetAddress.getByName(sanitizedHost).hostAddress }.getOrNull()
        }
        if (resolvedIp == null) {
            send(PortScanEvent.Failed("Could not resolve host: $sanitizedHost"))
            return@channelFlow
        }

        val total = ports.size
        val scanned = AtomicInteger(0)
        val nextIdx = AtomicInteger(0)
        val lastProgressEmit = AtomicLong(0L)
        val openList = Collections.synchronizedList(mutableListOf<PortResult>())
        val workerCount = concurrency.coerceIn(8, 128).coerceAtMost(total)

        // Fixed worker pool avoids allocating 65,535 coroutine objects at once on large scans.
        coroutineScope {
            (0 until workerCount).map {
                async(Dispatchers.IO) {
                    while (true) {
                        val idx = nextIdx.getAndIncrement()
                        if (idx >= total) break
                        val port = ports[idx]

                        val t0 = System.nanoTime()
                        val isOpen = runCatching {
                            Socket().use { s ->
                                s.connect(InetSocketAddress(resolvedIp, port), timeoutMs)
                                true
                            }
                        }.getOrDefault(false)

                        if (isOpen) {
                            val rtt = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                            val tlsInfo = if (grabBanners && port in tlsPorts) {
                                inspectTls(resolvedIp, port, (timeoutMs + 700).coerceAtMost(2000))
                            } else null
                            val banner = if (grabBanners) {
                                grabBanner(resolvedIp, sanitizedHost, port, (timeoutMs + 500).coerceAtMost(1500))
                            } else null

                            val result = PortResult(
                                port = port,
                                protocol = "TCP",
                                serviceName = serviceNameFor(port),
                                banner = banner,
                                rttMs = rtt,
                                tlsInfo = tlsInfo
                            )
                            openList.add(result)
                            send(PortScanEvent.OpenPort(result))
                        }

                        val done = scanned.incrementAndGet()
                        val now = System.currentTimeMillis()
                        val prev = lastProgressEmit.get()
                        if (done == total || (done % 25 == 0 && now - prev > 120L && lastProgressEmit.compareAndSet(prev, now))) {
                            send(PortScanEvent.Progress(done, total))
                        }
                    }
                }
            }.awaitAll()
        }

        val sorted = synchronized(openList) { openList.sortedBy { it.port } }
        send(PortScanEvent.Completed(resolvedIp, sorted, System.currentTimeMillis() - start))
    }.flowOn(Dispatchers.IO)

    private fun sanitizeTargetHost(raw: String): String {
        val trimmed = raw.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .substringBefore("?")
            .trim()
        // Allow only valid host characters (letters, digits, dots, colons, hyphens)
        if (trimmed.isEmpty() || trimmed.any { !(it.isLetterOrDigit() || it == '.' || it == '-' || it == ':') }) {
            return ""
        }
        return trimmed
    }

    private fun grabBanner(ip: String, hostHeader: String, port: Int, timeoutMs: Int): String? {
        return runCatching {
            Socket().use { socket ->
                socket.soTimeout = timeoutMs
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
                val out = socket.getOutputStream()
                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                when (port) {
                    80, 8080, 8000, 8008, 8888, 3000, 5000, 9000 -> {
                        out.write("HEAD / HTTP/1.0\r\nHost: $hostHeader\r\nConnection: close\r\n\r\n".toByteArray())
                        out.flush()
                        val lines = mutableListOf<String>()
                        repeat(6) {
                            val l = reader.readLine() ?: return@repeat
                            if (l.startsWith("Server:", true) || l.startsWith("HTTP/", true)) {
                                lines.add(l.trim())
                            }
                        }
                        lines.joinToString(" • ").takeIf { it.isNotBlank() }
                    }
                    6379 -> {
                        out.write("PING\r\n".toByteArray())
                        out.flush()
                        reader.readLine()?.trim()?.take(80)
                    }
                    else -> {
                        val firstLine = reader.readLine()?.trim()
                        if (!firstLine.isNullOrBlank()) firstLine.take(100) else null
                    }
                }
            }
        }.getOrNull()
    }

    fun inspectTls(ip: String, port: Int, timeoutMs: Int = 1200): TlsCertInfo? {
        return runCatching {
            val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) {}
                override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            })
            val sslContext = SSLContext.getInstance("TLS")
            sslContext.init(null, trustAll, null)
            val factory = sslContext.socketFactory
            val socket = factory.createSocket() as SSLSocket
            socket.use { s ->
                s.soTimeout = timeoutMs
                s.connect(InetSocketAddress(ip, port), timeoutMs)
                s.startHandshake()
                val session = s.session
                val cert = session.peerCertificates.firstOrNull() as? X509Certificate ?: return null
                val now = System.currentTimeMillis()
                val daysLeft = TimeUnit.MILLISECONDS.toDays(cert.notAfter.time - now)
                val sans = runCatching {
                    cert.subjectAlternativeNames?.mapNotNull { it.getOrNull(1)?.toString() } ?: emptyList()
                }.getOrDefault(emptyList())
                val sha256 = MessageDigest.getInstance("SHA-256")
                    .digest(cert.encoded)
                    .joinToString(":") { "%02X".format(it) }
                TlsCertInfo(
                    protocol = session.protocol ?: "TLS",
                    cipherSuite = session.cipherSuite ?: "",
                    subjectCn = extractCn(cert.subjectX500Principal.name),
                    issuerCn = extractCn(cert.issuerX500Principal.name),
                    daysRemaining = daysLeft,
                    sans = sans.take(8),
                    sha256Fingerprint = sha256
                )
            }
        }.getOrNull()
    }

    private fun extractCn(dn: String): String {
        return Regex("CN=([^,]+)").find(dn)?.groupValues?.get(1)?.trim() ?: dn.take(40)
    }

    companion object {
        private val tlsPorts = setOf(443, 465, 636, 990, 993, 995, 8443, 9443)

        private val top20 = listOf(
            21, 22, 23, 25, 53, 80, 110, 111, 135, 139,
            143, 443, 445, 993, 995, 1723, 3306, 3389, 5900, 8080
        )

        private val top100 = (top20 + listOf(
            7, 9, 13, 19, 20, 37, 42, 43, 49, 67, 68, 69, 79, 81, 88, 102, 109, 113, 119, 123,
            137, 138, 161, 162, 179, 199, 389, 427, 465, 500, 512, 513, 514, 515, 543, 544, 548,
            554, 587, 631, 636, 646, 873, 902, 990, 1025, 1026, 1080, 1194, 1433, 1434, 1521,
            1883, 1900, 2049, 2082, 2083, 2181, 2222, 2375, 2376, 3000, 3128, 3268, 3388, 4443,
            4444, 5000, 5001, 5060, 5222, 5353, 5432, 5672, 5800, 6379, 6443, 6667, 7001, 8000,
            8008, 8081, 8088, 8443, 8883, 8888, 9000, 9090, 9100, 9200, 9443, 10000, 27017, 62078
        )).distinct().sorted()

        fun resolvePortList(preset: PortPreset, customSpec: String): List<Int> {
            return when (preset) {
                PortPreset.TOP_20 -> top20
                PortPreset.TOP_100 -> top100
                PortPreset.TOP_1000 -> (top100 + (1..1024)).distinct().take(1000).sorted()
                PortPreset.WELL_KNOWN -> (1..1023).toList()
                PortPreset.FULL -> (1..65535).toList()
                PortPreset.CUSTOM -> parseCustomPorts(customSpec).ifEmpty { top20 }
            }
        }

        fun parseCustomPorts(spec: String): List<Int> {
            val ports = linkedSetOf<Int>()
            spec.split(",", " ", ";").forEach { token ->
                val clean = token.trim()
                if (clean.isEmpty()) return@forEach
                if (clean.contains("-")) {
                    val parts = clean.split("-", limit = 2)
                    val start = parts[0].trim().toIntOrNull()?.coerceIn(1, 65535) ?: return@forEach
                    val end = parts[1].trim().toIntOrNull()?.coerceIn(1, 65535) ?: return@forEach
                    if (end >= start) {
                        for (p in start..end) ports.add(p)
                    }
                } else {
                    clean.toIntOrNull()?.takeIf { it in 1..65535 }?.let { ports.add(it) }
                }
            }
            return ports.toList().sorted()
        }

        fun serviceNameFor(port: Int): String = when (port) {
            7 -> "Echo"
            9 -> "Discard"
            20, 21 -> "FTP"
            22 -> "SSH"
            23 -> "Telnet"
            25 -> "SMTP"
            43 -> "WHOIS"
            53 -> "DNS"
            67, 68 -> "DHCP"
            69 -> "TFTP"
            80 -> "HTTP"
            88 -> "Kerberos"
            110 -> "POP3"
            111 -> "RPCBind"
            123 -> "NTP"
            135 -> "MSRPC"
            137, 138, 139 -> "NetBIOS"
            143 -> "IMAP"
            161, 162 -> "SNMP"
            179 -> "BGP"
            389 -> "LDAP"
            443 -> "HTTPS"
            445 -> "SMB"
            465 -> "SMTPS"
            500 -> "ISAKMP / IKE"
            514 -> "Syslog"
            515 -> "LPD Printer"
            548 -> "AFP"
            554 -> "RTSP"
            587 -> "Submission"
            631 -> "IPP Printer"
            636 -> "LDAPS"
            873 -> "Rsync"
            990 -> "FTPS"
            993 -> "IMAPS"
            995 -> "POP3S"
            1080 -> "SOCKS"
            1194 -> "OpenVPN"
            1433 -> "MSSQL"
            1521 -> "Oracle DB"
            1883 -> "MQTT"
            2049 -> "NFS"
            2375, 2376 -> "Docker"
            3000 -> "Dev / Grafana"
            3128 -> "Squid Proxy"
            3306 -> "MySQL"
            3389 -> "RDP"
            5000, 5001 -> "Synology / HTTP"
            5060 -> "SIP"
            5353 -> "mDNS"
            5432 -> "PostgreSQL"
            5900 -> "VNC"
            6379 -> "Redis"
            6443 -> "Kubernetes API"
            8000, 8008, 8080, 8081, 8888 -> "HTTP-Alt"
            8443, 9443 -> "HTTPS-Alt"
            8883 -> "MQTTS"
            9000 -> "Sonar / Portainer"
            9090 -> "Prometheus"
            9100 -> "JetDirect"
            9200 -> "Elasticsearch"
            27017 -> "MongoDB"
            62078 -> "Apple lockdownd"
            else -> "TCP-$port"
        }
    }
}
