package app.warplink

import app.warplink.referral.ReferralClaimStatus
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** `signedUp`: the clear name for a signup. It sends what `claimReferral` sends. */
class SignedUpTest : AttributionCallTestBase() {

    private var signup: Result<ReferralClaimResult>? = null

    private fun awaitSignup() = idleMainLooperUntil(message = "signedUp was never answered") { signup != null }

    @Test
    fun `WL-S80 it sends the same request as claimReferral`() {
        api.serveReplies(ANSWER, ANSWER)
        configure(automatic = false)

        WarpLink.claimReferral(" user-42 ") { claim = it }
        idleMainLooperUntil(message = "the claim was never answered") { claim != null }
        WarpLink.signedUp(" user-42 ") { signup = it }
        awaitSignup()

        val sent = api.requestBodies.filterIndexed { index, _ -> api.requestLines[index].contains(CLAIMS) }
        assertEquals(2, sent.size)
        assertEquals(sent[0], sent[1])
        assertEquals(" user-42 ", bodyOf(CLAIMS).getString("installer_id"))
        assertEquals(ReferralClaimStatus.NONE, signup?.getOrThrow()?.status)
    }

    @Test
    fun `WL-S80 the callback can be left out`() {
        api.serveReplies(ANSWER)
        configure(automatic = false)

        WarpLink.signedUp("user-42")
        awaitRequest()

        assertEquals("user-42", bodyOf(CLAIMS).getString("installer_id"))
    }

    @Test
    fun `WL-S80 a user id the server would refuse fails with no request`() {
        configure(automatic = false)

        for (userId in listOf("", "x".repeat(129))) {
            signup = null
            WarpLink.signedUp(userId) { signup = it }
            awaitSignup()
            val error = assertIs<WarpLinkError.ServerError>(signup?.exceptionOrNull())
            assertEquals("userId must be 1 to 128 characters", error.message)
        }
        assertEquals(0, api.requestLines.size)
    }

    @Test
    fun `WL-S80 it fails before configure`() {
        WarpLink.signedUp("user-42") { signup = it }
        awaitSignup()

        assertIs<WarpLinkError.NotConfigured>(signup?.exceptionOrNull())
    }
}
