package com.example.vpn

import android.os.Process
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Thread-safe, lock-free registry mapping Linux app UIDs to bypass state and display labels.
 * Queried directly from the VPN TUN packet loop on every incoming DNS packet (API 29+).
 */
class UidBypassRegistry {

    @Volatile
    private var bypassedUids: Set<Int> = emptySet()

    @Volatile
    private var bypassedUidLabels: Map<Int, String> = emptyMap()

    @Volatile
    private var installedUidLabels: Map<Int, String> = emptyMap()

    private val _bypassedUidSetFlow = MutableStateFlow<Set<Int>>(emptySet())
    val bypassedUidSetFlow: StateFlow<Set<Int>> = _bypassedUidSetFlow.asStateFlow()

    fun updateBypassedUids(uidToLabel: Map<Int, String>) {
        val validMap = uidToLabel.filterKeys { it >= 0 && it != Process.INVALID_UID }
        bypassedUidLabels = validMap
        val uidSet = validMap.keys.toSet()
        bypassedUids = uidSet
        _bypassedUidSetFlow.value = uidSet
    }

    fun updateInstalledUidLabels(uidToLabel: Map<Int, String>) {
        installedUidLabels = uidToLabel.filterKeys { it >= 0 && it != Process.INVALID_UID }
    }

    fun isUidBypassed(uid: Int): Boolean {
        if (uid < 0 || uid == Process.INVALID_UID) return false
        return uid in bypassedUids
    }

    fun resolveAppLabel(uid: Int): String? {
        if (uid < 0 || uid == Process.INVALID_UID) return null
        return bypassedUidLabels[uid] ?: installedUidLabels[uid]
    }
}
