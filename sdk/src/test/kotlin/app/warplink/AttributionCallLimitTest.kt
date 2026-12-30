package app.warplink

import android.app.Activity
import android.net.Uri
import app.warplink.LoopbackJsonServer.Answer
import app.warplink.LoopbackJsonServer.Reply
import app.warplink.internal.Storage
import app.warplink.internal.referral.ReferralFixtures.INSTALL_ID
import app.warplink.internal.referral.ReferralFixtures.TOKEN_MATCH_JSON
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A claim and a trial never wait for the deferred check without a limit: 15
 * seconds at most, and not at all for a check that will send nothing.
 */
class AttributionCallLimitTest : AttributionCallTestBase() {

    @Test
    fun `WL-S79 with no activity both go once after 15 seconds, with what is held then`() {
        putProcessInBackground()
        api.serveReplies(ANSWER, ANSWER, Reply(200, TOKEN_MATCH_JSON))
        configure(automatic = true)
        claimAndStartTrial()

        advanceBy(14_999)
        watchMainLooperFor()
        assertTrue(api.requestLines.isEmpty(), "nothing is sent before the limit")
        Storage(context).referral.evidence.rememberInstall(INSTALL_ID)
        advanceBy(1)
        awaitBothAnswers()

        assertEquals(INSTALL_ID, bodyOf(CLAIMS).getString("install_id"))
        assertEquals(INSTALL_ID, bodyOf(CONVERSIONS).getString("install_id"))

        // The check runs at the first activity, and neither call goes again.
        Robolectric.buildActivity(Activity::class.java).create().start()
        idleMainLooperUntil(message = "the check never ran") { api.requestLines.size == 3 }
        watchMainLooperFor()
        assertEquals(3, api.requestLines.size)
    }

    @Test
    fun `WL-S79 a finished install sends at once while a tap is unanswered`() {
        Storage(context).deferredCheckCompleted = true
        putProcessInBackground()
        api.serveScript(Answer.HANG, Answer.RESPOND, Answer.RESPOND)
        configure(automatic = true)
        WarpLink.handleDeepLink(Uri.parse("https://aplnk.to/abc")) {}
        awaitRequest()

        claimAndStartTrial()
        awaitBothAnswers()

        assertEquals(3, api.requestLines.size)
    }

    @Test
    fun `WL-S79 a check the age rule will refuse holds no call`() {
        val app = Shadows.shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName)
        app.firstInstallTime = System.currentTimeMillis() - 31 * DAY_MS

        assertBothSendAtOnceWithAQueuedCheck()
    }

    @Test
    fun `WL-S79 a check waiting out a failure holds no call`() {
        Storage(context).traffic.beginAttempt(System.currentTimeMillis())

        assertBothSendAtOnceWithAQueuedCheck()
    }

    /** Starts the app with no activity, so the automatic check is queued, and sends without moving the clock. */
    private fun assertBothSendAtOnceWithAQueuedCheck() {
        putProcessInBackground()
        api.serveReplies(ANSWER, ANSWER)
        configure(automatic = true)

        claimAndStartTrial()
        awaitBothAnswers()

        assertEquals(2, api.requestLines.size)
    }

    private companion object {
        const val DAY_MS = 86_400_000L
    }
}
