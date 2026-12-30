package app.warplink.internal.referral

import org.json.JSONObject
import java.util.UUID

/**
 * What a claim sends to name the referral: the install the match created, the
 * recovery token behind it and this installation's id. The first two are
 * optional on the wire.
 */
internal data class ReferralClaimEvidence(
    val installId: String?,
    val recoveryToken: String?,
    /** The server only counts the signup with it. It is not referral evidence. */
    val installationId: String,
) {
    fun body(installerId: String, packageName: String?): JSONObject {
        val body = JSONObject()
            .put("installer_id", installerId)
            .put("platform", "android")
            .put("installation_id", installationId)
        if (!packageName.isNullOrEmpty()) body.put("app_package_name", packageName)
        installId?.let { body.put("install_id", it) }
        recoveryToken?.let { body.put("recovery_token", it) }
        return body
    }

    companion object {
        /**
         * Reads what the SDK holds. A token that has run out is left out, since
         * the server would refuse it, and so is an install id that is not a
         * UUID, for the same reason.
         */
        fun current(
            store: ReferralEvidenceStore,
            nowSeconds: Long,
            installationId: String,
        ): ReferralClaimEvidence {
            val held = store.evidence()
            return ReferralClaimEvidence(
                installId = held.installId?.takeIf(::isUuid),
                recoveryToken = held.usableToken(nowSeconds),
                installationId = installationId,
            )
        }

        private fun isUuid(value: String): Boolean = try {
            UUID.fromString(value)
            true
        } catch (_: IllegalArgumentException) {
            false
        }
    }
}
