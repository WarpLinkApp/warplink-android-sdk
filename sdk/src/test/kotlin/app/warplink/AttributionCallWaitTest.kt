package app.warplink

import android.app.Activity
import app.warplink.LoopbackJsonServer.Reply
import app.warplink.internal.Storage
import app.warplink.internal.referral.ReferralFixtures.INSTALL_ID
import app.warplink.internal.referral.ReferralFixtures.TOKEN_MATCH_JSON
import org.junit.Test
import org.robolectric.Robolectric
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A claim and a trial made while the first-launch check is still open wait for
 * it, so they carry the install it names.
 */
class AttributionCallWaitTest : AttributionCallTestBase() {

    @Test
    fun `WL-S79 calls during the first check send once after its answer, with the install`() {
        serve(Reply(200, TOKEN_MATCH_JSON, gate = releaseReply))
        configure(automatic = true)
        awaitRequest()

        claimAndStartTrial()
        releaseReply.countDown()
        awaitBothAnswers()

        assertEquals(3, api.requestLines.size)
        for (path in listOf(CLAIMS, CONVERSIONS)) {
            assertEquals(INSTALL_ID, bodyOf(path).getString("install_id"), path)
            assertEquals(Storage(context).traffic.installationId, bodyOf(path).getString("installation_id"), path)
        }
    }

    @Test
    fun `WL-S79 a check that fails still lets the calls send`() {
        serve(Reply(400, """{"error":{"code":"BAD_REQUEST","message":"no"}}""", gate = releaseReply))
        configure(automatic = true)
        awaitRequest()

        claimAndStartTrial()
        releaseReply.countDown()
        awaitBothAnswers()

        assertEquals(3, api.requestLines.size)
        assertFalse(bodyOf(CONVERSIONS).has("install_id"))
    }

    @Test
    fun `WL-S79 a check that finds nothing still lets the calls send`() {
        serve(Reply(200, """{"matched":false}""", gate = releaseReply))
        configure(automatic = true)
        awaitRequest()

        claimAndStartTrial()
        releaseReply.countDown()
        awaitBothAnswers()

        assertEquals(3, api.requestLines.size)
        assertFalse(bodyOf(CLAIMS).has("install_id"))
    }

    @Test
    fun `WL-S79 a check still waiting for the foreground holds the calls`() {
        putProcessInBackground()
        serve(Reply(200, TOKEN_MATCH_JSON))
        configure(automatic = true)

        claimAndStartTrial()
        watchMainLooperFor()
        assertTrue(api.requestLines.isEmpty(), "nothing is sent before the check ran")

        Robolectric.buildActivity(Activity::class.java).create().start()
        awaitBothAnswers()

        assertEquals(INSTALL_ID, bodyOf(CLAIMS).getString("install_id"))
        assertEquals(INSTALL_ID, bodyOf(CONVERSIONS).getString("install_id"))
    }

    @Test
    fun `WL-S79 an abandoned check still lets the calls send`() {
        serve(Reply(200, TOKEN_MATCH_JSON, gate = releaseReply))
        configure(automatic = true)
        awaitRequest()

        claimAndStartTrial()
        configure(automatic = false)
        releaseReply.countDown()
        awaitBothAnswers()

        assertFalse(bodyOf(CONVERSIONS).has("install_id"))
    }

    @Test
    fun `WL-S79 with no check in flight the calls send at once`() {
        api.serveReplies(ANSWER, ANSWER)
        configure(automatic = false)

        claimAndStartTrial()
        awaitBothAnswers()

        assertEquals(2, api.requestLines.size)
    }

    @Test
    fun `an id that cannot be sent fails without waiting`() {
        serve(Reply(200, TOKEN_MATCH_JSON, gate = releaseReply))
        configure(automatic = true)
        awaitRequest()

        WarpLink.claimReferral("") { claim = it }
        WarpLink.trialStarted("") { trial = it }

        assertTrue(claim!!.isFailure)
        assertTrue(trial!!.isFailure)
    }

    /** Answers the first check with [match], then the two calls. */
    private fun serve(match: Reply) = api.serveReplies(match, ANSWER, ANSWER)
}
