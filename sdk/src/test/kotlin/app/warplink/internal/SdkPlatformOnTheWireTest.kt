package app.warplink.internal

import app.warplink.WarpLink
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/**
 * Every attribution request names the SDK it came from, not only one that
 * carries a Tether code, so a request from React Native or Flutter on Android
 * can be told apart from native Android.
 */
@RunWith(RobolectricTestRunner::class)
class SdkPlatformOnTheWireTest {

    private val client = ApiClient("wl_test_abcdefghijklmnopqrstuvwxyz012345", "http://localhost:1")
    private val signals = DeviceSignals("en-US", -300, "America/Toronto")
    private val linkId = "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d"

    @Before
    fun setUp() {
        WarpLink.reset()
    }

    @After
    fun tearDown() {
        WarpLink.reset()
    }

    private fun platformOf(
        signals: DeviceSignals? = this.signals,
        referrer: String? = null,
        recoveryToken: String? = null,
        tetherCode: String? = null,
    ): String = client.buildAttributionBody(
        signals, "1.4.1", null, referrer,
        recoveryToken = recoveryToken, tetherCode = tetherCode,
    ).getString("sdk_platform")

    @Test
    fun `WL-S77 every request carries sdk_platform android when no wrapper is declared`() {
        assertEquals("android", platformOf())
        assertEquals("android", platformOf(signals = null, referrer = linkId))
        assertEquals("android", platformOf(signals = null, recoveryToken = "token"))
        assertEquals("android", platformOf(signals = null, tetherCode = "wl1t_code"))
    }

    @Test
    fun `WL-S77 the React Native bridge reports react-native on every request`() {
        WarpLink.declareHostWrapper("react-native")

        assertEquals("react-native", platformOf())
        assertEquals("react-native", platformOf(signals = null, referrer = linkId))
        assertEquals("react-native", platformOf(signals = null, recoveryToken = "token"))
    }

    @Test
    fun `WL-S77 the Flutter plugin reports flutter on every request`() {
        WarpLink.declareHostWrapper("flutter")

        assertEquals("flutter", platformOf())
        assertEquals("flutter", platformOf(signals = null, tetherCode = "wl1t_code"))
    }

    @Test
    fun `an unknown wrapper name is ignored`() {
        WarpLink.declareHostWrapper("react-native")
        WarpLink.declareHostWrapper("unity")
        WarpLink.declareHostWrapper("")

        assertEquals("react-native", platformOf())
    }

    @Test
    fun `a wrapper declared before configure survives it`() {
        WarpLink.declareHostWrapper("flutter")
        // configure() with a malformed key leaves the SDK unconfigured and builds no session.
        WarpLink.configure(androidx.test.core.app.ApplicationProvider.getApplicationContext(), "bad")

        assertEquals("flutter", platformOf())
    }
}
