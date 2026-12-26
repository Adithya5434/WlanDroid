package dev.adi.wlandroid.core.network

import dev.adi.wlandroid.core.model.DeviceType
import dev.adi.wlandroid.core.model.DiscoveredHost
import dev.adi.wlandroid.core.model.DnsRecordItem
import dev.adi.wlandroid.core.model.GeneratedSubnet
import dev.adi.wlandroid.core.model.PortResult
import dev.adi.wlandroid.core.model.SubnetCalculation
import dev.adi.wlandroid.core.model.TlsCertInfo
import dev.adi.wlandroid.core.model.TracerouteHop
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.min

object UtilitiesEngine {

    fun calculateIpv4Subnet(cidrInput: String): Result<SubnetCalculation> = runCatching {
        val trimmed = cidrInput.trim()
        val parts = trimmed.split("/", limit = 2)
        val ipStr = parts[0].trim()
        val octets = ipStr.split(".")
        require(octets.size == 4 && octets.all { it.toIntOrNull() in 0..255 }) {
            "Invalid IPv4 address"
        }
        val prefix = if (parts.size == 2) {
            parts[1].trim().toIntOrNull()?.takeIf { it in 0..32 }
                ?: error("CIDR prefix must be 0–32")
        } else 24

        val ipLong = NetworkInfoProvider.ipToLong(ipStr)
        val mask = if (prefix == 0) 0L else (-1L shl (32 - prefix)) and 0xFFFFFFFFL
        val wildcard = mask xor 0xFFFFFFFFL
        val network = ipLong and mask
        val broadcast = network or wildcard
        val total = 1L shl (32 - prefix)
        val usable = when {
            prefix == 32 -> 1L
            prefix == 31 -> 2L
            else -> (total - 2L).coerceAtLeast(0L)
        }
        val firstUsable = if (prefix >= 31) network else network + 1
        val lastUsable = if (prefix >= 31) broadcast else broadcast - 1
        val firstOctet = ((ipLong shr 24) and 0xFF).toInt()
        val secondOctet = ((ipLong shr 16) and 0xFF).toInt()
        val ipClass = when {
            firstOctet < 128 -> "Class A"
            firstOctet < 192 -> "Class B"
            firstOctet < 224 -> "Class C"
            firstOctet < 240 -> "Class D (Multicast)"
            else -> "Class E (Reserved)"
        }
        val isPrivate = (firstOctet == 10) ||
            (firstOctet == 172 && secondOctet in 16..31) ||
            (firstOctet == 192 && secondOctet == 168) ||
            (firstOctet == 100 && secondOctet in 64..127)

        val binaryNet = (0..3).joinToString(".") { idx ->
            val shift = (3 - idx) * 8
            ((network shr shift) and 0xFF).toString(2).padStart(8, '0')
        }

        SubnetCalculation(
            input = "$ipStr/$prefix",
            networkAddress = NetworkInfoProvider.longToIp(network),
            broadcastAddress = NetworkInfoProvider.longToIp(broadcast),
            netmask = NetworkInfoProvider.longToIp(mask),
            wildcardMask = NetworkInfoProvider.longToIp(wildcard),
            firstUsable = NetworkInfoProvider.longToIp(firstUsable),
            lastUsable = NetworkInfoProvider.longToIp(lastUsable),
            totalAddresses = total,
            usableHosts = usable,
            cidrPrefix = prefix,
            ipClass = ipClass,
            isPrivate = isPrivate,
            binaryNetwork = binaryNet
        )
    }

    fun generateSubnets(
        baseCidrInput: String,
        targetPrefix: Int,
        maxSubnets: Int = 256
    ): Result<List<GeneratedSubnet>> = runCatching {
        val base = calculateIpv4Subnet(baseCidrInput).getOrThrow()
        require(targetPrefix in base.cidrPrefix..32) {
            "Split prefix /$targetPrefix must be >= /${base.cidrPrefix} and <= /32"
        }
        val shiftBits = targetPrefix - base.cidrPrefix
        val totalPossible = if (shiftBits >= 31) Long.MAX_VALUE else (1L shl shiftBits)
        val count = min(totalPossible, maxSubnets.toLong()).toInt().coerceAtLeast(1)
        val blockSize = 1L shl (32 - targetPrefix)
        val childMask = if (targetPrefix == 0) 0L else (-1L shl (32 - targetPrefix)) and 0xFFFFFFFFL
        val childMaskStr = NetworkInfoProvider.longToIp(childMask)
        val usable = when (targetPrefix) {
            32 -> 1L
            31 -> 2L
            else -> (blockSize - 2L).coerceAtLeast(0L)
        }
        val baseNetLong = NetworkInfoProvider.ipToLong(base.networkAddress)

        (0 until count).map { idx ->
            val net = baseNetLong + (idx.toLong() * blockSize)
            val bcast = net + blockSize - 1L
            val first = if (targetPrefix >= 31) net else net + 1L
            val last = if (targetPrefix >= 31) bcast else bcast - 1L
            val netStr = NetworkInfoProvider.longToIp(net)
            GeneratedSubnet(
                index = idx + 1,
                cidr = "$netStr/$targetPrefix",
                networkAddress = netStr,
                broadcastAddress = NetworkInfoProvider.longToIp(bcast),
                netmask = childMaskStr,
                firstUsable = NetworkInfoProvider.longToIp(first),
                lastUsable = NetworkInfoProvider.longToIp(last),
                usableHosts = usable
            )
        }
    }

