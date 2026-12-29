package app.warplink.internal

import app.warplink.WarpLinkError
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection

/** The API's error code for a link whose password was not supplied. */
private const val PASSWORD_REQUIRED = "PASSWORD_REQUIRED"

/** The API's error code for an SDK key tied to a different app than the one asking. */
internal const val KEY_APP_MISMATCH = "KEY_APP_MISMATCH"

/** The `error` object of an API error body. */
internal data class ErrorBody(val code: String?, val message: String?)

/**
 * The `{"error":{"code","message"}}` body of a refusal, or an empty one when
 * the body is absent or unreadable.
 *
 * A refusal has no body on `inputStream`; reading it throws, so this reads
 * `errorStream`. Deliberately not rethrown: a malformed error body would
 * otherwise surface as a decoding failure and hide the refusal itself.
 */
internal fun HttpURLConnection.readErrorBody(): ErrorBody {
    val text = try {
        errorStream?.let { stream ->
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        }
    } catch (_: IOException) {
        null
    } ?: return ErrorBody(null, null)
    return try {
        val error = JSONObject(text).optJSONObject("error")
        ErrorBody(error?.optStringOrNull("code"), error?.optStringOrNull("message"))
    } catch (_: JSONException) {
        ErrorBody(null, null)
    }
}

/**
 * Tells the two 403s of resolve apart. Resolve answers 403 for a rejected key
 * AND for a password protected link, and only the body's error code separates
 * them. A refusal the SDK cannot read keeps the older meaning rather than
 * accusing every 403 of being password protected.
 */
internal fun refusalFor(conn: HttpURLConnection): WarpLinkError {
    return if (conn.readErrorBody().code == PASSWORD_REQUIRED) {
        WarpLinkError.PasswordRequired
    } else {
        WarpLinkError.InvalidApiKey
    }
}

/**
 * The error for a 401 or 403 from a route an SDK key calls with its app named
 * (attribution match, referral claims).
 *
 * A 403 is a rejected key, or a valid key tied to another app, and only the
 * body's error code tells them apart. Anything else, a 403 whose body cannot be
 * read included, is a rejected key.
 */
internal fun keyRefusalFor(conn: HttpURLConnection): WarpLinkError {
    val mismatch = conn.responseCode == 403 && conn.readErrorBody().code == KEY_APP_MISMATCH
    return if (mismatch) WarpLinkError.KeyAppMismatch else WarpLinkError.InvalidApiKey
}
