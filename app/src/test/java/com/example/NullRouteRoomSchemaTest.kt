package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.blocklist.BlocklistEngine
import com.example.data.blocklist.FilterCategories
import com.example.data.local.BlocklistDao
import com.example.data.local.BlocklistSourceEntity
import com.example.data.local.DomainOverrideDao
import com.example.data.local.DomainOverrideEntity
import com.example.data.local.NullRouteDatabase
import com.example.data.local.OverrideAction
import com.example.data.local.SyncStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NullRouteRoomSchemaTest {

    private lateinit var db: NullRouteDatabase
    private lateinit var blocklistDao: BlocklistDao
    private lateinit var overrideDao: DomainOverrideDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, NullRouteDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        blocklistDao = db.blocklistDao()
        overrideDao = db.domainOverrideDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun multipleBlocklistUrlsAndCascadingDomainDeletes() = runTest {
        val builtInA = BlocklistSourceEntity(
            id = "builtin_a",
            name = "Bundled Ads",
            description = "Offline list A",
            category = FilterCategories.ADS,
            sourceUrl = null,
            isBuiltIn = true
        )
        val builtInB = BlocklistSourceEntity(
            id = "builtin_b",
            name = "Bundled Trackers",
            description = "Offline list B",
            category = FilterCategories.TRACKERS,
            sourceUrl = null,
            isBuiltIn = true
        )
        val remoteList = BlocklistSourceEntity(
            id = "custom_1",
            name = "OISD Test",
            description = "https://example.org/oisd.txt",
            category = FilterCategories.ADS,
            sourceUrl = "https://example.org/oisd.txt",
            isBuiltIn = false
        )

        blocklistDao.insertBlocklistsIfAbsent(listOf(builtInA, builtInB, remoteList))
        val allLists = blocklistDao.observeAllBlocklists().first()
        assertEquals(3, allLists.size)
        assertNotNull(blocklistDao.getBlocklistByUrl("https://example.org/oisd.txt"))

        // Replace cached domains (duplicates ignored by composite unique index)
        blocklistDao.replaceDomainsForSource(
            sourceId = "custom_1",
            domains = listOf("ads.alpha.test", "ads.alpha.test", "tracker.beta.test"),
            updatedAt = 1_700_000_000_000L,
            etag = "\"v1\""
        )

        val projection = blocklistDao.getBlocklistWithDomains("custom_1")
        assertNotNull(projection)
        assertEquals(SyncStatus.SUCCESS, projection!!.source.syncStatus)
        assertEquals("\"v1\"", projection.source.etag)
        assertEquals(2, projection.domains.size)

        // Delete custom blocklist -> ForeignKey CASCADE must remove child blocklist_domains
        blocklistDao.deleteCustomBlocklist("custom_1")
        assertNull(blocklistDao.getBlocklistById("custom_1"))
        assertEquals(0, blocklistDao.countDomainsForSource("custom_1"))
    }

    @Test
    fun domainOverridesCrudSubdomainScopeAndEngineEvaluation() = runTest {
        val allowExact = DomainOverrideEntity(
            domain = "api.doubleclick.net",
            action = OverrideAction.ALLOW,
            matchSubdomains = false,
            isEnabled = true,
            note = "Allow only exact API host"
        )
        val blockSubdomain = DomainOverrideEntity(
            domain = "promo.example.test",
            action = OverrideAction.BLOCK,
            matchSubdomains = true,
            isEnabled = true,
            note = "Block entire promo zone"
        )
        val pausedBlock = DomainOverrideEntity(
            domain = "paused.example.test",
            action = OverrideAction.BLOCK,
            matchSubdomains = true,
            isEnabled = false,
            note = "Temporarily disabled"
        )

        overrideDao.upsertOverride(allowExact)
        overrideDao.upsertOverride(blockSubdomain)
        overrideDao.upsertOverride(pausedBlock)

        val allowOnly = overrideDao.observeOverridesByAction(OverrideAction.ALLOW).first()
        assertEquals(1, allowOnly.size)
        assertEquals("api.doubleclick.net", allowOnly.first().domain)

        val engine = BlocklistEngine()
        engine.updateRulesWithOverrides(
            overrides = overrideDao.getEnabledOverridesSnapshot(),
            enabledLists = listOf(
                Triple("Core Ads", FilterCategories.ADS, setOf("doubleclick.net"))
            )
        )

        // Exact allowlist overrides blocklist ONLY for exact host, not subdomains
        assertFalse(engine.evaluate("api.doubleclick.net").isBlocked)
        assertTrue(engine.evaluate("sub.api.doubleclick.net").isBlocked)

        // Subdomain block override matches exact + children
        assertTrue(engine.evaluate("promo.example.test").isBlocked)
        assertTrue(engine.evaluate("cdn.promo.example.test").isBlocked)

        // Paused override is not enforced until re-enabled
        assertFalse(engine.evaluate("paused.example.test").isBlocked)

        overrideDao.setOverrideEnabled("paused.example.test", true)
        engine.updateRulesWithOverrides(
            overrides = overrideDao.getEnabledOverridesSnapshot(),
            enabledLists = emptyList()
        )
        assertTrue(engine.evaluate("paused.example.test").isBlocked)
    }
}
