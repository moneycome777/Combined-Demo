# GoldPay iOS Demo

A native SwiftUI reference client for the GoldPay Spring Boot backend in this repository. It exercises the same flows as the web demo — login, merchant QR payments, payment-code display, status polling, and the API log — and it integrates the real **Alipay+ MPP iOS client SDK 1.11.0**, so client-SDK behavior can be reproduced and explained.

The app talks **only to the local GoldPay backend** for business calls. When the backend returns `REDIRECT` or `HANDLE_BY_SDK`, the app hands control to the bundled Alipay+ SDK **inside the app**. Nothing is opened in Safari or another external browser.

For symptom → cause → fix notes from integrating both SDKs, see [docs/alipay-plus-sdk-troubleshooting.md](../docs/alipay-plus-sdk-troubleshooting.md).

## Requirements

- macOS with Xcode 15 or newer (built and verified with Xcode 26.3, iOS 26.3.1 Simulator).
- iOS 16.0+ deployment target.
- Java 17 and Maven for the backend.
- Internet access on the Mac running the backend: startup initializes the Alipay+ MPP SDK and calls the sandbox.

## Quick start and stop

From the repository root:

```bash
./scripts/start-all.sh     # backend, then build + install + launch the iOS app
./scripts/stop-all.sh      # terminate the app, then stop the backend
```

Stop individual services:

```bash
./scripts/start-backend.sh
./scripts/start-ios.sh
./scripts/stop-ios.sh
./scripts/stop-backend.sh
```

Useful options and environment variables:

| Variable / flag | Effect |
| --- | --- |
| `GOLDPAY_BACKEND_PORT` | Backend port, default `8080`. |
| `GOLDPAY_BACKEND_DIR` | Scratch build directory, default `/tmp/goldpay-backend`. |
| `GOLDPAY_SIMULATOR` | Simulator name, default `iPhone 17 Pro`. |
| `./scripts/stop-ios.sh --shutdown` | Also shuts down the simulator. |
| `GOLDPAY_SHUTDOWN_SIMULATOR=1` | Same as `--shutdown`. |

Runtime files:

- `.run/backend.log` — Spring Boot output.
- `.run/backend.pid` — backend listener PID.
- `.run/ios-simulator.udid` — simulator used by the scripts.
- `ios/.build` — Xcode DerivedData used by the scripts.

### Viewing app and SDK logs

Every tap, backend call, SDK handoff and decode step is logged, and the Alipay+ SDK's **internal** logs (`IAPTinyLogger`) are forwarded into the same trail with a `[SDK]` prefix:

```bash
./scripts/watch-ios-logs.sh           # live stream from the booted simulator
./scripts/watch-ios-logs.sh sdk       # only SDK lines
./scripts/watch-ios-logs.sh decode    # only decode/flow-related lines
```

Or, without a terminal: **Dashboard → Logs → "App & SDK" tab** (tap a row to copy it, or use "Copy all"). Console.app also works with the filter `com.goldpay.demo`. `log stream` only shows lines emitted after it starts; the in-app screen keeps a 400-entry history.

Each backend call is printed as a readable block — request first, then the response with its body (passwords masked, auth codes and tokens left readable):

```text
────────── REQUEST  POST /api/authCode ──────────
http://127.0.0.1:8080/api/authCode
body:
{ "authClientId" : "1022088000000000001_85260020", "customerId" : "12344321", … }
────────── RESPONSE  200  POST /api/authCode  114ms  274B ──────────
body:
{ "authCode" : "28177813…", … }
```

`AppLog.section("…")` prints a `────────── SCAN  merchant code → process-qr ──────────` rule at each step boundary, and the Spring backend prints a matching `REQUEST #id` / `RESPONSE #id` pair for the same call.

`start-backend.sh` does two things that matter locally:

1. It syncs the backend sources to `GOLDPAY_BACKEND_DIR`, omitting `.mvn`, because `.mvn/maven.config` contains Docker-only options (`--threads 2C`) that break a local Maven run.
2. It forces JDK 17. Maven may otherwise pick a newer JDK (for example Homebrew JDK 25), which breaks the pinned Lombok 1.18.30 with `TypeTag :: UNKNOWN`.

The script is idempotent: if the health endpoint is already UP it returns immediately. It waits up to 120 seconds for `http://127.0.0.1:<port>/actuator/health`, where the port comes from `GOLDPAY_BACKEND_PORT` (default `8080`).

