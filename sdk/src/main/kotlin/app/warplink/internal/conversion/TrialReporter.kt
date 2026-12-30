package app.warplink.internal.conversion

import app.warplink.TrialStartedResult
import app.warplink.WarpLinkError
import app.warplink.internal.BoundedRetry
import app.warplink.internal.invalidUserId
import app.warplink.internal.onMainThread
import app.warplink.internal.referral.ReferralClaimEvidence
import app.warplink.internal.referral.ReferralContext

/** `WarpLink.trialStarted`: counts a free trial for the link behind this install. */
internal object TrialReporter {

    /** A null [context] means the SDK is not configured. */
    fun report(
        userId: String,
        context: ReferralContext?,
        callback: (Result<TrialStartedResult>) -> Unit,
    ) {
        if (context == null) {
            callback(Result.failure(WarpLinkError.NotConfigured))
            return
        }
        invalidUserId(userId, "userId")?.let {
            callback(Result.failure(it))
            return
        }
        context.afterDeferredCheck { send(userId, context, callback) }
    }

    private fun send(userId: String, context: ReferralContext, callback: (Result<TrialStartedResult>) -> Unit) {
        val stores = context.stores
        val evidence = ReferralClaimEvidence.current(
            stores.evidence, stores.nowSeconds(), context.storage.traffic.installationId
        )
        BoundedRetry(scheduler = context.apiClient, settings = context.settings).run<TrialStartedResult>(
            attempt = { number, done ->
                context.apiClient.reportTrial(
                    userId = userId,
                    installId = evidence.installId,
                    installationId = evidence.installationId,
                    timeoutMs = context.settings.timeoutMsFor(number),
                    logger = context.logger,
                    callback = done,
                )
            },
            deliver = { result -> onMainThread { callback(result) } },
        )
    }
}
