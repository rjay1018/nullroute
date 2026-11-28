package com.example

import com.example.data.blocklist.BlocklistEngine
import com.example.data.blocklist.BuiltInBlocklists
import com.example.data.blocklist.FilterCategories
import com.example.data.blocklist.HostsParser
import com.example.data.local.BlockResponseMode
import com.example.data.local.DomainOverrideEntity
import com.example.data.local.OverrideAction
import com.example.vpn.DnsPacketEngine
import com.example.vpn.DnsResponseCache
import com.example.vpn.IpVersion
import com.example.vpn.ParsedDnsQuery
import com.example.vpn.UidBypassRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress

class DnsEngineUnitTest {

    @Test
    fun parseAndBuildNullRouteIpv4DnsPacket() {
        val dnsQuery = buildDnsQueryBytes("pagead2.googlesyndication.com", qType = 1)
        val ipv4Packet = wrapInIpv4Udp(
            srcIp = byteArrayOf(10, 111, 222.toByte(), 1),
            dstIp = byteArrayOf(10, 111, 222.toByte(), 2),
            srcPort = 51234,
            dstPort = 53,
            payload = dnsQuery
        )

        val parsed = DnsPacketEngine.parseDnsQueryPacket(ipv4Packet, ipv4Packet.size)
        assertNotNull(parsed)
        assertEquals(IpVersion.IPV4, parsed!!.ipVersion)
        assertEquals("pagead2.googlesyndication.com", parsed.domain)
        assertEquals(ParsedDnsQuery.TYPE_A, parsed.queryType)
        assertEquals("A", parsed.queryTypeLabel)

        val reply = DnsPacketEngine.buildBlockedDnsResponse(parsed, BlockResponseMode.NULL_ROUTE)
        assertEquals(10.toByte(), reply[12])
        assertEquals(2.toByte(), reply[15])
        assertEquals(10.toByte(), reply[16])
        assertEquals(1.toByte(), reply[19])

        val replySrcPort = ((reply[20].toInt() and 0xFF) shl 8) or (reply[21].toInt() and 0xFF)
        val replyDstPort = ((reply[22].toInt() and 0xFF) shl 8) or (reply[23].toInt() and 0xFF)
        assertEquals(53, replySrcPort)
        assertEquals(51234, replyDstPort)

        var sum = 0L
        for (i in 0 until 20 step 2) {
            sum += ((reply[i].toInt() and 0xFF) shl 8) or (reply[i + 1].toInt() and 0xFF)
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFFL) + (sum ushr 16)
        }
        assertEquals(0xFFFFL, sum)