`start-ios.sh` selects the requested simulator (or the first booted/first available iPhone), builds the project, installs `com.goldpay.demo`, launches it, and reports whether the backend is reachable.

### Manual alternative

```bash
rsync -a --exclude .mvn --exclude target ./ /tmp/goldpay-run/
cd /tmp/goldpay-run
JAVA_HOME=$(/usr/libexec/java_home -v 17) mvn spring-boot:run
```

Then open `ios/GoldPayDemo.xcodeproj` in Xcode, choose the **GoldPayDemo** scheme and an iPhone simulator, and Run. For a physical iPhone, choose your development team in the target's Signing settings first.

### Seeded data

The H2 database is **file-backed** (`jdbc:h2:file:…/data/goldpaydb`, `ddl-auto=update`), so wallet balances and transactions survive a backend restart. `start-backend.sh` puts the file in the repository's `data/` directory via `GOLDPAY_DATA_DIR`. Deleting `data/goldpaydb.mv.db` resets everything; the seed below is inserted only when `USER_ID 12344321` is missing.

| Field | Value |
| --- | --- |
| Username | `admin` |
| Password | `password` |
| Wallet customer ID | `12344321` |
| Seed balance | 9999999.00 |

## Alipay+ client SDK integration

The SDK is in `iOS_MPPAlipayPlusClient_1.11.0/` and is linked statically by `GoldPayDemo.xcodeproj`:

- `MPPAlipayPlusClient.xcframework`
- `MPPAlipayPlusClientMPM.xcframework`
- `IAPMinContainer.xcframework`
- `IAPTinyLogger.xcframework`
- `IAPMinContainer.bundle`, copied into the app resources

The frameworks are **static**, so they are linked but not embedded. Target Debug and Release builds include `-ObjC` in **Other Linker Flags**; without it the Objective-C categories that provide `launch()` and `handleAction()` are stripped by the linker. If a build ever reports `___llvm_profile_runtime`, add `-fprofile-instr-generate` as described in the SDK quick start.

All SDK setup lives in `GoldPayDemo/Networking/AlipayPlusSDK.swift`:

- `mpmService` is assigned once at startup (`AlipayPlusSDK.configure()` in `GoldPayDemoApp.init()`). **This is mandatory**: without it, `launch()` and `handleAction()` fail with `PARAM_ILLEGAL: mpmService is illegal`.
- `commonOAuthService` is assigned to `AuthCodeProvider.shared` in the same call. It implements `MPPAlipayPlusClientCommonOAuthProtocol.getAuthCode`, which the SDK invokes during a CN QR launch; the provider asks the backend (`POST /api/authCode`) for a `28177813…` code and returns it to the SDK.
  - **The assignment is silently gated.** `-[MPPAlipayPlusClient setCommonOAuthService:]` stores the object only if it responds to `getAuthCode:completionHandler:`; otherwise it stores `nil`, and the next SDK call fails with `PARAM_ILLEGAL: commonOAuthService is illegal` (errorCode 1001). `configure()` reads the property back through KVC and logs the result, so the trail always shows whether the SDK accepted the provider:

    ```text
    [APP] [SDK] configure: mpmService + commonOAuthService installed; providerResponds=true stored=true …
    ```

    A stale app build will log `stored=false` (or the assignment will be missing entirely) even though the source looks correct — rebuild and reinstall before debugging the provider. `ensureCommonOAuthService` re-installs the provider if it is found nil before `launch()`/`handleAction()`. See C10 in the troubleshooting doc.
- **No `MPPConfiguration` is assigned (2026-10-22).** GoldPay removed clientId/envType/siteName/preferToPresent/rootVC and `createCustomizedLeftItemBlock` as an A/B test while diagnosing the `decode` issue. That test proved configuration was **not** the cause (C14 in the troubleshooting doc has the real one). The app is currently running without a configuration; if any field is re-added, document which flow needs it — note in particular that without `createCustomizedLeftItemBlock` some SDK pages may not show a close control (C02).
- **`MPPLaunchParams.userAgent` must be a full device UA, not a bare marker.** The SDK composes the container agent as `"<userAgent> AlipayConnect  iapconnectsdk/<version> MPPAlipayPlusClient MPPContainer"` and assigns it with `setCustomUserAgent:`, so this field is a *prefix*. `AlipayPlusSDK.walletUserAgent(_:)` prepends a real `Mozilla/5.0 (iPhone; CPU iPhone OS … ) AppleWebKit/605.1.15 … Mobile/15E148` and appends the backend's marker. Passing the backend's bare `AlipayConnect` through verbatim leaves `navigator.userAgent` with no OS token, the amount page's acquirer call fails with `PARAM_ILLEGAL: osType is null`, and its Confirm button silently does nothing (C14).
- The SDK's own logs are captured: `AlipayPlusSDKLogs.enable()` (`Support/SDKLogObserver.swift`) turns on `IAPTinyLogger` event/exception/diagnose logs and forwards them into `AppLog` with a `[SDK]` prefix.
- No backend RSA private key or `alipay.api.secret` is embedded in the app.

