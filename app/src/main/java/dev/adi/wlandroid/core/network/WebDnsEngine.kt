package dev.adi.wlandroid.core.network

import android.content.Context
import dev.adi.wlandroid.core.model.DnsRecordItem
import dev.adi.wlandroid.core.model.HttpRedirectHop
import dev.adi.wlandroid.core.model.HttpRedirectResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit

@Suppress("UNUSED_PARAMETER")
class WebDnsEngine(context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    private val redirectClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    suspend fun lookupDnsDoh(
        domain: String,
        recordType: String,
        resolverName: String,
        dohUrl: String
    ): List<DnsRecordItem> = withContext(Dispatchers.IO) {
        val cleanDomain = domain.trim()
        val url = "$dohUrl?name=${java.net.URLEncoder.encode(cleanDomain, "UTF-8")}&type=$recordType"
        val t0 = System.nanoTime()
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/dns-json")
            .build()
        val bodyStr = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            resp.body?.string() ?: "{}"
        }
        val elapsedMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
        val json = JSONObject(bodyStr)
        val answers = json.optJSONArray("Answer") ?: return@withContext emptyList()
        val out = mutableListOf<DnsRecordItem>()
        for (i in 0 until answers.length()) {
            val item = answers.getJSONObject(i)
            out.add(
                DnsRecordItem(
                    resolverName = resolverName,
                    name = item.optString("name", cleanDomain),
                    type = dnsTypeCodeToName(item.optInt("type")),
                    ttl = item.optInt("TTL", 0),
                    value = item.optString("data", ""),
                    queryTimeMs = elapsedMs
                )
            )
        }
        out
    }

    suspend fun lookupDnsUdp(
        domain: String,
        recordType: String,
        resolverName: String,
        dnsServerIp: String
    ): List<DnsRecordItem> = withContext(Dispatchers.IO) {
        val qType = dnsNameToTypeCode(recordType)
        val packetBytes = buildDnsQueryPacket(domain.trim(), qType)
        val t0 = System.nanoTime()
        val respBytes = DatagramSocket().use { socket ->
            socket.soTimeout = 2500
            socket.send(DatagramPacket(packetBytes, packetBytes.size, InetAddress.getByName(dnsServerIp), 53))
            val buf = ByteArray(2048)
            val pkt = DatagramPacket(buf, buf.size)
            socket.receive(pkt)
            buf.copyOf(pkt.length)
        }
        val elapsedMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
        parseDnsResponsePacket(respBytes, resolverName, elapsedMs)
    }

    private fun buildDnsQueryPacket(domain: String, qType: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        dos.writeShort(0x4242)
        dos.writeShort(0x0100)
        dos.writeShort(1)
        dos.writeShort(0)
        dos.writeShort(0)
        dos.writeShort(0)
        domain.trimEnd('.').split('.').forEach { label ->
            val bytes = label.toByteArray(Charsets.UTF_8)
            dos.writeByte(bytes.size)
            dos.write(bytes)
        }
        dos.writeByte(0)
        dos.writeShort(qType)
        dos.writeShort(1)
        dos.flush()
        return baos.toByteArray()
    }

    private fun parseDnsResponsePacket(
        data: ByteArray,
        resolverName: String,
        elapsedMs: Long
    ): List<DnsRecordItem> {
        if (data.size < 12) return emptyList()
        val qdCount = ((data[4].toInt() and 0xFF) shl 8) or (data[5].toInt() and 0xFF)
        val anCount = ((data[6].toInt() and 0xFF) shl 8) or (data[7].toInt() and 0xFF)
        var offset = 12

        fun readName(startIdx: Int): Pair<String, Int> {
            val parts = mutableListOf<String>()
            var idx = startIdx
            var jumped = false
            var nextPos = idx
            var safety = 0
            while (idx < data.size && safety++ < 64) {
                val len = data[idx].toInt() and 0xFF
                if (len == 0) {
                    if (!jumped) nextPos = idx + 1
                    break
                }
                if ((len and 0xC0) == 0xC0) {
                    val ptr = ((len and 0x3F) shl 8) or (data[idx + 1].toInt() and 0xFF)
                    if (!jumped) nextPos = idx + 2
                    idx = ptr
                    jumped = true
                } else {
                    idx++
                    if (idx + len <= data.size) {
                        parts.add(String(data, idx, len, Charsets.UTF_8))
                    }
                    idx += len
                }
            }
            return parts.joinToString(".") to nextPos
        }

        repeat(qdCount) {
            val (_, next) = readName(offset)
            offset = next + 4
        }

        val items = mutableListOf<DnsRecordItem>()
        repeat(anCount) {
            if (offset + 10 > data.size) return@repeat
            val (name, afterName) = readName(offset)
            offset = afterName
            if (offset + 10 > data.size) return@repeat
            val type = ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
            val ttl = ((data[offset + 4].toInt() and 0xFF) shl 24) or
                ((data[offset + 5].toInt() and 0xFF) shl 16) or
                ((data[offset + 6].toInt() and 0xFF) shl 8) or
                (data[offset + 7].toInt() and 0xFF)
            val rdLength = ((data[offset + 8].toInt() and 0xFF) shl 8) or (data[offset + 9].toInt() and 0xFF)
            offset += 10
            if (offset + rdLength > data.size) return@repeat

            val value = when (type) {
                1 -> if (rdLength == 4) {
                    (0 until 4).joinToString(".") { (data[offset + it].toInt() and 0xFF).toString() }
                } else ""
                28 -> if (rdLength == 16) {
                    InetAddress.getByAddress(data.copyOfRange(offset, offset + 16)).hostAddress ?: ""
                } else ""
                2, 5, 12 -> readName(offset).first
                15 -> {
                    val pref = ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
                    "$pref ${readName(offset + 2).first}"
                }
                16 -> {
                    val sb = StringBuilder()
                    var p = offset
                    val end = offset + rdLength
                    while (p < end) {
                        val txtLen = data[p].toInt() and 0xFF
                        p++
                        if (p + txtLen <= end) {
                            sb.append(String(data, p, txtLen, Charsets.UTF_8))
                        }
                        p += txtLen
                    }
                    sb.toString()
                }
                else -> "${rdLength}B raw record"
            }
            offset += rdLength
            items.add(
                DnsRecordItem(
                    resolverName = resolverName,
                    name = name,
                    type = dnsTypeCodeToName(type),
                    ttl = ttl,
                    value = value,
                    queryTimeMs = elapsedMs
                )
            )
        }
        return items
    }

    suspend fun lookupRdapOrWhois(query: String): String = withContext(Dispatchers.IO) {
        val clean = sanitizeHostOrDomain(query)
        if (clean.isEmpty()) return@withContext "Enter a valid domain or IP address."
        val isIp = Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$").matches(clean) || clean.contains(":")
        val encoded = java.net.URLEncoder.encode(clean, "UTF-8")
        val rdapUrl = if (isIp) "https://rdap.org/ip/$encoded" else "https://rdap.org/domain/$encoded"
        val rdapResult = runCatching {
            val req = Request.Builder().url(rdapUrl).header("Accept", "application/rdap+json").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("RDAP HTTP ${resp.code}")
                formatRdapJson(resp.body?.string() ?: "{}")
            }
        }
        if (rdapResult.isSuccess) return@withContext rdapResult.getOrThrow()

        val ianaResp = queryWhoisServer("whois.iana.org", clean)
        val refer = Regex("refer:\\s*(\\S+)", RegexOption.IGNORE_CASE).find(ianaResp)?.groupValues?.get(1)
        if (!refer.isNullOrBlank()) {
            return@withContext queryWhoisServer(refer, clean)
        }
        ianaResp
    }

    private fun queryWhoisServer(server: String, query: String): String {
        Socket().use { socket ->
            socket.soTimeout = 5000
            socket.connect(InetSocketAddress(server, 43), 5000)
            socket.getOutputStream().write("$query\r\n".toByteArray())
            socket.getOutputStream().flush()
            return socket.getInputStream().bufferedReader().readText()
        }
    }

    private fun formatRdapJson(rawJson: String): String {
        val json = JSONObject(rawJson)
        val sb = StringBuilder()
        json.optString("ldhName").takeIf { it.isNotBlank() }?.let { sb.appendLine("Domain: $it") }
        json.optString("name").takeIf { it.isNotBlank() }?.let { sb.appendLine("Network: $it") }
        json.optString("handle").takeIf { it.isNotBlank() }?.let { sb.appendLine("Handle: $it") }
        json.optString("startAddress").takeIf { it.isNotBlank() }?.let {
            sb.appendLine("Range: $it - ${json.optString("endAddress")}")
        }
        json.optString("country").takeIf { it.isNotBlank() }?.let { sb.appendLine("Country: $it") }
        json.optJSONArray("status")?.let { arr ->
            val statuses = (0 until arr.length()).map { arr.optString(it) }
            if (statuses.isNotEmpty()) sb.appendLine("Status: ${statuses.joinToString(", ")}")
        }
        json.optJSONArray("events")?.let { events ->
            sb.appendLine("\nEvents:")
            for (i in 0 until events.length()) {
                val ev = events.getJSONObject(i)
                sb.appendLine("  • ${ev.optString("eventAction")}: ${ev.optString("eventDate")}")
            }
        }
        json.optJSONArray("nameservers")?.let { ns ->
            sb.appendLine("\nNameservers:")
            for (i in 0 until ns.length()) {
                sb.appendLine("  • ${ns.getJSONObject(i).optString("ldhName")}")
            }
        }
        json.optJSONArray("entities")?.let { ents ->
            sb.appendLine("\nEntities:")
            for (i in 0 until ents.length()) {
                val ent = ents.getJSONObject(i)
                val roles = ent.optJSONArray("roles")?.let { r ->
                    (0 until r.length()).joinToString("/") { r.optString(it) }
                } ?: ""
                sb.appendLine("  • ${ent.optString("handle")} ($roles)")
            }
        }
        return sb.toString().ifBlank { rawJson.take(2500) }
    }

    suspend fun lookupPublicIpAndGeo(ipOrEmpty: String = ""): Map<String, String> = withContext(Dispatchers.IO) {
        val rawTrimmed = ipOrEmpty.trim()
        val clean = if (rawTrimmed.isEmpty()) "" else sanitizeHostOrDomain(rawTrimmed)
        if (rawTrimmed.isNotEmpty() && clean.isEmpty()) {
            return@withContext mapOf("Error" to "Enter a valid IP address or domain.")
        }
        coroutineScope {
            val geoDeferred = async {
                val url = if (clean.isEmpty()) {
                    "https://ipwho.is/"
                } else {
                    "https://ipwho.is/${java.net.URLEncoder.encode(clean, "UTF-8")}"
                }
                val req = Request.Builder().url(url).build()
                val body = client.newCall(req).execute().use { it.body?.string() ?: "{}" }
                JSONObject(body)
            }
            val ipv4Deferred = if (clean.isEmpty()) {
                async {
                    runCatching {
                        val req = Request.Builder().url("https://api.ipify.org?format=json").build()
                        val body = client.newCall(req).execute().use { it.body?.string() ?: "{}" }
                        JSONObject(body).optString("ip").takeIf { it.isNotBlank() && !it.contains(":") }
                    }.getOrNull()
                }
            } else null

            val ipv6Deferred = if (clean.isEmpty()) {
                async {
                    runCatching {
                        val req = Request.Builder().url("https://api6.ipify.org?format=json").build()
                        val body = client.newCall(req).execute().use { it.body?.string() ?: "{}" }
                        JSONObject(body).optString("ip").takeIf { it.contains(":") }
                    }.getOrNull()
                }
            } else null

            val json = geoDeferred.await()
            val primaryIp = json.optString("ip", "")
            val ipv4 = ipv4Deferred?.await() ?: primaryIp.takeIf { it.isNotBlank() && !it.contains(":") }
            val ipv6 = ipv6Deferred?.await() ?: primaryIp.takeIf { it.contains(":") }

            if (!json.optBoolean("success", true)) {
                return@coroutineScope buildMap {
                    ipv4?.let { put("Public IPv4", it) }
                    ipv6?.let { put("Public IPv6", it) }
                    put("Error", json.optString("message", "Lookup failed"))
                }
            }
            val conn = json.optJSONObject("connection")
            linkedMapOf<String, String>().apply {
                if (clean.isEmpty()) {
                    put("Public IPv4", ipv4 ?: "Unavailable")
                    ipv6?.let { put("Public IPv6", it) }
                } else {
                    put("IP Address", primaryIp.ifBlank { "--" })
                    put("Type", json.optString("type", "--"))
                }
                put("ISP", conn?.optString("isp") ?: "--")
                put("Organization", conn?.optString("org") ?: "--")
                put("ASN", "AS" + (conn?.optInt("asn")?.toString() ?: "--"))
                put("Country", "${json.optString("country", "--")} (${json.optString("country_code", "")})")
                put("Region / City", "${json.optString("region", "--")} / ${json.optString("city", "--")}")
                put("Coordinates", "${json.optDouble("latitude", 0.0)}, ${json.optDouble("longitude", 0.0)}")
                put("Timezone", json.optJSONObject("timezone")?.optString("id") ?: "--")
            }
        }
    }

    private fun dnsNameToTypeCode(type: String): Int = when (type.uppercase()) {
        "A" -> 1
        "NS" -> 2
        "CNAME" -> 5
        "SOA" -> 6
        "PTR" -> 12
        "MX" -> 15
        "TXT" -> 16
        "AAAA" -> 28
        "SRV" -> 33
        "CAA" -> 257
        else -> 1
    }

    private fun dnsTypeCodeToName(code: Int): String = when (code) {
        1 -> "A"
        2 -> "NS"
        5 -> "CNAME"
        6 -> "SOA"
        12 -> "PTR"
        15 -> "MX"
        16 -> "TXT"
        28 -> "AAAA"
        33 -> "SRV"
        257 -> "CAA"
        else -> "TYPE$code"
    }

    suspend fun traceHttpRedirects(
        rawUrl: String,
        maxHops: Int = 15
    ): HttpRedirectResult = withContext(Dispatchers.IO) {
        val startUrl = normalizeHttpUrl(rawUrl)
        if (startUrl.isEmpty()) {
            return@withContext HttpRedirectResult(
                initialUrl = rawUrl.trim(),
                finalUrl = rawUrl.trim(),
                errorMsg = "Enter a valid URL or domain name."
            )
        }

        val hops = mutableListOf<HttpRedirectHop>()
        val visited = mutableSetOf<String>()
        var currentUrl = startUrl
        var totalMs = 0L
        var loopDetected = false
        var reachedFinal = false
        var maxHopsReached = false
        var errorMsg: String? = null

        for (step in 1..maxHops.coerceIn(1, 30)) {
            visited.add(currentUrl)
            val reqResult = runCatching {
                Request.Builder()
                    .url(currentUrl)
                    .get()
                    .header("User-Agent", "WlanDroid/1.0")
                    .header("Accept", "*/*")
                    .build()
            }
            val req = reqResult.getOrNull()
            if (req == null) {
                errorMsg = "Invalid URL: ${reqResult.exceptionOrNull()?.message ?: currentUrl}"
                break
            }

            val t0 = System.nanoTime()
            val hopOutcome = runCatching {
                val resolvedIp = runCatching { InetAddress.getByName(req.url.host).hostAddress }.getOrNull()
                redirectClient.newCall(req).execute().use { resp ->
                    val elapsed = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                    val code = resp.code
                    val location = resp.header("Location")
                    val isRedir = isRedirectStatusCode(code) && !location.isNullOrBlank()
                    val resolvedHttpUrl = if (isRedir) resp.request.url.resolve(location!!) else null
                    val resolvedNext = resolvedHttpUrl?.toString() ?: if (isRedir) location else null
                    val isHttpsUpgrade = isRedir && !req.url.isHttps && (resolvedHttpUrl?.isHttps == true)
                    val isCrossDomain = isRedir && resolvedHttpUrl != null &&
                        !resolvedHttpUrl.host.equals(req.url.host, ignoreCase = true)
                    val hs = resp.handshake
                    val protocolStr = when (resp.protocol) {
                        okhttp3.Protocol.HTTP_2 -> "HTTP/2"
                        okhttp3.Protocol.HTTP_1_1 -> "HTTP/1.1"
                        okhttp3.Protocol.HTTP_1_0 -> "HTTP/1.0"
                        okhttp3.Protocol.QUIC -> "HTTP/3"
                        else -> resp.protocol.toString().uppercase()
                    }
                    val headersList = resp.headers.map { (k, v) -> k to v }
                    HttpRedirectHop(
                        step = step,
                        url = currentUrl,
                        statusCode = code,
                        statusMessage = resp.message.ifBlank { defaultHttpStatusMessage(code) },
                        locationHeader = location,
                        nextUrl = resolvedNext,
                        serverHeader = resp.header("Server"),
                        contentType = resp.header("Content-Type"),
                        contentLength = resp.header("Content-Length")?.toLongOrNull(),
                        httpProtocol = protocolStr,
                        tlsVersion = hs?.tlsVersion?.javaName,
                        tlsCipher = hs?.cipherSuite?.javaName,
                        resolvedIp = resolvedIp,
                        cacheControl = resp.header("Cache-Control"),
                        hsts = resp.header("Strict-Transport-Security"),
                        poweredBy = resp.header("X-Powered-By"),
                        setCookieCount = resp.headers("Set-Cookie").size,
                        isHttpsUpgrade = isHttpsUpgrade,
                        isCrossDomain = isCrossDomain,
                        allHeaders = headersList,
                        responseTimeMs = elapsed,
                        isRedirect = isRedir
                    )
                }
            }

            val hop = hopOutcome.getOrNull()
            if (hop == null) {
                errorMsg = hopOutcome.exceptionOrNull()?.message ?: "Request failed at hop $step"
                break
            }

            hops.add(hop)
            totalMs += hop.responseTimeMs

            if (!hop.isRedirect) {
                reachedFinal = true
                break
            }

            val next = hop.nextUrl
            if (next.isNullOrBlank()) {
                errorMsg = "Redirect missing valid Location URL."
                break
            }
            if (next in visited) {
                loopDetected = true
                currentUrl = next
                break
            }
            currentUrl = next
            if (step == maxHops.coerceIn(1, 30)) {
                maxHopsReached = true
            }
        }

        HttpRedirectResult(
            initialUrl = startUrl,
            finalUrl = currentUrl,
            hops = hops,
            totalTimeMs = totalMs,
            reachedFinal = reachedFinal,
            loopDetected = loopDetected,
            maxHopsReached = maxHopsReached,
            errorMsg = errorMsg
        )
    }

    private fun sanitizeHostOrDomain(raw: String): String {
        val s = raw.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .substringBefore("?")
            .trim()
        if (s.isEmpty() || s.any { !(it.isLetterOrDigit() || it == '.' || it == '-' || it == ':') }) {
            return ""
        }
        return s
    }

    companion object {
        fun normalizeHttpUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return ""
            return when {
                trimmed.startsWith("http://", ignoreCase = true) -> trimmed
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
                else -> "https://$trimmed"
            }
        }

        fun isRedirectStatusCode(code: Int): Boolean = code in setOf(301, 302, 303, 307, 308)

        private fun defaultHttpStatusMessage(code: Int): String = when (code) {
            200 -> "OK"
            301 -> "Moved Permanently"
            302 -> "Found"
            303 -> "See Other"
            307 -> "Temporary Redirect"
            308 -> "Permanent Redirect"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            429 -> "Too Many Requests"
            500 -> "Internal Server Error"
            502 -> "Bad Gateway"
            503 -> "Service Unavailable"
            else -> ""
        }
    }
}