        val dnsFlags = ((reply[30].toInt() and 0xFF) shl 8) or (reply[31].toInt() and 0xFF)
        assertTrue((dnsFlags and 0x8000) != 0)
        assertEquals(0, dnsFlags and 0x000F)
        val anCount = ((reply[34].toInt() and 0xFF) shl 8) or (reply[35].toInt() and 0xFF)
        assertEquals(1, anCount)
        for (b in reply.takeLast(4)) {
            assertEquals(0.toByte(), b)
        }
    }

    @Test
    fun parseAndBuildNullRouteIpv6DnsPacketWithValidChecksum() {
        val srcIpv6 = InetAddress.getByName("fd00:1:fd00:1::1").address
        val dstIpv6 = InetAddress.getByName("fd00:1:fd00:1::2").address
        val dnsQuery = buildDnsQueryBytes("ads.applovin.com", qType = ParsedDnsQuery.TYPE_AAAA)
        val ipv6Packet = wrapInIpv6Udp(
            srcIp = srcIpv6,
            dstIp = dstIpv6,
            srcPort = 54321,
            dstPort = 53,
            payload = dnsQuery
        )

        val parsed = DnsPacketEngine.parseDnsQueryPacket(ipv6Packet, ipv6Packet.size)
        assertNotNull(parsed)
        assertEquals(IpVersion.IPV6, parsed!!.ipVersion)
        assertEquals("ads.applovin.com", parsed.domain)
        assertEquals(ParsedDnsQuery.TYPE_AAAA, parsed.queryType)

        val reply = DnsPacketEngine.buildBlockedDnsResponse(parsed, BlockResponseMode.NULL_ROUTE)
        assertEquals(6, (reply[0].toInt() ushr 4) and 0x0F)
        assertEquals(17, reply[6].toInt() and 0xFF)

        val udpLength = ((reply[4].toInt() and 0xFF) shl 8) or (reply[5].toInt() and 0xFF)
        val checksum = ((reply[46].toInt() and 0xFF) shl 8) or (reply[47].toInt() and 0xFF)
        assertTrue("IPv6 UDP checksum must be non-zero per RFC 8200", checksum != 0)

        // Verify IPv6 UDP checksum matches recomputation
        val expectedChecksum = DnsPacketEngine.computeIpv6UdpChecksum(
            srcIp = reply.copyOfRange(8, 24),
            dstIp = reply.copyOfRange(24, 40),
            udpPacket = reply,
            udpOffset = 40,
            udpLength = udpLength
        )
        assertEquals(expectedChecksum, checksum)

        // Last 16 bytes should be :: (all zeros)
        for (b in reply.takeLast(16)) {
            assertEquals(0.toByte(), b)
        }
    }

    @Test
    fun buildNxdomainAndServFailResponsesSetExpectedRcodes() {
        val dnsQuery = buildDnsQueryBytes("doubleclick.net", qType = 1)
        val ipv4Packet = wrapInIpv4Udp(
            srcIp = byteArrayOf(10, 111, 222.toByte(), 1),
            dstIp = byteArrayOf(10, 111, 222.toByte(), 2),
            srcPort = 43210,
            dstPort = 53,
            payload = dnsQuery
        )

        val parsed = DnsPacketEngine.parseIpv4UdpDnsQuery(ipv4Packet, ipv4Packet.size)!!

        val nxReply = DnsPacketEngine.buildBlockedDnsResponse(parsed, BlockResponseMode.NXDOMAIN)
        val nxFlags = ((nxReply[30].toInt() and 0xFF) shl 8) or (nxReply[31].toInt() and 0xFF)
        assertEquals(3, nxFlags and 0x000F)

        val servFailReply = DnsPacketEngine.buildServFailDnsResponse(parsed)
        val sfFlags = ((servFailReply[30].toInt() and 0xFF) shl 8) or (servFailReply[31].toInt() and 0xFF)
        assertEquals(2, sfFlags and 0x000F)
    }

    @Test
    fun dnsResponseCacheRewritesTransactionIdAndRespectsTtl() {
        var fakeClock = 1_000L
        val cache = DnsResponseCache(maxEntries = 16, defaultTtlMs = 10_000L, nowProvider = { fakeClock })

        val sampleReply = byteArrayOf(
            0x11, 0x22, 0x81.toByte(), 0x80.toByte(), // TxId=0x1122, NOERROR
            0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00
        )
        cache.put("example.com", ParsedDnsQuery.TYPE_A, sampleReply, ttlMs = 10_000L)

        val hit = cache.get("EXAMPLE.COM", ParsedDnsQuery.TYPE_A, transactionId = 0xABCD)
        assertNotNull(hit)
        assertEquals(0xAB.toByte(), hit!![0])
        assertEquals(0xCD.toByte(), hit[1])

        // Advance past TTL -> must expire
        fakeClock += 11_000L
        assertNull(cache.get("example.com", ParsedDnsQuery.TYPE_A, transactionId = 0xABCD))
    }

    @Test
    fun blocklistEngineRespectsSubdomainsAndAllowlistPrecedence() {
        val engine = BlocklistEngine()
        engine.updateRules(
            customAllowlist = setOf("safe.doubleclick.net"),
            customBlocklist = setOf("custom-ads.test"),
            enabledLists = listOf(
                Triple("Core Ads", FilterCategories.ADS, BuiltInBlocklists.adDomains)
            )
        )

        assertTrue(engine.evaluate("sub.googleads.g.doubleclick.net").isBlocked)
        assertTrue(engine.evaluate("banner.custom-ads.test").isBlocked)
        assertFalse(engine.evaluate("safe.doubleclick.net").isBlocked)
        assertFalse(engine.evaluate("sub.safe.doubleclick.net").isBlocked)
        assertFalse(engine.evaluate("example.com").isBlocked)
    }

    @Test
    fun domainOverrideExactSubdomainAndPausedStateTest() {
        val engine = BlocklistEngine()
        val overrides = listOf(
            DomainOverrideEntity(
                domain = "api.doubleclick.net",
                action = OverrideAction.ALLOW,
                matchSubdomains = false,
                isEnabled = true,
                note = "Exact allow only"
            ),
            DomainOverrideEntity(
                domain = "promo.example.test",
                action = OverrideAction.BLOCK,
                matchSubdomains = true,
                isEnabled = true,
                note = "Block all subdomains"
            ),
            DomainOverrideEntity(
                domain = "paused.example.test",
                action = OverrideAction.BLOCK,
                matchSubdomains = true,
                isEnabled = false,
                note = "Paused rule"
            )
        )

        engine.updateRulesWithOverrides(
            overrides = overrides,
            enabledLists = listOf(Triple("Core Ads", FilterCategories.ADS, BuiltInBlocklists.adDomains))
        )

        assertFalse(engine.evaluate("api.doubleclick.net").isBlocked)
        assertTrue(engine.evaluate("sub.api.doubleclick.net").isBlocked)
        assertTrue(engine.evaluate("promo.example.test").isBlocked)
        assertTrue(engine.evaluate("cdn.promo.example.test").isBlocked)
        assertFalse(engine.evaluate("paused.example.test").isBlocked)
    }

    @Test
    fun hostsParserHandlesHostsAdblockAndPlainFormats() {
        val sample = """
            # Comment line
            127.0.0.1 localhost
            0.0.0.0 ads.example.com
            127.0.0.1 tracker.mobile.io # inline comment
            ||metrics.sdk.net^
            @@||allowed.example.com^
            plain.adserver.org
        """.trimIndent()

        val parsed = HostsParser.parse(sample)
        assertEquals(
            listOf("ads.example.com", "tracker.mobile.io", "metrics.sdk.net", "plain.adserver.org"),
            parsed
        )
    }

    @Test
    fun uidBypassRegistryChecksBypassedUidsAndResolvesLabels() {
        val registry = UidBypassRegistry()
        registry.updateInstalledUidLabels(
            mapOf(
                10123 to "Browser",
                10456 to "Banking App",
                -1 to "Invalid"
            )
        )

        assertFalse(registry.isUidBypassed(10123))
        assertFalse(registry.isUidBypassed(10456))
        assertFalse(registry.isUidBypassed(-1))
        assertEquals("Browser", registry.resolveAppLabel(10123))
        assertNull(registry.resolveAppLabel(-1))

        // Bypass Banking App (UID 10456) and ignore invalid negative UID
        registry.updateBypassedUids(mapOf(10456 to "Banking App", -1 to "Invalid"))
        assertTrue(registry.isUidBypassed(10456))
        assertFalse(registry.isUidBypassed(10123))
        assertFalse(registry.isUidBypassed(-1))
        assertEquals(setOf(10456), registry.bypassedUidSetFlow.value)
        assertEquals("Banking App", registry.resolveAppLabel(10456))

        // Re-enable filtering for all apps
        registry.updateBypassedUids(emptyMap())
        assertFalse(registry.isUidBypassed(10456))
        assertEquals(emptySet<Int>(), registry.bypassedUidSetFlow.value)
        assertEquals("Banking App", registry.resolveAppLabel(10456))
    }

    private fun buildDnsQueryBytes(domain: String, qType: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        domain.split('.').forEach { label ->
            val bytes = label.toByteArray(Charsets.US_ASCII)
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0x00)
        out.write(byteArrayOf(0x00, qType.toByte(), 0x00, 0x01))
        return out.toByteArray()
    }

    private fun wrapInIpv4Udp(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray
    ): ByteArray {
        val totalLen = 20 + 8 + payload.size
        val out = ByteArray(totalLen)
        out[0] = 0x45.toByte()
        out[2] = ((totalLen ushr 8) and 0xFF).toByte()
        out[3] = (totalLen and 0xFF).toByte()
        out[8] = 64
        out[9] = 17
        System.arraycopy(srcIp, 0, out, 12, 4)
        System.arraycopy(dstIp, 0, out, 16, 4)
        out[20] = ((srcPort ushr 8) and 0xFF).toByte()
        out[21] = (srcPort and 0xFF).toByte()
        out[22] = ((dstPort ushr 8) and 0xFF).toByte()
        out[23] = (dstPort and 0xFF).toByte()
        val udpLen = 8 + payload.size
        out[24] = ((udpLen ushr 8) and 0xFF).toByte()
        out[25] = (udpLen and 0xFF).toByte()
        System.arraycopy(payload, 0, out, 28, payload.size)
        return out
    }

    private fun wrapInIpv6Udp(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray
    ): ByteArray {
        val udpLen = 8 + payload.size
        val out = ByteArray(40 + udpLen)
        out[0] = 0x60.toByte()
        out[4] = ((udpLen ushr 8) and 0xFF).toByte()
        out[5] = (udpLen and 0xFF).toByte()
        out[6] = 17
        out[7] = 64
        System.arraycopy(srcIp, 0, out, 8, 16)
        System.arraycopy(dstIp, 0, out, 24, 16)
        out[40] = ((srcPort ushr 8) and 0xFF).toByte()
        out[41] = (srcPort and 0xFF).toByte()
        out[42] = ((dstPort ushr 8) and 0xFF).toByte()
        out[43] = (dstPort and 0xFF).toByte()
        out[44] = ((udpLen ushr 8) and 0xFF).toByte()
        out[45] = (udpLen and 0xFF).toByte()
        System.arraycopy(payload, 0, out, 48, payload.size)
        return out
    }
}