`AlipayPlusSDK.configure()` runs once in `GoldPayDemoApp.init()`.

### Handoff behavior

| Backend result | App behavior |
| --- | --- |
| `REDIRECT` | `AlipayPlusSDK.launch(url:userAgent:acDecodeConfig:title:)` opens the returned URL in the Alipay+ container inside the app. `acDecodeConfig` is re-encoded from the backend's JSON object to the string the SDK expects and `userAgent` is expanded into a full device UA. The URL itself is opened exactly as returned — including `paymentCurrency`, which belongs to the merchant code (the old append-from-`settlementCurrency` workaround was removed on 2026-10-28). |
| `HANDLE_BY_SDK` | `AlipayPlusSDK.handleAction(payload:title:)` starts the action from `sdkActionPayload` inside the app. |
| `PUSH_READY` | The backend switched to push mode (`DemoSettings.mode = PUSH`). `PushAmountView` opens as its own screen: merchant, order, currency, min/max and `paymentId`; the payer enters the amount, the app calls `POST /api/payments/push`, then polls `GET /api/payments/push/{paymentId}` every 2 s and offers `POST /api/payments/push/inquiry`. The wallet is debited by the backend only when Alipay+ reports SUCCESS. |
| `HANDLE_BY_PSP` | The app shows its own confirmation screen and calls `POST /api/payments/scanQRPayment`. |

The SDK reports closing its container as `USER_CANCEL: user closed h5`. The facade classifies that as `.cancelled`, not a failure, refreshes the wallet, and shows a neutral "flow finished" alert.

If `launch()` or `handleAction()` fails to start, the app shows a fallback sheet with the raw backend fields and a retry button. It never falls back to an external browser.

### Push mode (GoldPay-hosted amount page)

With **Scenario settings → Mode = PUSH**, `process-qr` no longer opens an Alipay+ page. The backend calls Alipay+ `userInitiatedPay`, stores a PENDING payment, and returns `status = PUSH_READY` with the merchant, order, `paymentCurrency`, `payToCurrency`, optional `min/max`, and the Alipay+-assigned `paymentRequestId`. `DashboardView` then presents `Features/PushAmountView.swift`:

- The amount field is editable when the code carries no fixed amount (`amountEditable`), otherwise the order amount is shown read-only. A second **wallet amount** field appears only when `paymentCurrency != payToCurrency`.
- Client-side checks mirror the backend: amount `> 0`, within min/max, wallet amount required for cross-currency payments.
- **Send pushPayment** calls `POST /api/payments/push` with `{ paymentId, paymentRequestId, customerId, amount, currency, payAmount? }`.
- `PENDING` starts a 2-second poll of `GET /api/payments/push/{paymentId}` (local ledger only, safe to poll) up to 30 times, with a manual **Check with Alipay+** button that calls `POST /api/payments/push/inquiry`. `SUCCESS` refreshes the wallet balance; `FAILED` shows the Alipay+ code and message.
- The status card shows `Status`, `Amount`, `Alipay+ result`, `Message`, `paymentTime` and `paymentId`.

The app never debits the wallet itself in push mode, and it never calls `scanQRPayment` for a `PUSH_READY` draft — that endpoint belongs to the pull flow and has no push `paymentId`.

### Implemented, fix applied, awaiting an end-to-end run

