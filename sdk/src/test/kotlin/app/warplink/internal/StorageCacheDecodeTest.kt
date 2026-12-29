package app.warplink.internal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.warplink.MatchType
import app.warplink.WarpLinkDeepLink
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The cache is a convenience, never a source of failure. An entry that cannot
 * be decoded reads as empty and the SDK carries on. The bad entry stays until
 * the next write replaces it.
 */
@RunWith(RobolectricTestRunner::class)
class StorageCacheDecodeTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs =
        context.getSharedPreferences(StorageKeys.PREFS_NAME, Context.MODE_PRIVATE)
    private lateinit var storage: Storage

    @Before
    fun setUp() {
        storage = Storage(context)
        storage.clearAll()
    }

    @Test
    fun corruptAttributionReadsAsNullAndTheNextWriteReplacesIt() {
        prefs.edit().putString(StorageKeys.CACHED_ATTRIBUTION, "{not json").commit()

        assertNull(storage.cachedAttribution)

        storage.cachedAttribution =
            WarpLinkDeepLink(linkId = "link-new", destination = "https://example.com", isDeferred = true)
        assertEquals("link-new", storage.cachedAttribution?.linkId)
    }

    @Test
    fun attributionOfTheWrongShapeReadsAsNull() {
        prefs.edit()
            .putString(StorageKeys.CACHED_ATTRIBUTION, """{"destination":"https://example.com"}""")
            .commit()

        assertNull(storage.cachedAttribution)
    }

    @Test
    fun attributionWrittenByAnOlderSdkStillDecodes() {
        // Output of serializeDeepLink before the referral evidence fields (75acbcba1).
        val older = """{"linkId":"link-old","destination":"https://example.com","deepLinkUrl":null,""" +
            """"isDeferred":true,"matchType":"probabilistic","matchConfidence":0.85,""" +
            """"matchGuaranteed":false,"customParams":{"promo":"summer"}}"""
        prefs.edit().putString(StorageKeys.CACHED_ATTRIBUTION, older).commit()

        val cached = storage.cachedAttribution
        assertEquals("link-old", cached?.linkId)
        assertEquals(MatchType.PROBABILISTIC, cached?.matchType)
        assertEquals(0.85, cached?.matchConfidence)
        assertEquals(mapOf("promo" to "summer"), cached?.customParams)
        assertFalse(cached?.matchGuaranteed ?: true)
    }

    @Test
    fun corruptDomainsReadAsEmpty() {
        prefs.edit().putString(StorageKeys.CACHED_DOMAINS, "[\"go.acme.com\"").commit()

        assertTrue(storage.cachedDomains.isEmpty())
    }

    @Test
    fun domainsOfTheWrongShapeReadAsEmpty() {
        prefs.edit().putString(StorageKeys.CACHED_DOMAINS, """{"domains":"go.acme.com"}""").commit()

        assertTrue(storage.cachedDomains.isEmpty())
    }
}
