package app.warplink.internal.referral

import app.warplink.ReferralClaimResult
import app.warplink.internal.BoundedRetry
import app.warplink.internal.invalidUserId
import app.warplink.internal.onMainThread

/**
 * `WarpLink.claimReferral` and `WarpLink.signedUp`: credits the referral behind this install to the
 * person who just signed up.
 *
 * Claiming is idempotent on the server for one installer and app, so the same
 * installer id may be sent again, and a retried request cannot credit twice.
 * `none` is an ordinary answer, not an error.
 */
internal object ReferralClaimer {

    fun claim(
        installerId: String,
        context: ReferralContext,
        idName: String = "installerId",
        callback: (Result<ReferralClaimResult>) -> Unit,
    ) {
        invalidUserId(installerId, idName)?.let {
            callback(Result.failure(it))
            return
        }
        context.afterDeferredCheck { send(installerId, context, callback) }
    }

    private fun send(
        installerId: String,
        context: ReferralContext,
        callback: (Result<ReferralClaimResult>) -> Unit,
    ) {
        val stores = context.stores
        val evidence = ReferralClaimEvidence.current(
            stores.evidence, stores.nowSeconds(), context.storage.traffic.installationId
        )
        BoundedRetry(scheduler = context.apiClient, settings = context.settings).run<ReferralClaimResult>(
            attempt = { number, done ->
                context.apiClient.claimReferral(
                    installerId = installerId,
                    evidence = evidence,
                    timeoutMs = context.settings.timeoutMsFor(number),
                    onTokenRefused = { evidence.recoveryToken?.let { stores.evidence.clearToken(it) } },
                    callback = done,
                )
            },
            deliver = { result -> onMainThread { callback(result) } },
        )
    }
}
