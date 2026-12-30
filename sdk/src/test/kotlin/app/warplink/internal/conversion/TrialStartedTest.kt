package app.warplink.internal.conversion

import android.os.Looper
import app.warplink.LoopbackJsonServer
import app.warplink.LoopbackJsonServer.Reply
import app.warplink.TrialStartedResult
import app.warplink.WarpLink
import app.warplink.WarpLinkError
import app.warplink.idleMainLooperUntil
import app.warplink.internal.Logger
import app.warplink.internal.referral.ReferralClaimTestBase
import app.warplink.internal.referral.ReferralFixtures.API_KEY
import app.warplink.internal.referral.ReferralFixtures.INSTALLER_ID
import app.warplink.internal.referral.ReferralFixtures.INSTALL_ID
import app.warplink.internal.referral.ReferralFixtures.validToken
import org.json.JSONObject
import org.junit.Test
import org.robolectric.shadows.ShadowLog
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** `trialStarted`: what it sends, what it answers and how it fails. */
class TrialStartedTest : ReferralClaimTestBase() {

    private fun trial(
        server: LoopbackJsonServer,
        userId: String = INSTALLER_ID,
        logger: Logger? = null,
    ): Result<TrialStartedResult> {
        val done = CountDownLatch(1)
        var result: Result<TrialStartedResult>? = null
        TrialReporter.report(userId, referralContext(server, logger)) { result = it; done.countDown() }
        idleMainLooperUntil(done)
        return assertNotNull(result)
    }

    private fun answering(body: String) = stub(Reply(200, body))

    /** The debug lines of one trial report for [USER] that the server answered with [body]. */
    private fun logLines(body: String): List<String> {
        ShadowLog.clear()
        trial(answering(body), USER, Logger(true))
        return ShadowLog.getLogsForTag("WarpLink").map { it.msg }
    }

    @Test
    fun `WL-S78 the request names the trial, the user and the install`() {
        storage.referral.evidence.rememberInstall(INSTALL_ID)
        storage.referral.evidence.rememberToken(validToken(), null)
        val server = answering(COUNTED)

        trial(server, " user-42 ").getOrThrow()

        assertTrue(server.requestLines.single().startsWith("POST /conversions "))
        assertTrue(server.requestHeaders.single().any { it == "Authorization: Bearer $API_KEY" })
        val body = JSONObject(server.requestBodies.single())
        assertEquals(
            setOf("event", "user_id", "platform", "install_id", "installation_id"),
            body.keys().asSequence().toSet(),
        )
        assertEquals("trial", body.getString("event"))
        assertEquals(" user-42 ", body.getString("user_id"))
        assertEquals("android", body.getString("platform"))
        assertEquals(INSTALL_ID, body.getString("install_id"))
        assertEquals(storage.traffic.installationId, body.getString("installation_id"))
    }

    @Test
    fun `WL-S78 an install with no stored match sends no install id`() {
        storage.referral.evidence.rememberInstall("not-a-uuid")
        val server = answering(COUNTED)

        trial(server).getOrThrow()

        val body = JSONObject(server.requestBodies.single())
        assertFalse(body.has("install_id"))
        assertEquals(storage.traffic.installationId, body.getString("installation_id"))
    }

    @Test
    fun `WL-S78 each answer`() {
        val cases = mapOf(
            "counted" to TrialStartedResult.COUNTED,
            "already_counted" to TrialStartedResult.ALREADY_COUNTED,
            "not_counted" to TrialStartedResult.NOT_COUNTED,
        )
        for ((wire, expected) in cases) {
            val server = answering("""{"status":"$wire","reason":"not_set_up"}""")

            assertEquals(expected, trial(server).getOrThrow(), wire)
        }
    }

    @Test
    fun `WL-S78 an answer this version cannot read is not counted`() {
        for (body in listOf("""{"status":"queued"}""", """{"status":1}""", "{}", "<html>no</html>")) {
            assertEquals(TrialStartedResult.NOT_COUNTED, trial(answering(body)).getOrThrow(), body)
        }
    }

