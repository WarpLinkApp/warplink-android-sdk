package app.warplink.internal.conversion

import app.warplink.TrialStartedResult
import app.warplink.WarpLinkError
import app.warplink.internal.ApiClient
import app.warplink.internal.BoundedAttempt
import app.warplink.internal.Cancellable
import app.warplink.internal.Logger
import app.warplink.internal.keyRefusalFor
import app.warplink.internal.unexpectedStatus
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection

/**
 * The server's reasons for not counting. Only these reach the debug log, so no
 * other text of an answer can.
 */
private val NOT_COUNTED_CAUSES = mapOf(
    "not_set_up" to "counting is off for this app in the dashboard",
    "no_install" to "no WarpLink link led to this install",
)

/**
 * One trial report to `POST /v1/conversions`.
 *
 * The server counts one trial for a user, so a retried request cannot count
 * twice. [logger] gets the server's reason when nothing was counted.
 *
 * @return the request now on the wire.
 */
internal fun ApiClient.reportTrial(
    userId: String,
    installId: String?,
    installationId: String,
    timeoutMs: Int?,
    logger: Logger?,
    callback: (Result<TrialStartedResult>) -> Unit,
): Cancellable {
    val attempt = BoundedAttempt(timeoutMs, mainHandler, executor)
    executor.execute {
        val result = try {
            val conn = makeConnection("/conversions", method = "POST", timeoutMs = timeoutMs)
            attempt.open(conn)
            try {
                writeBody(conn, trialBody(userId, installId, installationId, packageName))
                trialResult(conn, logger)
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            // Any failure, a runtime exception from the connection included,
            // must still reach the callback as a network error.
            Result.failure(WarpLinkError.NetworkError(e))
        }
        val settled = attempt.settle(result)
        mainHandler.post { callback(settled) }
    }
    return Cancellable { attempt.cancel() }
}

private fun trialBody(
    userId: String,
    installId: String?,
    installationId: String,
    packageName: String?,
): JSONObject {
    val body = JSONObject()
        .put("event", "trial")
        .put("user_id", userId)
        .put("platform", "android")
        .put("installation_id", installationId)
    if (!packageName.isNullOrEmpty()) body.put("app_package_name", packageName)
    installId?.let { body.put("install_id", it) }
    return body
}

private fun ApiClient.trialResult(conn: HttpURLConnection, logger: Logger?): Result<TrialStartedResult> =
    when (conn.responseCode) {
        200 -> Result.success(decodeResult(conn, logger))
        401, 403 -> Result.failure(keyRefusalFor(conn))
        else -> Result.failure(unexpectedStatus(conn))
    }

/**
 * A 200 this version cannot read is `NOT_COUNTED`, since a trial report must
 * never fail the trial that triggered it.
 */
private fun ApiClient.decodeResult(conn: HttpURLConnection, logger: Logger?): TrialStartedResult {
    val body = try {
        JSONObject(readResponse(conn))
    } catch (_: IOException) {
        JSONObject()
    } catch (_: JSONException) {
        JSONObject()
    }
    val result = TrialStartedResult.fromWireValue(body.opt("status") as? String)
        ?: TrialStartedResult.NOT_COUNTED
    if (result == TrialStartedResult.NOT_COUNTED) {
        val reason = body.optString("reason")
        NOT_COUNTED_CAUSES[reason]?.let { logger?.log("Trial not counted ($reason): $it") }
    }
    return result
}