    fun prefixForSubnetCount(basePrefix: Int, desiredSubnets: Int): Int {
        var extraBits = 0
        while ((1 shl extraBits) < desiredSubnets.coerceAtLeast(1) && basePrefix + extraBits < 32) {
            extraBits++
        }
        return (basePrefix + extraBits).coerceIn(basePrefix, 32)
    }

    fun exportHostsAsJson(subnet: String, hosts: List<DiscoveredHost>): String {
        val root = JSONObject()
        root.put("subnet", subnet)
        root.put("count", hosts.size)
        val arr = JSONArray()
        hosts.forEach { h ->
            arr.put(
                JSONObject().apply {
                    put("ip", h.ip)
                    put("hostname", h.hostname ?: JSONObject.NULL)
                    put("deviceType", h.deviceType.name)
                    put("mac", h.mac ?: JSONObject.NULL)
                    put("vendor", h.vendor ?: JSONObject.NULL)
                    put("rttMs", h.rttMs ?: JSONObject.NULL)
                    put("openPorts", JSONArray(h.openPorts))
                    put("services", JSONArray(h.services))
                    put("isGateway", h.isGateway)
                    put("isLocalDevice", h.isLocalDevice)
                    put("isNew", h.isNew)
                    put("source", h.discoverySource)
                }
            )
        }
        root.put("hosts", arr)
        return root.toString()
    }

