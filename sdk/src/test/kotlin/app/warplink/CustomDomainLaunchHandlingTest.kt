package app.warplink

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.warplink.internal.SdkSession
import app.warplink.internal.UriParser
import app.warplink.internal.startAutomaticHandling
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper
import kotlin.test.assertEquals

/**
 * A first launch on a custom domain is resolved by the SDK only when
 * `automaticDeepLinks` is on. The session's injected `resolve` records every
 * dispatch synchronously, so the count is the outcome, with nothing to wait for.
 */
@RunWith(RobolectricTestRunner::class)
class CustomDomainLaunchHandlingTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val host = "first-launch.example.test"
    private val dispatched = mutableListOf<Uri>()

    @Before
    fun setUp() = UriParser.setDeclaredDomains(listOf(host))

    @After
    fun tearDown() = UriParser.resetKnownDomains()

    private fun launchOnACustomDomain(automaticDeepLinks: Boolean) {
        val session = SdkSession.create(
            app,
            "wl_live_abcdefghijklmnopqrstuvwxyz012345",
            WarpLinkOptions(
                automaticDeepLinks = automaticDeepLinks,
                automaticDeferredDeepLinks = false,
                onLink = {}
            ),
            resolve = { uri, _ -> dispatched.add(uri) }
        )
        session.startAutomaticHandling(checkDeferred = {}, onDeferred = {})
        Robolectric.buildActivity(
            Activity::class.java,
            Intent().apply { data = Uri.parse("https://$host/abc123") }
        ).setup()
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun `automaticDeepLinks off records no dispatch for a custom domain launch`() {
        launchOnACustomDomain(automaticDeepLinks = false)

        assertEquals(emptyList(), dispatched)
    }

    @Test
    fun `automaticDeepLinks on records exactly one dispatch for the same launch`() {
        launchOnACustomDomain(automaticDeepLinks = true)

        assertEquals(listOf(Uri.parse("https://$host/abc123")), dispatched)
    }
}
