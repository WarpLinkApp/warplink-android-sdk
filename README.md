# WarpLink Android SDK

[![CI](https://github.com/WarpLinkApp/warplink-android-sdk/actions/workflows/ci.yml/badge.svg)](https://github.com/WarpLinkApp/warplink-android-sdk/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)

[WarpLink](https://warplink.app) gives your Android app deep linking, deferred deep linking, install attribution, and real-time analytics, with zero third-party dependencies.

The SDK is **opt-out**: a single `configure(...)` call wires up cold-start deep links, the first-launch deferred check, and attribution automatically. Provide one `onLink` callback and you are done. Every piece can be disabled and driven manually if you prefer.

## Requirements

- Android API 26+ (Android 8.0+)
- Kotlin 2.1+ and compileSdk 35+

## Installation

Add the dependency to your app's `build.gradle.kts`:

```kotlin
dependencies {
    implementation("app.warplink:sdk:1.6.0")
}
```

## Quick Start

### 1. Configure once, receive links in one place

In your `Application.onCreate()`, call `configure` with an `onLink` callback. That callback receives cold-start, warm-start, and deferred matches. Nothing else is required. A background deferred check that cannot finish, for example on a launch with no network, retries by itself on a later launch, after a wait that grows with each failure.

```kotlin
import android.app.Application
import app.warplink.WarpLink
import app.warplink.WarpLinkOptions

class MyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        WarpLink.configure(
            context = this,
            apiKey = "wl_live_yoursdkkeyhere000000000000000000",
            options = WarpLinkOptions(
                onLink = { result ->
                    result.onSuccess { link ->
                        // Route the user. link.isDeferred tells you whether this
                        // came from a deferred install match.
                        navigateTo(link.deepLinkUrl ?: link.destination)
                    }.onFailure { error ->
                        Log.w("MyApp", "WarpLink: ${error.message}")
                    }
                }
            )
        )
    }
}
```

Pass an **SDK key**, not an API key. SDK keys are created under **Keys** > **SDK keys** in the dashboard and are the only credential that can record install attribution. An API key resolves deep links but silently fails attribution.

A malformed SDK key is reported to `onLink` without throwing.

### 2. Add the App Links intent filter

Add this to your entry Activity in `AndroidManifest.xml` so links open your app directly:

```xml
<intent-filter android:autoVerify="true">
    <action android:name="android.intent.action.VIEW" />
    <category android:name="android.intent.category.DEFAULT" />
    <category android:name="android.intent.category.BROWSABLE" />
    <data android:scheme="https" android:host="yourapp.aplnk.to" />
</intent-filter>
```

`yourapp.aplnk.to` stands for your app's link address. Find it in the dashboard: open the app, then **App configuration**. Apps made before app addresses also keep `aplnk.to`: add a second `<data>` line for it. Pass `linkDomains = listOf("yourapp.aplnk.to")` to `WarpLinkOptions`, so a link resolves on the first launch.

### 3. Add the one warm-start line

Cold start is automatic. Warm start (a link arriving while your task is already running) takes a single forwarding line. Give the Activity `android:launchMode="singleTask"` (or `singleTop`) and:

```kotlin
override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    WarpLink.onNewIntent(intent) // dispatches to your onLink callback
}
```

This forward is gated by `automaticDeepLinks`. Leave that option at its
default and the forward works. Set it to `false` and this line becomes a
no-op, because you have taken over routing with `handleDeepLink`.

That's the whole integration. Deep links, deferred deep links, and attribution now work.

## Testing a first install

A `wl_test_` key keeps its attribution state apart from `wl_live_` state on the same device, and it has no waits and no age limits. Use a Test key in debug builds. A Test key needs a Test app with its own package name, so give the debug build that package name, and add the Test app's host `<handle>-test.aplnk.to` to its App Links intent filter. To test a first install again without uninstalling the app, call `WarpLink.clearAttribution()` with a Test key. It clears the attribution stored on the device and starts a new check. It does nothing with a live key.

If a test shows no link, read `WarpLink.deferredCheckStatus` (from Java, `WarpLink.INSTANCE.getDeferredCheckStatus()`). It tells a check that did not send (a wait, an install that is too old, or a check the SDK gave up on) from a check that found no link, and it sends no request. See [If your test did not match](docs/deferred-deep-links.md#if-your-test-did-not-match).

Calling `configure` again with the same key and options does nothing, and the running check keeps running. Only a new `onLink` takes effect.

## Disabling any piece

Each capability is a flag on `WarpLinkOptions`. Turn one off to handle it yourself with `WarpLink.handleDeepLink(uri) { ... }` or `WarpLink.checkDeferredDeepLink { ... }`.

```kotlin
WarpLink.configure(
    context = this,
    apiKey = "wl_live_yoursdkkeyhere000000000000000000",
    options = WarpLinkOptions(
        debugLogging = true,               // WarpLink-tagged Logcat output
        automaticDeepLinks = false,        // opt out of cold and warm start auto-handling
        automaticDeferredDeepLinks = false // opt out of the auto deferred check
    )
)
```

### Checking a URI before you route it

If your app has its own router and forwards every incoming URI, ask whether a URI is a WarpLink link before you hand it anywhere:

```kotlin
if (WarpLink.isWarpLinkUri(uri)) {
    WarpLink.handleDeepLink(uri) { result -> /* ... */ }
} else {
    myRouter.handle(uri)
}
```

`isWarpLinkUri(uri)` is the same check the automatic path makes: a host in the known link-domain set, and a path that carries a slug. It resolves nothing and touches no network, so it is safe to call on every URI. Declare your own link domain (see below) and `isWarpLinkUri` recognizes it from the first launch.

## Custom link domains

`aplnk.to` works out of the box. Declare your app's address, `yourapp.aplnk.to`, and any custom domain, so they are recognized on the very first launch, before the SDK has talked to the server:

```kotlin
options = WarpLinkOptions(
    linkDomains = listOf("yourapp.aplnk.to", "links.yourapp.com"),
    onLink = { result -> /* ... */ }
)
```

Or declare it in `AndroidManifest.xml`, inside `<application>`, with no code change:

```xml
<meta-data
    android:name="app.warplink.DOMAINS"
    android:value="yourapp.aplnk.to,links.yourapp.com" />
```

Both are optional and both are additive: your organization's verified domains still load from the server as before. See [Custom link domains](docs/api-reference.md#custom-link-domains).

## Tether

Tether is an iOS feature: it carries a link through an install with the clipboard, and Android reads no clipboard. On Android the SDK uses the Play Install Referrer for the same job, so no extra code is needed. How Tether works: [warplink.app/docs/tether](https://warplink.app/docs/tether).

## Referral invitations

`redeemInvitation` and `claimReferral` credit a referral. See [the referrals guide](https://warplink.app/docs/guides/referrals).

## Signups and free trials

Tell WarpLink when a person creates an account or starts a free trial, so it counts for the link their install came from. Make each call when it happens, not at app launch:

```kotlin
// After a new account is created
WarpLink.signedUp(user.warpLinkId)

// After a free trial starts
WarpLink.trialStarted(user.warpLinkId)
```

`userId` is your own stable id for that person, 1 to 128 characters, never an email. A call made while the first-launch check is still open waits for it, up to 15 seconds, so do not block your next screen on the answer. If your app already calls `claimReferral` when an account is created, that call counts the signup, so do not add `signedUp`. See [`trialStarted`](docs/api-reference.md#trialstarteduserid-callback) for the answers.

## Documentation

- [Integration Guide](docs/integration-guide.md): step-by-step setup from account creation to testing
- [API Reference](docs/api-reference.md): all public types and methods
- [Deferred Deep Links](docs/deferred-deep-links.md): deferred attribution flow and edge cases
- [Attribution](docs/attribution.md): Play Install Referrer and probabilistic matching
- [Error Handling](docs/error-handling.md): every error case with recovery actions
- [Architecture](docs/architecture.md): how the SDK communicates with WarpLink
- [Troubleshooting](docs/troubleshooting.md): common issues and solutions
- [Firebase Migration](docs/firebase-migration.md): migrating from Firebase Dynamic Links

For hosted documentation, visit [warplink.app/docs](https://warplink.app/docs).

## License

MIT - See [LICENSE](LICENSE) for details.
