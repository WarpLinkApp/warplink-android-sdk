package app.warplink.internal.referral

import app.warplink.WarpLinkError
import app.warplink.internal.RateLimit
import app.warplink.internal.readErrorBody
import java.net.HttpURLConnection

/**
 * The failure for a response whose status carries a referral meaning, or null
 * for any other status, which the caller words as it always did.
 *
 * Only the two statuses the recovery-token rules add are read here: a 400 that
 * refuses the token and a 503 that says the token is not confirmed yet.
 */
internal fun HttpURLConnection.referralFailureOrNull(): WarpLinkError? {
    val status = responseCode
    if (status != ReferralMessages.REFUSAL_STATUS && status != ReferralMessages.PENDING_STATUS) return null
    val body = readErrorBody()
    val known = body.code in KNOWN_CODES
    if (!known) return null
    val retryAfter = RateLimit.parseRetryAfter(getHeaderField("Retry-After"))
    return ReferralHttp.failure(status, body.code, body.message, retryAfter)
}

private val KNOWN_CODES = setOf(
    ReferralHttp.TOKEN_EXPIRED_CODE,
    ReferralHttp.TOKEN_INVALID_CODE,
    ReferralHttp.TOKEN_PENDING_CODE,
)
