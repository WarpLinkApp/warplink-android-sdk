package app.warplink.internal

import app.warplink.WarpLinkError

/** The longest id the server takes for a person, in UTF-16 units. */
private const val MAX_USER_ID_LENGTH = 128

/**
 * The failure for an id the server would refuse, or null for one it takes.
 *
 * @param name the id's parameter name, for the failure message.
 */
internal fun invalidUserId(id: String, name: String): WarpLinkError? =
    if (id.length in 1..MAX_USER_ID_LENGTH) {
        null
    } else {
        WarpLinkError.ServerError(400, "$name must be 1 to $MAX_USER_ID_LENGTH characters")
    }
