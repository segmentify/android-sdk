# Segmentify demo app (Android)

A small shop, "Vela Market", that uses the SDK the way a customer's app would. It exists to try the SDK by hand and to show, for every screen, which SDK calls it makes and what comes back. The iOS SDK has the same app; its event playground is an older screen that runs single events.

It runs against the Segmentify Playground account, whose catalog is the demo's catalog. These are production endpoints of an account that exists for playground use: do not type a real e-mail address or phone number into the app.

## Run it

Open the repository in Android Studio and run the `app` configuration, or from a terminal:

```
./gradlew :app:installDebug
```

The app needs no setup. The account is in `DemoConfig.kt`, and `google-services.json` belongs to the playground's Firebase project.

## What is in it

| Tab | Screens | SDK calls |
|---|---|---|
| Home | Categories and recommendation rows; a category; a product | page view, product view, widget view, click |
| Search | Popular products before typing; results as you type; a results page with sorting and filters | search, faceted search, search click, clear last search |
| Basket | The basket, two checkout steps, "Order placed" | basket add and remove, view basket, customer information, payment information, purchase |
| Account | Register, sign in, profile, sign out | user register, login, update, logout and the matching CDP events |
| Account → Consent and subscriptions | One switch per channel | CDP subscribe and unsubscribe, user traits |
| Account → Coupons | Coupon campaigns that came with event answers | claim coupon, copy coupon code |
| Account → Push notifications | Permission, the device's token, the subscription, the last notification, a link to try | push subscription, notification view and click |
| Account → Engagement | A placeholder: the SDK does not show engagement campaigns yet (SFY-28800) | none |
| Account → Event playground | Events no shop screen sends | custom event, banner events, wishlist |

The app can only show products that a recommendation or a search has brought: the SDK has no call that lists a catalog or looks a product up by its id.

## Developer drawer

"Developer" in the top bar opens what a tester needs without a proxy: the user id and session id, the account, every HTTP request of the SDK with what was sent and what came back, and every SDK call the app made with its result. "Start over as a new user" makes the SDK forget its user and empties the basket, the account, the favourites and both logs.

## Links in notifications

The app opens two links of its own when a notification with one is tapped: `velamarket://category/<name>` and `velamarket://product/<id>`. A product opens only if the app has already loaded it. Any other link is shown on the push screen and not opened.

## Code

Everything is under `app/src/main/java/com/segmentify/demo`. `Sdk.kt` is the only file that calls the SDK. Each flow (`shop`, `search`, `account`, `coupon`, `push`, `playground`) is a class with its rules and an interface for what it tells the SDK, so the rules are tested without the SDK; the screens are in `ui`.

## Tests

```
./gradlew :app:testDebugUnitTest
```

The tests cover the rules of each flow and the screens (with Robolectric), against fakes that write down what would be sent. They do not call the backend.

The workflow "Demo app on an emulator" (`.github/workflows/demo-emulator.yml`, run by hand) starts the app on an emulator and walks its screens against the playground account. The hosted emulator drops taps and typing in some runs, so a red run has to be read step by step.

## Known gaps

- A category screen shows no products on the playground account; the cause has not been found.
- No notification has been seen arriving on a device yet. The backend hands the playground account's app pushes to Firebase (a campaign report shows them as sent).
- If Firebase gives no token when the app starts, the push screen says so but does not say why and does not ask again until the app is started again.