    fun parseHostsFromJson(rawJson: String): List<DiscoveredHost> {
        return runCatching {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("hosts") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val portsArr = obj.optJSONArray("openPorts")
                    val ports = if (portsArr != null) {
                        (0 until portsArr.length()).map { portsArr.optInt(it) }
                    } else emptyList()
                    val servicesArr = obj.optJSONArray("services")
                    val services = if (servicesArr != null) {
                        (0 until servicesArr.length()).mapNotNull {
                            servicesArr.optString(it, "").takeIf { s -> s.isNotBlank() && s != "null" }
                        }
                    } else emptyList()
                    val typeName = obj.optString("deviceType", DeviceType.UNKNOWN.name)
                    val type = DeviceType.entries.firstOrNull { it.name == typeName } ?: DeviceType.UNKNOWN
                    add(
                        DiscoveredHost(
                            ip = obj.optString("ip", ""),
                            hostname = if (obj.isNull("hostname")) null else obj.optString("hostname", "").ifBlank { null },
                            mac = if (obj.isNull("mac")) null else obj.optString("mac", "").ifBlank { null },
                            vendor = if (obj.isNull("vendor")) null else obj.optString("vendor", "").ifBlank { null },
                            rttMs = if (obj.isNull("rttMs")) null else obj.optLong("rttMs"),
                            openPorts = ports,
                            services = services,
                            deviceType = type,
                            isGateway = obj.optBoolean("isGateway", false),
                            isLocalDevice = obj.optBoolean("isLocalDevice", false),
                            isNew = obj.optBoolean("isNew", false),
                            discoverySource = obj.optString("source", "Saved")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun exportPortsAsJson(ports: List<PortResult>): String {
        val arr = JSONArray()
        ports.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("port", p.port)
                    put("protocol", p.protocol)
                    put("serviceName", p.serviceName)
                    put("banner", p.banner ?: JSONObject.NULL)
                    put("rttMs", p.rttMs)
                    p.tlsInfo?.let { tls ->
                        put(
                            "tls",
                            JSONObject().apply {
                                put("protocol", tls.protocol)
                                put("cipherSuite", tls.cipherSuite)
                                put("subjectCn", tls.subjectCn)
                                put("issuerCn", tls.issuerCn)
                                put("daysRemaining", tls.daysRemaining)
                            }
                        )
                    }
                }
            )
        }
        return arr.toString()
    }

    fun parsePortsFromJson(rawJson: String): List<PortResult> {
        return runCatching {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val tlsObj = obj.optJSONObject("tls")
                    val tls = tlsObj?.let {
                        TlsCertInfo(
                            protocol = it.optString("protocol", "TLS"),
                            cipherSuite = it.optString("cipherSuite", ""),
                            subjectCn = it.optString("subjectCn", ""),
                            issuerCn = it.optString("issuerCn", ""),
                            daysRemaining = it.optLong("daysRemaining", 0),
                            sans = emptyList(),
                            sha256Fingerprint = ""
                        )
                    }
                    add(
                        PortResult(
                            port = obj.optInt("port", 0),
                            protocol = obj.optString("protocol", "TCP"),
                            serviceName = obj.optString("serviceName", ""),
                            banner = obj.optString("banner", "").ifBlank { null }.takeIf { it != "null" },
                            rttMs = obj.optLong("rttMs", 0L),
                            tlsInfo = tls
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun normalizeMac(rawMac: String): String? {
        val hex = rawMac.trim().replace(":", "").replace("-", "").replace(".", "").uppercase()
        if (hex.length != 12 || !hex.all { it in '0'..'9' || it in 'A'..'F' }) return null
        return hex.chunked(2).joinToString(":")
    }

    fun buildMagicPacket(mac: String): ByteArray {
        val normalized = normalizeMac(mac) ?: error("Invalid MAC address")
        val macBytes = normalized.split(":").map { it.toInt(16).toByte() }.toByteArray()
        val packet = ByteArray(6 + 16 * 6)
        for (i in 0 until 6) packet[i] = 0xFF.toByte()
        for (rep in 0 until 16) {
            System.arraycopy(macBytes, 0, packet, 6 + rep * 6, 6)
        }
        return packet
    }

    fun exportTracerouteHopsAsJson(hops: List<TracerouteHop>): String {
        val arr = JSONArray()
        hops.forEach { h ->
            arr.put(
                JSONObject().apply {
                    put("hop", h.hop)
                    put("ip", h.ip ?: JSONObject.NULL)
                    put("hostname", h.hostname ?: JSONObject.NULL)
                    put("probeRttsMs", JSONArray(h.probeRttsMs.map { it ?: JSONObject.NULL }))
                    put("avgRttMs", h.avgRttMs ?: JSONObject.NULL)
                    put("minRttMs", h.minRttMs ?: JSONObject.NULL)
                    put("maxRttMs", h.maxRttMs ?: JSONObject.NULL)
                    put("jitterMs", h.jitterMs ?: JSONObject.NULL)
                    put("lossPercent", h.lossPercent)
                    put("directEchoFiltered", h.directEchoFiltered)
                    put("asn", h.asn ?: JSONObject.NULL)
                    put("ispOrOrg", h.ispOrOrg ?: JSONObject.NULL)
                    put("location", h.location ?: JSONObject.NULL)
                    put("isPrivateOrLocal", h.isPrivateOrLocal)
                    put("isDestination", h.isDestination)
                    put("statusNote", h.statusNote)
                }
            )
        }
        return arr.toString()
    }

    fun parseTracerouteHopsFromJson(rawJson: String): List<TracerouteHop> {
        return runCatching {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val probesArr = o.optJSONArray("probeRttsMs")
                    val probes = if (probesArr != null) {
                        (0 until probesArr.length()).map { idx ->
                            if (probesArr.isNull(idx)) null else probesArr.optDouble(idx)
                        }
                    } else emptyList()
                    fun optStr(k: String): String? = o.optString(k, "").ifBlank { null }.takeIf { it != "null" }
                    add(
                        TracerouteHop(
                            hop = o.optInt("hop", i + 1),
                            ip = optStr("ip"),
                            hostname = optStr("hostname"),
                            probeRttsMs = probes,
                            avgRttMs = if (o.isNull("avgRttMs")) null else o.optDouble("avgRttMs"),
                            minRttMs = if (o.isNull("minRttMs")) null else o.optDouble("minRttMs"),
                            maxRttMs = if (o.isNull("maxRttMs")) null else o.optDouble("maxRttMs"),
                            jitterMs = if (o.isNull("jitterMs")) null else o.optDouble("jitterMs"),
                            lossPercent = o.optInt("lossPercent", 100),
                            directEchoFiltered = o.optBoolean("directEchoFiltered", false),
                            asn = optStr("asn"),
                            ispOrOrg = optStr("ispOrOrg"),
                            location = optStr("location"),
                            isPrivateOrLocal = o.optBoolean("isPrivateOrLocal", false),
                            isDestination = o.optBoolean("isDestination", false),
                            statusNote = o.optString("statusNote", "Timeout")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun exportDnsRecordsAsJson(records: List<DnsRecordItem>): String {
        val arr = JSONArray()
        records.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("resolverName", r.resolverName)
                    put("name", r.name)
                    put("type", r.type)
                    put("ttl", r.ttl)
                    put("value", r.value)
                    put("queryTimeMs", r.queryTimeMs)
                }
            )
        }
        return arr.toString()
    }

    fun parseDnsRecordsFromJson(rawJson: String): List<DnsRecordItem> {
        return runCatching {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        DnsRecordItem(
                            resolverName = o.optString("resolverName", ""),
                            name = o.optString("name", ""),
                            type = o.optString("type", ""),
                            ttl = o.optInt("ttl", 0),
                            value = o.optString("value", ""),
                            queryTimeMs = o.optLong("queryTimeMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun exportStringMapAsJson(map: Map<String, String>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    fun parseStringMapFromJson(rawJson: String): Map<String, String> {
        return runCatching {
            val obj = JSONObject(rawJson)
            val result = linkedMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                result[k] = obj.optString(k, "")
            }
            result
        }.getOrDefault(emptyMap())
    }
}
