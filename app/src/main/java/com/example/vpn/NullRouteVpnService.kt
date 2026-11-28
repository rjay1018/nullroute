package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.OsConstants
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.NullRouteApplication
import com.example.R
import com.example.data.blocklist.BlockMatchResult
import com.example.data.local.BlockResponseMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

/**
 * Local on-device DNS-only [VpnService] that establishes a dual-stack (IPv4 + IPv6) TUN interface
 * routing only virtual DNS traffic (`10.111.222.2/32` and `fd00:1:fd00:1::2/128`) for rootless
 * system-wide ad and tracker filtering.
 *
 * On Android 10+ (API 29+), resolves the Linux UID of every incoming UDP/53 DNS packet via
 * [ConnectivityManager.getConnectionOwnerUid] and checks it against [UidBypassRegistry] to bypass
 * filtering in real time without restarting the VPN tunnel. On API 24-28, falls back to
 * [VpnService.Builder.addDisallowedApplication].
 */
class NullRouteVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Any()
    private val upstreamConcurrencyLimit = Semaphore(MAX_CONCURRENT_UPSTREAM_QUERIES)
    private val responseCache = DnsResponseCache(maxEntries = 256)

    private var vpnInterface: ParcelFileDescriptor? = null
    private var tunnelJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var upstreamDnsIp: String = "1.1.1.1"

    @Volatile
    private var fallbackUpstreamDnsIp: String = "1.0.0.1"

    @Volatile
    private var blockResponseMode: BlockResponseMode = BlockResponseMode.NULL_ROUTE

    private val packetsProcessedCounter = AtomicInteger(0)
    private var lastNotificationUpdateMs = 0L

    private val app: NullRouteApplication
        get() = application as NullRouteApplication

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTunnel()
                return START_NOT_STICKY
            }
            ACTION_CLEAR_CACHE -> {
                responseCache.clear()
                return START_STICKY
            }
            ACTION_RELOAD_CONFIG -> {
                responseCache.clear()
                if (vpnInterface != null) {
                    serviceScope.launch {
                        startTunnel()
                    }
                }
                return START_STICKY
            }
            else -> {
                startForegroundCompat(
                    buildNotification(blockedCount = app.vpnStateHolder.state.value.sessionBlockedCount)
                )
                serviceScope.launch {
                    startTunnel()
                }
                return START_STICKY
            }
        }
    }

    override fun onRevoke() {
        stopTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        unregisterNetworkCallback()
        teardownInterface()
        responseCache.clear()
        app.vpnStateHolder.setStopped()
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun startTunnel() {
        val repo = app.repository
        repo.ensureInitialized()
        val settings = repo.getSettingsSnapshot()
        upstreamDnsIp = settings.upstreamDnsIp
        fallbackUpstreamDnsIp = resolveFallbackUpstream(upstreamDnsIp)
        blockResponseMode = settings.blockResponseMode
        responseCache.clear()

        app.vpnStateHolder.setStarting(upstreamDnsIp)
        registerNetworkCallback()
        checkPrivateDnsStatus()

        teardownInterface()

        val builder = Builder()
            .setSession(getString(R.string.vpn_service_label))
            .setMtu(TUN_MTU)
            .addAddress(VPN_IPV4_ADDRESS, 32)
            .addDnsServer(VIRTUAL_IPV4_DNS)
            .addRoute(VIRTUAL_IPV4_DNS, 32)
            .setBlocking(true)

        val ipv6Configured = runCatching {
            builder.addAddress(VPN_IPV6_ADDRESS, 128)
            builder.addDnsServer(VIRTUAL_IPV6_DNS)
            builder.addRoute(VIRTUAL_IPV6_DNS, 128)
            true
        }.getOrDefault(false)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        // Exclude our own app so remote blocklist syncs & protected sockets never loop
        runCatching { builder.addDisallowedApplication(packageName) }

        // On API 24-28 (before getConnectionOwnerUid), enforce per-app bypass via Builder exclusion.
        // On API 29+, all apps flow through the TUN so UID bypass checks run dynamically in-loop.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val bypassedPackages = repo.getBypassedPackageNames()
            for (pkg in bypassedPackages) {
                runCatching { builder.addDisallowedApplication(pkg) }
            }
        }

        val established = try {
            builder.establish()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to establish local VPN TUN interface", e)
            app.vpnStateHolder.setError("Could not start local VPN tunnel: ${e.message ?: "permission denied"}")
            stopSelf()
            return
        }

        if (established == null) {
            app.vpnStateHolder.setError("VPN permission is required to activate NullRoute Shield.")
            stopSelf()
            return
        }

        vpnInterface = established
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
            runCatching { setUnderlyingNetworks(null) }
        }

        app.vpnStateHolder.setActive(upstreamIp = upstreamDnsIp, dualStackIpv6 = ipv6Configured)
        updateNotification(app.vpnStateHolder.state.value.sessionBlockedCount, force = true)

        tunnelJob = serviceScope.launch {
            runPacketLoop(established)
        }
    }

    private fun runPacketLoop(pfd: ParcelFileDescriptor) {
        val inputStream = FileInputStream(pfd.fileDescriptor)
        val outputStream = FileOutputStream(pfd.fileDescriptor)
        val buffer = ByteArray(MAX_PACKET_SIZE)

        try {
            while (serviceScope.isActive && vpnInterface === pfd) {
                val bytesRead = inputStream.read(buffer)
                if (bytesRead <= 0) {
                    if (bytesRead < 0) break
                    continue
                }

                val query = DnsPacketEngine.parseDnsQueryPacket(buffer, bytesRead) ?: continue
                val callerUid = resolvePacketOwnerUid(query)
                val callerLabel = app.uidBypassRegistry.resolveAppLabel(callerUid)

                // Check incoming DNS request UID against bypassed apps list
                if (app.uidBypassRegistry.isUidBypassed(callerUid)) {
                    val bypassSource = if (callerLabel != null) {
                        "Bypassed · $callerLabel (UID $callerUid)"
                    } else {
                        "Bypassed · UID $callerUid"
                    }
                    val bypassMatch = BlockMatchResult(
                        isBlocked = false,
                        matchedSource = bypassSource,
                        category = "Bypassed"
                    )
                    dispatchUpstreamForward(query, outputStream, cacheResponse = false)
                    app.vpnStateHolder.recordQuery(
                        domain = query.domain,
                        isBlocked = false,
                        source = bypassSource,
                        fromCache = false,
                        bypassedByUid = true
                    )
                    onQueryLogged(query, bypassMatch)
                    continue
                }

                val rawMatch = app.repository.blocklistEngine.evaluate(query.domain)
                val attributedSource = if (callerLabel != null) {
                    "${rawMatch.matchedSource} · $callerLabel"
                } else {
                    rawMatch.matchedSource
                }
                val match = rawMatch.copy(matchedSource = attributedSource)

                if (match.isBlocked) {
                    val blockedReply = DnsPacketEngine.buildBlockedDnsResponse(query, blockResponseMode)
                    writeToTun(outputStream, blockedReply)
                    app.vpnStateHolder.recordQuery(
                        domain = query.domain,
                        isBlocked = true,
                        source = match.matchedSource,
                        fromCache = false
                    )
                    onQueryLogged(query, match)
                    continue
                }

                // Check short-TTL DNS response cache for instant local resolution
                val cachedDns = responseCache.get(query.domain, query.queryType, query.transactionId)
                if (cachedDns != null) {
                    val cachedReply = DnsPacketEngine.wrapDnsResponse(query, cachedDns, cachedDns.size)
                    writeToTun(outputStream, cachedReply)
                    val cacheSource = if (callerLabel != null) "Local DNS Cache · $callerLabel" else "Local DNS Cache"
                    app.vpnStateHolder.recordQuery(
                        domain = query.domain,
                        isBlocked = false,
                        source = cacheSource,
                        fromCache = true
                    )
                    onQueryLogged(query, match.copy(matchedSource = cacheSource))
                    continue
                }

                dispatchUpstreamForward(query, outputStream, cacheResponse = true)
                app.vpnStateHolder.recordQuery(
                    domain = query.domain,
                    isBlocked = false,
                    source = match.matchedSource,
                    fromCache = false
                )
                onQueryLogged(query, match)
            }
        } catch (e: Exception) {
            if (vpnInterface === pfd) {
                Log.w(TAG, "TUN packet loop terminated: ${e.message}")
            }
        }
    }

    /**
     * Resolves the Linux UID owning the incoming UDP/53 DNS packet on Android 10+ (API 29+).
     * Returns [Process.INVALID_UID] on API < 29 or when the kernel cannot attribute the socket.
     */
    private fun resolvePacketOwnerUid(query: ParsedDnsQuery): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return Process.INVALID_UID
        val cm = getSystemService(ConnectivityManager::class.java) ?: return Process.INVALID_UID
        return runCatching {
            val local = InetSocketAddress(InetAddress.getByAddress(query.sourceIp), query.sourcePort)
            val remote = InetSocketAddress(InetAddress.getByAddress(query.destIp), query.destPort)
            cm.getConnectionOwnerUid(OsConstants.IPPROTO_UDP, local, remote)
        }.getOrDefault(Process.INVALID_UID)
    }

    private fun dispatchUpstreamForward(
        query: ParsedDnsQuery,
        outputStream: FileOutputStream,
        cacheResponse: Boolean
    ) {
        val primaryTarget = upstreamDnsIp
        val backupTarget = fallbackUpstreamDnsIp
        serviceScope.launch {
            upstreamConcurrencyLimit.withPermit {
                forwardToUpstreamWithFailover(
                    query = query,
                    primaryIp = primaryTarget,
                    fallbackIp = backupTarget,
                    outputStream = outputStream,
                    cacheResponse = cacheResponse
                )
            }
        }
    }

    private fun forwardToUpstreamWithFailover(
        query: ParsedDnsQuery,
        primaryIp: String,
        fallbackIp: String,
        outputStream: FileOutputStream,
        cacheResponse: Boolean
    ) {
        val upstreamResponse = queryUpstreamOnce(query.rawDnsPayload, primaryIp)
            ?: if (fallbackIp != primaryIp) {
                queryUpstreamOnce(query.rawDnsPayload, fallbackIp)
            } else {
                null
            }

        if (upstreamResponse != null) {
            if (cacheResponse) {
                responseCache.put(query.domain, query.queryType, upstreamResponse)
            }
            val replyPacket = DnsPacketEngine.wrapDnsResponse(
                query = query,
                dnsPayload = upstreamResponse,
                dnsPayloadLength = upstreamResponse.size
            )
            writeToTun(outputStream, replyPacket)
        } else {
            val servFailPacket = DnsPacketEngine.buildServFailDnsResponse(query)
            writeToTun(outputStream, servFailPacket)
        }
    }

    private fun queryUpstreamOnce(dnsPayload: ByteArray, upstreamIp: String): ByteArray? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            if (!protect(socket)) {
                Log.w(TAG, "protect(socket) failed for upstream $upstreamIp")
                return null
            }
            socket.soTimeout = UPSTREAM_TIMEOUT_MS
            val upstreamAddress = InetAddress.getByName(upstreamIp)
            socket.send(DatagramPacket(dnsPayload, dnsPayload.size, upstreamAddress, DNS_PORT))

            val responseBuffer = ByteArray(MAX_PACKET_SIZE)
            val receivePacket = DatagramPacket(responseBuffer, responseBuffer.size)
            socket.receive(receivePacket)
            if (receivePacket.length >= 12) {
                responseBuffer.copyOf(receivePacket.length)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.d(TAG, "Upstream DNS $upstreamIp failed: ${e.message}")
            null
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun writeToTun(outputStream: FileOutputStream, packet: ByteArray) {
        synchronized(writeLock) {
            runCatching {
                outputStream.write(packet)
            }
        }
    }

    private fun onQueryLogged(query: ParsedDnsQuery, match: BlockMatchResult) {
        val count = packetsProcessedCounter.incrementAndGet()
        serviceScope.launch {
            app.repository.recordDnsEvent(
                domain = query.domain,
                queryType = query.queryTypeLabel,
                match = match
            )
            if (count % 150 == 0) {
                app.repository.pruneOldLogs()
            }
        }
        if (match.isBlocked) {
            updateNotification(app.vpnStateHolder.state.value.sessionBlockedCount, force = false)
        }
    }

    private fun registerNetworkCallback() {
        if (networkCallback != null) return
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                updatePrivateDnsFlag(linkProperties)
            }

            override fun onAvailable(network: Network) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
                    runCatching { setUnderlyingNetworks(null) }
                }
                checkPrivateDnsStatus()
            }
        }
        runCatching {
            cm.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        }
    }

    private fun unregisterNetworkCallback() {
        val callback = networkCallback ?: return
        networkCallback = null
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        runCatching { cm.unregisterNetworkCallback(callback) }
    }

    private fun checkPrivateDnsStatus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val cm = getSystemService(ConnectivityManager::class.java)
                val props = cm?.getLinkProperties(cm.activeNetwork)
                updatePrivateDnsFlag(props)
            }
        }
    }

    private fun updatePrivateDnsFlag(linkProperties: LinkProperties?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val strict = linkProperties?.isPrivateDnsActive == true &&
                !linkProperties.privateDnsServerName.isNullOrBlank()
            app.vpnStateHolder.setPrivateDnsActive(strict)
        }
    }

    private fun resolveFallbackUpstream(primary: String): String = when (primary) {
        "1.1.1.1" -> "1.0.0.1"
        "9.9.9.9" -> "149.112.112.112"
        "94.140.14.14" -> "94.140.15.15"
        "8.8.8.8" -> "8.8.4.4"
        else -> "1.1.1.1"
    }

    private fun stopTunnel() {
        unregisterNetworkCallback()
        teardownInterface()
        responseCache.clear()
        app.vpnStateHolder.setStopped()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun teardownInterface() {
        tunnelJob?.cancel()
        tunnelJob = null
        val old = vpnInterface
        vpnInterface = null
        runCatching { old?.close() }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.vpn_notification_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(blockedCount: Int): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, NullRouteVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stackTag = if (app.vpnStateHolder.state.value.isDualStackIpv6Active) "IPv4+IPv6" else "IPv4"
        val text = if (blockedCount > 0) {
            "$blockedCount blocked this session · $stackTag · DNS $upstreamDnsIp"
        } else {
            "Local $stackTag DNS shield active · Upstream $upstreamDnsIp"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.vpn_notification_title_active))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.vpn_notification_stop), stopIntent)
            .build()
    }

    private fun updateNotification(blockedCount: Int, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotificationUpdateMs < 2_500L) return
        lastNotificationUpdateMs = now
        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(NOTIFICATION_ID, buildNotification(blockedCount))
    }

    companion object {
        private const val TAG = "NullRouteVpnService"
        private const val TUN_MTU = 1500
        private const val MAX_PACKET_SIZE = 4096
        private const val MAX_CONCURRENT_UPSTREAM_QUERIES = 64

        private const val VPN_IPV4_ADDRESS = "10.111.222.1"
        private const val VIRTUAL_IPV4_DNS = "10.111.222.2"
        private const val VPN_IPV6_ADDRESS = "fd00:1:fd00:1::1"
        private const val VIRTUAL_IPV6_DNS = "fd00:1:fd00:1::2"

        private const val DNS_PORT = 53
        private const val UPSTREAM_TIMEOUT_MS = 2_800
        private const val CHANNEL_ID = "nullroute_vpn_shield"
        private const val NOTIFICATION_ID = 1042

        const val ACTION_START = "com.example.vpn.ACTION_START"
        const val ACTION_STOP = "com.example.vpn.ACTION_STOP"
        const val ACTION_RELOAD_CONFIG = "com.example.vpn.ACTION_RELOAD_CONFIG"
        const val ACTION_CLEAR_CACHE = "com.example.vpn.ACTION_CLEAR_CACHE"

        fun start(context: Context) {
            val intent = Intent(context, NullRouteVpnService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, NullRouteVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun reloadIfRunning(context: Context, isRunning: Boolean) {
            if (!isRunning) return
            val intent = Intent(context, NullRouteVpnService::class.java).apply {
                action = ACTION_RELOAD_CONFIG
            }
            context.startService(intent)
        }

        fun clearCacheIfRunning(context: Context, isRunning: Boolean) {
            if (!isRunning) return
            val intent = Intent(context, NullRouteVpnService::class.java).apply {
                action = ACTION_CLEAR_CACHE
            }
            context.startService(intent)
        }
    }
}
