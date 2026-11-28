package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.nullRouteDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "nullroute_settings"
)

enum class BlockResponseMode(val label: String, val summary: String) {
    NULL_ROUTE("0.0.0.0 Null-Route", "Fastest — resolves blocked ad hosts to 0.0.0.0 / ::"),
    NXDOMAIN("NXDOMAIN", "Reports blocked ad hosts as non-existent domains")
}

data class UpstreamDnsPreset(
    val id: String,
    val name: String,
    val ip: String,
    val subtitle: String
)

val UPSTREAM_DNS_PRESETS = listOf(
    UpstreamDnsPreset("cloudflare", "Cloudflare", "1.1.1.1", "Fast privacy-first resolver"),
    UpstreamDnsPreset("quad9", "Quad9 Security", "9.9.9.9", "Threat-blocking Swiss resolver"),
    UpstreamDnsPreset("adguard", "AdGuard DNS", "94.140.14.14", "Extra upstream ad filtering"),
    UpstreamDnsPreset("google", "Google Public DNS", "8.8.8.8", "Global low-latency resolver")
)

data class AppSettings(
    val upstreamDnsIp: String = "1.1.1.1",
    val upstreamDnsName: String = "Cloudflare",
    val blockResponseMode: BlockResponseMode = BlockResponseMode.NULL_ROUTE,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val privateDnsNoticeDismissed: Boolean = false,
    val lifetimeBlocked: Long = 0L,
    val lifetimeAllowed: Long = 0L
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val UPSTREAM_DNS_IP = stringPreferencesKey("upstream_dns_ip")
        val UPSTREAM_DNS_NAME = stringPreferencesKey("upstream_dns_name")
        val BLOCK_RESPONSE_MODE = stringPreferencesKey("block_response_mode")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PRIVATE_DNS_NOTICE_DISMISSED = booleanPreferencesKey("private_dns_notice_dismissed")
        val LIFETIME_BLOCKED = longPreferencesKey("lifetime_blocked")
        val LIFETIME_ALLOWED = longPreferencesKey("lifetime_allowed")
    }

    val settingsFlow: Flow<AppSettings> = context.nullRouteDataStore.data.map { prefs ->
        val mode = prefs[Keys.BLOCK_RESPONSE_MODE]?.let {
            runCatching { BlockResponseMode.valueOf(it) }.getOrNull()
        } ?: BlockResponseMode.NULL_ROUTE

        val theme = prefs[Keys.THEME_MODE]?.let {
            runCatching { ThemeMode.valueOf(it) }.getOrNull()
        } ?: ThemeMode.DARK

        AppSettings(
            upstreamDnsIp = prefs[Keys.UPSTREAM_DNS_IP] ?: "1.1.1.1",
            upstreamDnsName = prefs[Keys.UPSTREAM_DNS_NAME] ?: "Cloudflare",
            blockResponseMode = mode,
            themeMode = theme,
            privateDnsNoticeDismissed = prefs[Keys.PRIVATE_DNS_NOTICE_DISMISSED] ?: false,
            lifetimeBlocked = prefs[Keys.LIFETIME_BLOCKED] ?: 0L,
            lifetimeAllowed = prefs[Keys.LIFETIME_ALLOWED] ?: 0L
        )
    }

    suspend fun getSettingsSnapshot(): AppSettings = settingsFlow.first()

    suspend fun setUpstreamDns(ip: String, name: String) {
        context.nullRouteDataStore.edit { prefs ->
            prefs[Keys.UPSTREAM_DNS_IP] = ip
            prefs[Keys.UPSTREAM_DNS_NAME] = name
        }
    }

    suspend fun setBlockResponseMode(mode: BlockResponseMode) {
        context.nullRouteDataStore.edit { prefs ->
            prefs[Keys.BLOCK_RESPONSE_MODE] = mode.name
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.nullRouteDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun dismissPrivateDnsNotice() {
        context.nullRouteDataStore.edit { prefs ->
            prefs[Keys.PRIVATE_DNS_NOTICE_DISMISSED] = true
        }
    }

    suspend fun incrementCounters(blockedDelta: Long, allowedDelta: Long) {
        context.nullRouteDataStore.edit { prefs ->
            if (blockedDelta > 0) {
                prefs[Keys.LIFETIME_BLOCKED] = (prefs[Keys.LIFETIME_BLOCKED] ?: 0L) + blockedDelta
            }
            if (allowedDelta > 0) {
                prefs[Keys.LIFETIME_ALLOWED] = (prefs[Keys.LIFETIME_ALLOWED] ?: 0L) + allowedDelta
            }
        }
    }

    suspend fun resetLifetimeCounters() {
        context.nullRouteDataStore.edit { prefs ->
            prefs[Keys.LIFETIME_BLOCKED] = 0L
            prefs[Keys.LIFETIME_ALLOWED] = 0L
        }
    }
}
