package dev.adi.wlandroid.core.network

import dev.adi.wlandroid.core.model.PingSample
import dev.adi.wlandroid.core.model.SpeedTestResult
import dev.adi.wlandroid.core.model.TracerouteHop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.sqrt

sealed class TracerouteEvent {
    data class Resolved(val targetHost: String, val resolvedIp: String, val isIpv6: Boolean) : TracerouteEvent()
    data class WaveCompleted(val hops: List<TracerouteHop>, val completed: Boolean) : TracerouteEvent()
    data class Error(val message: String) : TracerouteEvent()
}

class DiagnosticsEngine {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    fun pingIcmp(host: String, count: Int = 30, packetSize: Int = 56): Flow<PingSample> = flow {
        val cleanHost = sanitizeTargetHost(host)
        if (cleanHost.isEmpty() || cleanHost.startsWith("-") || cleanHost.any { !(it.isLetterOrDigit() || it == '.' || it == '-' || it == ':') }) {
            emit(PingSample(sequence = 1, rttMs = null, error = "Invalid host or IP"))
            return@flow
        }
        val proc = ProcessBuilder(
            "/system/bin/ping",
            "-c", count.coerceIn(1, 200).toString(),
            "-s", packetSize.coerceIn(8, 1400).toString(),
            "-W", "2",
            cleanHost
        ).redirectErrorStream(true).start()

