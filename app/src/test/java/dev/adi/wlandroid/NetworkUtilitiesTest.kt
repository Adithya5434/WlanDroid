package dev.adi.wlandroid

import dev.adi.wlandroid.core.model.AppSettings
import dev.adi.wlandroid.core.model.AppThemeMode
import dev.adi.wlandroid.core.model.PortPreset
import dev.adi.wlandroid.core.model.ProxyType
import dev.adi.wlandroid.core.network.DiagnosticsEngine
import dev.adi.wlandroid.core.network.LanScannerEngine
import dev.adi.wlandroid.core.network.NetworkInfoProvider
import dev.adi.wlandroid.core.network.PortScannerEngine
import dev.adi.wlandroid.core.network.UtilitiesEngine
import dev.adi.wlandroid.core.network.WebDnsEngine
import dev.adi.wlandroid.core.network.WifiCellularEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkUtilitiesTest {

    @Test
    fun subnetCalculatorComputesCidr24Correctly() {
        val calc = UtilitiesEngine.calculateIpv4Subnet("192.168.1.45/24").getOrThrow()
        assertEquals("192.168.1.0", calc.networkAddress)
        assertEquals("192.168.1.255", calc.broadcastAddress)
        assertEquals("255.255.255.0", calc.netmask)
        assertEquals("192.168.1.1", calc.firstUsable)
        assertEquals("192.168.1.254", calc.lastUsable)
        assertEquals(254L, calc.usableHosts)
        assertTrue(calc.isPrivate)
    }

    @Test
    fun customPortSpecParsesRangesAndSingles() {
        val ports = PortScannerEngine.parseCustomPorts("22, 80, 443, 8000-8002, 80")
        assertEquals(listOf(22, 80, 443, 8000, 8001, 8002), ports)
    }

    @Test
    fun fullPortPresetCovers65535Ports() {
        val ports = PortScannerEngine.resolvePortList(PortPreset.FULL, "")
        assertEquals(65535, ports.size)
        assertEquals(1, ports.first())
        assertEquals(65535, ports.last())
    }

    @Test
    fun cidrHostExpansionGeneratesExpectedRange() {
        val hosts = NetworkInfoProvider.expandTargetHosts("10.0.0.0/29")
        assertEquals(6, hosts.size)
        assertEquals("10.0.0.1", hosts.first())
        assertEquals("10.0.0.6", hosts.last())
    }

    @Test
    fun traceroutePublicIpClassificationIsAccurate() {
        assertFalse(DiagnosticsEngine.isPublicIp("10.134.115.129"))
        assertFalse(DiagnosticsEngine.isPublicIp("192.168.1.1"))
        assertFalse(DiagnosticsEngine.isPublicIp("172.16.0.1"))
        assertFalse(DiagnosticsEngine.isPublicIp("100.64.10.1"))
        assertFalse(DiagnosticsEngine.isPublicIp("255.0.0.3"))
        assertFalse(DiagnosticsEngine.isPublicIp("fe80::1"))
        assertTrue(DiagnosticsEngine.isPublicIp("1.1.1.1"))
        assertTrue(DiagnosticsEngine.isPublicIp("8.8.8.8"))
        assertTrue(DiagnosticsEngine.isPublicIp("2409:40f0:1142:7757::1"))
    }

    @Test
    fun tracerouteProbeParserExtractsHopsAndTimeouts() {
        val ttlSample = """
            PING 1.1.1.1 (1.1.1.1) 56(84) bytes of data.
            From 10.134.115.129: icmp_seq=1 Time to live exceeded
        """.trimIndent()
        val parsedHop = DiagnosticsEngine.parseTtlProbeOutput(1, "1.1.1.1", ttlSample, 14.2)
        assertEquals("10.134.115.129", parsedHop.hopIp)
        assertFalse(parsedHop.reachedDestination)

        val destSample = """
            PING 1.1.1.1 (1.1.1.1) 56(84) bytes of data.
            64 bytes from 1.1.1.1: icmp_seq=1 ttl=53 time=30.6 ms
        """.trimIndent()
        val parsedDest = DiagnosticsEngine.parseTtlProbeOutput(11, "1.1.1.1", destSample, 35.0)
        assertEquals("1.1.1.1", parsedDest.hopIp)
        assertTrue(parsedDest.reachedDestination)
        assertEquals(30.6, parsedDest.exactRttMs ?: 0.0, 0.01)

        val timeoutSample = "1 packets transmitted, 0 received, 100% packet loss"
        val parsedTimeout = DiagnosticsEngine.parseTtlProbeOutput(2, "1.1.1.1", timeoutSample, 1005.0)
        assertNull(parsedTimeout.hopIp)
        assertFalse(parsedTimeout.reachedDestination)
    }

    @Test
    fun tracerouteTargetSanitizerExtractsCleanHost() {
        assertEquals("cloudflare.com", DiagnosticsEngine.sanitizeTargetHost("https://cloudflare.com/dns-query"))
        assertEquals("1.1.1.1", DiagnosticsEngine.sanitizeTargetHost("1.1.1.1:443"))
        assertEquals("2606:4700:4700::1111", DiagnosticsEngine.sanitizeTargetHost("[2606:4700:4700::1111]:443"))
    }

    @Test
    fun appSettingsDefaultsMatchExpectedBalancedProfile() {
        val defaults = AppSettings()
        assertEquals(AppThemeMode.LIGHT, defaults.themeMode)
        assertFalse(defaults.compactDensity)
        assertTrue(defaults.showCopyToast)
        assertFalse(defaults.keepScreenOn)
        assertEquals("1.1.1.1", defaults.defaultPingHost)
        assertEquals(1, defaults.dashboardPingIntervalSec)
        assertEquals(60, defaults.defaultPingCount)
        assertTrue(defaults.lookupTracerouteGeo)
        assertEquals(24, defaults.lanConcurrency)
        assertEquals(200, defaults.lanTimeoutMs)
        assertEquals(48, defaults.portConcurrency)
        assertEquals(350, defaults.portTimeoutMs)
        assertTrue(defaults.grabPortBanners)
    }

    @Test
    fun wakeOnLanMagicPacketBuilds102BytesCleanly() {
        val normalized = UtilitiesEngine.normalizeMac("aa-bb-cc-dd-ee-ff")
        assertEquals("AA:BB:CC:DD:EE:FF", normalized)
        val packet = UtilitiesEngine.buildMagicPacket("AA:BB:CC:DD:EE:FF")
        assertEquals(102, packet.size)
        for (i in 0 until 6) {
            assertEquals(0xFF.toByte(), packet[i])
        }
        assertEquals(0xAA.toByte(), packet[6])
        assertEquals(0xFF.toByte(), packet[101])
        assertNull(UtilitiesEngine.normalizeMac("not-a-mac"))
    }

    @Test
    fun netBiosNbstatParserExtractsHostnameAndMac() {
        // Synthetic NBSTAT response: 12-byte header + 2-byte pointer (0xC00C) + 10-byte RR + 1 count + 18-byte name + 6-byte Unit ID MAC
        val packet = ByteArray(12 + 2 + 10 + 1 + 18 + 6)
        packet[12] = 0xC0.toByte()
        packet[13] = 0x0C.toByte()
        val rrStart = 24
        packet[rrStart] = 1 // numNames = 1
        "WORKSTATION-PC ".toByteArray(Charsets.US_ASCII).copyInto(packet, rrStart + 1)
        val macOffset = rrStart + 1 + 18
        val expectedMac = byteArrayOf(0xB8.toByte(), 0x27, 0xEB.toByte(), 0x11, 0x22, 0x33)
        expectedMac.copyInto(packet, macOffset)

        val parsed = LanScannerEngine.parseNetBiosNbstat(packet, packet.size)
        assertNotNull(parsed)
        assertEquals("WORKSTATION-PC", parsed?.name)
        assertEquals("B8:27:EB:11:22:33", parsed?.mac)

        assertTrue(LanScannerEngine.isValidNeighborIp("192.168.1.1"))
        assertTrue(LanScannerEngine.isValidNeighborIp("fe80::1"))
        assertFalse(LanScannerEngine.isValidNeighborIp("Cannot"))
    }

    @Test
    fun subnetGeneratorSplitsCidr24Into4QuarterSubnets() {
        assertEquals(26, UtilitiesEngine.prefixForSubnetCount(24, 4))
        val list = UtilitiesEngine.generateSubnets("192.168.1.45/24", 26).getOrThrow()
        assertEquals(4, list.size)
        assertEquals("192.168.1.0/26", list[0].cidr)
        assertEquals("192.168.1.1", list[0].firstUsable)
        assertEquals("192.168.1.62", list[0].lastUsable)
        assertEquals("192.168.1.63", list[0].broadcastAddress)
        assertEquals(62L, list[0].usableHosts)
        assertEquals("192.168.1.192/26", list[3].cidr)
        assertEquals("192.168.1.255", list[3].broadcastAddress)
    }

    @Test
    fun httpRedirectHelpersNormalizeUrlsAndCodes() {
        assertEquals("https://example.com", WebDnsEngine.normalizeHttpUrl("example.com"))
        assertEquals("http://example.com/a", WebDnsEngine.normalizeHttpUrl("  http://example.com/a  "))
        assertEquals("", WebDnsEngine.normalizeHttpUrl("not a url"))
        assertTrue(WebDnsEngine.isRedirectStatusCode(301))
        assertTrue(WebDnsEngine.isRedirectStatusCode(308))
        assertFalse(WebDnsEngine.isRedirectStatusCode(200))
        assertFalse(WebDnsEngine.isRedirectStatusCode(404))
    }

    @Test
    fun cellularBandLookupComputesLteAndNrFrequencies() {
        val b3 = WifiCellularEngine.lookupLteBandInfo(1300)
        assertNotNull(b3)
        assertEquals("B3 (1800 MHz)", b3?.band)
        assertEquals("FDD", b3?.duplex)
        assertEquals(1815.0, b3!!.freqDlMhz, 0.01)
        assertEquals(1720.0, b3.freqUlMhz, 0.01)

        val b40 = WifiCellularEngine.lookupLteBandInfo(38950)
        assertNotNull(b40)
        assertEquals("B40 (2300 MHz)", b40?.band)
        assertEquals("TDD", b40?.duplex)
        assertEquals(2330.0, b40!!.freqDlMhz, 0.01)
        assertEquals(2330.0, b40.freqUlMhz, 0.01)

        val n78 = WifiCellularEngine.lookupNrBandInfo(633334)
        assertNotNull(n78)
        assertEquals("n78 (3500 MHz)", n78?.band)
        assertEquals("TDD", n78?.duplex)
        assertEquals(3500.01, n78!!.freqDlMhz, 0.05)
    }

    @Test
    fun proxyInputParserExtractsSchemeCredentialsHostAndPort() {
        val simple = WebDnsEngine.parseProxyInput("192.168.1.5:8080")
        assertEquals("192.168.1.5", simple.host)
        assertEquals(8080, simple.port)
        assertEquals(null, simple.type)

        val socks = WebDnsEngine.parseProxyInput("socks5://alice:secret@proxy.example.com:1080/path")
        assertEquals(ProxyType.SOCKS5, socks.type)
        assertEquals("proxy.example.com", socks.host)
        assertEquals(1080, socks.port)
        assertEquals("alice", socks.username)
        assertEquals("secret", socks.password)

        val socks4 = WebDnsEngine.parseProxyInput("socks4://10.0.0.2:1081")
        assertEquals(ProxyType.SOCKS4, socks4.type)
        assertEquals("10.0.0.2", socks4.host)
        assertEquals(1081, socks4.port)
    }
}
