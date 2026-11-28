package com.example.vpn

import com.example.data.local.BlockResponseMode

enum class IpVersion {
    IPV4,
    IPV6
}

data class ParsedDnsQuery(
    val ipVersion: IpVersion,
    val sourceIp: ByteArray,
    val destIp: ByteArray,
    val sourcePort: Int,
    val destPort: Int,
    val transactionId: Int,
    val flags: Int,
    val domain: String,
    val queryType: Int,
    val queryClass: Int,
    val rawDnsPayload: ByteArray,
    val questionBytes: ByteArray
) {
    val queryTypeLabel: String
        get() = when (queryType) {
            TYPE_A -> "A"
            TYPE_NS -> "NS"
            TYPE_CNAME -> "CNAME"
            TYPE_PTR -> "PTR"
            TYPE_MX -> "MX"
            TYPE_TXT -> "TXT"
            TYPE_AAAA -> "AAAA"
            TYPE_SRV -> "SRV"
            TYPE_SVCB -> "SVCB"
            TYPE_HTTPS -> "HTTPS"
            else -> "T$queryType"
        }

    companion object {
        const val TYPE_A = 1
        const val TYPE_NS = 2
        const val TYPE_CNAME = 5
        const val TYPE_PTR = 12
        const val TYPE_MX = 15
        const val TYPE_TXT = 16
        const val TYPE_AAAA = 28
        const val TYPE_SRV = 33
        const val TYPE_SVCB = 64
        const val TYPE_HTTPS = 65
    }
}

/**
 * Dual-stack IPv4 & IPv6 UDP/53 DNS packet parser and builder for local TUN sinkholing.
 * Handles IPv4 header checksums and mandatory RFC 8200 IPv6 UDP pseudo-header checksums.
 */
object DnsPacketEngine {

    private const val IPV4_MIN_HEADER_LEN = 20
    private const val IPV6_HEADER_LEN = 40
    private const val UDP_HEADER_LEN = 8
    private const val DNS_HEADER_LEN = 12
    private const val PROTOCOL_UDP = 17
    private const val DNS_PORT = 53

    fun parseDnsQueryPacket(packet: ByteArray, length: Int): ParsedDnsQuery? {
        if (length < 1) return null
        return when ((packet[0].toInt() ushr 4) and 0x0F) {
            4 -> parseIpv4UdpDnsQuery(packet, length)
            6 -> parseIpv6UdpDnsQuery(packet, length)
            else -> null
        }
    }

    fun parseIpv4UdpDnsQuery(packet: ByteArray, length: Int): ParsedDnsQuery? {
        if (length < IPV4_MIN_HEADER_LEN + UDP_HEADER_LEN + DNS_HEADER_LEN) return null

        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null

        val ihlBytes = (packet[0].toInt() and 0x0F) * 4
        if (ihlBytes < IPV4_MIN_HEADER_LEN || length < ihlBytes + UDP_HEADER_LEN + DNS_HEADER_LEN) {
            return null
        }

        val protocol = packet[9].toInt() and 0xFF
        if (protocol != PROTOCOL_UDP) return null

        val sourceIp = packet.copyOfRange(12, 16)
        val destIp = packet.copyOfRange(16, 20)
        return parseUdpAndDns(
            ipVersion = IpVersion.IPV4,
            sourceIp = sourceIp,
            destIp = destIp,
            packet = packet,
            udpOffset = ihlBytes,
            packetLength = length
        )
    }

    fun parseIpv6UdpDnsQuery(packet: ByteArray, length: Int): ParsedDnsQuery? {
        if (length < IPV6_HEADER_LEN + UDP_HEADER_LEN + DNS_HEADER_LEN) return null

        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 6) return null

        val nextHeader = packet[6].toInt() and 0xFF
        if (nextHeader != PROTOCOL_UDP) return null

