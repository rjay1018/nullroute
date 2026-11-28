package com.example.data.blocklist

import java.io.BufferedReader
import java.io.StringReader

object HostsParser {

    private val IGNORED_HOSTS = setOf(
        "localhost",
        "localhost.localdomain",
        "local",
        "broadcasthost",
        "ip6-localhost",
        "ip6-loopback",
        "ip6-localnet",
        "ip6-mcastprefix",
        "ip6-allnodes",
        "ip6-allrouters",
        "ip6-allhosts",
        "0.0.0.0"
    )

    private val DOMAIN_REGEX = Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+$")

    /**
     * Parses hosts format (`0.0.0.0 ad.example.com`), Adblock Plus (`||ad.example.com^`),
     * and plain domain-per-line lists into normalized lowercase domains.
     */
    fun parse(rawText: String, maxDomains: Int = 40_000): List<String> {
        val result = LinkedHashSet<String>()
        BufferedReader(StringReader(rawText)).use { reader ->
            var line = reader.readLine()
            while (line != null && result.size < maxDomains) {
                extractDomainFromLine(line)?.let { result.add(it) }
                line = reader.readLine()
            }
        }
        return result.toList()
    }

    fun normalizeUserDomain(input: String): String? {
        var cleaned = input.trim().lowercase()
        if (cleaned.isEmpty()) return null
        cleaned = cleaned
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("||")
            .substringBefore("/")
            .substringBefore("^")
            .substringBefore(":")
            .removePrefix("*.")
            .trim('.')
        return if (isValidDomain(cleaned)) cleaned else null
    }

    private fun extractDomainFromLine(rawLine: String): String? {
        var line = rawLine.trim()
        if (line.isEmpty() || line.startsWith("#") || line.startsWith("!") || line.startsWith("[")) {
            return null
        }
        // Strip inline comments
        val hashIndex = line.indexOf('#')
        if (hashIndex >= 0) {
            line = line.substring(0, hashIndex).trim()
        }
        if (line.isEmpty()) return null

        // Adblock Plus syntax: ||example.com^ or ||example.com^$third-party
        if (line.startsWith("||")) {
            val candidate = line.removePrefix("||")
                .substringBefore("^")
                .substringBefore("$")
                .substringBefore("/")
                .lowercase()
                .trim('.')
            return if (isValidDomain(candidate)) candidate else null
        }

        // Ignore allowlist exceptions or element hiding rules in ABP files
        if (line.startsWith("@@") || line.contains("##") || line.contains("#@#")) {
            return null
        }

        // Standard hosts format: "0.0.0.0 domain.com" or "127.0.0.1 domain.com"
        val parts = line.split(Regex("\\s+"))
        val candidate = when {
            parts.size >= 2 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1" || parts[0] == "::" || parts[0] == "::1") -> {
                parts[1].lowercase().trim('.')
            }
            parts.size == 1 -> {
                parts[0].lowercase().trim('.')
            }
            else -> return null
        }

        return if (isValidDomain(candidate)) candidate else null
    }

    fun isValidDomain(domain: String): Boolean {
        if (domain.length < 4 || domain.length > 253) return false
        if (domain in IGNORED_HOSTS) return false
        return DOMAIN_REGEX.matches(domain)
    }
}
