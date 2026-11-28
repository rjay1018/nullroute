package com.example.data.blocklist

import com.example.data.local.DomainOverrideEntity
import com.example.data.local.OverrideAction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BlockMatchResult(
    val isBlocked: Boolean,
    val matchedSource: String,
    val category: String
)

private data class DomainRuleMeta(
    val sourceName: String,
    val category: String
)

private class BlocklistSnapshot(
    val exactAllowlist: Set<String>,
    val subdomainAllowlist: Set<String>,
    val exactBlocklist: Set<String>,
    val subdomainBlocklist: Set<String>,
    val listDomains: Map<String, DomainRuleMeta>,
    val totalBlockedRuleCount: Int
)

/**
 * Lock-free thread-safe domain matcher queried from the VPN packet loop.
 * Supports exact-only and subdomain-matching domain overrides, with ALLOW always taking precedence.
 */
class BlocklistEngine {

    @Volatile
    private var snapshot = BlocklistSnapshot(
        exactAllowlist = emptySet(),
        subdomainAllowlist = emptySet(),
        exactBlocklist = emptySet(),
        subdomainBlocklist = emptySet(),
        listDomains = emptyMap(),
        totalBlockedRuleCount = 0
    )

    private val _activeDomainCount = MutableStateFlow(0)
    val activeDomainCount: StateFlow<Int> = _activeDomainCount.asStateFlow()

    fun updateRules(
        customAllowlist: Set<String>,
        customBlocklist: Set<String>,
        enabledLists: List<Triple<String, String, Collection<String>>>
    ) {
        val overrides = buildList {
            customAllowlist.forEach { domain ->
                add(
                    DomainOverrideEntity(
                        domain = domain,
                        action = OverrideAction.ALLOW,
                        matchSubdomains = true,
                        isEnabled = true
                    )
                )
            }
            customBlocklist.forEach { domain ->
                add(
                    DomainOverrideEntity(
                        domain = domain,
                        action = OverrideAction.BLOCK,
                        matchSubdomains = true,
                        isEnabled = true
                    )
                )
            }
        }
        updateRulesWithOverrides(overrides = overrides, enabledLists = enabledLists)
    }

    fun updateRulesWithOverrides(
        overrides: Collection<DomainOverrideEntity>,
        enabledLists: List<Triple<String, String, Collection<String>>>
    ) {
        val exactAllow = HashSet<String>()
        val subAllow = HashSet<String>()
        val exactBlock = HashSet<String>()
        val subBlock = HashSet<String>()

        for (rule in overrides) {
            if (!rule.isEnabled) continue
            val key = rule.domain.lowercase().trim().trimEnd('.')
            if (key.isEmpty()) continue
            when (rule.action) {
                OverrideAction.ALLOW -> {
                    if (rule.matchSubdomains) subAllow.add(key) else exactAllow.add(key)
                }
                OverrideAction.BLOCK -> {
                    if (rule.matchSubdomains) subBlock.add(key) else exactBlock.add(key)
                }
            }
        }

        val mergedListDomains = HashMap<String, DomainRuleMeta>(4096)
        for ((listName, category, domains) in enabledLists) {
            val meta = DomainRuleMeta(sourceName = listName, category = category)
            for (domain in domains) {
                val key = domain.lowercase().trim().trimEnd('.')
                if (key.isNotEmpty() && !mergedListDomains.containsKey(key)) {
                    mergedListDomains[key] = meta
                }
            }
        }

        val customBlockUnion = exactBlock + subBlock
        val totalUnique = mergedListDomains.size + customBlockUnion.count { !mergedListDomains.containsKey(it) }
        snapshot = BlocklistSnapshot(
            exactAllowlist = exactAllow,
            subdomainAllowlist = subAllow,
            exactBlocklist = exactBlock,
            subdomainBlocklist = subBlock,
            listDomains = mergedListDomains,
            totalBlockedRuleCount = totalUnique
        )
        _activeDomainCount.value = totalUnique
    }

    fun evaluate(rawDomain: String): BlockMatchResult {
        val domain = rawDomain.lowercase().trim().trimEnd('.')
        if (domain.isEmpty()) {
            return BlockMatchResult(false, "Direct", "Allowed")
        }

        val current = snapshot

        // 1. Custom Allowlist overrides always take highest precedence
        if (domain in current.exactAllowlist || matchesDomainHierarchy(domain) { it in current.subdomainAllowlist }) {
            return BlockMatchResult(
                isBlocked = false,
                matchedSource = "Allowlist Override",
                category = FilterCategories.CUSTOM
            )
        }

        // 2. Custom Blocklist overrides take second precedence
        if (domain in current.exactBlocklist || matchesDomainHierarchy(domain) { it in current.subdomainBlocklist }) {
            return BlockMatchResult(
                isBlocked = true,
                matchedSource = "Blocklist Override",
                category = FilterCategories.CUSTOM
            )
        }

        // 3. Enabled built-in and synced remote blocklist sources
        val matchedMeta = findInDomainHierarchy(domain) { current.listDomains[it] }
        if (matchedMeta != null) {
            return BlockMatchResult(
                isBlocked = true,
                matchedSource = matchedMeta.sourceName,
                category = matchedMeta.category
            )
        }

        return BlockMatchResult(
            isBlocked = false,
            matchedSource = "Upstream DNS",
            category = "Allowed"
        )
    }

    private inline fun matchesDomainHierarchy(domain: String, predicate: (String) -> Boolean): Boolean {
        if (predicate(domain)) return true
        var dotIndex = domain.indexOf('.')
        while (dotIndex != -1 && dotIndex < domain.length - 1) {
            val parent = domain.substring(dotIndex + 1)
            if (parent.indexOf('.') == -1) break
            if (predicate(parent)) return true
            dotIndex = domain.indexOf('.', dotIndex + 1)
        }
        return false
    }

    private inline fun <T> findInDomainHierarchy(domain: String, lookup: (String) -> T?): T? {
        lookup(domain)?.let { return it }
        var dotIndex = domain.indexOf('.')
        while (dotIndex != -1 && dotIndex < domain.length - 1) {
            val parent = domain.substring(dotIndex + 1)
            if (parent.indexOf('.') == -1) break
            lookup(parent)?.let { return it }
            dotIndex = domain.indexOf('.', dotIndex + 1)
        }
        return null
    }
}
