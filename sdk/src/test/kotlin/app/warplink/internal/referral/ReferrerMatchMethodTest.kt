package app.warplink.internal.referral

import app.warplink.referral.EvidenceClass
import app.warplink.referral.MatchMethod
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

/**
 * `android_referrer` is an invitation token from the Play referrer. `referrer` is a plain
 * link id from the Play referrer. Each reads as its own method.
 */
@RunWith(RobolectricTestRunner::class)
class ReferrerMatchMethodTest {

    @Test
    fun `WL-S46 referrer and android_referrer read as different methods`() {
        assertEquals(MatchMethod.REFERRER, MatchMethod.fromWireValue("referrer"))
        assertEquals(MatchMethod.ANDROID_REFERRER, MatchMethod.fromWireValue("android_referrer"))
        assertNotEquals(MatchMethod.REFERRER, MatchMethod.ANDROID_REFERRER)
    }

    @Test
    fun `WL-S46 every method round trips its wire value`() {
        for (method in MatchMethod.entries) {
            assertEquals(method, MatchMethod.fromWireValue(method.wireValue))
        }
    }

    @Test
    fun `WL-S46 an unknown method still reads as null`() {
        assertNull(MatchMethod.fromWireValue("referrers"))
        assertNull(MatchMethod.fromWireValue(null))
    }

    @Test
    fun `WL-S46 a match answered with referrer keeps its method and class`() {
        val json = JSONObject().put("match_method", "referrer").put("evidence_class", "legacy_link")

        val fields = ReferralEvidenceFields.fromJson(json)

        assertEquals(MatchMethod.REFERRER, fields.matchMethod)
        assertEquals(EvidenceClass.LEGACY_LINK, fields.evidenceClass)
    }
}
