package com.example.data.blocklist

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import com.example.data.local.AppSettings
import com.example.data.local.BlockResponseMode
import com.example.data.local.BlocklistDao
import com.example.data.local.BlocklistSourceEntity
import com.example.data.local.BypassedAppEntity
import com.example.data.local.CategoryBreakdownRow
import com.example.data.local.DnsLogEntity
import com.example.data.local.DomainOverrideDao
import com.example.data.local.DomainOverrideEntity
import com.example.data.local.NullRouteDao
import com.example.data.local.OverrideAction
import com.example.data.local.SettingsDataStore
import com.example.data.local.SyncStatus
import com.example.ui.theme.ThemeMode
import com.example.vpn.UidBypassRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Calendar
import java.util.UUID
import java.util.concurrent.TimeUnit

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val uid: Int,
    val icon: Drawable?,
    val isBypassed: Boolean
)

data class RemoteSyncSummary(
    val updatedLists: Int,
    val totalDomainsFetched: Int,
    val failedLists: Int
)

class NullRouteRepository(
    private val context: Context,
    private val dao: NullRouteDao,
    private val blocklistDao: BlocklistDao,
    private val domainOverrideDao: DomainOverrideDao,
    private val settingsStore: SettingsDataStore,
    val blocklistEngine: BlocklistEngine,
    val uidBypassRegistry: UidBypassRegistry
) {

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val settingsFlow: Flow<AppSettings> = settingsStore.settingsFlow
    val recentLogsFlow: Flow<List<DnsLogEntity>> = dao.observeRecentLogs()
    val totalBlockedLogsFlow: Flow<Int> = dao.observeTotalBlockedLogs()
    val totalLogsCountFlow: Flow<Int> = dao.observeTotalLogsCount()
    val blockedBreakdownFlow: Flow<List<CategoryBreakdownRow>> = dao.observeBlockedBreakdown()
    val blocklistSourcesFlow: Flow<List<BlocklistSourceEntity>> = blocklistDao.observeAllBlocklists()
    val domainOverridesFlow: Flow<List<DomainOverrideEntity>> = domainOverrideDao.observeAllOverrides()
    val bypassedAppsFlow: Flow<List<BypassedAppEntity>> = dao.observeBypassedApps()

    fun observeBlockedTodayFlow(): Flow<Int> {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return dao.observeBlockedCountSince(cal.timeInMillis)
    }

    suspend fun ensureInitialized() = withContext(Dispatchers.IO) {
        blocklistDao.insertBlocklistsIfAbsent(BuiltInBlocklists.defaultBlocklistSources())
        reloadBlocklistEngine()
        reloadBypassedUids()
    }

    suspend fun reloadBlocklistEngine() = withContext(Dispatchers.IO) {
        val enabledWithDomains = blocklistDao.getEnabledBlocklistsWithDomains()
        val enabledOverrides = domainOverrideDao.getEnabledOverridesSnapshot()

        val enabledPayloads = mutableListOf<Triple<String, String, Collection<String>>>()
        for (item in enabledWithDomains) {
            val source = item.source
            if (source.sourceUrl == null) {
                val builtIn = BuiltInBlocklists.domainsForBuiltInList(source.id)
                if (builtIn.isNotEmpty()) {
                    enabledPayloads.add(Triple(source.name, source.category, builtIn))
                }
            } else {
                val cached = item.domains.map { it.domain }
                if (cached.isNotEmpty()) {
                    enabledPayloads.add(Triple(source.name, source.category, cached))
                }
            }
        }

        blocklistEngine.updateRulesWithOverrides(
            overrides = enabledOverrides,
            enabledLists = enabledPayloads
        )
    }

    suspend fun recordDnsEvent(
        domain: String,
        queryType: String,
        match: BlockMatchResult
    ) = withContext(Dispatchers.IO) {
        dao.insertLog(
            DnsLogEntity(
                domain = domain,
                queryType = queryType,
                isBlocked = match.isBlocked,
                matchedSource = match.matchedSource,
                category = match.category,
                timestamp = System.currentTimeMillis()
            )
        )
        settingsStore.incrementCounters(
            blockedDelta = if (match.isBlocked) 1L else 0L,
            allowedDelta = if (match.isBlocked) 0L else 1L
        )
    }

    suspend fun pruneOldLogs() = withContext(Dispatchers.IO) {
        dao.pruneOldLogs()
    }

    suspend fun clearAllLogs() = withContext(Dispatchers.IO) {
        dao.clearAllLogs()
    }

    suspend fun resetStatsAndLogs() = withContext(Dispatchers.IO) {
        dao.clearAllLogs()
        settingsStore.resetLifetimeCounters()
    }

    // --- Blocklist URL Management ---

    suspend fun setBlocklistEnabled(listId: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        blocklistDao.setBlocklistEnabled(listId, enabled)
        reloadBlocklistEngine()
    }

    suspend fun addCustomBlocklist(
        name: String,
        url: String,
        category: String = FilterCategories.CUSTOM
    ): Result<Int> = withContext(Dispatchers.IO) {
        val normalizedUrl = url.trim()
        if (!normalizedUrl.startsWith("https://") && !normalizedUrl.startsWith("http://")) {
            return@withContext Result.failure(IllegalArgumentException("Blocklist URL must start with https:// or http://"))
        }
        val existing = blocklistDao.getBlocklistByUrl(normalizedUrl)
        if (existing != null) {
            return@withContext Result.failure(
                IllegalArgumentException("This URL is already stored under \"${existing.name}\"")
            )
        }

        val listId = "custom_${UUID.randomUUID().toString().take(8)}"
        val entity = BlocklistSourceEntity(
            id = listId,
            name = name.trim().ifEmpty { "Custom Hosts List" },
            description = normalizedUrl,
            category = category,
            sourceUrl = normalizedUrl,
            isEnabled = true,
            isBuiltIn = false,
            domainCount = 0,
            lastUpdatedEpochMs = 0L,
            syncStatus = SyncStatus.IDLE
        )
        blocklistDao.upsertBlocklist(entity)
        val syncResult = syncSingleBlocklist(entity.id)
        reloadBlocklistEngine()
        syncResult
    }

    suspend fun updateCustomBlocklist(
        id: String,
        name: String,
        url: String,
        category: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        val normalizedUrl = url.trim()
        if (!normalizedUrl.startsWith("https://") && !normalizedUrl.startsWith("http://")) {
            return@withContext Result.failure(IllegalArgumentException("Blocklist URL must start with https:// or http://"))
        }
        val duplicate = blocklistDao.getBlocklistByUrl(normalizedUrl)
        if (duplicate != null && duplicate.id != id) {
            return@withContext Result.failure(
                IllegalArgumentException("Another blocklist (\"${duplicate.name}\") already uses this URL")
            )
        }
        val current = blocklistDao.getBlocklistById(id)
            ?: return@withContext Result.failure(IllegalArgumentException("Blocklist not found"))

        val urlChanged = current.sourceUrl != normalizedUrl
        blocklistDao.updateCustomBlocklistDetails(
            id = id,
            name = name.trim().ifEmpty { current.name },
            sourceUrl = normalizedUrl,
            category = category,
            description = normalizedUrl
        )
        val result = if (urlChanged) {
            // Clear ETag so the new URL downloads fresh content
            blocklistDao.updateSyncSuccess(
                id = id,
                count = current.domainCount,
                updatedAt = current.lastUpdatedEpochMs,
                etag = null,
                status = SyncStatus.IDLE
            )
            syncSingleBlocklist(id)
        } else {
            Result.success(current.domainCount)
        }
        reloadBlocklistEngine()
        result
    }

    suspend fun deleteCustomBlocklist(listId: String) = withContext(Dispatchers.IO) {
        // ForeignKey CASCADE deletes associated rows in blocklist_domains automatically
        blocklistDao.deleteCustomBlocklist(listId)
        reloadBlocklistEngine()
    }

    suspend fun syncEnabledRemoteLists(): RemoteSyncSummary = withContext(Dispatchers.IO) {
        val remoteLists = blocklistDao.getAllBlocklistsSnapshot()
            .filter { it.sourceUrl != null && it.isEnabled }
        var updated = 0
        var totalDomains = 0
        var failed = 0

        for (list in remoteLists) {
            syncSingleBlocklist(list.id).onSuccess { count ->
                updated++
                totalDomains += count
            }.onFailure {
                failed++
            }
        }
        reloadBlocklistEngine()
        RemoteSyncSummary(
            updatedLists = updated,
            totalDomainsFetched = totalDomains,
            failedLists = failed
        )
    }

    suspend fun syncSingleBlocklist(listId: String): Result<Int> = withContext(Dispatchers.IO) {
        val list = blocklistDao.getBlocklistById(listId)
            ?: return@withContext Result.failure(IllegalArgumentException("Blocklist not found"))
        val url = list.sourceUrl ?: return@withContext Result.success(list.domainCount)

        blocklistDao.updateSyncState(listId, SyncStatus.SYNCING, null)
        val result = runCatching {
            val requestBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", "NullRoute-Android/1.0")
            if (!list.etag.isNullOrBlank() && list.domainCount > 0) {
                requestBuilder.header("If-None-Match", list.etag)
            }

            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                val now = System.currentTimeMillis()
                if (response.code == 304) {
                    blocklistDao.updateSyncSuccess(
                        id = list.id,
                        count = list.domainCount,
                        updatedAt = now,
                        etag = list.etag
                    )
                    return@runCatching list.domainCount
                }
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                val parsed = HostsParser.parse(body, maxDomains = 35_000)
                val newEtag = response.header("ETag")
                blocklistDao.replaceDomainsForSource(
                    sourceId = list.id,
                    domains = parsed,
                    updatedAt = now,
                    etag = newEtag
                )
                parsed.size
            }
        }

        result.onFailure { err ->
            blocklistDao.updateSyncState(
                id = listId,
                status = SyncStatus.ERROR,
                error = err.message ?: "Network error"
            )
        }
        reloadBlocklistEngine()
        result
    }

    // --- Domain Allowlist / Blocklist Overrides ---

    suspend fun upsertDomainOverride(
        rawDomain: String,
        action: OverrideAction,
        matchSubdomains: Boolean = true,
        note: String = "",
        isEnabled: Boolean = true
    ): Result<DomainOverrideEntity> = withContext(Dispatchers.IO) {
        val normalized = HostsParser.normalizeUserDomain(rawDomain)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Enter a valid domain such as ads.example.com")
            )
        val existing = domainOverrideDao.getOverrideByDomain(normalized)
        val now = System.currentTimeMillis()
        val entity = DomainOverrideEntity(
            domain = normalized,
            action = action,
            matchSubdomains = matchSubdomains,
            isEnabled = isEnabled,
            note = note.trim(),
            createdAtEpochMs = existing?.createdAtEpochMs ?: now,
            updatedAtEpochMs = now
        )
        domainOverrideDao.upsertOverride(entity)
        reloadBlocklistEngine()
        Result.success(entity)
    }

    suspend fun setDomainOverrideEnabled(domain: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        domainOverrideDao.setOverrideEnabled(domain = domain, enabled = enabled)
        reloadBlocklistEngine()
    }

    suspend fun deleteDomainOverride(domain: String) = withContext(Dispatchers.IO) {
        domainOverrideDao.deleteOverride(domain)
        reloadBlocklistEngine()
    }

    // --- Per-App UID Bypass & Settings ---

    suspend fun reloadBypassedUids() = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val stored = dao.getBypassedAppsSnapshot()
        val uidToLabel = HashMap<Int, String>(stored.size)
        for (entity in stored) {
            val resolvedUid = resolvePackageUid(pm, entity.packageName)
            val effectiveUid = when {
                resolvedUid >= 0 -> resolvedUid
                entity.uid >= 0 -> entity.uid
                else -> -1
            }
            if (effectiveUid >= 0) {
                uidToLabel[effectiveUid] = entity.appLabel
                if (entity.uid != effectiveUid) {
                    dao.addBypassedApp(entity.copy(uid = effectiveUid))
                }
            }
        }
        uidBypassRegistry.updateBypassedUids(uidToLabel)
    }

    suspend fun toggleAppBypass(
        packageName: String,
        appLabel: String,
        uid: Int,
        bypass: Boolean
    ) = withContext(Dispatchers.IO) {
        if (bypass) {
            val effectiveUid = if (uid >= 0) uid else resolvePackageUid(context.packageManager, packageName)
            dao.addBypassedApp(
                BypassedAppEntity(
                    packageName = packageName,
                    appLabel = appLabel,
                    uid = effectiveUid
                )
            )
        } else {
            dao.removeBypassedApp(packageName)
        }
        reloadBypassedUids()
    }

    suspend fun clearAllBypassedApps() = withContext(Dispatchers.IO) {
        dao.clearAllBypassedApps()
        reloadBypassedUids()
    }

    suspend fun getBypassedPackageNames(): List<String> = withContext(Dispatchers.IO) {
        dao.getBypassedPackageNames()
    }

    suspend fun getSettingsSnapshot(): AppSettings = settingsStore.getSettingsSnapshot()

    suspend fun updateUpstreamDns(ip: String, name: String) = settingsStore.setUpstreamDns(ip, name)

    suspend fun updateBlockResponseMode(mode: BlockResponseMode) = settingsStore.setBlockResponseMode(mode)

    suspend fun updateThemeMode(mode: ThemeMode) = settingsStore.setThemeMode(mode)

    suspend fun dismissPrivateDnsNotice() = settingsStore.dismissPrivateDnsNotice()

    suspend fun loadInstalledLauncherApps(bypassedPackages: Set<String>): List<InstalledAppInfo> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    launcherIntent,
                    PackageManager.ResolveInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }

            val ownPackage = context.packageName
            val seen = HashSet<String>()
            val uidLabelMap = HashMap<Int, String>()
            val apps = resolveInfos.mapNotNull { info ->
                val activityInfo = info.activityInfo ?: return@mapNotNull null
                val pkg = activityInfo.packageName ?: return@mapNotNull null
                if (pkg == ownPackage || !seen.add(pkg)) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: pkg
                val uid = activityInfo.applicationInfo?.uid ?: resolvePackageUid(pm, pkg)
                val icon = runCatching { info.loadIcon(pm) }.getOrNull()
                if (uid >= 0) {
                    uidLabelMap[uid] = label
                }
                InstalledAppInfo(
                    packageName = pkg,
                    label = label,
                    uid = uid,
                    icon = icon,
                    isBypassed = pkg in bypassedPackages
                )
            }.sortedWith(compareByDescending<InstalledAppInfo> { it.isBypassed }.thenBy { it.label.lowercase() })

            uidBypassRegistry.updateInstalledUidLabels(uidLabelMap)
            reloadBypassedUids()
            apps
        }

    private fun resolvePackageUid(pm: PackageManager, packageName: String): Int {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageUid(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageUid(packageName, 0)
            }
        }.getOrDefault(-1)
    }
}
