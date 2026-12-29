package app.warplink.internal

import app.warplink.LoopbackJsonServer
import app.warplink.WarpLinkError
import app.warplink.idleMainLooperUntil
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * A key tied to another app is valid, so a 403 that says so must not read as a
 * rejected key. A 403 with any other code keeps its older meaning.
 */
@RunWith(RobolectricTestRunner::class)
class KeyAppMismatchTest {

    private val servers = mutableListOf<LoopbackJsonServer>()

    @After
    fun tearDown() {
        servers.forEach { it.close() }
    }

    private fun matchAnswer(status: Int, body: String): Result<AttributionResponse> {
        val server = LoopbackJsonServer(body, status).also {
            servers.add(it)
            it.serveOnce()
        }
        val client = ApiClient("wl_test_abcdefghijklmnopqrstuvwxyz012345", server.baseUrl)
        var result: Result<AttributionResponse>? = null
        client.matchAttribution(null, "1.4.1", null, isReinstall = false) { result = it }
        idleMainLooperUntil(message = "the match request never answered") { result != null }
        return assertNotNull(result)
    }

    @Test
    fun `WL-S76 a 403 that names KEY_APP_MISMATCH is its own error`() {
        val error = matchAnswer(403, MISMATCH_BODY).exceptionOrNull()

        assertIs<WarpLinkError.KeyAppMismatch>(error)
    }

    @Test
    fun `WL-S76 a 403 with another code stays an invalid key`() {
        val error = matchAnswer(403, """{"error":{"code":"FORBIDDEN","message":"no"}}""").exceptionOrNull()

        assertIs<WarpLinkError.InvalidApiKey>(error)
    }

    @Test
    fun `WL-S76 a 403 with no readable body stays an invalid key`() {
        assertIs<WarpLinkError.InvalidApiKey>(matchAnswer(403, "").exceptionOrNull())
        assertIs<WarpLinkError.InvalidApiKey>(matchAnswer(403, "not json").exceptionOrNull())
    }

    @Test
    fun `WL-S76 only a 403 carries the mismatch`() {
        val error = matchAnswer(401, MISMATCH_BODY).exceptionOrNull()

        assertIs<WarpLinkError.InvalidApiKey>(error)
    }

    @Test
    fun `the mismatch tells the developer which key to use`() {
        val text = WarpLinkError.KeyAppMismatch.message.orEmpty()

        assertTrue("different app" in text, text)
        assertTrue("SDK keys" in text, text)
        assertFalse("invalid" in text, "this key is valid, only for another app")
    }

    @Test
    fun `the mismatch is not retried`() {
        assertFalse(isRetryable(WarpLinkError.KeyAppMismatch))
    }

    private companion object {
        const val MISMATCH_BODY = """{"error":{"code":"KEY_APP_MISMATCH","message":"wrong app"}}"""
    }
}