        var seqCounter = 0
        try {
            BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val rttMatch = Regex("time=([0-9.]+)\\s*ms").find(line)
                    val ttlMatch = Regex("ttl=(\\d+)", RegexOption.IGNORE_CASE).find(line)
                    val seqMatch = Regex("icmp_seq=(\\d+)").find(line)
                    if (rttMatch != null) {
                        seqCounter = seqMatch?.groupValues?.get(1)?.toIntOrNull() ?: (seqCounter + 1)
                        emit(
                            PingSample(
                                sequence = seqCounter,
                                rttMs = rttMatch.groupValues[1].toDoubleOrNull(),
                                ttl = ttlMatch?.groupValues?.get(1)?.toIntOrNull()
                            )
                        )
                    } else if (line.contains("Request timeout", true) ||
                        line.contains("100% packet loss", true) ||
                        line.contains("unreachable", true)
                    ) {
                        seqCounter += 1
                        emit(PingSample(sequence = seqCounter, rttMs = null, error = line.trim()))
                    } else if (line.contains("unknown host", true) || line.contains("bad address", true)) {
                        emit(PingSample(sequence = 1, rttMs = null, error = line.trim()))
                        break
                    }
                }
            }
        } finally {
            runCatching { proc.destroy() }
        }
    }.flowOn(Dispatchers.IO)

    fun pingTcp(host: String, port: Int = 443, count: Int = 30): Flow<PingSample> = flow {
        val cleanHost = sanitizeTargetHost(host)
        if (cleanHost.isEmpty() || cleanHost.any { !(it.isLetterOrDigit() || it == '.' || it == '-' || it == ':') }) {
            emit(PingSample(sequence = 1, rttMs = null, error = "Invalid host or IP"))
            return@flow
        }
        val ip = runCatching { InetAddress.getByName(cleanHost).hostAddress ?: cleanHost }
            .getOrElse {
                emit(PingSample(sequence = 1, rttMs = null, error = "DNS lookup failed: ${it.message}"))
                return@flow
            }
        for (seq in 1..count.coerceIn(1, 200)) {
            val t0 = System.nanoTime()
            val error = runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(ip, port), 2000)
                }
                null
            }.getOrElse { it.message ?: "Timeout" }
            val rtt = if (error == null) (System.nanoTime() - t0) / 1_000_000.0 else null
            emit(PingSample(sequence = seq, rttMs = rtt, error = error))
            if (seq < count) delay(600L)
        }
    }.flowOn(Dispatchers.IO)

    fun runSpeedTest(): Flow<SpeedTestResult> = channelFlow {
        send(SpeedTestResult(phase = "Warming up & measuring idle latency...", progress = 0.05f))

        // 1. Pre-warm connection & measure clean warm idle latency (exclude first cold TLS handshake)
        val idleSamples = mutableListOf<Double>()
        repeat(5) { idx ->
            if (!isActive) return@channelFlow
            val t0 = System.nanoTime()
            val ok = runCatching {
                val req = Request.Builder()
                    .url("https://speed.cloudflare.com/__down?bytes=0")
                    .header("Cache-Control", "no-store")
                    .build()
                httpClient.newCall(req).execute().use { it.isSuccessful }
            }.getOrDefault(false)
            if (ok && idx > 0) {
                idleSamples.add((System.nanoTime() - t0) / 1_000_000.0)
            }
        }
        val idleLatency = idleSamples.takeIf { it.isNotEmpty() }?.average()
        if (idleLatency == null) {
            send(
                SpeedTestResult(
                    phase = "Unable to reach speed test server (check internet connection)",
                    progress = 0f
                )
            )
            return@channelFlow
        }

        // 2. Multi-stream time-boxed Download test (3 parallel TCP streams for 6.5s, skipping initial 800ms TCP ramp-up)
        send(SpeedTestResult(idleLatencyMs = idleLatency, phase = "Testing download (multi-stream)...", progress = 0.15f))
        val dlTotalBytes = AtomicLong(0L)
        val dlSteadyBytes = AtomicLong(0L)
        val dlSteadyStartNs = AtomicLong(0L)
        val dlStop = AtomicBoolean(false)
        var downloadMbps = 0.0
        val dlDurationMs = 6500L
        val dlWarmupMs = 800L
        val dlWallStartNs = System.nanoTime()

        coroutineScope {
            val monitor = launch {
                while (!dlStop.get() && isActive) {
                    delay(350L)
                    val elapsedMs = (System.nanoTime() - dlWallStartNs) / 1_000_000L
                    val steadyStart = dlSteadyStartNs.get()
                    val mbps = if (steadyStart > 0L) {
                        val steadySecs = ((System.nanoTime() - steadyStart) / 1_000_000_000.0).coerceAtLeast(0.1)
                        (dlSteadyBytes.get() * 8.0) / (steadySecs * 1_000_000.0)
                    } else {
                        val allSecs = (elapsedMs / 1000.0).coerceAtLeast(0.1)
                        (dlTotalBytes.get() * 8.0) / (allSecs * 1_000_000.0)
                    }
                    downloadMbps = mbps
                    val frac = (elapsedMs.toFloat() / dlDurationMs.toFloat()).coerceIn(0f, 1f)
                    send(
                        SpeedTestResult(
                            idleLatencyMs = idleLatency,
                            downloadMbps = downloadMbps,
                            phase = "Testing download (${dlTotalBytes.get() / (1024 * 1024)} MB)...",
                            progress = 0.15f + 0.38f * frac
                        )
                    )
                    if (elapsedMs >= dlDurationMs) {
                        dlStop.set(true)
                        break
                    }
                }
            }

            val workers = (0 until 3).map {
                async(Dispatchers.IO) {
                    val buf = ByteArray(64 * 1024)
                    while (!dlStop.get() && isActive) {
                        val req = Request.Builder()
                            .url("https://speed.cloudflare.com/__down?bytes=25000000")
                            .header("Cache-Control", "no-store")
                            .build()
                        val ok = runCatching {
                            httpClient.newCall(req).execute().use { resp ->
                                if (!resp.isSuccessful) return@use false
                                val stream = resp.body?.byteStream() ?: return@use false
                                while (!dlStop.get() && isActive) {
                                    val n = stream.read(buf)
                                    if (n <= 0) break
                                    val nowNs = System.nanoTime()
                                    dlTotalBytes.addAndGet(n.toLong())
                                    if ((nowNs - dlWallStartNs) / 1_000_000L >= dlWarmupMs) {
                                        dlSteadyStartNs.compareAndSet(0L, nowNs)
                                        dlSteadyBytes.addAndGet(n.toLong())
                                    }
                                }
                                true
                            }
                        }.getOrDefault(false)
                        if (!ok) break
                    }
                }
            }
            workers.awaitAll()
            dlStop.set(true)
            monitor.cancel()
        }

        val finalDlStart = dlSteadyStartNs.get()
        if (finalDlStart > 0L) {
            val secs = ((System.nanoTime() - finalDlStart) / 1_000_000_000.0).coerceAtLeast(0.1)
            downloadMbps = (dlSteadyBytes.get() * 8.0) / (secs * 1_000_000.0)
        } else if (dlTotalBytes.get() > 0L) {
            val secs = ((System.nanoTime() - dlWallStartNs) / 1_000_000_000.0).coerceAtLeast(0.1)
            downloadMbps = (dlTotalBytes.get() * 8.0) / (secs * 1_000_000.0)
        }

        // 3. Multi-stream streaming Upload test (2 concurrent streams for 6.0s measuring actual flushed socket bytes!)
        send(
            SpeedTestResult(
                idleLatencyMs = idleLatency,
                downloadMbps = downloadMbps,
                phase = "Testing upload (multi-stream)...",
                progress = 0.56f
            )
        )

        val ulTotalBytes = AtomicLong(0L)
        val ulSteadyBytes = AtomicLong(0L)
        val ulSteadyStartNs = AtomicLong(0L)
        val ulStop = AtomicBoolean(false)
        var uploadMbps = 0.0
        val ulDurationMs = 6000L
        val ulWarmupMs = 700L
        val ulWallStartNs = System.nanoTime()
        val loadedSamples = mutableListOf<Double>()

        coroutineScope {
            val monitor = launch {
                var pingTick = 0
                while (!ulStop.get() && isActive) {
                    delay(350L)
                    val elapsedMs = (System.nanoTime() - ulWallStartNs) / 1_000_000L
                    val steadyStart = ulSteadyStartNs.get()
                    val mbps = if (steadyStart > 0L) {
                        val steadySecs = ((System.nanoTime() - steadyStart) / 1_000_000_000.0).coerceAtLeast(0.1)
                        (ulSteadyBytes.get() * 8.0) / (steadySecs * 1_000_000.0)
                    } else {
                        val allSecs = (elapsedMs / 1000.0).coerceAtLeast(0.1)
                        (ulTotalBytes.get() * 8.0) / (allSecs * 1_000_000.0)
                    }
                    uploadMbps = mbps
                    val frac = (elapsedMs.toFloat() / ulDurationMs.toFloat()).coerceIn(0f, 1f)
                    send(
                        SpeedTestResult(
                            idleLatencyMs = idleLatency,
                            downloadMbps = downloadMbps,
                            uploadMbps = uploadMbps,
                            phase = "Testing upload (${String.format("%.1f", ulTotalBytes.get() / (1024.0 * 1024.0))} MB)...",
                            progress = 0.56f + 0.36f * frac
                        )
                    )
                    if (++pingTick % 5 == 0) {
                        launch(Dispatchers.IO) {
                            val t0 = System.nanoTime()
                            val ok = runCatching {
                                val r = Request.Builder().url("https://speed.cloudflare.com/__down?bytes=0").build()
                                httpClient.newCall(r).execute().use { it.isSuccessful }
                            }.getOrDefault(false)
                            if (ok) {
                                synchronized(loadedSamples) {
                                    loadedSamples.add((System.nanoTime() - t0) / 1_000_000.0)
                                }
                            }
                        }
                    }
                    if (elapsedMs >= ulDurationMs) {
                        ulStop.set(true)
                        break
                    }
                }
            }

            val uploadWorkers = (0 until 2).map {
                async(Dispatchers.IO) {
                    val chunkSize = 32 * 1024
                    val chunk = ByteArray(chunkSize) { idx -> ((idx * 31 + 7) and 0xFF).toByte() }
                    val chunkPerPost = 2 * 1024 * 1024L // 2 MB HTTP POST chunks streamed continuously until time cap
                    while (!ulStop.get() && isActive) {
                        val body = object : RequestBody() {
                            override fun contentType() = "application/octet-stream".toMediaType()
                            override fun contentLength(): Long = -1L // chunked streaming so writeTo measures live socket wire flush
                            override fun writeTo(sink: BufferedSink) {
                                var sentInReq = 0L
                                while (!ulStop.get() && sentInReq < chunkPerPost) {
                                    sink.write(chunk)
                                    sink.flush()
                                    sentInReq += chunkSize
                                    val nowNs = System.nanoTime()
                                    ulTotalBytes.addAndGet(chunkSize.toLong())
                                    if ((nowNs - ulWallStartNs) / 1_000_000L >= ulWarmupMs) {
                                        ulSteadyStartNs.compareAndSet(0L, nowNs)
                                        ulSteadyBytes.addAndGet(chunkSize.toLong())
                                    }
                                }
                            }
                        }
                        val req = Request.Builder()
                            .url("https://speed.cloudflare.com/__up")
                            .post(body)
                            .build()
                        val ok = runCatching {
                            httpClient.newCall(req).execute().use { it.isSuccessful }
                        }.getOrDefault(false)
                        if (!ok) break
                    }
                }
            }
            uploadWorkers.awaitAll()
            ulStop.set(true)
            monitor.cancel()
        }

        val finalUlStart = ulSteadyStartNs.get()
        if (finalUlStart > 0L) {
            val secs = ((System.nanoTime() - finalUlStart) / 1_000_000_000.0).coerceAtLeast(0.1)
            uploadMbps = (ulSteadyBytes.get() * 8.0) / (secs * 1_000_000.0)
        } else if (ulTotalBytes.get() > 0L) {
            val secs = ((System.nanoTime() - ulWallStartNs) / 1_000_000_000.0).coerceAtLeast(0.1)
            uploadMbps = (ulTotalBytes.get() * 8.0) / (secs * 1_000_000.0)
        }

        val loadedLatency = synchronized(loadedSamples) {
            loadedSamples.takeIf { it.isNotEmpty() }?.average()
        } ?: run {
            val loadedT0 = System.nanoTime()
            val loadedOk = runCatching {
                val req = Request.Builder().url("https://speed.cloudflare.com/__down?bytes=0").build()
                httpClient.newCall(req).execute().use { it.isSuccessful }
            }.getOrDefault(false)
            if (loadedOk) (System.nanoTime() - loadedT0) / 1_000_000.0 else null
        }

        send(
            SpeedTestResult(
                idleLatencyMs = idleLatency,
                downloadMbps = downloadMbps,
                uploadMbps = uploadMbps,
                loadedLatencyMs = loadedLatency,
                phase = "Complete",
                progress = 1f
            )
        )
    }.flowOn(Dispatchers.IO)

    private val geoHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .build()

    fun traceroute(host: String, lookupPublicGeo: Boolean = true): Flow<TracerouteEvent> = flow {
        val cleanHost = sanitizeTargetHost(host)
        if (cleanHost.isEmpty()) {
            emit(TracerouteEvent.Error("Enter a valid host or IP address."))
            return@flow
        }

        val addresses = runCatching { InetAddress.getAllByName(cleanHost).toList() }
            .getOrElse {
                emit(TracerouteEvent.Error("DNS resolution failed for \"$cleanHost\"."))
                return@flow
            }
        if (addresses.isEmpty()) {
            emit(TracerouteEvent.Error("No IP address found for \"$cleanHost\"."))
            return@flow
        }

        val targetAddr = addresses.firstOrNull { it is Inet4Address } ?: addresses.first()
        val destIp = targetAddr.hostAddress ?: cleanHost
        val isIpv6 = targetAddr !is Inet4Address
        val pingBin = if (isIpv6) "/system/bin/ping6" else "/system/bin/ping"

        emit(TracerouteEvent.Resolved(cleanHost, destIp, isIpv6))

        val collectedHops = mutableListOf<TracerouteHop>()
        val geoCache = mutableMapOf<String, HopGeoInfo>()
        var consecutiveTimeouts = 0
        var sawAnyResponse = false
        val waveSize = 4
        val ipTtlCeiling = 255

        var startTtl = 1
        while (startTtl <= ipTtlCeiling && currentCoroutineContext().isActive) {
            val endTtl = (startTtl + waveSize - 1).coerceAtMost(ipTtlCeiling)
            val waveResults = coroutineScope {
                (startTtl..endTtl).map { ttl ->
                    async(Dispatchers.IO) {
                        probeSingleTtl(pingBin, destIp, ttl)
                    }
                }.awaitAll()
            }.sortedBy { it.hop }

            var reachedDest = false
            val trimmedWave = buildList {
                for (probe in waveResults) {
                    add(probe)
                    if (probe.reachedDestination || probe.hopIp == destIp) {
                        reachedDest = true
                        break
                    }
                }
            }

            // Enrich all discovered hop IPs in this wave in parallel (direct RTT + rDNS + GeoIP/ASN)
            val enrichedWave = coroutineScope {
                trimmedWave.map { probe ->
                    async(Dispatchers.IO) {
                        buildEnrichedHop(pingBin, probe, geoCache, lookupPublicGeo)
                    }
                }.awaitAll()
            }

            for (hop in enrichedWave) {
                collectedHops.add(hop)
                if (hop.ip != null) {
                    sawAnyResponse = true
                    consecutiveTimeouts = 0
                } else {
                    consecutiveTimeouts += 1
                }
            }

            val deadTail = (sawAnyResponse && consecutiveTimeouts >= 8) || (!sawAnyResponse && endTtl >= 12)
            val done = reachedDest || endTtl >= ipTtlCeiling || deadTail
            emit(TracerouteEvent.WaveCompleted(hops = collectedHops.toList(), completed = done))

            if (done) break
            startTtl = endTtl + 1
        }
    }.flowOn(Dispatchers.IO)

    suspend fun sendWakeOnLan(
        mac: String,
        broadcastIp: String = "255.255.255.255",
        port: Int = 9
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = UtilitiesEngine.normalizeMac(mac)
                ?: error("Enter a valid 6-byte MAC address (e.g. AA:BB:CC:DD:EE:FF).")
            val magicPacket = UtilitiesEngine.buildMagicPacket(normalized)
            val cleanTarget = sanitizeTargetHost(broadcastIp).ifBlank { "255.255.255.255" }
            val destAddr = InetAddress.getByName(cleanTarget)
            val safePort = port.coerceIn(1, 65535)
            DatagramSocket().use { socket ->
                socket.broadcast = true
                val dp = DatagramPacket(magicPacket, magicPacket.size, destAddr, safePort)
                repeat(3) { idx ->
                    socket.send(dp)
                    if (idx < 2) Thread.sleep(40L)
                }
            }
            "Sent 3x Wake-on-LAN magic packets to $normalized via $cleanTarget:$safePort"
        }
    }

    private fun probeSingleTtl(pingBin: String, destIp: String, ttl: Int): TtlProbeRaw {
        val t0 = System.nanoTime()
        val proc = runCatching {
            ProcessBuilder(
                pingBin,
                "-n",
                "-c", "1",
                "-W", "1",
                "-t", ttl.toString(),
                destIp
            ).redirectErrorStream(true).start()
        }.getOrNull() ?: return TtlProbeRaw(hop = ttl, hopIp = null, reachedDestination = false, wallMs = 0.0)

        return try {
            val output = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }
            proc.waitFor(2, TimeUnit.SECONDS)
            val wallMs = ((System.nanoTime() - t0) / 1_000_000.0).coerceAtLeast(1.0)
            parseTtlProbeOutput(ttl, destIp, output, wallMs)
        } finally {
            runCatching { proc.destroy() }
        }
    }

    private fun buildEnrichedHop(
        pingBin: String,
        probe: TtlProbeRaw,
        geoCache: MutableMap<String, HopGeoInfo>,
        lookupPublicGeo: Boolean
    ): TracerouteHop {
        val hopIp = probe.hopIp
            ?: return TracerouteHop(
                hop = probe.hop,
                ip = null,
                probeRttsMs = listOf(null, null, null),
                lossPercent = 100,
                statusNote = "Request timed out (* * *)"
            )

        val directRtts = if (!hopIp.startsWith("255.")) {
            measureDirectPing(pingBin, hopIp, probes = 3)
        } else {
            emptyList()
        }

        val validDirect = directRtts.filterNotNull()
        val validRtts: List<Double>
        val allProbes: List<Double?>
        val directFiltered: Boolean
        val lossPct: Int

        if (validDirect.isNotEmpty()) {
            allProbes = directRtts
            validRtts = validDirect
            directFiltered = false
            lossPct = ((directRtts.size - validDirect.size) * 100 / directRtts.size).coerceIn(0, 100)
        } else if (probe.exactRttMs != null) {
            allProbes = listOf(probe.exactRttMs)
            validRtts = listOf(probe.exactRttMs)
            directFiltered = false
            lossPct = 0
        } else {
            // Router answered TTL-exceeded cleanly but drops direct ICMP echo packets
            val fallbackMs = probe.wallMs.coerceAtLeast(1.0)
            allProbes = listOf(fallbackMs)
            validRtts = listOf(fallbackMs)
            directFiltered = true
            lossPct = 0
        }

        val avgRtt = validRtts.average()
        val minRtt = validRtts.min()
        val maxRtt = validRtts.max()
        val jitter = if (validRtts.size > 1) {
            sqrt(validRtts.map { (it - avgRtt) * (it - avgRtt) }.average())
        } else null

        val rdns = runCatching {
            val resolved = InetAddress.getByName(hopIp).canonicalHostName
            resolved.takeIf { it.isNotBlank() && it != hopIp }
        }.getOrNull()

        val isPrivate = !isPublicIp(hopIp)
        val geo = if (lookupPublicGeo && !isPrivate) {
            synchronized(geoCache) { geoCache[hopIp] } ?: fetchHopGeo(hopIp)?.also {
                synchronized(geoCache) { geoCache[hopIp] = it }
            }
        } else null

        val status = when {
            probe.reachedDestination -> "Destination Reached"
            directFiltered -> "TTL Exceeded (Echo Filtered)"
            else -> "TTL Exceeded (Router)"
        }

        return TracerouteHop(
            hop = probe.hop,
            ip = hopIp,
            hostname = rdns,
            probeRttsMs = allProbes,
            avgRttMs = avgRtt,
            minRttMs = minRtt,
            maxRttMs = maxRtt,
            jitterMs = jitter,
            lossPercent = lossPct,
            directEchoFiltered = directFiltered,
            asn = geo?.asn,
            ispOrOrg = geo?.ispOrOrg,
            location = geo?.location,
            isPrivateOrLocal = isPrivate,
            isDestination = probe.reachedDestination,
            statusNote = status
        )
    }

    private fun measureDirectPing(pingBin: String, hopIp: String, probes: Int = 3): List<Double?> {
        val proc = runCatching {
            ProcessBuilder(
                pingBin,
                "-n",
                "-c", probes.toString(),
                "-i", "0.2",
                "-W", "1",
                hopIp
            ).redirectErrorStream(true).start()
        }.getOrNull() ?: return emptyList()

        return try {
            val output = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }
            proc.waitFor(3, TimeUnit.SECONDS)
            val seqMap = mutableMapOf<Int, Double>()
            val rttRegex = Regex("icmp_seq=(\\d+).*?time=([0-9.]+)\\s*ms", RegexOption.IGNORE_CASE)
            output.lineSequence().forEach { line ->
                rttRegex.find(line)?.let { m ->
                    val seq = m.groupValues[1].toIntOrNull()
                    val rtt = m.groupValues[2].toDoubleOrNull()
                    if (seq != null && rtt != null) seqMap[seq] = rtt
                }
            }
            if (seqMap.isEmpty()) {
                emptyList()
            } else {
                (1..probes).map { seq -> seqMap[seq] }
            }
        } finally {
            runCatching { proc.destroy() }
        }
    }

    private fun fetchHopGeo(ip: String): HopGeoInfo? {
        return runCatching {
            val req = Request.Builder().url("https://ipwho.is/$ip").build()
            geoHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string().orEmpty()
                val json = JSONObject(raw)
                if (!json.optBoolean("success", false)) return@use null
                val conn = json.optJSONObject("connection")
                val asnNum = conn?.optInt("asn", 0)?.takeIf { it > 0 }
                val asnStr = asnNum?.let { "AS$it" }
                val isp = conn?.optString("isp", "")?.ifBlank { null }
                    ?: conn?.optString("org", "")?.ifBlank { null }
                val city = json.optString("city", "").ifBlank { null }
                val countryCode = json.optString("country_code", "").ifBlank { null }
                val loc = listOfNotNull(city, countryCode).joinToString(", ").ifBlank { null }
                HopGeoInfo(asn = asnStr, ispOrOrg = isp, location = loc)
            }
        }.getOrNull()
    }

    companion object {
        fun sanitizeTargetHost(raw: String): String {
            var s = raw.trim()
            s = s.removePrefix("https://").removePrefix("http://")
            s = s.substringBefore("/")
            if (!s.contains("]")) {
                // Only strip :port on host/IPv4 (IPv6 literals contain multiple colons)
                if (s.count { it == ':' } == 1) {
                    s = s.substringBefore(":")
                }
            } else {
                s = s.substringAfter("[").substringBefore("]")
            }
            return s.trim()
        }

        fun isPublicIp(ip: String): Boolean {
            val trimmed = ip.trim()
            if (trimmed.contains(":")) {
                val lower = trimmed.lowercase()
                return !(lower == "::1" || lower.startsWith("fe80:") || lower.startsWith("fc") || lower.startsWith("fd"))
            }
            val octets = trimmed.split(".").mapNotNull { it.toIntOrNull() }
            if (octets.size != 4 || octets.any { it !in 0..255 }) return false
            val (a, b, _, _) = octets
            if (a == 0 || a == 10 || a == 127) return false
            if (a == 100 && b in 64..127) return false // Carrier-grade NAT (RFC 6598)
            if (a == 169 && b == 254) return false // Link-local
            if (a == 172 && b in 16..31) return false
            if (a == 192 && b == 168) return false
            if (a >= 224) return false // Multicast / reserved (includes 255.x)
            return true
        }

        internal fun parseTtlProbeOutput(
            ttl: Int,
            destIp: String,
            output: String,
            wallMs: Double
        ): TtlProbeRaw {
            val destRegex = Regex("from\\s+(?:\\S+\\s+\\()?([^\\s():]+)\\)?[:\\s].*time=([0-9.]+)\\s*ms", RegexOption.IGNORE_CASE)
            val ttlRegex = Regex("From\\s+(?:\\S+\\s+\\()?([^\\s():]+)\\)?\\s*.*Time to live exceeded", RegexOption.IGNORE_CASE)

            for (line in output.lineSequence()) {
                destRegex.find(line)?.let { m ->
                    val replyIp = m.groupValues[1].trimEnd(':')
                    val rtt = m.groupValues[2].toDoubleOrNull()
                    return TtlProbeRaw(
                        hop = ttl,
                        hopIp = replyIp,
                        reachedDestination = true,
                        exactRttMs = rtt,
                        wallMs = rtt ?: wallMs
                    )
                }
                ttlRegex.find(line)?.let { m ->
                    val hopIp = m.groupValues[1].trimEnd(':')
                    return TtlProbeRaw(
                        hop = ttl,
                        hopIp = hopIp,
                        reachedDestination = (hopIp == destIp),
                        exactRttMs = null,
                        wallMs = wallMs
                    )
                }
            }
            return TtlProbeRaw(hop = ttl, hopIp = null, reachedDestination = false, wallMs = wallMs)
        }
    }
}

internal data class TtlProbeRaw(
    val hop: Int,
    val hopIp: String?,
    val reachedDestination: Boolean,
    val exactRttMs: Double? = null,
    val wallMs: Double = 0.0
)

private data class HopGeoInfo(
    val asn: String?,
    val ispOrOrg: String?,
    val location: String?
)