- **Static entry-code flow.** `DecodePaymentFlow` (in `AlipayPlusSDK.swift`) implements the documented sequence: `decode` passes `codeValue` to `/api/payments/process-qr`, `HANDLE_BY_SDK` returns `sdkActionPayload` to the SDK, and otherwise the GoldPay cashier is presented over the amount page and `payCompletionHandler` is called only after `/api/payments/scanQRPayment`. **C14 — the reason confirm never triggered `decode` — is solved**: the amount page is Alipay+'s *simulation acquirer* acceptance page, which calls its own gateway and only navigates to `render.alipay.com/p/w/ac-fe-adaptor/?ACCodeValue=…` (the URL the SDK's `DECODE_URL` hook intercepts) when `prepare`/`invoke` succeed. It was failing on `osType is null` because `navigator.userAgent` had no OS token; both handlers swallow errors, so the button looked dead. That is fixed and verified with `curl` returning an `ac-fe-adaptor` `paymentUrl`. A separate `UNKNOWN_EXCEPTION` appears when the code has no `paymentCurrency` — that value belongs to the merchant code and is no longer injected by the app. An in-app end-to-end run is still to be confirmed.
  - The page also caps the amount at **10** unless the UA contains `jp.pay2.app` — use a small amount when testing.
- **CN QR `getAuthCode` — verified end-to-end on the client on 2026-10-28.** `AuthCodeProvider` answers the SDK callback with a code issued by `POST /api/authCode` (32 chars, `28177813…`, 5-minute TTL). A CN entry-code launch produced the full trail: SDK H5 `getAuthCode` → `[FLOW] getAuthCode requested by SDK: authClientId=1022088000000000001_85260020 scopes=BASE_USER_INFO` → `POST /api/authCode` 200 → `mpp_common_getauthcode_end params={authCode=…}` with no error. The Alipay+ server→backend `applyToken` step still needs a hosted, registered backend; use the portal's **CN QR auth** page or `curl` to simulate it.

## Session persistence

Login is remembered across app launches, so completing a payment no longer sends you back to the login screen.

- `AppSession.login()` stores `{username, password}` as a `kSecClassGenericPassword` item (`kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`, service `com.goldpay.demo.session`) via `CredentialStore` in `App/AppSession.swift`.
- At launch, `AppSession.init()` loads that item and shows the dashboard **immediately** with an optimistic session; `RootView` shows "Restoring your GoldPay session…" only while `isRestoringSession` is true. A background `POST /api/login` then refreshes the real balance.
- If the backend rejects the saved login, the app clears the Keychain item and returns to the login screen with "Your saved session is no longer valid." If the backend is merely unreachable, the saved login is kept so the next launch can retry.
- Balance refreshes after a payment use `GET /api/wallet/balance?customerId=…`, not `/api/login`. Earlier builds replayed the login on every refresh, which is why backend logs showed a login after each transaction.
- **Sign out** removes the Keychain item.

Passwords still never appear in the log; only the username is logged during save/restore.

### DEBUG launch arguments (Simulator)

Hardware clicks are unreliable against the Simulator, so these arguments drive flows at launch:

```bash
xcrun simctl launch booted com.goldpay.demo -demoLogin                  # sign in as admin / password
xcrun simctl launch booted com.goldpay.demo -openCode "<merchant code>" # replay a scanned code
xcrun simctl launch booted com.goldpay.demo -env server                 # use the saved Server URL
xcrun simctl launch booted com.goldpay.demo -baseURL "http://127.0.0.1:8090"  # one-off URL
xcrun simctl launch booted com.goldpay.demo -showTransactions           # open the history sheet
xcrun simctl launch booted com.goldpay.demo -showLogs -expandLogs       # open the log sheet, all entries expanded
```

All are `#if DEBUG` only. `-openCode` waits for the dashboard to appear (`DashboardView.onAppear`) and runs the code through the same `process(code:)` path as the scanner. `-env` and `-baseURL` apply to that launch only; they never overwrite the saved selection.

## Transactions

Dashboard → **Activity → Transactions** (or `-showTransactions`). Entries come from `TransactionHistory` in `Networking/TransactionHistory.swift`, which writes `Application Support/GoldPay/transactions.json`.

| Flow | Recorded by | `id` |
| --- | --- | --- |
| `scanQRPayment` | `PaymentConfirmationView.record(_:paymentRequestID:)` | `paymentRequestId` |
| push `notifyPushPayment` | `PushAmountView.record(_:typedAmount:)` | `paymentId` |
| entry-code `decode` | the same `PaymentConfirmationView`, tagged `.decode` via `onFinish` | `paymentRequestId` |

`upsert` keeps the first `date`, so a pending push payment that later succeeds updates in place instead of jumping to the top. The page groups by day, colours the status pill (success / pending / failed), and the detail screen copies every id.

