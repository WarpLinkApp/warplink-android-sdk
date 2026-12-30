# API Reference

Complete reference for all public types and methods in the WarpLink Android SDK.

## WarpLink

The main entry point for the SDK. All methods are accessed via the singleton object.

```kotlin
object WarpLink
```

### Properties

#### `SDK_VERSION`

```kotlin
val SDK_VERSION: String // "1.6.0"
```

The current SDK version string.

#### `attributionResult`

```kotlin
val attributionResult: WarpLinkDeepLink?
```

The cached result of the last deferred deep link check, or `null` when there is none.

#### `lastTetherTestReceipt`

```kotlin
val lastTetherTestReceipt: String?
```

The receipt of the last [Tether](https://warplink.app/docs/tether) test code the server took. Tether is how a link gets through an install on iOS. On Android a test code arrives through the Play Install Referrer. The receipt is kept in memory only: `clearAttribution()` and a restart clear it.

#### `deferredCheckStatus`

```kotlin
val deferredCheckStatus: DeferredCheckStatus
```

Where the deferred check stands for this install, read without sending a request. It tells a skipped check from no match. From Java, call `WarpLink.INSTANCE.getDeferredCheckStatus()`. It comes from state stored on the device, so a relaunch keeps it.

| Type | Meaning |
|------|---------|
| `NotChecked` | No check has finished for this install and none is running. Also reported when a failed check's wait has passed. |
| `Checking` | A check is running, or waiting for an activity to come on screen. |
| `Matched` | The check finished and found a link. |
| `NoMatch` | The check finished and found no link. |
| `Waiting(retryAtMillis: Long)` | An earlier check failed. The SDK sends nothing before `retryAtMillis`, in epoch milliseconds. |
| `SkippedOldInstall` | The install is older than 30 days by default, so no request is sent. |
| `Stopped` | The SDK gave up 3 days after the first failure by default. No request is sent. |

A `wl_test_` key never reports `Waiting`, `SkippedOldInstall` or `Stopped`.

#### `isConfigured`

```kotlin
val isConfigured: Boolean
```

Whether the SDK has been configured via `configure()`. Thread-safe.

### Methods

#### `configure(context, apiKey, options)`

```kotlin
fun configure(
    context: Context,
    apiKey: String,
    options: WarpLinkOptions = WarpLinkOptions()
)
```

Configure the SDK with your SDK key. Call it once, typically in `Application.onCreate()`. A second call with the same key and the same options does nothing, and the running check keeps running. `onLink` is not part of that comparison: a new `onLink` replaces the old one. Adding an `onLink` where there was none, or removing it, rebuilds the SDK. A different key or different options rebuild the SDK.

The `apiKey` parameter takes an **SDK key**, created in the dashboard under **Keys** > **SDK keys** with **Create SDK key**. An API key has the same shape but cannot record install attribution.

**Parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `context` | `Context` | Android context (typically `Application`). The SDK retains `applicationContext` internally. An `Application` context is required for automatic cold-start handling. |
| `apiKey` | `String` | Your WarpLink SDK key. Must match the format `wl_live_` or `wl_test_` followed by 32 alphanumeric characters. |
| `options` | `WarpLinkOptions` | Configuration and the `onLink` callback. Defaults to `WarpLinkOptions()`. |

**Does not throw.**
- A malformed SDK key does **not** throw. `configure()` logs a warning, dispatches `WarpLinkError.InvalidApiKeyFormat` to `options.onLink` (if provided), and leaves the SDK unconfigured (`isConfigured == false`). This makes it safe to call from `Application.onCreate()`.

**Behavior:**
- On a valid key, initializes internal components and performs async server-side validation via `/sdk/validate` (result cached 24 hours). The validation response also supplies verified custom link domains, which the SDK then resolves.
- If `options.automaticDeepLinks` is `true` (default) and the context is an `Application`, registers `ActivityLifecycleCallbacks` to resolve cold-start deep links and dispatch them to `onLink`. The same flag gates the warm-start path, so `onNewIntent` is a no-op when it is `false`.
- If `options.automaticDeferredDeepLinks` is `true` (default), fires the first-launch deferred check and dispatches any match to `onLink`.

**Example:**

```kotlin
// Opt-out model: one callback receives cold-start, warm-start, and deferred links
WarpLink.configure(
    context = this,
    apiKey = "wl_live_yoursdkkeyhere000000000000000000",
    options = WarpLinkOptions(
        onLink = { result ->
            result.onSuccess { link -> router.handle(link) }
        }
    )
)
```

---

#### `isAttributionComplete()`

```kotlin
fun isAttributionComplete(): Boolean
```

Whether the deferred check has finished for this install with an answer from the server. Returns `false` before `configure()` and while the check is not finished.

---

#### `isWarpLinkUri(uri)`

```kotlin
fun isWarpLinkUri(uri: Uri): Boolean
```

Whether a URI is a WarpLink link: a known link host and a path that carries a slug. It resolves nothing and sends no request. Before `configure()` the only known host is `aplnk.to`.

---

#### `handleDeepLink(uri, callback)`

```kotlin
fun handleDeepLink(
    uri: Uri,
    callback: (Result<WarpLinkDeepLink>) -> Unit
)
```

Resolve an App Link URI to a deep link. Optional in the opt-out model (cold start is automatic via `configure`); use it for manual integrations or when `automaticDeepLinks = false`. Deduped against automatic dispatch of the same URI.

**Parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `uri` | `Uri` | The App Link URI received by the Activity (from `intent?.data`). |
| `callback` | `(Result<WarpLinkDeepLink>) -> Unit` | Called with the resolved deep link or an error. **Always called on the main thread.** |

**Errors (returned via `Result.failure`):**
- `WarpLinkError.NotConfigured`: SDK not configured yet
- `WarpLinkError.InvalidUrl`: URI is not on a recognized WarpLink host (your app's address, a custom domain or `aplnk.to`)
- `WarpLinkError.LinkNotFound`: Link does not exist or is inactive
- `WarpLinkError.PasswordRequired`: Link is password protected, so it resolves to nothing
- `WarpLinkError.NetworkError(cause)`: Network request failed
- `WarpLinkError.ServerError(statusCode, message)`: API returned an error. An expired link is status 410
- `WarpLinkError.InvalidApiKey`: SDK key rejected by server
- `WarpLinkError.DecodingError(cause)`: Response parsing failed

**Example:**

```kotlin
// In Activity
intent?.data?.let { uri ->
    WarpLink.handleDeepLink(uri) { result ->
        result.onSuccess { deepLink ->
            Log.d("MyApp", "Link ID: ${deepLink.linkId}")
            Log.d("MyApp", "Destination: ${deepLink.destination}")
            deepLink.deepLinkUrl?.let { url ->
                Log.d("MyApp", "Deep link URL: $url")
            }
        }.onFailure { error ->
            Log.e("MyApp", "Error: ${error.message}")
        }
    }
}
```

---

#### `onNewIntent(intent)`

```kotlin
fun onNewIntent(intent: Intent)
```

Warm-start bridge for the automatic model. Call from your Activity's `onNewIntent` so links that arrive while your task is already running reach `onLink`. This one line is unavoidable: `ActivityLifecycleCallbacks` has no new-intent hook.

**Requirements:**
- An `onLink` callback must be configured (otherwise this is a no-op).
- `options.automaticDeepLinks` must be `true`, which is the default. With it set to `false` this is a no-op and you route warm start yourself with `handleDeepLink`, the same way you route cold start.
- The Activity should use `android:launchMode="singleTask"` (or `singleTop`) so warm-start intents are delivered to the existing task.

**Example:**

```kotlin
override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    WarpLink.onNewIntent(intent)
}
```

---

#### `checkDeferredDeepLink(callback)`

```kotlin
fun checkDeferredDeepLink(
    callback: (Result<WarpLinkDeepLink?>) -> Unit
)
```

Check for a deferred deep link on first launch. Returns `null` in the success case if no match was found.

**Parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `callback` | `(Result<WarpLinkDeepLink?>) -> Unit` | Called with the matched deep link (or `null` if no match), or an error. **Always called on the main thread.** |

**Behavior:**
- Fires automatically from `configure()` when `automaticDeferredDeepLinks = true` (the default); call it directly only when you have disabled that flag.
- On first launch: reads Play Install Referrer (deterministic). When the referrer carries a recovery token (`wl_rt`), the token is redeemed first, alone, for an exact match. A refused token is dropped and the check goes on with the link id and then probabilistic matching. A token the server cannot confirm yet ends the check without completing it, so a later launch tries again, after the wait. Sends device signals to the attribution API and returns the match result.
- Completion is recorded only on a definitive server response, so an offline first launch tries again on a later launch, after a wait that grows from 15 minutes to 1 day. The SDK stops 3 days after the first failure. A call made during a wait answers `null` and sends nothing. An install older than 30 days sends no request. A `wl_test_` key skips these limits.
- The check starts only while one of your activities is on screen. A call made earlier waits and then runs. Once complete, subsequent launches return the cached result with no network call. The completion marker is stored in `noBackupFilesDir`, so a reinstall re-runs the check.
- The matched deep link has `isDeferred = true` and includes `matchType`, `matchConfidence`, and `matchGuaranteed`.

**Errors (returned via `Result.failure`):**
- `WarpLinkError.NotConfigured`: SDK not configured yet
- `WarpLinkError.NetworkError(cause)`: Network request failed
- `WarpLinkError.ServerError(statusCode, message)`: API returned an error
- `WarpLinkError.InvalidApiKey`: SDK key rejected by server
- `WarpLinkError.KeyAppMismatch`: SDK key is tied to a different app
- `WarpLinkError.DecodingError(cause)`: Response parsing failed

**Example:**

```kotlin
WarpLink.checkDeferredDeepLink { result ->
    result.onSuccess { deepLink ->
        if (deepLink != null) {
            Log.d("MyApp", "Deferred match: ${deepLink.destination}")
            Log.d("MyApp", "Confidence: ${deepLink.matchConfidence}")
        } else {
            Log.d("MyApp", "No deferred deep link")
        }
    }.onFailure { error ->
        Log.e("MyApp", "Error: ${error.message}")
    }
}
```

#### `redeemInvitation(text, callback)`

```kotlin
fun redeemInvitation(
    text: String,
    callback: (Result<WarpLinkDeepLink?>) -> Unit
)
```

Redeems a referral invitation the person pasted. This call reads nothing from the clipboard: the text reaches it only through this call, from a paste control the person uses.

- Text that is not an invitation (not 50 base64url characters that decode to 37 bytes) sends nothing and answers `success(null)`.
- An invitation past its own expiry fails on the device with no request. A `400` from the server fails with `WarpLinkError.ServerError(400, message)`, where the message tells the person to open the invitation link again. It is not retried.
- A `503` answer means the server cannot confirm a just-issued invitation yet. It fails with `ServerError(503, message)` and a message that asks the person to try again in a minute. The invitation is kept on the device and finished on a later launch, for a bounded number of attempts and until its own expiry.
- A match calls `onLink` like any other and answers `success(link)` with the evidence fields set.

Onboarding never waits on this call: skipping it, or any failure, leaves the app fully usable.

---

#### `claimReferral(installerId, callback)`

```kotlin
fun claimReferral(
    installerId: String,
    callback: (Result<ReferralClaimResult>) -> Unit
)
```

Imports: `ReferralClaimResult` is in `app.warplink`. The enums `ReferralClaimStatus`, `MatchMethod`, `EvidenceClass` and `ReplayState` are in `app.warplink.referral`.

```kotlin
import app.warplink.ReferralClaimResult
import app.warplink.referral.ReferralClaimStatus
import app.warplink.referral.MatchMethod
import app.warplink.referral.EvidenceClass
import app.warplink.referral.ReplayState
```

Credits the referral behind this install to the person who just signed up. `installerId` is your own stable id for that person, 1 to 128 characters. Claiming is idempotent: the same id can be sent again and the referral is never credited twice.

A call made while the first-launch check is still open waits for it, up to 15 seconds, so do not block your next screen on the answer.

`ReferralClaimStatus.NONE` is an ordinary answer, not an error. The call fails only when the server cannot be reached, the key is refused, or `installerId` is empty or too long. It never fails because the install has no referral.

`ReferralClaimResult` carries `status` (`CLAIMED`, `FLAGGED`, `IGNORED` or `NONE`), `referralId`, `linkId`, `linkUrl`, `matchMethod`, `isExact`, `matchConfidence`, `flags`, `duplicateOf`, `updated` and `replayState`. Every field after `status` has a default.

---

#### `signedUp(userId, callback)`

```kotlin
fun signedUp(
    userId: String,
    callback: ((Result<ReferralClaimResult>) -> Unit)? = null
)
```

Reports that a person created an account, so the signup counts for the link this install came from. Call it when the account is created, not at app launch or when an existing user signs in. The callback is optional and runs on the main thread.

`userId` is your own stable id for that person, 1 to 128 characters. Use the same id you give `trialStarted`, never an email or other personal data. Calling again with the same id is safe.

It makes the same report as `claimReferral`, so use one of the two. The answer is a `ReferralClaimResult` and describes the referral, if a referral link led to the install. `NONE` means that there was no referral. It does not say whether the signup was counted.

The call fails for the same reasons as `trialStarted`. A call made while the first-launch check is still open waits for it, up to 15 seconds, so do not block your next screen on the answer.

---

#### `trialStarted(userId, callback)`

```kotlin
fun trialStarted(
    userId: String,
    callback: ((Result<TrialStartedResult>) -> Unit)? = null
)
```

Reports that a person started a free trial, so the trial counts for the link this install came from. Call it when the trial starts, not at app launch. `TrialStartedResult` is in `app.warplink`.

`userId` is your own stable id for that person, 1 to 128 characters. Use the same id you give `signedUp`, never an email or other personal data. Calling again with the same id is safe.

| `TrialStartedResult` | Meaning |
|---|---|
| `COUNTED` | The trial was counted. |
| `ALREADY_COUNTED` | The trial of this user was counted before. |
| `NOT_COUNTED` | Nothing was counted: counting free trials is off for this app in the dashboard, or no WarpLink link led to this install. |

The call fails when the SDK is not configured, the id is empty or too long, the key is refused, or the server cannot be reached after its retries. A call made while the first-launch check is still open waits for it, up to 15 seconds, so do not block your next screen on the answer. The callback runs on the main thread once the request was sent.

#### `readTether(callback)`

```kotlin
fun readTether(callback: (Result<TetherReadResult>) -> Unit)
```

The same call the iOS SDK offers, so one code path serves every platform. Android never reads the clipboard. The callback gets `success(TetherReadResult.NoClipboard)` once `configure()` has run, and `failure(WarpLinkError.NotConfigured)` before. It runs on the main thread.

---

#### `clearAttribution()`

```kotlin
fun clearAttribution(): Result<Unit>
```

Forgets this install's attribution, so you can test a first launch again without deleting the app. It clears the cached match, the attempted and completed markers and any held referral invitation. Server records are not deleted.

For testing only. With a `wl_live_` key it does nothing and returns success. With a `wl_test_` key and `automaticDeferredDeepLinks` on, a new check starts and a match reaches `onLink`.

Fails with `WarpLinkError.NotConfigured` before `configure()`, and with `WarpLinkError.DecodingError` when a stored item could not be deleted. Calling it again is safe.

---

## TetherReadResult

```kotlin
sealed interface TetherReadResult
```

`TetherReadResult.NoClipboard` is the only value on Android. It means the SDK read no clipboard, so there is no code.

---

## WarpLinkOptions

Configuration options and the single link callback. The SDK is opt-out: the automatic flags default to `true`.

```kotlin
data class WarpLinkOptions(
    val apiEndpoint: String = "https://api.warplink.app/v1",
    val debugLogging: Boolean = false,
    val automaticDeepLinks: Boolean = true,
    val automaticDeferredDeepLinks: Boolean = true,
    val linkDomains: List<String> = emptyList(),
    val onLink: ((Result<WarpLinkDeepLink>) -> Unit)? = null
)
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `apiEndpoint` | `String` | `"https://api.warplink.app/v1"` | The API endpoint URL. Override for testing or custom deployments. |
| `debugLogging` | `Boolean` | `false` | Enable debug logging with the `WarpLink` tag in Logcat. |
| `automaticDeepLinks` | `Boolean` | `true` | Resolve incoming deep links and dispatch them to `onLink`: cold start via `ActivityLifecycleCallbacks`, warm start via `onNewIntent`. Set `false` to handle both yourself with `handleDeepLink`. |
| `automaticDeferredDeepLinks` | `Boolean` | `true` | Auto-fire the first-launch deferred check and dispatch a match to `onLink`. Set `false` to call `checkDeferredDeepLink` yourself. |
| `linkDomains` | `List<String>` | `emptyList()` | Your verified custom link domains, for example `listOf("links.yourapp.com")`. Optional. Declaring them makes them recognized from the first line of `configure()`, before `/sdk/validate` answers, which is what a link opened on a first launch needs. Full URLs are accepted and reduced to their host. See [Custom link domains](#custom-link-domains). |
| `onLink` | `((Result<WarpLinkDeepLink>) -> Unit)?` | `null` | Single sink for cold-start, warm-start, and deferred matches (disambiguate deferred via `WarpLinkDeepLink.isDeferred`). A deferred no-match is not dispatched. Failures are delivered as `Result.failure`. Invoked on the main thread. |

**Example:**

```kotlin
// Opt-out model
val options = WarpLinkOptions(
    onLink = { result -> result.onSuccess { link -> router.handle(link) } }
)

// Manual: disable automatic handling
val manual = WarpLinkOptions(
    debugLogging = true,
    automaticDeepLinks = false,
    automaticDeferredDeepLinks = false
)

WarpLink.configure(
    context = this,
    apiKey = "wl_live_yoursdkkeyhere000000000000000000",
    options = options
)
```

> **Removed in 1.1.0:** `matchWindowHours`. The match window is server-authoritative (set per link); the client option was inert.

### Custom link domains

The SDK always recognizes `aplnk.to`. Declare your app's address, `yourapp.aplnk.to`, as shown below. It also loads the domains your organization has verified from `/sdk/validate` and caches them, so a custom domain works from the second launch onward with no extra setup.

Declaring your domains locally covers the first launch as well. `handleDeepLink` and the automatic handling both have to answer "is this link mine" the moment the intent arrives, and on a genuinely first launch (or any launch with no network) no server answer exists yet. Without a local declaration, a custom-domain link on that launch is handed back to your app unresolved.

Declare them either way, whichever suits your project. Both are read at `configure()` and the results are unioned, so you can use both.

In code:

```kotlin
WarpLink.configure(
    context = this,
    apiKey = "wl_live_yoursdkkeyhere000000000000000000",
    options = WarpLinkOptions(
        linkDomains = listOf("yourapp.aplnk.to", "links.yourapp.com"),
        onLink = { result -> /* ... */ }
    )
)
```

Or in `AndroidManifest.xml`, inside `<application>`, as a comma separated list:

```xml
<meta-data
    android:name="app.warplink.DOMAINS"
    android:value="yourapp.aplnk.to,links.yourapp.com" />
```

Values are normalized for you: whitespace and letter case do not matter, and a full URL is reduced to its host, so `https://links.yourapp.com/` and `links.yourapp.com` are the same declaration. `www.` is never stripped, since it is a different host.

Declaring a domain does not replace verifying it. It tells the SDK which links are its own; the domain still has to be verified and live in your dashboard, and still needs its own `<data>` host in your App Links intent filter.

---

## WarpLinkDeepLink

Resolved deep link data returned by the SDK.

```kotlin
data class WarpLinkDeepLink(
    val linkId: String,
    val destination: String,
    val deepLinkUrl: String? = null,
    val customParams: Map<String, Any> = emptyMap(),
    val isDeferred: Boolean = false,
    val matchType: MatchType? = null,
    val matchConfidence: Double? = null,
    val matchGuaranteed: Boolean = false,
    val attributionId: String? = null,
    val matchMethod: MatchMethod? = null,
    val evidenceClass: EvidenceClass? = null,
    val replayState: ReplayState? = null,
    val capturedParams: Map<String, Any> = emptyMap(),
    val tappedAt: String? = null
)
```

### Properties

| Property | Type | Description |
|----------|------|-------------|
| `linkId` | `String` | The unique identifier of the link. |
| `destination` | `String` | The resolved destination URL. |
| `deepLinkUrl` | `String?` | The Android-specific deep link URL (e.g., `myapp://path`), if configured on the link. |
| `customParams` | `Map<String, Any>` | On a tap, the query parameters of the link's destination URL, as strings. A first-launch match can carry none. See note below. |
| `isDeferred` | `Boolean` | Whether this deep link was resolved via deferred attribution. |
| `matchType` | `MatchType?` | The type of attribution match (`DETERMINISTIC` or `PROBABILISTIC`). |
| `matchConfidence` | `Double?` | The confidence score of the attribution match (0.0 to 1.0). |
| `matchGuaranteed` | `Boolean` | `true` only when the match was deterministic. Use it, like `matchConfidence`, to pick the destination to route to, not as a credential: a probabilistic match is an estimate from device signals, namely the IP address and language, with time zone when available, so use it to route the user, not to identify them. Authenticate the user and check authorization separately before anything sensitive. |
| `attributionId` | `String?` | A stable id for this attribution. Null when the server did not send one. |
| `matchMethod` | `MatchMethod?` | How the match was made: `INSTALL_TOKEN`, `ANDROID_REFERRER`, `REFERRER`, `DEVICE_ID`, `LINK_OPEN` or `PROBABILISTIC`. `REFERRER` is a plain link ID from the Play install referrer. Null for a value this SDK does not know. |
| `evidenceClass` | `EvidenceClass?` | `EXACT`, `ESTIMATED` or `LEGACY_LINK`. A plain link id match from the Play install referrer is `LEGACY_LINK` with method `REFERRER`. `LINK_OPEN` is an app open by someone who already has the app, with a token and no click id. The SDK never upgrades it to a token-backed match. |
| `replayState` | `ReplayState?` | `ORIGINAL` for the first read of the match, `REPLAYED` for a later one. |
| `capturedParams` | `Map<String, Any>` | The allowed parameters captured when the link was tapped. Empty when there are none. |
| `tappedAt` | `String?` | When the link was tapped, as the server wrote it. |

### Working with `customParams`

`customParams` is typed as `Map<String, Any>` but on a tap every value is a string, because the values come from the destination URL's query. Read a value as a `String`, then convert it:

```kotlin
WarpLink.handleDeepLink(uri) { result ->
    result.onSuccess { deepLink ->
        // Every query value arrives as text
        val productId = deepLink.customParams["product_id"] as? String
        productId?.let { showProduct(it) }

        val discount = (deepLink.customParams["discount"] as? String)?.toDoubleOrNull()
        discount?.let { applyDiscount(it) }
    }
}
```

---

## MatchType

The type of attribution match used to resolve a deferred deep link.

```kotlin
enum class MatchType {
    DETERMINISTIC,
    PROBABILISTIC
}
```

### Values

| Value | Description |
|-------|-------------|
| `DETERMINISTIC` | Resolved from a tapped link, or matched by the Play Install Referrer or a referral invitation. Confidence is 1.0 and `matchGuaranteed` is `true`. |
| `PROBABILISTIC` | Matched via an estimate from device signals. Confidence varies by time window (0.20 to 0.85), reduced further when the match key bucket was ambiguous or the click IP was widely shared. `matchGuaranteed` is always `false`. |

See [Attribution](attribution.md) for details on confidence scores.

---

## WarpLinkError

Typed errors for all SDK operations. Extends `Exception`.

```kotlin
sealed class WarpLinkError(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)
```

### Subclasses

| Subclass | Description |
|----------|-------------|
| `NotConfigured` | SDK used before `configure()` was called. |
| `InvalidApiKeyFormat` | SDK key format is invalid (must be `wl_live_` or `wl_test_` + 32 alphanumeric characters). Reported to `onLink` and logged; `configure()` does **not** throw. |
| `InvalidApiKey` | SDK key was rejected by the server. It was revoked, mistyped, or is an API key. |
| `KeyAppMismatch` | The SDK key is valid but tied to a different app. Use the SDK key created for this app. |
| `NetworkError(cause: Throwable)` | Network request failed with an underlying cause. |
| `ServerError(statusCode: Int, message: String)` | API returned an error response. A refused or expired referral invitation is a `ServerError` with status `400` and a message that says how to reopen the invitation. An invitation the server cannot confirm yet is status `503` with a try again message. An expired link is status `410`. `retryAfterSeconds` holds the server's `Retry-After` on a 429, or `null`. The SDK retries a resolve or deferred check once by itself when the wait is 5 seconds or less. |
| `InvalidUrl` | The URI is not a recognized WarpLink App Link (host is not your app's address, a custom domain or `aplnk.to`). |
| `LinkNotFound` | The link was not found (404) or is no longer active. |
| `PasswordRequired` | The link is password protected, so it resolves to no destination and no platform URLs. |
| `DecodingError(cause: Throwable)` | Response parsing failed. `clearAttribution()` also fails with it, with the cause message "Could not clear stored attribution data.", when a stored item could not be deleted. |

Use exhaustive `when` for handling:

```kotlin
result.onFailure { error ->
    when (error) {
        is WarpLinkError.NotConfigured -> { /* Call configure() first */ }
        is WarpLinkError.InvalidApiKeyFormat -> { /* Check key format */ }
        is WarpLinkError.InvalidApiKey -> { /* Regenerate key */ }
        is WarpLinkError.KeyAppMismatch -> { /* Use the SDK key created for this app */ }
        is WarpLinkError.NetworkError -> { /* Retry with backoff */ }
        is WarpLinkError.ServerError -> { /* Log statusCode and message */ }
        is WarpLinkError.InvalidUrl -> { /* Not a WarpLink URL */ }
        is WarpLinkError.LinkNotFound -> { /* Check link in dashboard */ }
        is WarpLinkError.PasswordRequired -> { /* Open the short URL in a browser */ }
        is WarpLinkError.DecodingError -> { /* Update SDK */ }
        else -> { /* Unknown error */ }
    }
}
```

See [Error Handling](error-handling.md) for recommended recovery actions for each case.

## Thread Safety

- `WarpLink.isConfigured` is thread-safe (protected by `synchronized` lock).
- All callbacks (`handleDeepLink`, `checkDeferredDeepLink`) are dispatched to the **main thread**.
- `configure()` can be called from any thread. Call it once during app initialization. A repeat call with the same key and options changes nothing except `onLink`.
