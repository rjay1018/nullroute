package com.example

import android.app.Application
import com.example.data.blocklist.BlocklistEngine
import com.example.data.blocklist.NullRouteRepository
import com.example.data.local.NullRouteDatabase
import com.example.data.local.SettingsDataStore
import com.example.vpn.UidBypassRegistry
import com.example.vpn.VpnStateHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NullRouteApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: NullRouteDatabase
        private set

    lateinit var settingsDataStore: SettingsDataStore
        private set

    lateinit var blocklistEngine: BlocklistEngine
        private set

    lateinit var uidBypassRegistry: UidBypassRegistry
        private set

    lateinit var repository: NullRouteRepository
        private set

    lateinit var vpnStateHolder: VpnStateHolder
        private set

    override fun onCreate() {
        super.onCreate()
        database = NullRouteDatabase.getInstance(this)
        settingsDataStore = SettingsDataStore(this)
        blocklistEngine = BlocklistEngine()
        uidBypassRegistry = UidBypassRegistry()
        vpnStateHolder = VpnStateHolder()
        repository = NullRouteRepository(
            context = this,
            dao = database.dao(),
            blocklistDao = database.blocklistDao(),
            domainOverrideDao = database.domainOverrideDao(),
            settingsStore = settingsDataStore,
            blocklistEngine = blocklistEngine,
            uidBypassRegistry = uidBypassRegistry
        )

        appScope.launch {
            repository.ensureInitialized()
        }
    }
}