        val sourceIp = packet.copyOfRange(8, 24)
        val destIp = packet.copyOfRange(24, 40)
        return parseUdpAndDns(
            ipVersion = IpVersion.IPV6,
            sourceIp = sourceIp,
            destIp = destIp,
            packet = packet,
            udpOffset = IPV6_HEADER_LEN,
            packetLength = length
        )
    }

    private fun parseUdpAndDns(
        ipVersion: IpVersion,
        sourceIp: ByteArray,
        destIp: ByteArray,
        packet: ByteArray,
        udpOffset: Int,
        packetLength: Int
    ): ParsedDnsQuery? {
        val sourcePort = readUInt16(packet, udpOffset)
        val destPort = readUInt16(packet, udpOffset + 2)
        if (destPort != DNS_PORT) return null

        val udpLength = readUInt16(packet, udpOffset + 4)
        val dnsOffset = udpOffset + UDP_HEADER_LEN
        val dnsLength = minOf(packetLength - dnsOffset, udpLength - UDP_HEADER_LEN)
        if (dnsLength < DNS_HEADER_LEN) return null

        val dnsPayload = packet.copyOfRange(dnsOffset, dnsOffset + dnsLength)
        val transactionId = readUInt16(dnsPayload, 0)
        val flags = readUInt16(dnsPayload, 2)
        val isResponse = (flags and 0x8000) != 0
        if (isResponse) return null

        val qdCount = readUInt16(dnsPayload, 4)
        if (qdCount < 1) return null

        val parsedName = parseDomainName(dnsPayload, DNS_HEADER_LEN) ?: return null
        val qTypeOffset = parsedName.nextOffset
        if (qTypeOffset + 4 > dnsPayload.size) return null

        val queryType = readUInt16(dnsPayload, qTypeOffset)
        val queryClass = readUInt16(dnsPayload, qTypeOffset + 2)
        val questionEnd = qTypeOffset + 4
        val questionBytes = dnsPayload.copyOfRange(DNS_HEADER_LEN, questionEnd)

        return ParsedDnsQuery(
            ipVersion = ipVersion,
            sourceIp = sourceIp,
            destIp = destIp,
            sourcePort = sourcePort,
            destPort = destPort,
            transactionId = transactionId,
            flags = flags,
            domain = parsedName.domain.lowercase(),
            queryType = queryType,
            queryClass = queryClass,
            rawDnsPayload = dnsPayload,
            questionBytes = questionBytes
        )
    }

    fun buildBlockedDnsResponse(query: ParsedDnsQuery, mode: BlockResponseMode): ByteArray {
        val rdBit = query.flags and 0x0100
        val includeZeroAnswer = mode == BlockResponseMode.NULL_ROUTE &&
            (query.queryType == ParsedDnsQuery.TYPE_A || query.queryType == ParsedDnsQuery.TYPE_AAAA)

        val rcode = if (mode == BlockResponseMode.NXDOMAIN) 3 else 0
        val responseFlags = 0x8000 or rdBit or 0x0080 or rcode

        val answerLen = when {
            !includeZeroAnswer -> 0
            query.queryType == ParsedDnsQuery.TYPE_A -> 16
            query.queryType == ParsedDnsQuery.TYPE_AAAA -> 28
            else -> 0
        }

        val dnsResponse = ByteArray(DNS_HEADER_LEN + query.questionBytes.size + answerLen)
        writeUInt16(dnsResponse, 0, query.transactionId)
        writeUInt16(dnsResponse, 2, responseFlags)
        writeUInt16(dnsResponse, 4, 1)
        writeUInt16(dnsResponse, 6, if (includeZeroAnswer) 1 else 0)
        writeUInt16(dnsResponse, 8, 0)
        writeUInt16(dnsResponse, 10, 0)

        System.arraycopy(query.questionBytes, 0, dnsResponse, DNS_HEADER_LEN, query.questionBytes.size)

        if (includeZeroAnswer) {
            val ansOffset = DNS_HEADER_LEN + query.questionBytes.size
            dnsResponse[ansOffset] = 0xC0.toByte()
            dnsResponse[ansOffset + 1] = 0x0C.toByte()
            writeUInt16(dnsResponse, ansOffset + 2, query.queryType)
            writeUInt16(dnsResponse, ansOffset + 4, query.queryClass)
            writeUInt32(dnsResponse, ansOffset + 6, 60)
            val rdLength = if (query.queryType == ParsedDnsQuery.TYPE_A) 4 else 16
            writeUInt16(dnsResponse, ansOffset + 10, rdLength)
        }

        return wrapDnsResponse(query, dnsResponse, dnsResponse.size)
    }

    /**
     * Builds a DNS SERVFAIL (RCODE=2) reply when upstream DNS servers are unreachable
     * so apps fail cleanly without waiting for long socket retry timeouts.
     */
    fun buildServFailDnsResponse(query: ParsedDnsQuery): ByteArray {
        val rdBit = query.flags and 0x0100
        val responseFlags = 0x8000 or rdBit or 0x0080 or 2 // QR=1, RD, RA=1, RCODE=SERVFAIL

        val dnsResponse = ByteArray(DNS_HEADER_LEN + query.questionBytes.size)
        writeUInt16(dnsResponse, 0, query.transactionId)
        writeUInt16(dnsResponse, 2, responseFlags)
        writeUInt16(dnsResponse, 4, 1)
        writeUInt16(dnsResponse, 6, 0)
        writeUInt16(dnsResponse, 8, 0)
        writeUInt16(dnsResponse, 10, 0)
        System.arraycopy(query.questionBytes, 0, dnsResponse, DNS_HEADER_LEN, query.questionBytes.size)

        return wrapDnsResponse(query, dnsResponse, dnsResponse.size)
    }

    fun rewriteDnsTransactionId(dnsPayload: ByteArray, newTransactionId: Int): ByteArray {
        val copy = dnsPayload.copyOf()
        if (copy.size >= 2) {
            writeUInt16(copy, 0, newTransactionId)
        }
        return copy
    }

    fun wrapDnsResponse(
        query: ParsedDnsQuery,
        dnsPayload: ByteArray,
        dnsPayloadLength: Int
    ): ByteArray = when (query.ipVersion) {
        IpVersion.IPV4 -> wrapDnsResponseInIpv4Udp(query, dnsPayload, dnsPayloadLength)
        IpVersion.IPV6 -> wrapDnsResponseInIpv6Udp(query, dnsPayload, dnsPayloadLength)
    }

    fun wrapDnsResponseInIpv4Udp(
        query: ParsedDnsQuery,
        dnsPayload: ByteArray,
        dnsPayloadLength: Int
    ): ByteArray {
        val totalLen = IPV4_MIN_HEADER_LEN + UDP_HEADER_LEN + dnsPayloadLength
        val out = ByteArray(totalLen)

        out[0] = 0x45.toByte()
        out[1] = 0x00
        writeUInt16(out, 2, totalLen)
        writeUInt16(out, 4, query.transactionId)
        writeUInt16(out, 6, 0x4000)
        out[8] = 64.toByte()
        out[9] = PROTOCOL_UDP.toByte()
        System.arraycopy(query.destIp, 0, out, 12, 4)
        System.arraycopy(query.sourceIp, 0, out, 16, 4)

        val ipChecksum = computeIpv4HeaderChecksum(out, IPV4_MIN_HEADER_LEN)
        writeUInt16(out, 10, ipChecksum)

        val udpOffset = IPV4_MIN_HEADER_LEN
        writeUInt16(out, udpOffset, query.destPort)
        writeUInt16(out, udpOffset + 2, query.sourcePort)
        writeUInt16(out, udpOffset + 4, UDP_HEADER_LEN + dnsPayloadLength)
        writeUInt16(out, udpOffset + 6, 0) // Valid for UDP over IPv4 (RFC 768)

        System.arraycopy(dnsPayload, 0, out, udpOffset + UDP_HEADER_LEN, dnsPayloadLength)
        return out
    }

    fun wrapDnsResponseInIpv6Udp(
        query: ParsedDnsQuery,
        dnsPayload: ByteArray,
        dnsPayloadLength: Int
    ): ByteArray {
        val udpLength = UDP_HEADER_LEN + dnsPayloadLength
        val totalLen = IPV6_HEADER_LEN + udpLength
        val out = ByteArray(totalLen)

        // IPv6 Header (40 bytes): Version=6, Traffic Class=0, Flow Label=0
        out[0] = 0x60.toByte()
        out[1] = 0x00
        out[2] = 0x00
        out[3] = 0x00
        writeUInt16(out, 4, udpLength) // Payload length
        out[6] = PROTOCOL_UDP.toByte() // Next Header = UDP
        out[7] = 64.toByte() // Hop Limit
        // Swap Source <-> Dest 16-byte IPv6 addresses
        System.arraycopy(query.destIp, 0, out, 8, 16)
        System.arraycopy(query.sourceIp, 0, out, 24, 16)

        val udpOffset = IPV6_HEADER_LEN
        writeUInt16(out, udpOffset, query.destPort)
        writeUInt16(out, udpOffset + 2, query.sourcePort)
        writeUInt16(out, udpOffset + 4, udpLength)
        writeUInt16(out, udpOffset + 6, 0)
        System.arraycopy(dnsPayload, 0, out, udpOffset + UDP_HEADER_LEN, dnsPayloadLength)

        val udpChecksum = computeIpv6UdpChecksum(
            srcIp = query.destIp,
            dstIp = query.sourceIp,
            udpPacket = out,
            udpOffset = udpOffset,
            udpLength = udpLength
        )
        writeUInt16(out, udpOffset + 6, udpChecksum)
        return out
    }

    internal fun computeIpv6UdpChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        udpPacket: ByteArray,
        udpOffset: Int,
        udpLength: Int
    ): Int {
        var sum = 0L

        // Pseudo-header: source IPv6 (16 bytes) + dest IPv6 (16 bytes)
        for (i in 0 until 16 step 2) {
            sum += readUInt16(srcIp, i)
            sum += readUInt16(dstIp, i)
        }
        // Pseudo-header: upper-layer packet length (32-bit) + Next Header (17)
        sum += (udpLength ushr 16) and 0xFFFF
        sum += udpLength and 0xFFFF
        sum += PROTOCOL_UDP

        // UDP header + payload (checksum field at udpOffset + 6 is already 0)
        var i = 0
        while (i + 1 < udpLength) {
            if (i != 6) {
                sum += readUInt16(udpPacket, udpOffset + i)
            }
            i += 2
        }
        if (i < udpLength) {
            sum += (udpPacket[udpOffset + i].toInt() and 0xFF) shl 8
        }

        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFFL) + (sum ushr 16)
        }
        val result = (sum.inv() and 0xFFFFL).toInt()
        return if (result == 0) 0xFFFF else result
    }

    private data class ParsedName(val domain: String, val nextOffset: Int)

    private fun parseDomainName(dns: ByteArray, startOffset: Int): ParsedName? {
        val labels = StringBuilder()
        var offset = startOffset
        var jumped = false
        var endOffset = startOffset
        var steps = 0

        while (offset < dns.size && steps < 128) {
            steps++
            val len = dns[offset].toInt() and 0xFF
            if (len == 0) {
                if (!jumped) {
                    endOffset = offset + 1
                }
                break
            }
            if ((len and 0xC0) == 0xC0) {
                if (offset + 1 >= dns.size) return null
                val pointer = ((len and 0x3F) shl 8) or (dns[offset + 1].toInt() and 0xFF)
                if (pointer >= dns.size) return null
                if (!jumped) {
                    endOffset = offset + 2
                    jumped = true
                }
                offset = pointer
                continue
            }
            if ((len and 0xC0) != 0) return null
            offset++
            if (offset + len > dns.size) return null
            if (labels.isNotEmpty()) labels.append('.')
            for (i in 0 until len) {
                val c = (dns[offset + i].toInt() and 0xFF).toChar()
                labels.append(c)
            }
            offset += len
        }

        if (labels.isEmpty() || endOffset <= startOffset) return null
        return ParsedName(domain = labels.toString(), nextOffset = endOffset)
    }

    internal fun computeIpv4HeaderChecksum(header: ByteArray, length: Int): Int {
        var sum = 0L
        var i = 0
        while (i < length) {
            if (i != 10) {
                val word = ((header[i].toInt() and 0xFF) shl 8) or (header[i + 1].toInt() and 0xFF)
                sum += word
            }
            i += 2
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFFL) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFFL).toInt()
    }

    private fun readUInt16(buf: ByteArray, offset: Int): Int {
        return ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
    }

    private fun writeUInt16(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 1] = (value and 0xFF).toByte()
    }

    private fun writeUInt32(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 24) and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        buf[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 3] = (value and 0xFF).toByte()
    }
}