    @Test
    fun `WL-S78 the debug log says why a trial was not counted`() {
        val causes = mapOf(
            "not_set_up" to "counting is off for this app in the dashboard",
            "no_install" to "no WarpLink link led to this install",
        )
        for ((reason, cause) in causes) {
            val lines = logLines("""{"status":"not_counted","reason":"$reason"}""")

            assertEquals(listOf("Trial not counted ($reason): $cause"), lines.filter { "Trial not counted" in it })
            assertTrue(lines.none { USER in it }, reason)
        }
    }

    @Test
    fun `a counted trial and a reason this version does not know log no reason`() {
        for (body in listOf(COUNTED, """{"status":"not_counted","reason":"$USER"}""")) {
            val lines = logLines(body)

            assertTrue(lines.none { "Trial not counted" in it || USER in it }, body)
        }
    }

    @Test
    fun `WL-S78 a user id the server would refuse fails with no request`() {
        val server = stub()

        // The server counts UTF-16 units, so 65 two-unit characters are too long.
        for (userId in listOf("", "x".repeat(129), "\uD83D\uDE00".repeat(65))) {
            val error = assertIs<WarpLinkError.ServerError>(trial(server, userId).exceptionOrNull())
            assertEquals(400, error.statusCode)
            assertEquals("userId must be 1 to 128 characters", error.message)
        }
        assertEquals(0, server.requestLines.size)
        assertTrue(trial(answering(COUNTED), "x".repeat(128)).isSuccess)
    }

    @Test
    fun `calling before configure fails as not configured`() {
        WarpLink.reset()
        var result: Result<TrialStartedResult>? = null

        WarpLink.trialStarted("user-42") { result = it }

        assertEquals(WarpLinkError.NotConfigured, result?.exceptionOrNull())
        WarpLink.trialStarted("user-42")
    }

    @Test
    fun `WL-S78 a transient failure is retried and then succeeds`() {
        val server = stub(Reply(500, SERVER_FAULT), Reply(200, COUNTED))

        assertEquals(TrialStartedResult.COUNTED, trial(server).getOrThrow())

        assertEquals(2, server.requestBodies.size)
        assertEquals(server.requestBodies[0], server.requestBodies[1])
    }

    @Test
    fun `no network is an error`() {
        val server = track(LoopbackJsonServer("{}"))
        server.close()

        assertIs<WarpLinkError.NetworkError>(trial(server).exceptionOrNull())
    }

    @Test
    fun `a refused key is an error and is not asked again`() {
        val server = stub(Reply(401, """{"error":{"code":"UNAUTHORIZED","message":"no"}}"""))

        assertIs<WarpLinkError.InvalidApiKey>(trial(server).exceptionOrNull())
        assertEquals(1, server.requestLines.size)
    }

    @Test
    fun `WL-S76 a key tied to another app is its own error`() {
        val server = stub(Reply(403, """{"error":{"code":"KEY_APP_MISMATCH","message":"no"}}"""))

        assertIs<WarpLinkError.KeyAppMismatch>(trial(server).exceptionOrNull())
        assertEquals(1, server.requestLines.size)
    }

    @Test
    fun `WL-S78 the answer arrives on the main thread`() {
        val context = referralContext(answering(COUNTED))
        val done = CountDownLatch(1)
        var onMain = false

        thread {
            TrialReporter.report("user-42", context) {
                onMain = Looper.myLooper() == Looper.getMainLooper()
                done.countDown()
            }
        }
        idleMainLooperUntil(done)

        assertTrue(onMain)
    }

    private companion object {
        const val USER = "person-42"
        const val COUNTED = """{"status":"counted","reason":null}"""
        const val SERVER_FAULT = """{"error":{"code":"INTERNAL","message":"no"}}"""
    }
}
