package app.warplink

import android.app.ActivityManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.warplink.LoopbackJsonServer.Reply
import app.warplink.internal.RetrySettings
import app.warplink.internal.Storage
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import java.util.concurrent.CountDownLatch

/** A claim and a trial for one user against a stub API, over a freshly configured SDK. */
@RunWith(RobolectricTestRunner::class)
abstract class AttributionCallTestBase {

    private val key = "wl_live_abcdefghijklmnopqrstuvwxyz012345"
    internal lateinit var context: Context
    internal val api = LoopbackJsonServer(ANSWER.body)
    internal val releaseReply = CountDownLatch(1)
    internal var claim: Result<ReferralClaimResult>? = null
    internal var trial: Result<TrialStartedResult>? = null

    @Before
    fun setUp() {
        WarpLink.reset()
        context = ApplicationProvider.getApplicationContext()
        // A fresh validation is cached, so the stub sees no validation request.
        Storage(context).apply {
            clearAll()
            apiKeyValidatedAt = System.currentTimeMillis()
        }
        WarpLink.retrySettingsOverride = RetrySettings.NO_WAIT
    }

    @After
    fun tearDown() {
        releaseReply.countDown()
        api.close()
        WarpLink.reset()
    }

    internal fun configure(automatic: Boolean) {
        WarpLink.configure(
            context, key,
            WarpLinkOptions(
                apiEndpoint = api.baseUrl, automaticDeepLinks = false, automaticDeferredDeepLinks = automatic
            )
        )
    }

    internal fun claimAndStartTrial() {
        WarpLink.claimReferral("user-42") { claim = it }
        WarpLink.trialStarted("user-42") { trial = it }
    }

    internal fun awaitRequest() {
        // The check reads the install referrer first, which answers on the main looper.
        idleMainLooperUntil(api.requestReceived, message = "no request reached the wire")
    }

    internal fun awaitBothAnswers() {
        idleMainLooperUntil(message = "a call was never answered") { claim != null && trial != null }
    }

    internal fun bodyOf(path: String): JSONObject =
        JSONObject(api.requestBodies[api.requestLines.indexOfFirst { it.contains(path) }])

    /** The process the SDK sees is cached: no activity on screen, as when a push starts the app. */
    internal fun putProcessInBackground() {
        val info = ActivityManager.RunningAppProcessInfo().apply {
            pid = android.os.Process.myPid()
            processName = context.packageName
            importance = ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED
        }
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        Shadows.shadowOf(manager).setProcesses(listOf(info))
    }

    internal companion object {
        const val CLAIMS = "/referrals/claims"
        const val CONVERSIONS = "/conversions"

        /** Read as `none` by the claim and as `counted` by the trial, in either order. */
        val ANSWER = Reply(200, """{"status":"counted"}""")
    }
}
