package com.example.vpn

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class VpnStatus {
    STOPPED,
    STARTING,
    ACTIVE,
    ERROR
}

data class LiveQueryPreview(
    val domain: String,
    val isBlocked: Boolean,
    val source: String,
    val timestamp: Long
)

data class VpnRuntimeState(
    val status: VpnStatus = VpnStatus.STOPPED,
    val startedAtEpochMs: Long? = null,
    val sessionBlockedCount: Int = 0,
    val sessionAllowedCount: Int = 0,
    val sessionBypassedCount: Int = 0,
    val sessionCacheHits: Int = 0,
    val latestQuery: LiveQueryPreview? = null,
    val activeUpstreamIp: String = "1.1.1.1",
    val isDualStackIpv6Active: Boolean = false,
    val errorMessage: String? = null,
    val isPrivateDnsActive: Boolean = false
)

class VpnStateHolder {

    private val _state = MutableStateFlow(VpnRuntimeState())
    val state: StateFlow<VpnRuntimeState> = _state.asStateFlow()

    fun setStarting(upstreamIp: String) {
        _state.update {
            it.copy(
                status = VpnStatus.STARTING,
                activeUpstreamIp = upstreamIp,
                errorMessage = null
            )
        }
    }

    fun setActive(upstreamIp: String, dualStackIpv6: Boolean = false) {
        _state.update {
            it.copy(
                status = VpnStatus.ACTIVE,
                startedAtEpochMs = it.startedAtEpochMs ?: System.currentTimeMillis(),
                activeUpstreamIp = upstreamIp,
                isDualStackIpv6Active = dualStackIpv6,
                errorMessage = null
            )
        }
    }

    fun setStopped() {
        _state.update {
            it.copy(
                status = VpnStatus.STOPPED,
                startedAtEpochMs = null,
                isDualStackIpv6Active = false,
                errorMessage = null
            )
        }
    }

    fun setError(message: String) {
        _state.update {
            it.copy(
                status = VpnStatus.ERROR,
                startedAtEpochMs = null,
                isDualStackIpv6Active = false,
                errorMessage = message
            )
        }
    }

    fun setPrivateDnsActive(active: Boolean) {
        _state.update { it.copy(isPrivateDnsActive = active) }
    }

    fun recordQuery(
        domain: String,
        isBlocked: Boolean,
        source: String,
        fromCache: Boolean = false,
        bypassedByUid: Boolean = false
    ) {
        _state.update { current ->
            current.copy(
                sessionBlockedCount = if (isBlocked) current.sessionBlockedCount + 1 else current.sessionBlockedCount,
                sessionAllowedCount = if (!isBlocked) current.sessionAllowedCount + 1 else current.sessionAllowedCount,
                sessionBypassedCount = if (bypassedByUid) current.sessionBypassedCount + 1 else current.sessionBypassedCount,
                sessionCacheHits = if (fromCache) current.sessionCacheHits + 1 else current.sessionCacheHits,
                latestQuery = LiveQueryPreview(
                    domain = domain,
                    isBlocked = isBlocked,
                    source = source,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }
}
