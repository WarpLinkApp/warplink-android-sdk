package app.warplink.internal

import org.json.JSONObject

private const val MAX_INSTALL_REFERRER_LENGTH = 16_384

/**
 * The JSON body of `POST /attribution/match`.
 *
 * [isReinstall] describes the install on every match path. A reinstall still
 * qualifies for attribution.
 *
 * When the parsed link belongs to another organization or was deleted, the
 * server can fall back to the device signals in the same request. The
 * fingerprint version identifies which signals the request contains.
 *
 * [sdkPlatform] identifies Android or its [HostWrapper]. Deferred checks send
 * [attemptNumber] to count launches that issued a request.
 *
 * [referrer] carries the parsed link id. [installReferrer] preserves Play's
 * encoding so the server can read campaign data. Trim outer whitespace, omit
 * blank values and keep up to 16,384 characters to match the server limit.
 */
internal fun buildAttributionRequestBody(
    packageName: String?,
    signals: DeviceSignals?,
    sdkVersion: String,
    deviceId: String?,
    referrer: String?,
    isReinstall: Boolean,
    recoveryToken: String?,
    tetherCode: String?,
    sdkPlatform: String,
    installationId: String? = null,
    attemptNumber: Int? = null,
    installReferrer: String? = null,
): JSONObject {
    val body = JSONObject()
    body.put("platform", "android")
    body.put("sdk_platform", sdkPlatform)
    body.put("sdk_version", sdkVersion)
    body.put("is_reinstall", isReinstall)
    // A missing package name allows an organization-wide lookup. An empty one fails validation.
    if (!packageName.isNullOrEmpty()) {
        body.put("app_package_name", packageName)
    }
    if (deviceId != null) {
        body.put("device_id", deviceId)
    }
    if (installationId != null) {
        body.put("installation_id", installationId)
    }
    if (attemptNumber != null) {
        body.put("attempt_number", attemptNumber)
    }
    if (referrer != null) {
        body.put("referrer", referrer)
    }
    installReferrer?.trim()?.take(MAX_INSTALL_REFERRER_LENGTH)?.takeIf { it.isNotEmpty() }?.let {
        body.put("install_referrer", it)
    }
    if (recoveryToken != null) {
        body.put("recovery_token", recoveryToken)
    }
    if (tetherCode != null) {
        body.put("tether_code", tetherCode)
    }
    if (signals != null) {
        putFingerprintSignals(body, signals)
    } else {
        body.put("fingerprint_version", "basic")
    }
    return body
}

private fun putFingerprintSignals(body: JSONObject, signals: DeviceSignals) {
    body.put("accept_language", signals.acceptLanguage)
    // Servers without IANA zone matching use the offset.
    body.put("timezone_offset", signals.timezoneOffset)
    if (signals.timezone.isNotEmpty()) {
        // The IANA zone carries far more entropy than the offset and does
        // not shift at a daylight-saving boundary, so the server prefers it.
        body.put("timezone", signals.timezone)
        body.put("fingerprint_version", "enriched_tz")
    } else {
        body.put("fingerprint_version", "enriched")
    }
}
