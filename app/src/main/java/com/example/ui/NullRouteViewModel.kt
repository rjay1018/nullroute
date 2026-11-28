package com.example.ui

import android.app.Application
import android.net.ConnectivityManager
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.NullRouteApplication
import com.example.data.blocklist.FilterCategories
import com.example.data.blocklist.InstalledAppInfo
import com.example.data.local.AppSettings
import com.example.data.local.BlockResponseMode
import com.example.data.local.BlocklistSourceEntity
import com.example.data.local.CategoryBreakdownRow
import com.example.data.local.DnsLogEntity
import com.example.data.local.DomainOverrideEntity
import com.example.data.local.OverrideAction
import com.example.ui.theme.ThemeMode
import com.example.vpn.DnsPacketEngine
import com.example.vpn.IpVersion
import com.example.vpn.NullRouteVpnService
import com.example.vpn.ParsedDnsQuery
import com.example.vpn.VpnRuntimeState
import com.example.vpn.VpnStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

enum class ActivityFilter {
    ALL, BLOCKED, ALLOWED
}

enum class AppFilterMode {
    ALL, FILTERED, BYPASSED
}

data class AppsUiState(
    val apps: List<InstalledAppInfo> = emptyList(),
    val totalCount: Int = 0,
    val bypassedCount: Int = 0,
    val protectedCount: Int = 0,
    val filterMode: AppFilterMode = AppFilterMode.ALL,
    val isLiveUidEngine: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
)

data class DiagnosticDomainCheck(
    val domain: String,
    val isBlocked: Boolean,
    val matchedSource: String,
    val responseSummary: String
)

data class DiagnosticReport(
    val isVpnActive: Boolean,
    val upstreamIp: String,
    val upstreamReachable: Boolean,
    val upstreamLatencyMs: Long?,
    val activeDomainRules: Int,
    val checks: List<DiagnosticDomainCheck>,
    val timestamp: Long = System.currentTimeMillis()
)

data class ShieldDashboardState(
    val vpn: VpnRuntimeState = VpnRuntimeState(),
    val settings: AppSettings = AppSettings(),
    val blockedToday: Int = 0,
    val totalBlocked: Long = 0L,
    val totalQueries: Long = 0L,
    val activeDomainCount: Int = 0,
    val enabledFilterListCount: Int = 0,
    val bypassedAppCount: Int = 0,
    val breakdown: List<CategoryBreakdownRow> = emptyList(),
    val isSyncingLists: Boolean = false
) {
    val blockRatePercent: Int
        get() = if (totalQueries <= 0L) 0 else ((totalBlocked * 100L) / totalQueries).toInt().coerceIn(0, 100)
}

class NullRouteViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as NullRouteApplication
    private val repository = app.repository
    private val vpnStateHolder = app.vpnStateHolder

    private val _isSyncingLists = MutableStateFlow(false)
    val isSyncingLists: StateFlow<Boolean> = _isSyncingLists.asStateFlow()

    private val _isRunningDiagnostic = MutableStateFlow(false)
    val isRunningDiagnostic: StateFlow<Boolean> = _isRunningDiagnostic.asStateFlow()

    private val _diagnosticReport = MutableStateFlow<DiagnosticReport?>(null)
    val diagnosticReport: StateFlow<DiagnosticReport?> = _diagnosticReport.asStateFlow()

    private val _activityFilter = MutableStateFlow(ActivityFilter.ALL)
    val activityFilter: StateFlow<ActivityFilter> = _activityFilter.asStateFlow()

    private val _activitySearch = MutableStateFlow("")
    val activitySearch: StateFlow<String> = _activitySearch.asStateFlow()

    private val _appsSearch = MutableStateFlow("")
    val appsSearch: StateFlow<String> = _appsSearch.asStateFlow()

    private val _appFilterMode = MutableStateFlow(AppFilterMode.ALL)
    val appFilterMode: StateFlow<AppFilterMode> = _appFilterMode.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    val settings: StateFlow<AppSettings> = repository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppSettings()
    )

    val vpnState: StateFlow<VpnRuntimeState> = vpnStateHolder.state

    val filterLists: StateFlow<List<BlocklistSourceEntity>> = repository.blocklistSourcesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val domainOverrides: StateFlow<List<DomainOverrideEntity>> = repository.domainOverridesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val activeDomainCount: StateFlow<Int> = repository.blocklistEngine.activeDomainCount

    val shieldState: StateFlow<ShieldDashboardState> = combine(
        combine(
            vpnStateHolder.state,
            repository.settingsFlow,
            repository.observeBlockedTodayFlow(),
            repository.blocklistEngine.activeDomainCount
        ) { vpn, appSettings, blockedToday, activeDomains ->
            Quad(vpn, appSettings, blockedToday, activeDomains)
        },
        combine(
            repository.blocklistSourcesFlow,
            repository.bypassedAppsFlow,
            repository.blockedBreakdownFlow,
            _isSyncingLists
        ) { lists, bypassed, breakdown, syncing ->
            Quad(lists, bypassed, breakdown, syncing)
        }
    ) { first, second ->
        val (vpn, appSettings, blockedToday, activeDomains) = first
        val (lists, bypassed, breakdown, syncing) = second
        val totalBlocked = appSettings.lifetimeBlocked
        val totalQueries = appSettings.lifetimeBlocked + appSettings.lifetimeAllowed
        ShieldDashboardState(
            vpn = vpn,
            settings = appSettings,
            blockedToday = blockedToday,
            totalBlocked = totalBlocked,
            totalQueries = totalQueries,
            activeDomainCount = activeDomains,
            enabledFilterListCount = lists.count { it.isEnabled },
            bypassedAppCount = bypassed.size,
            breakdown = breakdown,
            isSyncingLists = syncing
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ShieldDashboardState()
    )

    val filteredActivityLogs: StateFlow<List<DnsLogEntity>> = combine(
        repository.recentLogsFlow,
        _activityFilter,
        _activitySearch
    ) { logs, filter, query ->
        val q = query.trim().lowercase()
        logs.filter { log ->
            val matchesFilter = when (filter) {
                ActivityFilter.ALL -> true
                ActivityFilter.BLOCKED -> log.isBlocked
                ActivityFilter.ALLOWED -> !log.isBlocked
            }
            val matchesQuery = q.isEmpty() ||
                log.domain.contains(q, ignoreCase = true) ||
                log.matchedSource.contains(q, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val appsUiState: StateFlow<AppsUiState> = combine(
        _installedApps,
        repository.bypassedAppsFlow,
        _appsSearch,
        _appFilterMode
    ) { installed, bypassedEntities, query, filterMode ->
        val bypassedSet = bypassedEntities.mapTo(HashSet()) { it.packageName }
        val resolved = installed.map { it.copy(isBypassed = it.packageName in bypassedSet) }
        val total = resolved.size
        val bypassedCount = resolved.count { it.isBypassed }
        val protectedCount = total - bypassedCount
        val q = query.trim().lowercase()
        val filtered = resolved
            .filter { appInfo ->
                val matchesChip = when (filterMode) {
                    AppFilterMode.ALL -> true
                    AppFilterMode.FILTERED -> !appInfo.isBypassed
                    AppFilterMode.BYPASSED -> appInfo.isBypassed
                }
                val matchesQuery = q.isEmpty() ||
                    appInfo.label.lowercase().contains(q) ||
                    appInfo.packageName.lowercase().contains(q) ||
                    (appInfo.uid >= 0 && appInfo.uid.toString().contains(q))
                matchesChip && matchesQuery
            }
            .sortedWith(compareByDescending<InstalledAppInfo> { it.isBypassed }.thenBy { it.label.lowercase() })

        AppsUiState(
            apps = filtered,
            totalCount = total,
            bypassedCount = bypassedCount,
            protectedCount = protectedCount,
            filterMode = filterMode
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppsUiState()
    )

    init {
        refreshPrivateDnsDetection()
        refreshInstalledApps()
    }

    fun startVpnTunnel() {
        NullRouteVpnService.start(app)
    }

    fun stopVpnTunnel() {
        NullRouteVpnService.stop(app)
    }

    fun refreshPrivateDnsDetection() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val cm = app.getSystemService(ConnectivityManager::class.java)
                val props = cm?.getLinkProperties(cm.activeNetwork)
                val activeStrict = props?.isPrivateDnsActive == true && !props.privateDnsServerName.isNullOrBlank()
                vpnStateHolder.setPrivateDnsActive(activeStrict)
            }
        }
    }

    fun setActivityFilter(filter: ActivityFilter) {
        _activityFilter.value = filter
    }

    fun setActivitySearch(query: String) {
        _activitySearch.value = query
    }

    fun setAppsSearch(query: String) {
        _appsSearch.value = query
    }

    fun setAppFilterMode(mode: AppFilterMode) {
        _appFilterMode.value = mode
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            _isLoadingApps.value = true
            val bypassed = repository.getBypassedPackageNames().toSet()
            _installedApps.value = repository.loadInstalledLauncherApps(bypassed)
            _isLoadingApps.value = false
        }
    }

    fun toggleFilterList(listId: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.setBlocklistEnabled(listId, enabled)
            NullRouteVpnService.clearCacheIfRunning(app, vpnStateHolder.state.value.status == VpnStatus.ACTIVE)
        }
    }

    fun syncRemoteLists() {
        if (_isSyncingLists.value) return
        viewModelScope.launch {
            _isSyncingLists.value = true
            val summary = repository.syncEnabledRemoteLists()
            _isSyncingLists.value = false
            val msg = when {
                summary.updatedLists == 0 && summary.failedLists == 0 ->
                    "Enable a remote hosts list first to sync updates."
                summary.failedLists == 0 ->
                    "Synced ${summary.updatedLists} remote list(s) · ${summary.totalDomainsFetched} domains loaded."
                summary.updatedLists > 0 ->
                    "Synced ${summary.updatedLists} list(s), ${summary.failedLists} failed (check connection)."
                else ->
                    "Remote list sync failed. Check your internet connection."
            }
            _snackbarMessages.tryEmit(msg)
        }
    }

    fun syncSingleBlocklist(listId: String, listName: String) {
        viewModelScope.launch {
            val result = repository.syncSingleBlocklist(listId)
            result.onSuccess { count ->
                _snackbarMessages.tryEmit("Synced $listName · $count domains loaded.")
            }.onFailure { err ->
                _snackbarMessages.tryEmit("Sync failed for $listName: ${err.message ?: "network error"}")
            }
        }
    }

    fun addCustomFilterList(name: String, url: String, category: String = FilterCategories.CUSTOM) {
        viewModelScope.launch {
            _isSyncingLists.value = true
            val result = repository.addCustomBlocklist(name, url, category)
            _isSyncingLists.value = false
            result.onSuccess { count ->
                _snackbarMessages.tryEmit("Added blocklist with $count domains.")
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.message ?: "Failed to add blocklist URL.")
            }
        }
    }

    fun updateCustomFilterList(id: String, name: String, url: String, category: String) {
        viewModelScope.launch {
            _isSyncingLists.value = true
            val result = repository.updateCustomBlocklist(id, name, url, category)
            _isSyncingLists.value = false
            result.onSuccess { count ->
                _snackbarMessages.tryEmit("Updated blocklist ($count domains).")
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.message ?: "Failed to update blocklist.")
            }
        }
    }

    fun deleteCustomFilterList(listId: String) {
        viewModelScope.launch {
            repository.deleteCustomBlocklist(listId)
            _snackbarMessages.tryEmit("Removed custom blocklist and its cached domains.")
        }
    }

    fun addCustomRule(domain: String, isAllowlist: Boolean) {
        upsertDomainOverride(
            domain = domain,
            action = if (isAllowlist) OverrideAction.ALLOW else OverrideAction.BLOCK,
            matchSubdomains = true,
            note = "",
            isEnabled = true
        )
    }

    fun upsertDomainOverride(
        domain: String,
        action: OverrideAction,
        matchSubdomains: Boolean,
        note: String,
        isEnabled: Boolean = true
    ) {
        viewModelScope.launch {
            val result = repository.upsertDomainOverride(
                rawDomain = domain,
                action = action,
                matchSubdomains = matchSubdomains,
                note = note,
                isEnabled = isEnabled
            )
            result.onSuccess { entity ->
                NullRouteVpnService.clearCacheIfRunning(app, vpnStateHolder.state.value.status == VpnStatus.ACTIVE)
                val verb = if (entity.action == OverrideAction.ALLOW) "Allowlisted" else "Blocked"
                _snackbarMessages.tryEmit("$verb ${entity.domain}")
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.message ?: "Invalid domain name")
            }
        }
    }

    fun toggleDomainOverrideEnabled(domain: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.setDomainOverrideEnabled(domain, enabled)
            NullRouteVpnService.clearCacheIfRunning(app, vpnStateHolder.state.value.status == VpnStatus.ACTIVE)
        }
    }

    fun deleteCustomRule(domain: String) {
        viewModelScope.launch {
            repository.deleteDomainOverride(domain)
            NullRouteVpnService.clearCacheIfRunning(app, vpnStateHolder.state.value.status == VpnStatus.ACTIVE)
            _snackbarMessages.tryEmit("Removed override for $domain")
        }
    }

    fun toggleAppBypass(appInfo: InstalledAppInfo, bypass: Boolean) {
        viewModelScope.launch {
            repository.toggleAppBypass(
                packageName = appInfo.packageName,
                appLabel = appInfo.label,
                uid = appInfo.uid,
                bypass = bypass
            )
            val isRunning = vpnStateHolder.state.value.status == VpnStatus.ACTIVE
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                NullRouteVpnService.reloadIfRunning(app, isRunning)
            } else if (!bypass) {
                NullRouteVpnService.clearCacheIfRunning(app, isRunning)
            }
            val msg = if (bypass) {
                if (appInfo.uid >= 0) {
                    "${appInfo.label} (UID ${appInfo.uid}) bypassing DNS filter"
                } else {
                    "${appInfo.label} bypassing DNS filter"
                }
            } else {
                "Ad filtering enabled for ${appInfo.label}"
            }
            _snackbarMessages.tryEmit(msg)
        }
    }

    fun enableFilteringForAllApps() {
        viewModelScope.launch {
            repository.clearAllBypassedApps()
            val isRunning = vpnStateHolder.state.value.status == VpnStatus.ACTIVE
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                NullRouteVpnService.reloadIfRunning(app, isRunning)
            } else {
                NullRouteVpnService.clearCacheIfRunning(app, isRunning)
            }
            _snackbarMessages.tryEmit("Ad filtering enabled for all apps.")
        }
    }

    fun updateUpstreamDns(ip: String, name: String) {
        val cleaned = ip.trim()
        if (!isValidIpv4(cleaned)) {
            _snackbarMessages.tryEmit("Enter a valid IPv4 address (e.g., 1.1.1.1)")
            return
        }
        viewModelScope.launch {
            repository.updateUpstreamDns(cleaned, name)
            val isRunning = vpnStateHolder.state.value.status == VpnStatus.ACTIVE
            NullRouteVpnService.reloadIfRunning(app, isRunning)
            _snackbarMessages.tryEmit("Upstream DNS set to $name ($cleaned)")
        }
    }

    fun updateBlockResponseMode(mode: BlockResponseMode) {
        viewModelScope.launch {
            repository.updateBlockResponseMode(mode)
            val isRunning = vpnStateHolder.state.value.status == VpnStatus.ACTIVE
            NullRouteVpnService.reloadIfRunning(app, isRunning)
        }
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            repository.updateThemeMode(mode)
        }
    }

    fun dismissPrivateDnsNotice() {
        viewModelScope.launch {
            repository.dismissPrivateDnsNotice()
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            repository.clearAllLogs()
            _snackbarMessages.tryEmit("Activity log cleared.")
        }
    }

    fun resetAllStats() {
        viewModelScope.launch {
            repository.resetStatsAndLogs()
            _snackbarMessages.tryEmit("Activity log and lifetime counters reset.")
        }
    }

    fun dismissDiagnosticReport() {
        _diagnosticReport.value = null
    }

    /**
     * Runs a live self-diagnostic:
     * 1. Probes the configured upstream DNS IP with a real UDP DNS A-query to verify reachability & latency.
     * 2. Evaluates real ad, tracker, and clean domains against the active BlocklistEngine and verifies
     *    DnsPacketEngine response construction.
     */
    fun runDiagnosticTest() {
        if (_isRunningDiagnostic.value) return
        viewModelScope.launch {
            _isRunningDiagnostic.value = true
            val currentSettings = repository.getSettingsSnapshot()
            val report = withContext(Dispatchers.IO) {
                val (reachable, latencyMs) = probeUpstreamDns(currentSettings.upstreamDnsIp)
                val probeDomains = listOf(
                    "pagead2.googlesyndication.com",
                    "doubleclick.net",
                    "ads.applovin.com",
                    "t.appsflyer.com",
                    "example.com"
                )
                val checks = probeDomains.map { domain ->
                    val match = repository.blocklistEngine.evaluate(domain)
                    val summary = if (match.isBlocked) {
                        val syntheticQuery = buildSyntheticParsedQuery(domain)
                        val packet = DnsPacketEngine.buildBlockedDnsResponse(
                            syntheticQuery,
                            currentSettings.blockResponseMode
                        )
                        val modeTag = if (currentSettings.blockResponseMode == BlockResponseMode.NULL_ROUTE) {
                            "0.0.0.0"
                        } else {
                            "NXDOMAIN"
                        }
                        "$modeTag (${packet.size}B reply)"
                    } else {
                        "Forward -> ${currentSettings.upstreamDnsIp}"
                    }
                    DiagnosticDomainCheck(
                        domain = domain,
                        isBlocked = match.isBlocked,
                        matchedSource = match.matchedSource,
                        responseSummary = summary
                    )
                }

                DiagnosticReport(
                    isVpnActive = vpnStateHolder.state.value.status == VpnStatus.ACTIVE,
                    upstreamIp = currentSettings.upstreamDnsIp,
                    upstreamReachable = reachable,
                    upstreamLatencyMs = latencyMs,
                    activeDomainRules = repository.blocklistEngine.activeDomainCount.value,
                    checks = checks
                )
            }
            _diagnosticReport.value = report
            _isRunningDiagnostic.value = false
        }
    }

    private fun probeUpstreamDns(upstreamIp: String): Pair<Boolean, Long?> {
        var socket: DatagramSocket? = null
        return try {
            val queryBytes = buildRawDnsAQuery("example.com")
            socket = DatagramSocket()
            socket.soTimeout = 2_500
            val address = InetAddress.getByName(upstreamIp)
            val startNs = System.nanoTime()
            socket.send(DatagramPacket(queryBytes, queryBytes.size, address, 53))
            val recvBuf = ByteArray(512)
            val recvPacket = DatagramPacket(recvBuf, recvBuf.size)
            socket.receive(recvPacket)
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            (recvPacket.length >= 12) to elapsedMs
        } catch (_: Exception) {
            false to null
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun buildRawDnsAQuery(domain: String): ByteArray {
        val out = ByteArrayOutputStream()
        // Header: TxId=0x4E52, Flags=0x0100 (RD=1), QDCOUNT=1, AN/NS/AR=0
        out.write(byteArrayOf(0x4E, 0x52, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        domain.split('.').forEach { label ->
            val bytes = label.toByteArray(Charsets.US_ASCII)
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0x00) // Root label
        out.write(byteArrayOf(0x00, 0x01, 0x00, 0x01)) // QTYPE=A, QCLASS=IN
        return out.toByteArray()
    }

    private fun buildSyntheticParsedQuery(domain: String): ParsedDnsQuery {
        val raw = buildRawDnsAQuery(domain)
        return ParsedDnsQuery(
            ipVersion = IpVersion.IPV4,
            sourceIp = byteArrayOf(10, 111, 222.toByte(), 1),
            destIp = byteArrayOf(10, 111, 222.toByte(), 2),
            sourcePort = 54321,
            destPort = 53,
            transactionId = 0x4E52,
            flags = 0x0100,
            domain = domain,
            queryType = ParsedDnsQuery.TYPE_A,
            queryClass = 1,
            rawDnsPayload = raw,
            questionBytes = raw.copyOfRange(12, raw.size)
        )
    }

    private fun isValidIpv4(ip: String): Boolean {
        val parts = ip.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            val num = part.toIntOrNull()
            num != null && num in 0..255 && part == num.toString()
        }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