The list is deliberately device-side: the demo backend runs H2 in memory with `ddl-auto=create`, so `TRANSACTION_INFO` is dropped on every backend restart. Moving to a `GET /api/wallet/transactions` endpoint is a small change if server truth is wanted, and `TransactionInfo` already generates one row per payment.

## Logs

Dashboard → **Developer tools → Logs**. The **Requests** tab shows every backend call with the raw body, pretty-printed and syntax-coloured (`JSONSyntaxHighlighter` in `Features/NetworkLogView.swift`): keys blue, strings green, numbers gold, `true`/`false`/`null` purple, plus a `JSON` badge. Non-JSON bodies fall back to plain monospaced text. The **App & SDK** tab keeps the behaviour trail, including forwarded Alipay+ SDK logs.

JSON layout comes from `Networking/JSONBeautifier.swift`: four spaces per nesting level, one member per line, empty objects/arrays inline (`{}`, `[]`), numbers copied exactly as sent, and keys kept in document order. That order matters when reading an Alipay+ reply — `JSONSerialization` alone would either emit two-space indents or (with `.sortedKeys`) alphabetise the keys. The same text is what `Copy entry` puts on the clipboard and what `AppLog.net` writes to the console, so the in-app pane, copied text and terminal trail all match. A body that is not valid JSON is left untouched, and `/api/login` passwords are replaced before formatting.

## Backend environments (Local / Server)

The app keeps two base URLs and one active environment. Every endpoint — login, balance, `process-qr`, push, `authCode` — uses the active URL, so there is no per-endpoint branching and no code edit when you deploy:

| Environment | Typical URL | When to use |
| --- | --- | --- |
| **Local** | `http://127.0.0.1:8080` (Simulator) or `http://<mac-lan-ip>:8080` (physical iPhone) | Spring Boot running on this Mac |
| **Server** | `https://goldpay.example.com` | Deployed backend |

Dashboard → **Settings** → **Backend connection**: choose Local or Server, edit that environment's URL, tap **Test connection**, then **Save**. Each environment remembers its own URL, so switching back and forth never loses one. The selection and both URLs persist across launches (UserDefaults), and the dashboard header shows a **LOCAL** (gold) or **SERVER** (green) badge. The login screen and the sandbox footer show the active URL.

For a physical iPhone on the Local environment:

1. Find the Mac's LAN IP: `ipconfig getifaddr en0`.
2. Put both devices on the same Wi-Fi network.
3. Set the Local URL to `http://<mac-lan-ip>:8080` and tap **Save**.

The scripts expose the same switch:

```bash
GOLDPAY_ENV=server ./scripts/start-ios.sh                              # saved Server URL
GOLDPAY_ENV=local ./scripts/start-ios.sh                               # saved Local URL
GOLDPAY_BASE_URL=https://goldpay.example.com ./scripts/start-ios.sh    # ad-hoc URL + health check
```

When the app points at Server, Alipay+ server-to-server calls (`applyToken`, `notifyPushPayment`, `inquiryPushPayment`) must reach the **deployed** host. Your Mac only receives them while Local is active or while the A+ callback URL tunnels to the Mac — the app's choice does not redirect those callbacks.

`Info.plist` has an App Transport Security exception (`NSAllowsArbitraryLoads`) for local HTTP. This is for development only; production clients should use HTTPS.

## Flows and endpoints

| Screen | Action | Endpoint |
| --- | --- | --- |
| Login | Validate seeded wallet | `POST /api/login` |
| Dashboard | Refresh balance (no re-login) | `GET /api/wallet/balance?customerId=…` |
| Scan to Pay | Identify merchant code | `POST /api/payments/process-qr` |
| Confirm Payment (pull) | Debit the wallet | `POST /api/payments/scanQRPayment` |
| Enter Amount (push) | Send the amount to Alipay+ | `POST /api/payments/push` |
| Push Payment (push) | Poll the local ledger every 2 s | `GET /api/payments/push/{paymentId}` |
| Push Payment (push) | Ask Alipay+ explicitly | `POST /api/payments/push/inquiry` |
| My Code | Generate 5 payer codes (region `MY`) | `POST /api/payment/generate` |
| My Code | Poll payment status every 5s | `GET /api/payment/status/{paymentMethodId}` |
| Settings | Connection test | `GET /actuator/health` |
| CN QR (SDK callback) | Issue an auth code for Alipay+ | `POST /api/authCode` |

