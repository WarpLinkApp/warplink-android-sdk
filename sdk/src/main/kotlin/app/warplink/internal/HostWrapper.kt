package app.warplink.internal

/**
 * The SDK that hosts this one, reported as `sdk_platform` on every attribution
 * request: `android`, or the cross-platform SDK a bridge declared.
 *
 * Process-wide and kept across `configure`, because a bridge declares itself
 * once, before it configures.
 */
internal object HostWrapper {

    private const val NATIVE = "android"
    private val wrappers = setOf("react-native", "flutter")

    @Volatile
    var sdkPlatform: String = NATIVE
        private set

    /** Records the hosting SDK. A name that is not a known wrapper is ignored. */
    fun declare(name: String) {
        if (name in wrappers) sdkPlatform = name
    }

    fun reset() {
        sdkPlatform = NATIVE
    }
}
