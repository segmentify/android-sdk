# Segmentify Android SDK
Segmentify  SDK for sending events and rendering recommendations for android based devices

> **Supports Android 4.4(API Level: 24) and higher devices.**
> **Current version : 2.4.0**

## Documentation

The full documentation (installation, events, recommendations, search, push notifications and troubleshooting) is at [android-sdk-docs.segmentify.com](https://android-sdk-docs.segmentify.com/). Its source is in the [`docs/`](docs/) folder of this repository.

## Installation

You can install Segmentify Android SDK to your application by using  [Maven](https://mvnrepository.com/artifact/com.segmentify.sdk/android).

To use Maven, add the project gradle file:


```java
buildscript {
    repositories {
        mavenCentral()
    }
}
```

Please add following line to your gradle file:

Gradle : 
```java
implementation 'com.segmentify.sdk:android:*.*.*'
```
or If you are using another tool, you can add it as follows :

Maven:
```xml
<!-- https://mvnrepository.com/artifact/com.segmentify.sdk/android -->
<dependency>
    <groupId>com.segmentify.sdk</groupId>
    <artifactId>android</artifactId>
    <version>***</version>
</dependency>
```
SBT :
```scala
// https://mvnrepository.com/artifact/com.segmentify.sdk/android
libraryDependencies += "com.segmentify.sdk" % "android" % "*.*.*"
```

Ivy :
```xml
<!-- https://mvnrepository.com/artifact/com.segmentify.sdk/android -->
<dependency org="com.segmentify.sdk" name="android" rev="*.*.*"/>
```

Grape : 
```xml
<!-- https://mvnrepository.com/artifact/com.segmentify.sdk/android -->
<dependency org="com.segmentify.sdk" name="android" rev="*.*.*"/>
```

Leiningen : 
```Clojure 
;; https://mvnrepository.com/artifact/com.segmentify.sdk/android
[com.segmentify.sdk/android "*.*.*"]
```

Buildr : 
```
# https://mvnrepository.com/artifact/com.segmentify.sdk/android
'com.segmentify.sdk:android:jar:*.*.*'

```


### Dependencies you add yourself

The published SDK does not list its dependencies, so Gradle does not add them for you. Your app must have these libraries, at these versions or newer:

```groovy
implementation 'com.squareup.retrofit2:retrofit:2.9.0'
implementation 'com.squareup.retrofit2:converter-gson:2.9.0'
implementation 'com.squareup.okhttp3:okhttp:3.14.9'
implementation 'com.squareup.okhttp3:logging-interceptor:3.14.9'
implementation 'com.google.code.gson:gson:2.8.9'
```

If your app already uses newer versions, keep them. Use the same version for `okhttp` and `logging-interceptor`.

The SDK is built with Kotlin 2.2.0. An app on Kotlin 2.2 or newer already has the Kotlin library it needs; a Java-only app, or one on an older Kotlin, adds `org.jetbrains.kotlin:kotlin-stdlib:2.2.0` or newer.

Without these libraries the app builds, then fails with `NoClassDefFoundError` the first time it calls the SDK.

Every change to the SDK is tested on exactly the versions above (the `minimum-dependencies` module) and on the newest ones the SDK is built with (Retrofit 2.11.0, OkHttp 4.12.0, Gson 2.10.1).

## Usage

To learn more about how to integrate Segmentify Android SDK to your application, please check [Integration Guide](https://www.segmentify.com/dev/integration_android/).

For other integrations you can check [Master Integration](https://www.segmentify.com/dev/) guide too.

### Logging

The SDK's request log is off unless you turn it on. With logging on it writes the request line and the response status of each call. Request and response bodies carry your users' e-mail addresses, phone numbers and ids, so they are only logged when you ask for them, and best only in debug builds:

```kotlin
if (BuildConfig.DEBUG) {
    SegmentifyManager.logStatus(true)                        // request lines and statuses
    // SegmentifyManager.logStatus(true, includeBodies = true) // also bodies
}
```

`logStatus` can be called before or after `config`.



### Seeing the SDK's requests

For a request log in a test build, give the SDK an observer. It is called once for every HTTP request the SDK makes, after the request has ended, on a background thread. An event that is sent again after a failure is reported for every attempt.

```kotlin
SegmentifyManager.setRequestObserver { record ->
    Log.d("Segmentify", "${record.method} ${record.url} -> ${record.httpStatus ?: record.error}")
}
```

A record holds the method, the URL, the request body, the HTTP status, the response body (up to 1 MB), the error when no answer arrived, and the duration. It holds them as they are, including the user's e-mail, phone and ids and the api key in the URL, except coupon claim tokens, which are masked as `<redacted>`: do not ship an observer that stores or uploads it. `setRequestObserver(null)` removes the observer.

### Starting over as a new user

`SegmentifyManager.resetIdentity()` forgets the stored user id and session id; the SDK asks for new ones and the next events belong to a new, unknown user. It also forgets the banners the user clicked, the push campaign that brought them in and the profile last sent with `identityUser`.

Models take the current ids when they are created, so create the models for the next events after the reset.

### Coupon claim

Engagement campaigns whose coupon comes from a pool (scratch, wheel of fortune, countdown) carry a one-time claim token. The SDK hands these campaigns to a listener, for every event answer that has at least one; the events' own callbacks are unchanged.

```kotlin
SegmentifyManager.setCouponCampaignListener { campaigns ->
    // On the main thread. Each CouponCampaign has instanceId, type and claimToken.
    showCampaign(campaigns.first())
}
```

When the user plays the campaign, claim its coupon:

```kotlin
SegmentifyManager.claimCoupon(campaign.claimToken, campaign.instanceId) { result ->
    // On the main thread, exactly once.
    when (result.result) {
        ClaimCouponResult.WIN -> showCoupon(result.code, result.description, result.couponUrl, result.expiresAt)
        ClaimCouponResult.LOSE -> showNoLuck()
        else -> showMessage(result.fallbackText) // UNAVAILABLE: "Offer not available"
    }
}
```

- `result` is `WIN`, `LOSE` or `UNAVAILABLE`. A `WIN` carries `sliceId`, `code`, `couponUrl`, `description` and `expiresAt` (milliseconds since the epoch); the other results carry none of them.
- Anything that goes wrong (no network, an error answer, a call before `config` or before the SDK has its user id and session id) is `UNAVAILABLE`, and `fallbackText` is then `ClaimCouponResult.OFFER_NOT_AVAILABLE_TEXT` ("Offer not available"); it is null for the other results.
- An expired token is renewed once on the way; the app does nothing for it.
- `SegmentifyManager.copyCouponCode(code)` puts a won code on the clipboard.
- Neither the claim token nor the coupon code is logged, whatever `logStatus` says, coupon requests are not reported to the request observer, and the request observer gets every `claimToken` of an event answer as `<redacted>`.
- The backend accepts a claim only from the same origin as the events: the `subDomain` given to `config` must be one of the account's domains.

From Java, both callbacks are lambdas: `SegmentifyManager.INSTANCE.claimCoupon(token, instanceId, result -> { ... })`.

**In the demo app.** `DemoApp` registers the listener once, through `Sdk.listenForCoupons()`, before `config`. `app/src/main/java/com/segmentify/demo/coupon/Coupons.kt` keeps the latest campaigns, one per `instanceId`, newest first, and the claim of each: a campaign is played once, so a second tap, a tap after the answer or a newer token for the same campaign claims nothing (as in the iOS and React Native demos). `ui/CouponScreens.kt` is the Coupons screen, opened from the Account tab: each campaign with its `instanceId` and type (never its token), a Play button, and then the coupon with its description, expiry date, link and a Copy code button, "No luck this time" or the `fallbackText`. `Sdk.kt` makes the SDK calls and writes only the campaign and the result to the Developer drawer, never the token or the code. To try it, the playground account needs an active engagement campaign (scratch, wheel or countdown) linked to a coupon pool, and its domains must include the `subDomain` the demo gives to `config` (`DemoConfig.DOMAIN`); open a few pages, then the Coupons screen. The tests are `app/src/test/java/com/segmentify/demo/CouponsTest.kt`, with `FakeCouponEvents.kt` in place of the SDK.

### Search

**The search box** (`sendSearchPageView`). The answer's `campaign.instanceId` says which campaign answered: `BEFORE_SEARCH` for an empty or too-short query (last searches, popular products) and `SEARCH` for the results of a query. The SDK reports the impression and the widget view of every answer itself, for that campaign; an app must not send them again.

**A tapped result** (`sendSearchClickView(instanceId, productId)`). The backend counts a search click only for these values of `instanceId`:

| What was tapped | `instanceId` |
|---|---|
| A result of a query in the search box | `product` |
| A product shown before any query | `bs_product` |
| A result on the results page | the faceted answer's `instanceId` |

The campaign's own id (`SEARCH`, `BEFORE_SEARCH`) is not counted as a click.

**The results page** (`sendFacetedSearchPageView`). Set `trigger` on `SearchFacetedPageModel` to what made the app ask:

| `trigger` | When |
|---|---|
| `keyword` (default) | A new search |
| `filter` | The visitor changed a filter |
| `order` | The visitor changed the sorting |
| `page` | Another page of the same results |

The search Insights tables (Popular, No Result, Most Valuable Products) count new searches only: a search sent as `filter` or `page` is left out of them. Up to version 2.2.9 the default was `page`, so an app that never set `trigger` had none of its searches in those tables; with this default they are counted, and its filter changes and further pages should be sent with their own value.

## License

Segmentify Android SDK is available under the BSD-2 license.
Please check LICENSE file to learn more about details.


## Push Permission & User Updates 2.2.6
2.2.6 update changes user events in the background. This is a completely internal and will not effect sdk users. Also productId parameter has been removed from push interaction event.

Good Luck!



