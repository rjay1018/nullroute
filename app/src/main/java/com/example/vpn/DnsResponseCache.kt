package com.example.vpn

/**
 * Thread-safe bounded LRU cache for allowed upstream DNS responses.
 * Reduces repeat lookup latency and battery usage inside the local VPN tunnel.
 */
class DnsResponseCache(
    private val maxEntries: Int = 256,
    private val defaultTtlMs: Long = 45_000L,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {

    private data class CacheEntry(
        val rawDnsResponse: ByteArray,
        val expiresAtMs: Long
    )

    private val lock = Any()
    private val map = object : LinkedHashMap<String, CacheEntry>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean {
            return size > maxEntries
        }
    }

    fun get(domain: String, queryType: Int, transactionId: Int): ByteArray? {
        val key = buildKey(domain, queryType)
        val now = nowProvider()
        val payload = synchronized(lock) {
            val entry = map[key] ?: return null
            if (now >= entry.expiresAtMs) {
                map.remove(key)
                return null
            }
            entry.rawDnsResponse
        }
        return DnsPacketEngine.rewriteDnsTransactionId(payload, transactionId)
    }

    fun put(domain: String, queryType: Int, rawDnsResponse: ByteArray, ttlMs: Long = defaultTtlMs) {
        if (rawDnsResponse.size < 12) return
        // Only cache NOERROR responses (RCODE == 0)
        val rcode = rawDnsResponse[3].toInt() and 0x0F
        if (rcode != 0) return

        val clampedTtl = ttlMs.coerceIn(5_000L, 120_000L)
        val key = buildKey(domain, queryType)
        val expiresAt = nowProvider() + clampedTtl
        synchronized(lock) {
            map[key] = CacheEntry(
                rawDnsResponse = rawDnsResponse.copyOf(),
                expiresAtMs = expiresAt
            )
        }
    }

    fun clear() {
        synchronized(lock) {
            map.clear()
        }
    }

    private fun buildKey(domain: String, queryType: Int): String = "${domain.lowercase()}:$queryType"
}
