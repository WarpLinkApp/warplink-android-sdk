package app.warplink

/**
 * The answer to [WarpLink.trialStarted]. All three are ordinary answers, not
 * errors.
 */
enum class TrialStartedResult(val wireValue: String) {
    /** The trial was counted for the link this install came from. */
    COUNTED("counted"),

    /** The trial of this user was counted before. */
    ALREADY_COUNTED("already_counted"),

    /**
     * Nothing was counted: counting free trials is off for this app in the
     * dashboard, or no WarpLink link led to this install. With debug logging on,
     * the SDK logs which.
     */
    NOT_COUNTED("not_counted");

    companion object {
        /** The result for [value], or null for one this SDK does not know. */
        fun fromWireValue(value: String?): TrialStartedResult? =
            entries.firstOrNull { it.wireValue == value }
    }
}