Camera scanning is unavailable in the Simulator. Use **Enter the code manually** there. A real scan still needs a valid Alipay+ sandbox merchant QR code; random strings will fail code identification on the backend.

## Verified behavior

Checked on 2026-10-20 against the local backend (Xcode 26.3, iPhone 17 Pro / iOS 26.3.1 Simulator):

- `scripts/start-backend.sh`, `start-ios.sh`, `stop-ios.sh`, `stop-backend.sh` and the combined scripts build, launch, and stop both services. Health returns `{"status":"UP"}`.
- An XCUITest drove the real app through **Sign in → dashboard → My Code**. The calls to `/api/login`, `/api/payment/generate` and `/api/payment/status/{code}` returned HTTP 200, the dashboard showed the seeded `9,999,999.00` balance, and the code screen displayed a live 19-digit sandbox code with QR and Code128 images.
- A second XCUITest opened **Client SDK Guide → Launch SDK container**. The Alipay+ container rendered inside the app with the custom title, loaded `https://example.com` in its embedded web view, and closing it with the SDK's **Stop** control returned to the guide with the completion message.
- Not covered end to end: a real merchant QR scan and confirmation, a real `REDIRECT` URL from `process-qr`, and `HANDLE_BY_SDK` at runtime. These need a valid Alipay+ sandbox merchant QR code. The amount-input page's customized close button also still needs field verification; only the URL-launch container was closed in the test.
- **Verified 2026-10-28:** CN entry-code launch → SDK `getAuthCode` → backend `POST /api/authCode` → code returned to the SDK (`mpp_common_getauthcode_end`, no error). The next page (`imgs-sea.alipay.com/mgw.htm`) still returns `UNKNOWN_EXCEPTION` because Alipay+ cannot reach `127.0.0.1` for server-to-server `applyToken`; that is the S03 limitation, not a client bug.
- **Push mode, verified 2026-10-28:** `PushAmountView` renders the `PUSH_READY` draft (merchant, amount, allowed range, ids, expiry), rejects an invalid amount client-side without calling the backend, sends `POST /api/payments/push` with the expected body, and moves `PENDING → SUCCESS` through the 2-second status poll, then refreshes the balance. This run used a local mock of the backend because no live sandbox code could be decoded by `userInitiatedPay` (see S13 in the troubleshooting doc); the real backend endpoints were verified separately with `curl` and the portal.
- **Not verified:** a live `PUSH_READY` from Alipay+ followed by `pushPayment` and a real `notifyPushPayment`. That needs a sandbox **order code** (entry codes are rejected by `userInitiatedPay`) used within its ~3-minute lifetime.

## Notes for support work

- `aPlusDiscount` has appeared under multiple JSON casings. The app decodes `aPlusDiscount`, `aplusDiscount`, and `APlusDiscount`.
- `/api/payment/generate` returns **plain text** with HTTP 500 when it fails. The app surfaces the text and keeps the full body in the **Logs** screen (Requests tab).
- Status polling is best-effort: the backend queries `paymentMethodId`, so a generated payment code can remain `PENDING` even after the merchant has been paid. The backend logs / transaction table are authoritative.
- `/api/pay` contains server-side test hooks for customer `88888888` (`PAYMENT_IN_PROCESS`) and `77777777` (`USER_KYC_NOT_QUALIFIED`). Those are server-to-server test values, not merchant QR codes.
- The web app signs requests with RSA headers, but this iOS demo does not; the backend's signature interceptor is currently disabled, so requests succeed unsigned. Do not treat that as production behavior.
- The iOS app stores the backend URL and customer ID in `UserDefaults`. The demo login is saved in the **Keychain** (see [Session persistence](#session-persistence)); it never packages backend private keys.
- Only portrait orientation is enabled on iPhone because the scanner is designed for portrait.
- The **Launch SDK container** button is `#if DEBUG` only. It is a developer smoke test, not a payment flow.

## Project structure

```
ios/
├── GoldPayDemo.xcodeproj
├── README.md
└── GoldPayDemo/
    ├── App/              App entry, session state, root navigation, theme
    ├── Networking/       API client, Codable models, SDK facade, in-app request log
    ├── Features/         Login, dashboard, scanner, codes, confirmation, result,
    │                     push amount page, client-SDK guide, settings, API log
    ├── Support/          QR / Code128 rendering and shared UI components
    ├── Resources/        IAPMinContainer.bundle
    └── Info.plist        ATS exception, camera and local-network prompts
```
