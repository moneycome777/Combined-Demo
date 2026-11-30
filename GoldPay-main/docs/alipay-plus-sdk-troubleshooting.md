# Alipay+ MPP Integration Troubleshooting Runbook

Practical notes for the GoldPay demo and for answering MPP client questions.

| Item | Value |
| --- | --- |
| iOS client SDK | Alipay+ MPP iOS SDK 1.11.0 (`MPPAlipayPlusClient`) |
| Server SDK | `mpp-server-sdk` / `mpp-server-sdk-framework` 1.2.1.20240506 (code identification; served from `local-repo/`) |
| Backend | Spring Boot 2.7, Java 17, local H2 |
| Last verified | 2026-10-22, iPhone 17 Pro / iOS 26.3.1 Simulator, Xcode 26.3 |
| Demo app | `ios/GoldPayDemo` |

**How to read this document**

- **Verified** means the behavior was reproduced in this repository.
- **SDK documentation** means the behavior is stated in the Alipay+ docs or public headers.
- **Expected** means it is a standard failure mode that still needs reproducing in the client's exact environment. The effect on the payment flow is described, not a guaranteed log string.

**Never put the backend RSA private key or API secret in the iOS app.** The app only needs the public client ID, site name, and SDK environment. The backend owns all signing and all calls to Alipay+.

## Contents

- [0. First five checks](#0-first-five-checks)
- [1. Flows and ownership](#1-flows-and-ownership)
- [2. Backend signal to client action](#2-backend-signal-to-client-action)
- [3. iOS client SDK issues](#3-ios-client-sdk-issues)
- [4. Server and backend issues](#4-server-and-backend-issues)
- [5. Quick triage table](#5-quick-triage-table)
- [6. What to collect from a client before debugging](#6-what-to-collect-from-a-client-before-debugging)
- [7. Verified evidence and known gaps](#7-verified-evidence-and-known-gaps)
- [8. Integration checklist](#8-integration-checklist)
- [Appendix A. Public API shapes](#appendix-a-public-api-shapes-1110-headers)
- [Appendix B. Useful local commands](#appendix-b-useful-local-commands)
- [Appendix B2. How to view app and SDK logs](#appendix-b2-how-to-view-app-and-sdk-logs)
- [Appendix C. References](#appendix-c-references)

## Issue index

| iOS client | Server / backend |
| --- | --- |
| C01. `PARAM_ILLEGAL: mpmService is illegal` | S01. `.mvn/maven.config` breaks local Maven |
| C02. Amount-input page has no close button | S02. JDK version vs Lombok |
| C03. Missing `IAPMinContainer.bundle` (blank page) | S03. Backend cannot reach Alipay+ |
| C04. Missing frameworks, `-ObjC`, or link errors | S04. QR code service is not initialized |
| C05. Wrong `launch` parameters / bad `acDecodeConfig` | S05. Signatures, keys, and clocks |
| C06. Container does not present (`rootVC`) | S06. `userInitiatedPay` errors and action mapping |
| C07. Closing the SDK is reported as `USER_CANCEL` | S07. Unsupported code returns 200 / false success |
| C08. Entry-code `decode` implementation | S08. CN prefix and code-type edge cases |
| C09. Success callback and closing the amount page | S09. Local H2 storage and status polling |
| C10. `getAuthCode` / CN QR auth code (**verified end-to-end 2026-10-28**) | S10. Response contract changes |
| C11. Configuration values and network | S11. Server SDK jars are not on Maven Central |
| C12. Swift link-time profile runtime error | S12. `process-qr` from `decode` dies on `NonUniqueObjectException: TransactionInfo#1` |
| C13. `NSLog` variadic format is unavailable in current Swift toolchains | |
| C14. Entry-code amount page: confirm does nothing, `decode` never called (**solved**: UA prefix; currency must come from the code) | |
| C15. Swift renames `IAPTinyLogger` ObjC methods (`forType:`→`for:`, `didCollectLog:`→`didCollect:`) | S13. Push mode: `userInitiatedPay` cannot decode an entry code |
| C16. CN entry page (`CNentry.html`): Confirm does nothing, SDK log stops after OAuth reload | |

---

## 0. First five checks

When a client says "the Alipay+ page is blank / cannot open / stuck", check these before reading logs:

1. **Is `mpmService` set before `launch()` or `handleAction()`?** Without it, the SDK returns `PARAM_ILLEGAL: mpmService is illegal`.
2. **Is `IAPMinContainer.bundle` in Copy Bundle Resources?** Static frameworks do not carry their resources into the app automatically. Without the bundle, the H5 container can open blank and `decode` is never called.
3. **Is `-ObjC` in Other Linker Flags?** Without it, SDK categories can be stripped. The app then fails at link time, or fails at runtime with an `unrecognized selector` for `launch:` / `handleAction:`.
4. **Is the client using the correct handoff for the code type?** `launch()` for `OPEN_URL`/entry-code amount page, `handleAction()` for a `HANDLE_BY_SDK` order code, and the `decode` completion for an entry code handled inside the SDK. Calling the wrong one produces a blank page, a missing confirmation, or a stuck amount page.
5. **Is the success/failure callback actually invoked?** For an entry code, `decode` must call `payCompletionHandler(result, nil)` after the app cashier succeeds, and the failure callback on error. If it is never called, the amount page remains open. If it is called too early, the page closes before payment is confirmed.

---

## 1. Flows and ownership

### 1.1 Dynamic code / order code

A dynamic merchant code already contains the order information. The backend identifies and decodes it; the app shows its own confirmation page.

```text
Merchant QR (order code)
        |
        v
iOS: POST /api/payments/process-qr  { codeValue, customerId }
        |
        v
Backend: CodeIdentificationService.identifyCode()
        |
        v
Backend: userInitiatedPay (when the identification says DECODE)
        |
        +-- actionType = HANDLE_BY_PSP
        |       -> return merchant/amount/paymentRequestId
        |       -> iOS shows confirmation
        |       -> POST /api/payments/scanQRPayment
        |       -> backend debits the demo wallet and notifies Alipay+
        |
        +-- actionType = HANDLE_BY_SDK
                -> return sdkActionPayload
                -> iOS calls MPPAlipayPlusClient.handleAction()
```

### 1.2 Static code / entry code

An entry code is a static QR that opens an amount-input page. The SDK intercepts the URL, obtains the code value, and calls the app's `decode` implementation. The MPP must convert the entry code into an order by calling its backend, then complete the payment.

```text
Merchant static QR (entry code)
        |
        v
Backend identifyCode -> OPEN_URL
        |
        v
iOS: launch(url, userAgent, acDecodeConfig, title)
        |
        v
Alipay+ amount-input page (inside the app)
        |
        v
User enters amount -> SDK calls MPPAlipayPlusClientMPMProtocol.decode(codeValue)
        |
        v
App: POST /api/payments/process-qr with that codeValue
        |
        v
Backend: userInitiatedPay -> order information / HANDLE_BY_SDK
        |
        +-- HANDLE_BY_PSP/order -> app cashier/confirmation -> scanQRPayment
        |       -> then decode success callback closes/continues the SDK page
        |
        +-- HANDLE_BY_SDK -> return MPPDecodeServiceResult with sdkActionPayload
                -> decode success callback lets the SDK handle the action
```

The important architectural rule: **`decode` calls the GoldPay backend, not Alipay+ directly.** The backend owns `userInitiatedPay`, signing, and the OpenSea credentials.

### 1.3 CN code special case

For the CN collection-code path, the backend's `userInitiatedPay` response has `actionForm.actionType = HANDLE_BY_SDK`. What the app does next depends on whether the code is an order code or an entry code:

| Code type | Where the SDK action arrives | Correct app action |
| --- | --- | --- |
| Order code (`CN_ORDER_...`) | Backend returns `HANDLE_BY_SDK` from `process-qr` | Call `handleAction(sdkActionPayload)` directly. |
| Entry code | Inside the SDK's `decode` callback | Put the backend payload into `MPPDecodeServiceResult.sdkActionPayload`, then call the decode success handler. Do not call both `handleAction` and the decode success handler for the same action. |
| PSP-handled order | Backend returns order information / `HANDLE_BY_PSP` | Show the app confirmation, call `scanQRPayment`, then signal completion. |

If the backend returns `HANDLE_BY_SDK` but the app shows its own confirmation page, the Alipay+ action is skipped. If the app calls `handleAction` on an action that should have gone through `decode`, the container can close or show an unrelated page.

### 1.4 Push mode (MPP-initiated, `pushpayment_mpm_mpp`)

The `DemoSettings.mode = PUSH` switch reroutes `POST /api/payments/process-qr` to `PushPaymentService.prepare`. There is no Alipay+ amount page and no SDK handoff: the MPP asks Alipay+ to decode the code into an order, hosts **its own** amount page, then pushes the payment back to Alipay+.

```text
Merchant code (order or entry)
        |
        v
Backend: identifyCode
        |
        v
Backend: userInitiatedPay { codeValue, customerId }
        |  -> merchant, order, paymentCurrency, min/max, paymentRequestId
        v
Backend persists a PENDING row and returns status = PUSH_READY
        |
        v
iOS PushAmountView / portal amount page  (MPP-hosted)
        |  payer types the amount (entry code) or reviews the fixed order amount
        v
iOS/portal: POST /api/payments/push { paymentId, paymentRequestId, customerId, amount, currency }
        |
        v
Backend: pushPayment { paymentId, paymentRequestId, customerId, paymentAmount, payToAmount, paymentTime }
        |  -> Alipay+ accepts; the result is asynchronous
        v
Alipay+ -> POST /api/notifyPushPayment (final S/F)     or     MPP -> inquiryPushPayment (poll)
        |
        v
Backend debits the wallet exactly once on S and marks SUCCESS
```

Key rules verified against the MPP-side docs:

- `paymentId` in `pushPayment` is **MPP-generated** and is the idempotency key; `paymentRequestId` comes from `userInitiatedPay` and must not be invented.
- `paymentAmount` is in the payer's currency (`paymentCurrency` from `userInitiatedPay`), `payToAmount` is in the wallet's currency. For an entry code the payer's amount is the input; for an order code Alipay+ usually supplies both.
- The wallet is debited on the final **SUCCESS**, not when `pushPayment` is accepted. `pushPayment` can return `U/PAYMENT_IN_PROCESS`, which means "poll with `inquiryPushPayment`".
- `notifyPushPayment` must be answered with `resultStatus = S` even when the payment failed; otherwise Alipay+ retries the callback.
- Mode affects only `process-qr`; `/api/payments/scanQRPayment` (pull) and the SDK launch paths are unchanged.

---

## 2. Backend signal to client action

| Backend signal | What it means | Correct client action | Typical wrong-action effect |
| --- | --- | --- | --- |
| `REDIRECT` + `redirectUrl` | Code identification returned `OPEN_URL` | `launch(url:userAgent:acDecodeConfig:title:)` | Showing the app confirmation instead leaves the Alipay+ amount page unopened. Opening Safari is also wrong for an in-app MPP. |
| `HANDLE_BY_PSP` + merchant/amount/`paymentRequestId` | The wallet handles payment | Show confirmation, then `scanQRPayment` | Calling `launch()` opens an irrelevant/no page. |
| `HANDLE_BY_SDK` + `sdkActionPayload` from `process-qr` | The SDK must render an action | `handleAction(payload:title:)` | Ignoring the payload makes payment appear to do nothing. |
| `HANDLE_BY_SDK` returned inside `decode` | The SDK should handle the action for the entry-code flow | Return a `MPPDecodeServiceResult` with `sdkActionPayload` and call success | Calling `handleAction` separately can duplicate or escape the amount-page flow. |
| `PUSH_READY` + `pushPaymentId` (mode = PUSH) | The backend created a PENDING push payment; the MPP must collect the amount | Show the MPP-owned amount page, then `POST /api/payments/push`; poll `GET /api/payments/push/{id}` or call `/inquiry` | Falling through to the confirm screen calls `scanQRPayment`, which is the pull flow and has no push `paymentId`. |
| Decode cashier completed | The app has confirmed payment | Call `payCompletionHandler(MPPDecodeServiceResult(), nil)` | Not calling it leaves the amount page open. Calling it before payment confirmation closes the page too early. |
| User closes the SDK container | Normal cancellation | Treat `USER_CANCEL` as neutral, refresh status | Treating it as "could not open page" shows a false failure and invites a duplicate payment. |

---

## 3. iOS client SDK issues

### C01. `PARAM_ILLEGAL: mpmService is illegal`

**Verified in this repository.**

**Looks like**

- `launch()` or `handleAction()` does not open a page.
- The SDK completion returns an error whose localized description begins with `PARAM_ILLEGAL: mpmService is illegal`.
- If the app treats every error as a launch failure, the retry sheet appears even though the real problem is SDK configuration.

**Root cause**

`MPPAlipayPlusClient.mpmService` is `nil`. The quick-start page does not make this obvious, but the decode page requires an object conforming to `MPPAlipayPlusClientMPMProtocol`, and the client rejects `launch`/`handleAction` without it. It is required even when the URL-launch path does not use `decode`.

**Checks and fix**

- Set it once before assigning the configuration:

```objc
[MPPAlipayPlusClient shared].mpmService = yourMPMService;
```

```swift
let client = MPPAlipayPlusClient.shared()
client.mpmService = yourMPMService // conforms to MPPAlipayPlusClientMPMProtocol
client.configuration = configuration
```

- Confirm the object implements `decode:payCompletionHandler:` and is retained. A temporary object can be deallocated even though the property accepts it.
- In this demo the bridge is `AlipayPlusMPMService` in `ios/GoldPayDemo/Networking/AlipayPlusSDK.swift`.

**Cause and effect**

No `mpmService` -> the SDK refuses to start -> no container, no amount page, no payment. Fixing this was required before the in-app smoke test could open the Alipay+ container.

---

### C02. Amount-input page has no close button

**Property verified in the public header; the amount page itself was not available in this sandbox.**

**Looks like**

- The Alipay+ amount-input page opens, but there is no close/back control in its navigation bar.
- The payer cannot return to the app, so they force-quit the app. The flow looks "frozen" or "trapped".
- On some pages a default `Stop` button appears; on others it does not. Do not rely on the default.

**Root cause**

The SDK renders the container's navigation bar itself. `MPPConfiguration.createCustomizedLeftItemBlock` is the supported hook for supplying the left bar button. If it is not set, or it returns `nil`, the SDK may have no usable close item on that page.

The block receives the SDK's own `closeTarget` and `closeSel`; those must be used. Calling your own `dismiss` is not equivalent.

**Corrected Objective-C snippet**

The snippet in the field notes had a misspelled initializer (`initwithBarButtonSystemItem`), a parameter/action casing mismatch (`closesel` vs `closeSel`), and a stray `¡`. Use:

```objc
configuration.createCustomizedLeftItemBlock =
    ^UIBarButtonItem * _Nonnull(id _Nonnull closeTarget, SEL _Nonnull closeSel) {
        return [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemStop
                                                             target:closeTarget
                                                             action:closeSel];
    };
```

**Swift equivalent**

```swift
configuration.createCustomizedLeftItemBlock = { closeTarget, closeSel in
    UIBarButtonItem(barButtonSystemItem: .stop, target: closeTarget, action: closeSel)
}
```

This demo now installs the block in `AlipayPlusSDK.configure()`. The Swift closure compiles against the 1.11.0 headers. The SF Symbol/Stop styling is cosmetic; the target/action pair is what matters.

**Checks**

- Set the block before the first `launch()`/`handleAction()`.
- Return a real `UIBarButtonItem`; never return `nil`.
- Do not replace `action: closeSel` with your own selector unless you know how to dismiss the SDK container safely.
- On the amount page, verify the button is visible in both light and dark mode. Some apps report it is white-on-white if they otherwise customize navigation-bar tinting.
- A UI test can assert that a `Stop` button exists and that tapping it returns to the caller. The XCUITest in this workspace used that approach for the URL-launch container.

**Cause and effect**

No close item -> payer is trapped -> app termination looks like a crash/blank page -> support sees a flow that never completes. With the block, the SDK's own close selector cancels the H5 page and delivers the normal close completion.

---

### C03. Missing `IAPMinContainer.bundle` (white or blank page)

**Expected; not reproduced in this workspace.**

**Looks like**

- The Alipay+ container opens but the page is white/blank, or the amount field never appears.
- `decode` is never called.
- The console may show a missing JS file, an H5 bridge error, or `H5JS_BRIDGE_CALL_NOT_FOUND` (an SDK error constant exists for a missing H5 JS bridge call).
- Sometimes `launch()` completes immediately even though no usable page was shown.

**Root cause**

`IAPMinContainer` is static. Linking the framework places Objective-C symbols in the app, but **does not copy the framework's resource bundle**. The bundle contains the H5 bridge and message-channel scripts:

```text
IAPMinContainer.bundle/
├── h5_bridge.js
├── h5_message_channel.js
└── PrivacyInfo.xcprivacy
```

Without that bundle, the web container loads but cannot inject the JavaScript bridge that lets the H5 page call native APIs such as `decode`. A page that cannot call `decode` cannot create the entry-code order.

**Checks and fix**

- In Xcode: target -> Build Phases -> Copy Bundle Resources must contain `IAPMinContainer.bundle`.
- Verify the built app, not just the project:

```bash
ls "ios/.build/Build/Products/Debug-iphonesimulator/GoldPayDemo.app/IAPMinContainer.bundle"
```

- The app should contain `h5_bridge.js` inside that bundle.
- If the bundle is present but stale, clean the build folder and rebuild.
- Do not add the whole `IAPMinContainer.framework` to Embed Frameworks; it is static. Copy only its bundle.

**Cause and effect**

No bundle -> no JS bridge -> H5 page cannot call `decode` -> no backend order -> blank/stuck amount page. This is a packaging problem, not a signing or client-ID problem.

---

### C04. Missing frameworks, `-ObjC`, or static link errors

**Expected / documented; not reproduced after the project was configured.**

**Looks like**

- Link error such as `Undefined symbols for architecture arm64: "_OBJC_CLASS_$_MPPAlipayPlusClient"`.
- Or a successful link followed by `-[MPPAlipayPlusClient launch:completionHandler:]: unrecognized selector sent to instance`.
- The app may launch and show a blank screen if the container framework is missing at runtime.
- `Undefined symbol: ___llvm_profile_runtime` on some Swift builds.

**Root cause**

The SDK is distributed as static XCFrameworks and exposes `launch`/`handleAction` through Objective-C categories. Categories live in object files that the linker can discard unless `-ObjC` is set. The MPM category is in `MPPAlipayPlusClientMPM`, so linking only `MPPAlipayPlusClient` is not enough. The UI container and logger are separate frameworks.

Required pieces in this demo:

- `MPPAlipayPlusClient.xcframework`
- `MPPAlipayPlusClientMPM.xcframework`
- `IAPMinContainer.xcframework`
- `IAPTinyLogger.xcframework`
- `IAPMinContainer.bundle` (resource)
- `-ObjC` in Other Linker Flags

`-fprofile-instr-generate` is only needed if the linker reports `___llvm_profile_runtime`.

**Checks**

```bash
nm -u "ios/.build/Build/Products/Debug-iphonesimulator/GoldPayDemo.app/GoldPayDemo.debug.dylib" | grep MPP
nm "ios/.build/Build/Products/Debug-iphonesimulator/GoldPayDemo.app/GoldPayDemo.debug.dylib" | grep -E "launch|handleAction" | head
```

Static frameworks should be linked, not embedded. Embedding them can produce duplicate code/resources and App Store validation problems. Keep the bundle in Copy Bundle Resources.

**Cause and effect**

Link failure -> cannot build. Category stripped -> SDK methods disappear at runtime, and `launch`/`handleAction` may crash or no-op. Missing MPM framework -> `launch` category unavailable. Missing resources -> see C03.

---

### C05. Wrong `launch` parameters: empty URL, bad `acDecodeConfig`

**Encoding behavior verified in this demo; malformed config is expected to break the page.**

**Looks like**

- `launch()` returns an error immediately (`empty redirect URL` in this facade), or
- the container opens but the page shows a parameter error/blank area, or
- the amount page appears but the subsequent decode flow has the wrong context.

**Root cause**

`MPPLaunchParams.acDecodeConfig` is an `NSString`, not a dictionary. The backend's `process-qr` response contains `acDecodeConfig` as a JSON object (`Map<String,Object>`). Passing `String(describing: dictionary)` produces a Swift/ObjC description, not JSON, and the SDK cannot parse it. Passing `nil` for an entry-code launch can also remove context the page needs.

**Checks and fix**

- `url` must be non-empty, complete, and produced by a real `OPEN_URL` result.
- Re-serialize the backend object to compact JSON before assigning it:

```swift
let data = try JSONEncoder().encode(acDecodeConfig)
params.acDecodeConfig = String(data: data, encoding: .utf8)
```

- In this demo, `PaymentResponse.acDecodeConfigJSON` does that and `AlipayPlusSDK.launch` passes the resulting string.
- Log the string's first/last characters and validate it with `JSONSerialization`; do not log a whole user-agent or token if it contains personal data.
- Keep `userAgent` exactly as returned by the backend. It is part of the page's environment.
- Set `title` for supportability, but do not use it to make payment decisions.

**Cause and effect**

Bad/empty URL -> no page or immediate completion error. Bad JSON in `acDecodeConfig` -> H5 parameter error, blank section, or decode flow missing context. The iOS layer looks healthy because the container did open.

---

### C06. Container does not present: rootVC, threading, or an open scanner sheet

**Design choice verified in this demo; failure mode is expected.**

**Looks like**

- Nothing happens after tapping scan.
- Logs contain a presentation warning such as "whose view is not in the window hierarchy".
- The page flashes and disappears.
- On a later attempt it works, which makes it look random.

**Root cause**

`MPPConfiguration.rootVC` is `weak`. If it is set to a controller that is deallocated, or to a controller that is not the topmost presented controller, the SDK cannot present. Presenting while the scanner sheet is still on screen is a common race. Configuration is also read from the main thread.

In this app, `process(code:)` runs only from `ScannerView`'s `onDismiss`, and `AlipayPlusSDK.launch` refreshes `rootVC` to the topmost controller immediately before presenting. The configuration is set at app startup; `rootVC` is refreshed per handoff.

**Checks**

- Call `launch()`/`handleAction()` on the main thread.
- Resolve the topmost presented view controller just before the call, not once at app launch.
- Do not launch while the camera/scanner sheet is still dismissing.
- Check that the app has an active foreground `UIWindowScene`.
- If using SwiftUI, a `UIViewControllerRepresentable` host or the key window's root controller is safer than a controller owned by a temporary view.

**Cause and effect**

Weak/stale rootVC -> no presenter -> no error page and no container, often with only a console warning. Fixing the controller/threading makes the same SDK call work.

---

### C07. Closing the SDK is reported as `USER_CANCEL`

**Verified and fixed in this demo's test.**

**Looks like**

- The page opened correctly, the user tapped the SDK's close/Stop button, and the app then showed "The Alipay+ page could not be opened".
- The completion error string is similar to `USER_CANCEL: user closed h5`.
- Users may retry and create a duplicate attempt.

**Root cause**

`MPPLaunchResult` is an empty marker class; the SDK reports a normal user close as an `NSError`. `MPPErrorUserCancel` exists in `MPPConstant.h`. Treating every non-nil error as a failure misclassifies a normal cancellation. In our first XCUITest, the close action was missed by a coordinate tap and then the completion was not observed; after targeting the SDK's `Stop` button, the completion arrived as `USER_CANCEL`. The app now classifies it as `.cancelled`.

**Checks and fix**

- Compare the error code with `MPPErrorUserCancel` when available; otherwise treat an error whose description contains `USER_CANCEL` as a close.
- On cancel: close/refresh the local UI, refresh payment status, do not show a failure retry sheet.
- On a real error: keep the retry/fallback path.
- Do not treat a missing completion as success. If the container closes but no completion arrives, investigate the SDK delegate/configuration rather than guessing.

**Cause and effect**

Misclassifying cancel -> false alarm, retry, possible duplicate payment. Classifying it as neutral avoids support tickets that say "the app says payment failed even though I just closed the page".

---

### C08. Entry-code `decode` implementation

**Implemented in the app (2026-10-20); end-to-end verification still blocked by C14.**

**Looks like (before implementation)**

- The amount page opens after `launch()`.
- The user enters an amount, but no backend order is created, no confirmation page appears, or the page closes without a payment.
- The console shows a `[GoldPaySDK] decode placeholder invoked` message.

**Root cause (before implementation)**

`AlipayPlusMPMService.decode` currently returns an empty `MPPDecodeServiceResult` with no backend call:

```swift
// ios/GoldPayDemo/Networking/AlipayPlusSDK.swift
NSLog("[GoldPaySDK] decode placeholder invoked with code %@ ...", params.codeValue)
payCompletionHandler(MPPDecodeServiceResult(), nil)
```

That is a placeholder for the URL smoke test. It is **not** a working entry-code decoder. The production flow must call the GoldPay backend with `params.codeValue`, use the returned order/action, and complete the callback only at the right point.

**Implemented shape (as of 2026-10-20)**

`DecodePaymentFlow` (same file) now does exactly the sequence below and is wired from
`AlipayPlusMPMService.decode` on the main actor:

```swift
// 1. Send codeValue to the backend, never to Alipay+ directly.
let draft = try await api.processQR(codeValue: params.codeValue,
                                    customerId: session.customerId)

// 2. HANDLE_BY_SDK → fill sdkActionPayload and complete immediately.
if draft.status == "HANDLE_BY_SDK" {
    let result = MPPDecodeServiceResult()
    result.sdkActionPayload = draft.sdkActionPayload ?? ""
    finish(result, nil)          // exactly-once guarded
    return
}

// 3. Otherwise present the GoldPay cashier (PaymentConfirmationView) over the
//    SDK amount page and complete the callback only after scanQRPayment:
//      success  → finish(MPPDecodeServiceResult(), nil)
//      cancel   → finish(nil, NSError(domain: MPPErrorDomain, code: MPPErrorUserCancel, ...))
```

The completion is guarded so `payCompletionHandler` fires exactly once. `DashboardView`
suppresses its generic "Alipay+ flow finished" alert when
`DecodePaymentFlow.didHandlePaymentInDecode` is set, because the cashier already showed
the real result.

**Checks**

- Ensure `mpmService` is set; otherwise `decode` is never reachable.
- Ensure the IAP bundle is present; otherwise the H5 side cannot call `decode`.
- Log `params.codeValue` and the backend response status/action type (redact sensitive values).
- Do not call `payCompletionHandler` twice.
- Do not direct the iOS app to call OpenSea `userInitiatedPay`; that would expose server credentials and duplicate backend logic.

**Cause and effect**

Empty decode result -> SDK has no order/action -> amount page stalls or closes without a payment. A real backend call is required for the entry-code flow to exist.

---

### C09. Success callback and closing the amount page

**Documented behavior; `.onSuccess()` is not a public iOS 1.11.0 method.**

**Looks like**

- The app finished its own confirmation, but the Alipay+ amount page stays on screen.
- Or the page closes before `scanQRPayment`/backend confirmation, and the user is unsure if payment succeeded.
- The user retries and a second order/payment is created.

**Root cause and mapping**

The Android docs describe `callback.onSuccess(result)` and `callback.onFailure(code, message)`. The iOS equivalent uses the decode block:

```objc
- (void)decode:(MPPDecodeServiceParams *)params
    payCompletionHandler:(void (^)(MPPDecodeServiceResult *result, NSError *error))handler;
```

- Success: `payCompletionHandler(result, nil)` (or a new `MPPDecodeServiceResult` for the cashier path).
- Failure: `payCompletionHandler(nil, error)`.
- For `HANDLE_BY_SDK`, the result must contain `sdkActionPayload`.

If your wrapper exposes `.onSuccess()`, call it from this success path. The public 1.11.0 iOS headers do not declare an `.onSuccess()` method on `MPPAlipayPlusClient`; it is likely your cross-platform wrapper's name. Do not call or dismiss the SDK's view controller based on an assumed method name.

**Checks**

- Call success only after the backend confirms the payment (or after the SDK action payload is correctly returned).
- For a visual close after a payment result, use the decode success path and respect the SDK's own presentation lifecycle.
- Do not call the launch/handleAction completion yourself; the SDK invokes it.
- Confirm the call once per decode invocation.

**Cause and effect**

Never calling success -> page remains open. Calling early -> page closes while payment is pending/failed. Both produce "payment state mismatch" reports even though signing and networking were fine.

---

### C10. `getAuthCode` / CN QR authorization code

**Status: implemented** in this demo (backend 2026-10-27, iOS 2026-10-28).

| Piece | Location |
| --- | --- |
| Auth-code issuance | `POST /api/authCode` -> `28177813…`, 32 chars, 5 min TTL, one-time use (`AuthCodeController`, `AuthCodeService`) |
| Token exchange | `POST /aps/api/v1/authorizations/applyToken`, grants `AUTHORIZATION_CODE` / `REFRESH_TOKEN` (`ApplyTokenController`) |
| SDK callback | `AuthCodeProvider` (`ios/GoldPayDemo/Networking/AuthCodeProvider.swift`), assigned to `MPPAlipayPlusClient.shared().commonOAuthService` in `AlipayPlusSDK.configure()` |
| Session wiring | `DashboardView.onAppear` sets `AuthCodeProvider.shared.session`, so the callback can call the backend |

**Flow**

1. The payer scans a CN code; the app calls `process-qr` and, for `OPEN_URL`, `launch()`.
2. The Alipay+ page asks the container for an auth code; the SDK calls `commonOAuthService.getAuthCode`.
3. `AuthCodeProvider` posts the SDK's `authClientId`/`scopes` plus the logged-in `customerId` to `/api/authCode`.
4. The provider returns `MPPCommonOAuthServiceResult` with `authCode` and `authSuccessScopes`; failures use `MPPErrorDomain`/`MPPErrorSystemError`.
5. Alipay+ server calls `applyToken`, receives access/refresh tokens and `customerId`, then opens the amount-input page.
6. Confirming the amount runs the normal `decode` path (backend `userInitiatedPay`, wallet cashier, notify).

**What can and cannot be tested locally**

The client half is testable: the SDK calls `getAuthCode`, the app logs it, `/api/authCode` answers, and the web portal's **CN QR auth** page shows the issued code and masked token pairs. Alipay+ cannot reach an unhosted `localhost`, so the server-to-server `applyToken` step must be simulated with the portal or `curl` until the backend is hosted and registered.

**Do not** return a hard-coded auth code to make the page continue. A fake code fails `applyToken` and surfaces as a misleading payment error. Secrets stay on the backend; the app only holds the public client ID.

**"`PARAM_ILLEGAL: commonOAuthService is illegal`" (errorCode 1001)**

This is not a backend or CN-region error: the SDK never reached `AuthCodeProvider`.

`-[MPPAlipayPlusClient setCommonOAuthService:]` is a runtime gate. It checks `respondsToSelector:@selector(getAuthCode:completionHandler:)` on the object and stores **nil** when the check fails; `MPPMpmGetAuthCodeAction` then aborts with 1001 before calling the wallet. Two ways to hit it:

1. **The running app build predates the assignment.** This bit the demo on 2026-10-28: the installed Simulator app was from 2026-10-26 (before `client.commonOAuthService = AuthCodeProvider.shared` existed), while the source already contained it. The SDK log showed `mpp_mpm_h5jsapi_start → mpp_common_getauthcode_start → mpp_common_getauthcode_end errorCode=1001` and the app log had **no** `getAuthCode requested by SDK` line. Reinstalling the freshly built app fixed it. Always check the installed bundle date (`xcrun simctl get_app_container booted com.goldpay.demo app`, then `ls -l …/GoldPayDemo.debug.dylib`) before chasing the Swift declaration.
2. The provider really does not expose the selector (for example, a protocol method implemented in a category that `-ObjC` stripped, or a non-`NSObject` type).

**How to tell them apart**

`AlipayPlusSDK.configure()` now logs the gate result on every launch:

```
configure: mpmService + commonOAuthService installed;
providerResponds=true stored=true provider=AuthCodeProvider …
```

`stored=false` (or an accompanying ERROR line) means the SDK rejected the object. When the assignment is missing entirely, the line is absent — which is exactly what a stale build looks like.

**Verified end-to-end (2026-10-28, Simulator + live sandbox)**

```
[SDK] mpp_mpm_h5jsapi_start ... name=getAuthCode, scopes=(BASE_USER_INFO)
[FLOW] getAuthCode requested by SDK: authClientId=1022088000000000001_85260020 scopes=BASE_USER_INFO
[NET]  → POST http://127.0.0.1:8080/api/authCode
[NET]  ← 200 POST /api/authCode in 50ms (274 bytes)
[FLOW] getAuthCode → 28177813118879340109654619879259 (32 chars, expiresIn=300s) returned to SDK
[SDK] mpp_common_getauthcode_end params={authCode=28177813118879340109654619879259}
```

The page then calls `imgs-sea.alipay.com/mgw.htm`, which answers
`resultCode=UNKNOWN_EXCEPTION` because Alipay+ cannot reach this laptop to run
`applyToken`; that is C10's known local limit, not a client failure.

**Replaying without a camera**

```
xcrun simctl terminate booted com.goldpay.demo
xcrun simctl launch booted com.goldpay.demo \
  -openCode 'https://cdn.marmot-cloud.com/page/mobile-integration/CNentry_AliAuthcode.html?…'
```

`-openCode` is a DEBUG-only launch argument handled by `DashboardView`; add
`-demoLogin` for a fresh install (no Keychain session yet). See the iOS README.

---

### C11. Configuration values: client ID, environment, site name, network

**Documented, plus local network behavior verified.**

**Looks like**

- The container opens but the page reports an invalid merchant/client, or
- `launch`/`handleAction` fails with an SDK/network error, or
- login/process-qr fails before the SDK is reached ("Could not connect to the server").

**Root cause**

Sandbox credentials still use `envType = "PROD"` according to the quick start. The app must use the public sandbox client ID, the correct site name, and an environment that matches the merchant's onboarding data. The SDK also needs internet access for its H5 pages; a simulator using a local backend still needs external connectivity for Alipay+.

**Checks**

- Compare iOS `clientId`, `siteName`, and environment with the backend's sandbox merchant configuration.
- Do not set `envType = "SANDBOX"` unless the SDK version explicitly supports it; 1.11.0 uses `kMPPEnvPROD` for sandbox testing.
- Confirm `rootVC` and `preferToPresent` as described in C06.
- For the app's own backend calls, use `http://127.0.0.1:8080` in the Simulator or the Mac's LAN IP on a device. ATS allows local HTTP only for development.
- Check the Mac can reach `open-sea-global.alipayplus.com` and `open-sea.alipayplus.com` (see S03).
- If the login screen's connection test fails, fix that first; it is not a client-SDK issue.

**Cause and effect**

Wrong client/config -> SDK may open but the H5 page cannot authenticate; wrong backend URL -> no order ever reaches the SDK; no internet -> blank/invalid H5 page. These look similar to clients but have different logs and fixes.

---

### C12. Swift link-time profile runtime error

**Documented.**

**Looks like**

```text
Undefined symbols for architecture arm64:
  "___llvm_profile_runtime", referenced from ...
```

**Root cause**

Some SDK builds contain profile instrumentation while the host target does not link the profiling runtime.

**Fix**

Add `-fprofile-instr-generate` to Other Linker Flags in addition to `-ObjC`, rebuild, then remove it only if the SDK vendor supplies an uninstrumented build.

**Cause and effect**

Link failure -> no app build. This is not a runtime payment bug.

---

### C13. `NSLog` variadic format is unavailable in the current Swift toolchain

**Verified in this repository.**

**Looks like**

```text
error: 'NSLog' is unavailable: Variadic function is unavailable
```

at every `NSLog("format %@", arg)` call site (for example the decode entry log in
`AlipayPlusSDK.swift`). A warning also appears for `params.passThroughInfo ?? "<nil>"`
because `MPPDecodeServiceParams.passThroughInfo` imports as a **non-optional** `String`.

**Root cause**

The Swift compiler in the current Xcode toolchain marks variadic `NSLog` as unavailable
(the C variadic function is unsafe). Two-argument `NSLog` calls that older toolchains
accepted now fail to build. Passing user data as the format string itself is also unsafe:
QR code values contain `%` sequences that `NSLog` would interpret as format specifiers.

**Fix**

Never log user data through a format string. Either

```swift
NSLog("[GoldPay] message \(value)")        // single interpolated argument
```

or, preferably, the app's `AppLog` helper (`ios/GoldPayDemo/Support/AppLog.swift`), which
uses `os.Logger` (not format-string based) and mirrors to stdout:

```swift
AppLog.flow("decode invoked: codeValue=\(params.codeValue.clippedToLog())")
```

Note that `passThroughInfo` is non-optional in Swift, so no `?? "fallback"` is needed.

**Cause and effect**

Build failure only. No runtime behavior change.

---

### C14. Entry-code amount page: confirm does nothing and `decode` is never called

**Solved — root cause verified against the live sandbox and reproduced with `curl` (2026-10-22).**

**Looks like**

1. The wallet scans/pastes an entry code; `process-qr` returns `REDIRECT` (expected).
2. `launch()` opens the Alipay+ amount-input page (`cdn.marmot-cloud.com/...entry.html`) inside the app.
3. The payer enters an amount and taps **Confirm**. **Nothing happens at all**: no `decode`
   callback, no navigation, no toast, no error, no backend request. The page just sits there.
4. SDK internal logs show `mpp_mpm_launch_start` → `mpp_mpm_launch_new_url` →
   `mpp_mpm_launch_end (USER_CANCEL, errorCode 1004)` when the payer gives up and closes —
   but **zero** `mpp_mpm_h5jsapi_start`, **zero** `mpp_mpm_launch_hook_url`, **zero**
   `mpp_mpm_decode_service_start`.

**The key realization: this is not a client-SDK bug**

The page that opens is **not** a wallet cashier. `entry.html` is Alipay+'s *Simulation
Acquirer* acceptance-test page (`AppId: SIMULATION_ACQUIRER_AC`,
`Operation-type: ac.simulation.wallet.post`). Its Confirm handler
(`entry.<hash>.js`, function `y`) does this:

```js
// 1. validate the amount, then call the simulation acquirer
d.run([{ operationType: "ac.testacquirer.biz.prepare", pspId: "xxx",
         requestData: { terminalType:"WAP", osType:g.osType, method:"payments/pay",
                        product:"COLLECTION_CODE_PAYMENT", inStorePaymentScenario:"EntryCode",
                        userAgent: e,                       // ← navigator.userAgent
                        amount: String(Number(n).toFixed(2)),
                        currency: g.currency,               // ← ?paymentCurrency=
                        settlementCurrency: g.settlementCurrency,
                        paymentMethodType:"CONNECT_WALLET",
                        acqId:g.acquirerId, email:g.email, envId:g.envId },
         envInfo:{extendInfo:{instanceId:"xxx"}} }])
// onSuccess -> _.run([... "ac.testacquirer.biz.invoke" ...])
// onSuccess -> if (e.success) { var n = e.response.paymentUrl; n && (window.location.href = n) }
```

`g` is read straight out of the page URL:
`g = {currency: x.paymentCurrency, amount: x.amount||"", acquirerId, settlementCurrency, envId, envType, email, acquirerName, osType: x.osType}`.

So the intended chain is:

```text
Confirm → prepare → invoke → window.location.href = paymentUrl
                                     │
                                     └─ https://render.alipay.com/p/w/ac-fe-adaptor/?ACCodeValue=…
                                             └─ SDK DECODE_URL hook matches → decode(codeValue)
```

**Both `onSuccess` handlers only test `if (response.success)` and have no `else` and no
`onError`.** Any rejection is therefore completely invisible — which is exactly why the
button looks dead rather than broken.

**Root cause — two independent blockers, either one alone is fatal**

*Blocker 1 — `navigator.userAgent` carries no OS token, so `env.osType` is null.*

`MPPAlipayPlusClientMPM` composes the container agent from this format string (extracted
from the binary):

```text
%@ AlipayConnect  iapconnectsdk/%@ MPPAlipayPlusClient MPPContainer
```

and `IAPMinContainer` assigns the result with `setCustomUserAgent:`. So
`MPPLaunchParams.userAgent` is a **prefix**, not the whole agent — it must already be a
real device UA. The backend's code-identification result returns only the bare marker
`AlipayConnect`, and passing it through verbatim produced:

```text
navigator.userAgent = "AlipayConnect AlipayConnect  iapconnectsdk/1.10.2 MPPAlipayPlusClient MPPContainer"
```

No `iPhone`/`Android`/`CPU … OS` token anywhere. The simulation acquirer derives
`env.osType` from that string, cannot, and the follow-up `payments/pay` fails.

*Blocker 2 — the entry code has no `paymentCurrency`.*

The code used for testing was:

```text
https://cdn.marmot-cloud.com/page/mobile-integration/entry.html?acquirerId=A88TESTB15666666
  &email=…&envId=20008&envType=PROD&settlementCurrency=SGD&acquirerName=A+TestAcquirer
```

There is no `paymentCurrency`, so `g.currency` is `undefined`, `JSON.stringify` drops the
key entirely, and `prepare` rejects. (Visible tell: the currency label next to the Amount
field renders empty.)

**Reproduced with `curl` — same code value, same gateway**

`POST https://imgs-sea.alipay.com/mgw.htm` with the headers above:

| Request | `prepare` | `invoke` | `paymentUrl` |
| --- | --- | --- | --- |
| no `currency`, UA `AlipayConnect` | `success:false / UNKNOWN_EXCEPTION` | not reached | none |
| `currency:""`, UA `AlipayConnect` | `success:false / UNKNOWN_EXCEPTION` | not reached | none |
| `currency:"SGD"`, UA `AlipayConnect` | `success:true` | `F / PARAM_ILLEGAL / **osType is null**` | none |
| `currency:"SGD"`, UA = full device UA | `success:true` | `U / PAYMENT_IN_PROCESS` | `https://render.alipay.com/p/w/ac-fe-adaptor/?ACCodeValue=281666045091…&loadingUrl=…` |

The last row is the fix, and its `paymentUrl` is exactly the `ac-fe-adaptor` +
`ACCodeValue` shape the SDK's embedded `DECODE_URL` hook intercepts. Note that `osType`
inside `requestData` is **irrelevant** — only the UA string matters; the prepared `body`
came back with `"env":{"userAgent":"…"}` and no `osType` in every case.

Also worth knowing: the page caps the amount at **10** unless the UA contains
`jp.pay2.app` (`Number(n) > 10 && !ua.includes("jp.pay2.app")` → toast
"Can not exceed 10."), and for non-`PRE`/`PROD` `envType` it substitutes its own
fabricated Android wallet UA ending in `AlipayConnect AlipayConnect` — the same
composition the SDK produces, which corroborates the intended contract.

**Fix applied**

`ios/GoldPayDemo/Networking/AlipayPlusSDK.swift`:

- `walletUserAgent(_:)` — builds `Mozilla/5.0 (iPhone; CPU iPhone OS <ver> like Mac OS X)
  AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148` (iPad variant handled) and
  appends the backend's marker. If the backend ever sends a full agent
  (`hasPrefix("mozilla/")`) it is used as-is; the marker is never duplicated and never
  allowed to stand alone.
- ~~`ensurePaymentCurrency(_:)`~~ — **removed 2026-10-28.** The app used to append
  `paymentCurrency` from `settlementCurrency` when the redirect URL lacked it. A complete
  merchant code already carries `paymentCurrency`, so the launch URL is now passed through
  untouched (the only transformation left is the `userAgent` prefix above). If a code
  genuinely has no `paymentCurrency`, fix the code at its source — do not patch it in the
  wallet. Evidence that the patch was unnecessary: the entry code used on 2026-10-28 was
  captured in full (245 chars, including `paymentCurrency=SGD`) and the patch never ran for
  it; it only ran for `CNentry_AliAuthcode.html`, which really has no `paymentCurrency`
  because that page does not take one.

**Diagnostics that made this findable**

- `AlipayPlusSDKLogs.enable()` (`Support/SDKLogObserver.swift`) forwards `IAPTinyLogger`
  event/exception/diagnose logs into `AppLog` with an `[SDK]` prefix. The *absence* of
  `mpp_mpm_h5jsapi_start` / `launch_hook_url` / `decode_service_start` was what proved the
  page never reached the native bridge, redirecting the investigation from the SDK to the
  page.
- `SDKContainerDiagnostics.startPageProbe()` injects a JS probe into the container
  WKWebView every 2 s: it reports `navigator.userAgent`, bridge presence,
  `PSDBRIDGEMESSAGEHANDLER`, `startupParams` keys, wrapped `AlipayJSBridge` calls, window
  errors, and — added with this fix — **the request and response bodies of every
  `mgw.htm` call**. That turns the acquirer's silent rejection into a visible log line.
- `SDKContainerDiagnostics.dumpInjectedScripts(tag:)` writes each injected user script to
  the app's Documents directory for diffing against the bundle copy.
- Dashboard → **Logs** → *App & SDK* tab keeps the last 400 entries in-app; see
  Appendix B2 for `log stream` / Console.app.

**Misleading leads — already ruled out, do not re-investigate**

- **Not** a missing `IAPMinContainer.bundle`: it is packaged, resolved
  (`CFBundle lookup Result: file:///…GoldPayDemo.app/IAPMinContainer.bundle/`), and its
  `h5_bridge.js` / `h5_message_channel.js` are **byte-identical (md5)** to the ones in the
  RN reference app.
- **Not** missing bridge user scripts: container diagnostics show `userScripts=2` at
  +1.5 s and +6 s. The earlier "injected script is 530 chars shorter than the bundle copy"
  observation was a **bytes-vs-characters artifact** — `h5_bridge.js` contains Chinese
  comments (13413 bytes = 12891 chars); the real deltas are −8 and +18 chars, i.e. the
  bundle files essentially verbatim.
- **Not** `MPPConfiguration`: removing clientId/envType/siteName/preferToPresent/rootVC/
  createCustomizedLeftItemBlock entirely (A/B, 2026-10-22) changed nothing.
- **Not** an SDK version difference: all four frameworks
  (`MPPAlipayPlusClient`, `MPPAlipayPlusClientMPM`, `IAPMinContainer`, `IAPTinyLogger`)
  have **identical md5** to the copies the RN app resolves from its local `Frameworks`
  directory, despite the differing podspec/version strings.
- **Not** "`AlipayJSBridgeReady` never fires": `h5_bridge.js` fires it JS-side from
  `onDOMReady(JSAPI.init)`; it does not depend on a native `PSDBRIDGEDOMREADY` handler
  (that string does not exist in `IAPMinContainer`).
- **Not** the RN reference app: `WalletApp/ios/WalletApp/SDKBridgeModule.swift` is a stub
  (`"SDK not integrated yet, using placeholder"`); the real implementation is
  `WalletApp/ios/SDKBridgeModule.swift`, and it passes the backend's `userAgent` through
  verbatim — i.e. **it has the same latent bug**, it just never got far enough to show it.

**Known diagnostic pitfall**

`log stream --predicate 'processImagePath CONTAINS "<app>"'` hides everything the
WebKit **WebContent process** does (the H5 page's own network calls and JS errors).
Include it when watching the amount page:

```sh
xcrun simctl spawn <udid> log stream --level debug --predicate \
  'process == "GoldPayDemo" OR processImagePath CONTAINS "WebContent"'
```

**Fast triage for "amount page Confirm does nothing"**

1. Confirm the page is the simulation acquirer (`SIMULATION_ACQUIRER_AC` in its requests).
2. Check the amount is ≤ 10 (or the UA contains `jp.pay2.app`).
3. Check the launch URL has `paymentCurrency`. It comes from the merchant code; since
   2026-10-28 the app no longer injects one, so a missing value means the code itself is
   incomplete.
4. Check `navigator.userAgent` contains a device/OS token — if it is just
   `AlipayConnect AlipayConnect iapconnectsdk/… MPPAlipayPlusClient MPPContainer`, that is
   this bug.
5. Replay `prepare` + `invoke` with `curl` (headers and body shape above) to see the real
   `resultCode` instead of the page's silence.

---

### C15. Swift renames `IAPTinyLogger` Objective-C methods

**Verified in this repository (2026-10-22).**

**Looks like**

```text
error: 'setLogEnabled(_:forType:)' has been renamed to 'setLogEnabled(_:for:)'
error: 'logger(_:didCollectLog:)' has been renamed to 'logger(_:didCollect:)'
```

when calling the SDK logging APIs from Swift, even though the ObjC headers declare
`setLogEnabled:forType:` and `logger:didCollectLog:`.

**Root cause**

The Swift importer applies its ObjC-API translation rules to the `IAPTinyLogger`
framework: a trailing `Type` in a selector label is dropped, and `didCollectLog:` is
shortened because the argument type already names it. The docs' Objective-C snippets
therefore do not compile verbatim in Swift.

**Fix**

```swift
IAPTinyLogger.setLogEnabled(true, for: .event)      // .event / .exception / .diagnose
IAPTinyLogger.addObserver(observer)

// observer conformance:
func logger(_ logger: IAPTinyLogger, didCollect log: IAPTinyLog) { ... }
```

If a compiler diagnostic offers a rename ("has been renamed to"), take the suggested
Swift spelling rather than fighting the importer.

**Cause and effect**

Build failure only. Once fixed, the observer receives every internal SDK log — this is
the mechanism used to expose the Alipay+ SDK's own logs in GoldPay (see C14).

---

### C16. CN entry page (`CNentry.html`): Confirm does nothing, SDK log stops after OAuth reload

**Diagnosed from an acquirer's SDK log (2026-11-30). The SDK is idle, not stuck: the H5 page never calls `tradePay`.**

**Looks like**

1. CN entry code; `launch()` opens `cdn.marmot-cloud.com/page/mobile-integration/CNentry.html?…&envType=PROD_SANDBOX&osType=IOS`.
2. The page redirects to `openauth.alipay.com/oauth2/publicAppAuthorize.htm`; the SDK's `AUTH_URL` hook performs native `getAuthCode`; the page reloads with `?auth_code=…`.
3. The amount page renders, but tapping **支付** does nothing: no close, no `decode`, no `launch` completion.
4. The complete SDK log is 9 events and ends at the reload:

```text
mpp_mpm_h5jsapi_setup
mpp_mpm_launch_start        UA contains AlipayClient → UA gate passes
mpp_mpm_launch_new_url      CNentry.html
mpp_mpm_launch_new_url      openauth.alipay.com/oauth2/publicAppAuthorize.htm?…
mpp_mpm_launch_hook_url     hookType=AUTH_URL, matchType=CONTAIN
mpp_common_getauthcode_start  authClientId=2016122004451491, scopes=BASE_USER_INFO
mpp_common_getauthcode_end    authCode=28164113…
mpp_mpm_reloadUrl           CNentry.html?auth_code=…
mpp_mpm_launch_new_url      CNentry.html?auth_code=…
```

No `mpp_mpm_h5jsapi_start`, no `mpp_mpm_decode_service_start`, no `mpp_mpm_launch_end`.

**How to read it**

Every H5 JSAPI call — including `tradePay` — logs `mpp_mpm_h5jsapi_start name=<api>` from `MPPJSAPIBaseHandler`; a param failure logs `mpp_mpm_h5jsapi_call_error` / `Param invalid.`; executing the decode logs `mpp_mpm_decode_service_start`. All three are absent, so the page never called `AlipayJSBridge.call("tradePay")`. Nothing arrived at the SDK, so there is nothing to fix on the client side.

`CNentry.<hash>.js` calls tradePay from exactly one branch:

```js
"PAYMENT_IN_PROCESS" === e.response.resultInfo.resultCode && Q(e.response.tradeNo)
// Q → AlipayJSBridge.call("tradePay", { tradeNO })
```

There is no `else`, no error toast, and no `onError`: any other `payments/pay` response leaves the button dead silently.

**Why passing getAuthCode/applyToken proves nothing**

`applyToken` only gates the amount-page render (`resultStatus === "S"`). `payments/pay` sends fields `applyToken` never sends: `userAgent`, `currency:"CNY"` (hardcoded), `settlementCurrency` (from the page URL), `customerId`, `pspId` (read from the **top level** of the applyToken response), `isMainland:"true"`. With `envType=PROD_SANDBOX` (not `PRE`/`PROD`) the page also replaces the real UA with a hardcoded `Android 9; MI 9 SE` UA while `osType` stays `IOS`.

A real acquirer `applyToken` response was checked and is fine for the page:

```json
{ "result": { "resultCode": "SUCCESS", "resultStatus": "S" },
  "accessToken": "…", "refreshToken": "…",
  "customerId": "click_2459517", "userLoginId": "2459517" }
```

No `pspId` there — that is normal, GoldPay's own `ApplyTokenResponse` has no `pspId` either; the page simply drops an `undefined` field. So `customerId` is the only field that matters, and it is present.

After Confirm the page runs **three** steps, each of which fails silently:

1. `ac.testacquirer.biz.prepare` (`method:"payments/pay"`) — only if `success`.
2. `ac.testacquirer.biz.invoke` — only if `success`.
3. Only if `response.resultInfo.resultCode === "PAYMENT_IN_PROCESS"` **and** `response.tradeNo` is set → `tradePay`.

Suspects, in order:

1. Step 3's `resultInfo.resultCode` is not exactly `PAYMENT_IN_PROCESS`, or `tradeNo` is missing / at the wrong path.
2. Step 1 or 2 returned `success:false` (a rejected `payments/pay`), which is silent.
3. The receiver validates UA against `osType` and/or the `CNY` vs `SGD` pair — the substituted Android UA with `osType=IOS` fails only on pay, never on applyToken.

**Where to look** — these calls are page XHR to `imgs-sea.alipay.com/mgw.htm` (`AppId: SIMULATION_ACQUIRER_AC`, the Alipay-side simulation acquirer), invisible to `IAPTinyLogger`. They never appear in the SDK log, working or broken, so their absence from it is not evidence:

- Safari → Develop → the device → the WKWebView → Network/Console; open the `ac.testacquirer.biz.prepare` and `ac.testacquirer.biz.invoke` requests whose `requestData.method === "payments/pay"` and read their responses.
- Or read the request log of whatever ultimately receives that `payments/pay` (the simulation acquirer or the registered AC).

**Who calls `payments/pay`, and where it goes**

The caller is the page's own JS inside the wallet's WKWebView: a `fetch` POST to
`https://imgs-sea.alipay.com/mgw.htm` with `AppId: SIMULATION_ACQUIRER_AC`,
`Operation-type: ac.simulation.wallet.post`. It never touches the wallet app's native code or
the wallet backend. The gateway executes it against the acquirer registered for the `acqId` /
`envId` taken from the page URL (here `102218800000000000A_3` / `20007`). On CN there is no
`paymentUrl` redirect and no navigation — the page reads only `resultInfo.resultCode` and
`tradeNo` — so a DECODE_URL / `render.alipay.com` hook miss is impossible on this page.

**Same merchant QR ≠ same page URL**

The amount-page URL is produced per wallet by that wallet's backend (`OPEN_URL` redirect), so
two wallets scanning the same merchant code open `CNentry.html` with different
`envType` / `acqId` / `envId` / `settlementCurrency`. A working run in another wallet proves
only that *those* parameters work; compare the two page URLs, not the QR string.

**Acceptance** — after the AC response is fixed, the log must gain:

```text
mpp_mpm_h5jsapi_start       name=tradePay
mpp_mpm_decode_service_start  codeValue=CN_ORDER_<tradeNO>
mpp_mpm_launch_end
```

`MPPMpmH5JSAPIHandlerTradePay` builds `codeValue = "CN_ORDER_" + tradeNO` (string constants in the binary), so the app's `decode` must accept that prefix and route it to `process-qr`.

**Not the cause** — SDK log enabling is already correct in this log (the earlier `logEnabled(for:)` getter-instead-of-setter mistake, see C15). Also note the page variant: this log loads `CNentry.html`, whose OAuth is a page redirect handled by the SDK `AUTH_URL` hook; `CNentry_AliAuthcode.html` instead calls the `getAuthCode` **JSAPI** (appId `85260020`). That is why this log legitimately contains no `h5jsapi_start` until `tradePay`.

## 4. Server and backend issues

### S01. `.mvn/maven.config` breaks local Maven

**Verified in this repository.**

**Looks like**

```text
Unable to parse maven.config file options: Unrecognized option: --threads 2C
```

**Root cause**

`.mvn/maven.config` contains Docker-oriented options (parallel build with `2C` threads) that the local Maven/container setup does not accept. Running Maven from an ancestor directory can still pick up this `.mvn`.

**Fix**

Use the provided scripts:

```bash
./scripts/start-backend.sh
```

The script rsyncs the backend to `${GOLDPAY_BACKEND_DIR:-/tmp/goldpay-backend}` while excluding `.mvn`, then starts Maven there. For a manual run, copy the project to a scratch directory without `.mvn` and run Maven there.

**Cause and effect**

Maven fails before Spring Boot starts -> backend health is DOWN -> the iOS app cannot log in or process any QR, so clients may incorrectly blame the SDK.

---

### S02. JDK version vs Lombok

**Verified in this repository.**

**Looks like**

```text
Fatal error compiling: java.lang.NoSuchFieldError:
Class com.sun.tools.javac.code.TypeTag has no member named UNKNOWN
```

or a Lombok/annotation-processing error during build.

**Root cause**

The backend targets Java 17 and pins Lombok 1.18.30. A newer JDK (for example Homebrew JDK 25) may be selected by Maven and is incompatible with that Lombok version.

**Fix**

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
mvn spring-boot:run
```

`scripts/start-backend.sh` does this explicitly and prints the selected Java version.

**Cause and effect**

Build failure -> no backend -> the app shows connection errors; no SDK call is involved.

---

### S03. Backend cannot reach Alipay+ (code rules / userInitiatedPay)

**Success path verified; failure details are expected.**

**Looks like**

- Backend starts and health is UP, but `process-qr` returns an error or all-null data.
- Logs contain `UnknownHostException`, `Connect timed out`, `SSLHandshakeException`, `INVALID_NETWORK`, or an error from `userInitiatedPay`.
- Code-identification service initialization may fail or remain uninitialized.

**Root cause**

The backend calls different Alipay+ hosts:

- `open-sea.alipayplus.com` — code-rule/configuration traffic from the code-identification SDK (seen in debug logs).
- `open-sea-global.alipayplus.com` — `userInitiatedPay`, `notifyPayment`, and related REST calls.

A corporate proxy, firewall, VPN, DNS issue, or offline Mac can allow one host and block the other. Health at `/actuator/health` only proves the local Spring context and H2 are up; it does not prove Alipay+ connectivity.

**Checks**

```bash
curl -I https://open-sea.alipayplus.com
curl -I https://open-sea-global.alipayplus.com
```

- Check `spec`/corporate proxy settings for the JVM (`-Dhttps.proxyHost`, etc.), not only the browser.
- Confirm the sandbox environment allows this machine/IP.
- Search the backend log for the code-identification result and the `UserInitiatedPay response`.
- If the Mac has no internet, start the backend only for UI/signing tests, but expect QR identification to fail.

**Cause and effect**

No egress -> no code rules or no order -> `process-qr` fails or returns unsupported/all-null -> iOS cannot show confirmation. The client may see a generic error and report "SDK broken".

---

### S04. QR code service is not initialized

**Expected.**

**Looks like**

- HTTP 400 from `POST /api/payments/process-qr` with a message like `QR code service is not initialized`.
- Backend log shows `QR code service is not initialized` before any code analysis.

**Root cause**

The server SDK's `CodeIdentificationServiceImpl` is not available at request time: initialization failed, the bean did not load, or the request arrived before initialization completed.

**Checks**

- Look earlier in the log for SDK initialization errors, network failures, or configuration exceptions.
- Verify the `CodeIdentificationServiceImpl` bean and the `SDKConfig` credentials.
- Do not retry the QR indefinitely; fix initialization first.
- Health UP alone is not sufficient.

**Cause and effect**

No identification service -> `process-qr` 400 -> the app shows "Could not start payment". No client SDK call happens.

---

### S05. Signatures, keys, and clocks

**Code inspection; expected failure modes.**

**Looks like**

- `userInitiatedPay`/`notifyPayment` returns HTTP 4xx, or a body with a failed result status/code.
- The backend log shows `RestClientException`, `InvalidKeySpecException`, `SignatureException`, `Invalid signature`, or a network/protocol error.
- The iOS app only sees the backend's wrapper error, not the real Alipay+ message.

**Root cause**

The demo uses two configuration families:

- `sdk.api.key` / `sdk.api.secret` / `sdk.environment` for the code-identification SDK bean.
- `alipay.client.id` / `alipay.private.key` / `alipay.environment` for direct REST signing (for example `userInitiatedPay`).

They must belong to the same sandbox participant and environment. The REST signature is built from `clientId + "." + requestTime + "." + body`, so the body must be byte-for-byte the same body that is sent. Clock skew, a wrong PEM/PKCS#8 key, a wrong key version, or a mismatched client ID produces a failed signature even though the network is fine.

The code-identification SDK's internal debug traffic can show a different key version and signature placeholder (for example `keyVersion=2, signature=testing_signature`). Do not confuse that internal traffic with the REST request signature. Compare the actual `Client-Id`, `Request-Time`, and `Signature` headers on the failing REST call.

**Checks**

- Verify `alipay.client.id` matches the merchant/client in the sandbox portal.
- Verify the private key is PKCS#8, with PEM headers and line breaks normalized as expected by the signing code.
- Verify the key version configured for the REST signature (the demo uses `keyVersion=1` in `userInitiatedPay`; confirm with the portal/field docs).
- Ensure request time is current and timezone-consistent (`+08:00` in the demo); fix clock skew.
- Sign exactly the serialized body and path that are sent; do not reserialize after signing.
- **URL-encode the Base64 signature inside the `Signature` header.** Alipay+ URL-decodes the header value before verifying, so raw Base64 fails with `PARAM_ILLEGAL: OpenapiV2签名字段异常` as soon as it contains `+`, `/` or `=`. `SignatureUtils.generateSignature` does that encoding; do not swap in a plain-Base64 variant. This applies to requests sent to A+ and to the signed responses (`/api/pay`, `applyToken`, …) returned to it.
- Check both hosts and proxy settings (S03).
- Log the response result code/message, not just the HTTP status.

**Verified 2026-10-28.** Signing `POST /aps/api/v1/codes/getPaymentCode` with the same key and body was rejected with `OpenapiV2签名字段异常` when the Base64 was sent raw, and accepted (business validation `env can not be null` instead) when URL-encoded. After the fix `getPaymentCode` returns `SUCCESS` with a real sandbox code.

**Cause and effect**

Bad key/signature -> 4xx/result failure -> backend wraps it as a QR processing error -> iOS shows a generic failure. The SDK UI never opens, which looks like a client problem but is server-side signing.

**Security note**

The backend no longer logs the key, the string-to-sign or the signature (`SignatureUtils` uses DEBUG and redacts), but the source still contains a default key. Replace it outside the demo and never ship it in the iOS app.

---

### S06. `userInitiatedPay` errors and action mapping

**Code inspection; verify with real sandbox codes.**

**Looks like**

- `process-qr` returns 400/500, or HTTP 200 with `status = HANDLE_BY_SDK` / `REDIRECT`.
- Backend log has `UserInitiatedPay response: ...` or `Unexpected error processing QR code: ...`.
- iOS shows the order information, a raw SDK payload, or "did not return a paymentRequestId".

**Root cause / flow**

`processQRCode` calls `identifyCode`, then (for `DECODE`) calls `userInitiatedPay` with RSA headers. The response's `actionForm.actionType` drives the client:

- `HANDLE_BY_PSP` + `codeType = ORDER_CODE` -> return order data for the app confirmation.
- `HANDLE_BY_SDK` -> return `sdkActionPayload` with `status = HANDLE_BY_SDK`.
- `OPEN_URL` from identification -> return `REDIRECT` with URL, user agent, and `acDecodeConfig`.

If `actionForm` is missing, the result status is failed, or the body is null, there is no usable client action. The backend only handles two action combinations explicitly: `HANDLE_BY_PSP` + `ORDER_CODE` (falls through and returns the order fields) and any `HANDLE_BY_SDK`. Other combinations, and a null `actionForm`, fall through to the final `return response` with `status = SUCCESS` and whatever order fields were populated, without an explicit action type. `update` is **not** set on those paths, so no false notification is sent. This is still a code branch to verify with real entry-code/CN cases;

**Checks**

- Log and inspect `actionForm.actionType`, `codeType`, `result.resultStatus/resultCode/resultMessage`, and `sdkActionPayload`.
- Do not infer action type from `status = SUCCESS`; the demo reuses statuses. Ask the backend to return an explicit `actionType`/`codeType` if possible.
- If the payload is a JSON object, the backend serializes it to a string; the iOS app must pass that string unchanged to `handleAction`.
- Ensure a payment request exists before showing the app confirmation. The app guards on `paymentRequestId`.

**Cause and effect**

Missing/incorrect action type -> app chooses the wrong screen or nothing -> payment stalls. Ambiguous response contracts make client and server each think the other skipped the step.

---

### S07. Unsupported code returns HTTP 200 with all-null data, and a false success notification

**Verified in this repository** with a dummy code. This is a backend defect in the demo, not an SDK bug.

**Looks like**

- `POST /api/payments/process-qr` returns HTTP **200** with:

```json
{
  "status": null,
  "message": null,
  "transactionId": null,
  "merchantName": null,
  "orderAmount": null,
  "exchangeRate": null,
  "alipayDiscount": null,
  "totalToPay": null,
  "paymentRequestId": null,
  "acDecodeConfig": null,
  "redirectUrl": null,
  "userAgent": null,
  "sdkActionPayload": null
}
```

- The backend log shows `supported=false` and then still logs `Notify payment result ... "resultStatus":"S"` / "Payment processed successfully".
- The iOS app shows its own error: "The backend did not return a paymentRequestId..." because of its guard.

**Root cause**

In `PaymentService.processQRCode`, the unsupported-code branch sets `update = true`, then the later "self handle / direct success" block updates a transaction using a null `paymentRequestId`, updates zero rows, and publishes a `PaymentCompletedEvent` with a success result. No error is returned to the client. The dummy code path was observed at `src/main/java/com/wallet/goldpay/service/PaymentService.java`, around the `if (result.getSupported())` / `if (update)` blocks (roughly lines 1009-1010 and 1326-1360; line numbers move with edits).

**Fix direction**

- If `result.getSupported()` is false, return an explicit unsupported-code error (or throw `PaymentProcessingException`) *before* the update/notification block.
- Never publish a success notification when `paymentRequestId` is null or no transaction was updated.
- Return a non-2xx or a structured `status=UNSUPPORTED`; do not return HTTP 200 with all nulls.
- The iOS guard should stay as defense in depth.

**Cause and effect**

A random or unsupported QR can trigger a false success notification to Alipay+ while the app shows a null response. Support may see "payment successful" in one log and "no order" in the app. This is not `launch()` or `handleAction()`.

---

### S08. CN prefix and code-type edge cases

**Code inspection; field verification needed.**

The demo checks for a `CN_ORDER_` prefix, logs "CN_ORDER_ prefix detected and removed", but the actual removal line is commented out. The code-value sent to `userInitiatedPay` can therefore still include the prefix. That may be intentional for the sandbox, but the log is misleading and any change to stripping changes the code identity. Keep the exact code-value contract and add tests for:

- CN order code -> `HANDLE_BY_SDK` -> `handleAction()`.
- CN entry code -> `HANDLE_BY_SDK` inside `decode` -> `payCompletionHandler(result with sdkActionPayload, nil)`.
- Normal entry code -> `OPEN_URL` -> `launch()`.
- Dynamic order code -> `HANDLE_BY_PSP` -> app confirmation.

**Cause and effect**

Stripping or not stripping the prefix incorrectly -> code rules do not match -> unsupported/all-null -> the client thinks the SDK failed.

---

### S09. Local H2 storage and status polling

**Changed 2026-10-28: H2 is now file-backed.** The database used to be `jdbc:h2:mem` with `ddl-auto=create`, so every backend restart dropped the tables and reset every wallet balance. It now persists.

**Current configuration** (`src/main/resources/application.properties`)

```properties
spring.datasource.url=jdbc:h2:file:${GOLDPAY_DATA_DIR:./data}/goldpaydb;DB_CLOSE_ON_EXIT=FALSE;AUTO_SERVER=TRUE
spring.jpa.hibernate.ddl-auto=update
```

- `start-backend.sh` exports `GOLDPAY_DATA_DIR="$ROOT_DIR/data"`, an absolute path. Without it the file lands in the Maven working directory (`/tmp/.../data`), which the start script wipes on every sync.
- `ddl-auto=update` keeps existing rows. Do not switch back to `create`; that is what made balances disappear.
- `AUTO_SERVER=TRUE` lets you open the file with the H2 shell while the backend is running.

**Seed data.** `data.sql` is idempotent:

```sql
INSERT INTO USER_INFO (...) SELECT '12344321', 9999999.00, 'password', 'admin', 'Y'
WHERE NOT EXISTS (SELECT 1 FROM USER_INFO WHERE USER_ID = '12344321');
```

A plain `INSERT` would break the second start; a `MERGE` would reset a spent balance. Neither happens now.

**Files**

- `data/goldpaydb.mv.db` — the live database (plus `goldpaydb.lock.db` while the backend runs).
- `data/legacy-2025/` — the old May-2025 file, moved aside because its `USER_INFO` predates `VALID_ACCOUNT` and `ddl-auto=update` cannot add a NOT NULL column to a populated table.

**Verification (2026-10-28).** Balance was set to `4242.42` through the H2 shell, the backend was stopped and started, and `/api/wallet/balance?customerId=12344321` still returned `4242.42`. Balance was then restored to `9999999.00`.

**Still true: status polling**

- `/api/payment/status/{paymentMethodId}` is not a transaction status oracle; a generated code can remain `PENDING` after payment. Use the backend logs/transaction table for the authoritative record.
- Because data now survives restarts, a `paymentRequestId` from an earlier session remains valid, so "Transaction not found" after a restart should no longer occur unless the table was deliberately reset.

This is not an SDK issue, but it often appears as "the SDK said success but the backend says PENDING".

---

### S10. Response contract changes

**Demo behavior.**

The iOS app maps the backend's `status` values `REDIRECT` and `HANDLE_BY_SDK`; otherwise it requires `paymentRequestId`. If the backend adds a new action type or returns an object where the app expects a string, the app shows "Could not start payment" or a null-field error. Keep a contract test for:

- `redirectUrl`, `userAgent`, `acDecodeConfig` (JSON object in backend, string in SDK).
- `sdkActionPayload` (string; backend stringifies objects).
- `paymentRequestId` (present for app confirmation).
- Explicit action type/code type (recommended addition).

---

### S11. Server SDK jars are not on Maven Central

**Build configuration; expected failure mode.**

**Looks like**

```text
Could not resolve dependencies for project ...:
com.alipayplus:mpp-server-sdk:jar:1.2.1.20240506
  was not found in https://repo.maven.apache.org/maven2 during this build
```

or the same error for `mpp-server-sdk-framework`, before Spring Boot starts.

**Root cause**

The two Alipay+ server SDK jars are vendored under `local-repo/com/alipayplus/`, and `pom.xml` declares a `file://${project.basedir}/local-repo` repository. A partial checkout, a build context that excludes `local-repo`, or a Maven `settings.xml` mirror that intercepts all repositories will fail resolution. This SDK is not published to Maven Central.

**Checks and fix**

- Verify both artifact directories and their POM/JAR files exist under `local-repo/com/alipayplus/`.
- Build from the repository root (or sync the whole tree, including `local-repo`). `scripts/start-backend.sh` does this.
- If your organization requires `~/.m2`, install both artifacts with `mvn install:install-file` and keep the version exact.
- Check that a `<mirror><mirrorOf>*</mirrorOf>` entry is not blocking the `local-repo` file repository.
- Do not replace the SDK jars with an arbitrary newer version; behavior and DTO fields can change.

**Cause and effect**

Dependency resolution fails -> no backend process -> the iOS app reports a connection error or health DOWN. No client SDK call is involved.

---

### S12. `process-qr` from `decode` fails with `NonUniqueObjectException` on `TransactionInfo#1`

**Verified and fixed in this repository (2026-10-22).**

**Looks like**

The entry-code flow finally reaches `decode` (see C14), the app calls
`POST /api/payments/process-qr` with the `ACCodeValue`, and the backend answers 500:

```text
Controller received request to process QR code data:
  {"codeValue":"28166604509zSNux9g27849Sut8ZTH70a3QF","customerId":"12344321"}
Error processing QR code: Unexpected error processing QR code: A different object with the
  same identifier value was already associated with the session :
  [com.wallet.goldpay.entity.TransactionInfo#1]
```

In the app this surfaces as `decode process-qr failed: …`, so the SDK flow aborts and the
amount page closes. It can look like "decode is broken", but decode worked — the *backend*
rejected the second call.

Note the `codeValue` here is **not** the scanned entry code. It is the `ACCodeValue` from
`https://render.alipay.com/p/w/ac-fe-adaptor/?ACCodeValue=…` (the `28166604509…` prefix is
the giveaway). Seeing that value in the log is positive proof the SDK hook fired.

**Root cause**

Two things combine.

1. `TransactionInfo` declares an **assigned** primary key with a hardcoded default and no
   generator (`entity/TransactionInfo.java`):

```java
@Id
@Column(name = "TRANSACTION_ID", nullable = true)
private Long transactionId = 1L;    //MPP transaction id
```

   Because the id is never `null`, Spring Data's `isNew()` returns `false`, so
   `transactionRepository.save(...)` routes through `entityManager.merge(...)` rather than
   `persist(...)`. Merge places a **different** managed instance with id `1` into the
   persistence context.

2. The `process-qr` → `userInitiatedPay` branch then persisted the *original* instance on
   top of that (`service/PaymentService.java`, formerly lines 1175-1177):

```java
TransactionInfo savedTransaction = transactionRepository.save(transaction);  // merge -> managed #1
entityManager.persist(transaction);   // <-- second object, same id 1 -> NonUniqueObjectException
entityManager.flush();
```

This was the **only** `entityManager.persist` in the class; the other save sites
(`scanQRPayment`, `cancel`) call `save()` alone, which is why they never hit it.

**Why it only appeared after C14 was fixed**

The first `process-qr` in the entry-code flow returns `OPEN_URL`/`REDIRECT` and returns
before reaching this branch. The second call — the one `decode` makes with the
`ACCodeValue` — is the first to execute `userInitiatedPay` and therefore the first to reach
the defective save. While Confirm was dead, that call never happened.

**Fix applied**

Removed the redundant `entityManager.persist(transaction)` and kept `save()` + `flush()`, so
the branch matches every other save site. `save()`/`merge()` already writes the row: it
SELECTs id `1`, INSERTs when absent and UPDATEs when present, and
`response.setPaymentRequestId(...)` (line ~1239) still gives the app the order it needs to
render the cashier.

```java
TransactionInfo savedTransaction = transactionRepository.save(transaction);
entityManager.flush();
```

No business logic changed — same row, same fields, same response.

**History note (fixed)**

The row used to be pinned to `transactionId = 1L`, so every payment overwrote the same
record. `TransactionInfo` now uses `@GeneratedValue(strategy = GenerationType.IDENTITY)` on
`TRANSACTION_ID`, which lets `TRANSACTION_INFO` keep one row per payment — confirmed in H2
by rows `2`, `3`, … created by separate payments. Push mode depends on that: every pending
push payment needs its own row keyed by `PUSH_PAYMENT_ID`.

**Cause and effect**

Assigned id + `save()` (merge) + a second `persist()` of the same id -> Hibernate refuses to
attach two objects for one identifier -> the request aborts -> `decode` receives an error ->
the SDK closes the amount page and no payment is created. Remove the extra `persist()` and
the entry-code flow proceeds to the cashier.

---

### S13. Push mode: `userInitiatedPay` cannot decode an entry code

**Reproduced 2026-10-28 against the sandbox; the workaround is "use an order code".**

**Looks like**

- Mode is `PUSH` and `process-qr` returns 400 with
  `userInitiatedPay failed: Alipay+ could not decode this code (UNKNOWN_EXCEPTION after 3 attempts)`.
- Backend log: three `UserInitiatedPay response: {"result":{"resultCode":"UNKNOWN_EXCEPTION","resultStatus":"U"}}` lines.
- The same code works when it is opened through the Alipay+ client SDK (pull mode).

**Root cause**

`pushpayment_mpm_mpp` requires the MPP to convert the code into an order with
`userInitiatedPay`. The `cdn.marmot-cloud.com/page/mobile-integration/entry.html?...` URLs used
for the CN demo are **client-SDK launch codes**: their payload is meant for the SDK container /
`decode` hook, not for the MPP `userInitiatedPay` RPC. In this sandbox every variant tried
returned `U/UNKNOWN_EXCEPTION`:

- the URL exactly as scanned (truncated UI paste or full string),
- with `&paymentCurrency=CNY` added,
- with `entry.html` swapped for the CN acquirer,
- with `pspId` / `acquirerId` added to the signed body.

Order codes (`281666040092…`) decode correctly (`ORDER_CODE`, amounts, `payToAmount`, quote),
but sandbox order codes expire in roughly three minutes (`EXPIRED_CODE`).

**Fix / what to do**

- Retry on `U` (docs: "decoding is in processing") — implemented, 3 attempts with backoff.
- Use an **order code** for push-mode testing, or ask the acquirer for an entry code that is
  registered for MPP-side `userInitiatedPay` decoding.
- Do not "fix" this by having the app call `pushPayment` without a `paymentRequestId`; that
  value only comes from a successful `userInitiatedPay`.

**Cause and effect**

Client-SDK-only code -> `userInitiatedPay` has nothing to decode -> no `paymentRequestId` ->
no `pushPayment` -> push mode cannot start. This is a sandbox/code-type limitation, not a
signing or body-shape problem: the same RSA headers and body shape are accepted by
`pushPayment` and `inquiryPushPayment` (which answer `PARAM_ILLEGAL: the netOrderId is illegal`
for fabricated ids, proving the request reached Alipay+).

---

## 5. Quick triage table

| What the client sees | Most likely layer | First check |
| --- | --- | --- |
| `PARAM_ILLEGAL: mpmService is illegal` | iOS config | Assign a retained `MPPAlipayPlusClientMPMProtocol` object before configuring/launching (C01). |
| Linker undefined `MPPAlipayPlusClient` / unrecognized selector `launch:` | iOS packaging | Link all four frameworks, add `-ObjC`, don't embed static frameworks (C04). |
| Container never appears; console says no presenter | iOS lifecycle | Set a live topmost `rootVC` on the main thread after the scanner is dismissed (C06). |
| Blank/white H5 page, no decode | iOS resources/H5 | Check `IAPMinContainer.bundle` in Copy Bundle Resources and inside the built app (C03). |
| Amount page has no visible close | iOS configuration | Set `createCustomizedLeftItemBlock` with the SDK's target/SEL (C02). |
| Page opens, then completion says `USER_CANCEL: user closed h5` | iOS error mapping | Treat as normal close, not launch failure (C07). |
| Amount entered, then nothing; no order | iOS decode / backend | Is `decode` implemented? Does it call `process-qr` and call the completion once (C08/C09)? |
| Amount page stays open after app payment succeeds | iOS decode callback | Call `payCompletionHandler(result, nil)` after backend confirmation (C09). |
| Page closes before backend payment succeeds | iOS decode callback | Move success callback until after `scanQRPayment`/confirmation (C09). |
| `HANDLE_BY_SDK` payload present but no SDK screen | iOS action routing | Call `handleAction` for order code; return payload from `decode` for entry code (S06/C08). |
| Backend 200 with all null fields | Backend defect | Check `supported=false` and the false-success path (S07); guard `paymentRequestId`. |
| Backend 400 `QR code service is not initialized` | Backend SDK init | Fix startup/network/bean initialization before retrying (S04). |
| Backend 400/401 signature or RestClientException | Backend signing | Check client ID/key/key version/clock/body, and that the header signature is URL-encoded Base64, not raw (S05). |
| Maven cannot resolve `com.alipayplus:mpp-server-sdk` | Backend dependency | Keep `local-repo/` in the build context; the jars are not on Maven Central (S11). |
| Login/scan cannot connect | Local network/backend | Check backend health, port, URL for device, ATS (C11). |
| `getAuthCode` flow fails | Client or backend | Check `commonOAuthService` is assigned, then the `/api/authCode` request/response in the portal (C10). |
| Random QR returns null response | Backend code path | Unsupported-code bug; do not retry blindly (S07). |

---

## 6. What to collect from a client before debugging

Ask for:

- iOS SDK version, Xcode/iOS version, device vs Simulator.
- The exact error text, error domain/code if available, and a screenshot/video.
- Which flow: dynamic/order code, static/entry code, or CN special.
- Whether the failure happens at scan, `launch()`, amount entry, `decode`, `handleAction`, confirmation, or after closing.
- SDK configuration summary: client ID (public), environment, site name, SDK version. Never ask for a private key, API secret, or certificate.
- Whether the built `.app` contains `IAPMinContainer.bundle`, and whether Other Linker Flags contains `-ObjC`.
- The backend's `process-qr` request/response and the relevant log lines: `identifyCode` result (`supported`, action type), `UserInitiatedPay response`, result status/code/message, and action form.
- Whether `decode` was called (add a temporary log with the code value redacted) and whether `payCompletionHandler` was called.
- The exact sequence: did the SDK page close before/after the app showed its confirmation?

Redact the private key from any backend log before sharing. The demo's signing code currently logs it.

---

## 7. Verified evidence and known gaps

### Verified in this workspace

- The iOS app builds against SDK 1.11.0 with four static XCFrameworks, the resource bundle, and `-ObjC`.
- `launch()` initially failed with `PARAM_ILLEGAL: mpmService is illegal`; adding a retained MPM bridge fixed it.
- With `mpmService` and the bundle configured, `launch()` opened the Alipay+ container **inside the app** with the custom title and loaded `https://example.com` in the embedded WebView.
- Closing the container produced `USER_CANCEL: user closed h5`; the app now treats it as a normal close.
- The XCUITest suite passed 2/2: login + live 19-digit payment code, and SDK guide -> in-app container -> close -> completion message.
- The custom left-item block compiles and is installed in `AlipayPlusSDK.configure()`. The amount page itself was not available in the sandbox, so its visual close behavior still needs field verification.
- A dummy `process-qr` code returned HTTP 200 with all-null fields and a false success notification in the backend log (S07).
- Local start/stop scripts, JDK 17 handling, and the `.mvn` workaround were exercised.
- **Push mode (2026-10-28).** Backend: `PUSH_READY` preparation, amount validation (`amount` required, `> 0`, min/max, currency match), same-currency mirroring, quote-based `payToAmount` conversion, `notifyPushPayment` success/failure, duplicate-notify idempotency (one debit), `inquiryPushPayment` envelope errors, and `GET /api/payments/push/{id}` were exercised. A real `pushPayment` and `inquiryPushPayment` reached the sandbox and were rejected only for the fabricated `paymentRequestId` (`netOrderId is illegal`). Portal: amount page → send → PENDING state → simulated notify → SUCCESS with a real wallet debit. iOS: amount page rendering, client-side amount validation, `POST /api/payments/push` body, PENDING → 2 s polling → SUCCESS, and the balance refresh were verified in the simulator against a local mock of the backend (no live decodable sandbox code was available).

### Not verified (do not claim otherwise)

- Real dynamic order-code payment and app confirmation with a signed sandbox QR.
- Real entry-code amount page and `decode` -> backend -> confirmation -> success close.
- CN `HANDLE_BY_SDK` behavior with real CN order and entry codes.
- Missing `IAPMinContainer.bundle` and missing `-ObjC` were not reproduced; their effects above are expected failure modes.
- A live push payment from a real sandbox entry code: `userInitiatedPay` cannot decode the CN entry URLs in this sandbox (S13). Order codes decode, but they expire in ~3 minutes.
- Production device network/proxy behavior.

---

## 8. Integration checklist

### iOS packaging

- [ ] All four XCFrameworks linked.
- [ ] `-ObjC` in Debug and Release.
- [ ] `IAPMinContainer.bundle` in Copy Bundle Resources.
- [ ] Static frameworks not embedded.
- [ ] `IAPMinContainer.bundle` exists in the built app.
- [ ] No backend private key or API secret in the app or its plist.
- [ ] SDK version and client ID/environment match the sandbox.

### SDK configuration

- [ ] `mpmService` is set and retained before `launch`/`handleAction`.
- [ ] `decode` calls the GoldPay backend and invokes the completion exactly once.
- [ ] `createCustomizedLeftItemBlock` returns a valid close bar button.
- [ ] `rootVC` is the topmost controller, set on the main thread before each handoff.
- [ ] `acDecodeConfig` is compact JSON, not a dictionary description.
- [ ] `USER_CANCEL` is treated as a normal close.
- [ ] Success callback happens only after backend confirmation.

### Backend

- [ ] JDK 17 and a Maven run without the Docker-only `.mvn` options.
- [ ] `local-repo/` is part of the build context so the Alipay+ server SDK jars resolve.
- [ ] Health UP and both Alipay+ hosts reachable.
- [ ] Code-identification service initialized.
- [ ] `sdk.*` and `alipay.*` credentials belong to the same sandbox participant.
- [ ] Signing uses the exact body/path/time and correct key version.
- [ ] `process-qr` never returns all-null success for unsupported codes.
- [ ] Action type/code type are logged and returned clearly.
- [ ] Payment notification is only sent after a real transaction update.

### Test scenarios

- [ ] Dynamic order code -> confirmation -> scanQRPayment -> result.
- [ ] Static entry code -> launch -> amount page -> decode -> process-qr -> confirmation -> success close.
- [ ] CN order code -> HANDLE_BY_SDK -> handleAction.
- [ ] CN entry code -> decode -> payload -> success close.
- [ ] User closes the SDK page -> neutral cancel, no duplicate payment.
- [ ] Invalid code -> explicit backend error, no false success.
- [ ] Missing bundle/`-ObjC`/mpmService reproduced in a throwaway build to confirm diagnostics.

---

## Appendix A. Public API shapes (1.11.0 headers)

```objc
@interface MPPConfiguration : NSObject
@property (nonatomic, copy) NSString *clientId;
@property (nonatomic, copy, nullable) MPPEnv envType;
@property (nonatomic, copy, nullable) NSString *siteName;
@property (nonatomic, weak, nullable) UIViewController *rootVC;
@property (nonatomic, assign) BOOL preferToPresent;
@property (nonatomic, copy, nullable)
    UIBarButtonItem *(^createCustomizedLeftItemBlock)(id closeTarget, SEL closeSel);
@end

@interface MPPLaunchParams : NSObject
@property (nonatomic, copy) NSString *url;
@property (nonatomic, copy, nullable) NSString *userAgent;
@property (nonatomic, copy, nullable) NSString *acDecodeConfig;
@property (nonatomic, copy, nullable) NSString *title;
@end

@interface MPPActionParams : NSObject
@property (nonatomic, copy) NSString *sdkActionPayload;
@property (nonatomic, copy, nullable) NSString *title;
@end

@interface MPPDecodeServiceParams : NSObject
@property (nonatomic, copy) NSString *codeValue;
@property (nonatomic, copy) NSString *passThroughInfo;
@end

@interface MPPDecodeServiceResult : NSObject
@property (nonatomic, copy) NSString *sdkActionPayload;
@end
```

`launch`/`handleAction` completion: `(MPPLaunchResult *, NSError *)`; `MPPLaunchResult` is an empty marker in 1.11.0.
Error constants in `MPPConstant.h`: `MPPErrorParamIllegal`, `MPPErrorInvalidNetwork`, `MPPErrorSystemError`, `MPPErrorUserCancel`, `MPPErrorPayFail`, `MPPErrorH5JSBridgeCallNotFound`.

**Version string mismatch in the delivered package:** the folder is named `iOS_MPPAlipayPlusClient_1.11.0`, but `kMPPAlipayPlusClientVersionString` in `MPPConstant.h` is `"1.10.2"`. Quote the package folder and the framework/header version to vendor support; do not rely on the macro alone to identify the build. This does not by itself indicate a functional problem, but it makes "which SDK version are you on?" ambiguous.

## Appendix B. Useful local commands

```bash
# Backend and app lifecycle
./scripts/start-all.sh
./scripts/stop-all.sh
curl -fsS http://127.0.0.1:8080/actuator/health

# Backend log (redact secrets before sharing)
tail -n 100 .run/backend.log

# Built bundle check
ls -la "ios/.build/Build/Products/Debug-iphonesimulator/GoldPayDemo.app/IAPMinContainer.bundle"

# Verify SDK categories survived the linker
nm "ios/.build/Build/Products/Debug-iphonesimulator/GoldPayDemo.app/GoldPayDemo.debug.dylib" \
  | grep -E "launch|handleAction" | head

# Simulator application logs
xcrun simctl spawn booted log stream --level debug \
  --predicate 'process == "GoldPayDemo"'
```

## Appendix B2. How to view app and SDK logs

GoldPay writes **three kinds** of logging, and they all show the same lines:

1. **App behavior log** (`AppLog`, categories UI/NET/SDK/FLOW/ERROR) — every tap,
   backend request/response, SDK handoff and decode step.
2. **Alipay+ SDK internal log** (`IAPTinyLogger`, forwarded by
   `SDKLogObserver.swift` with a `[SDK]` prefix) — what the SDK itself records:
   container setup, H5 JSAPI events, decode dispatch. Enabled at app startup by
   `AlipayPlusSDKLogs.enable()`.
3. **Network request log** — raw request/response bodies, newest first.

Where to read them:

| Where | How | What you see |
| --- | --- | --- |
| Terminal (easiest) | `./scripts/watch-ios-logs.sh` (or `… .sh sdk` / `… .sh decode`) | Live stream of 1 + 2 from the booted simulator |
| Console.app | Filter subsystem `com.goldpay.demo`, or search `GoldPay` | 1 + 2 with timestamps |
| In the app | Dashboard → **Logs** → "App & SDK" tab (tap a row to copy; "Copy all" exports the whole trail) | 1 + 2, on-device, no tools needed |
| In the app | Dashboard → **Logs** → "Requests" tab | 3 |
| Xcode console | Run the scheme; `print` mirror of 1 + 2 | 1 + 2 |

Raw manual command (what the script runs):

```bash
xcrun simctl spawn <udid> log stream --style compact \
  --predicate 'subsystem == "com.goldpay.demo" OR processImagePath CONTAINS "GoldPayDemo"'
```

SDK-internal lines look like:

```text
[com.goldpay.demo:SDK] [SDK] name=mpp_mpm_h5jsapi_setup type=event
```

**Backend HTTP blocks (since 2026-10-28).** Each inbound call prints one REQUEST block at
arrival and one RESPONSE block when the handler returns. Both carry the same `#id` as the
portal's API inspector, and the full body (passwords masked, auth codes and access tokens
readable):

```text
──────────────────────── REQUEST #3  POST /api/payments/process-qr  ← iOS app  (15:41:49.916) ────────────────────────
body: {"customerId":"12344321","codeValue":"https://…/CNentry_AliAuthcode.html?…"}
…
──────────────────────── RESPONSE #3  POST /api/payments/process-qr  → iOS app  200  (118 ms) ────────────────────────
body: {"status":"REDIRECT",…,"redirectUrl":"https://…"}
```

Backend → Alipay+ calls use the same pair with `Backend → Alipay+` / `Alipay+ → Backend`
in the title. The app prints the same shape with `────────── REQUEST  POST /api/… ──────────`
followed by the URL, `body:`, and the pretty-printed JSON; `AppLog.section(...)` adds a
`────────── SCAN … ──────────` rule at each step boundary.

Note: `log stream` only shows lines emitted **after** it starts — launch it before
reproducing, or use the in-app Logs screen which keeps a 400-entry history.

## Appendix C. References

- [iOS quick start](https://docs.alipayplus.com/alipayplus/alipayplus/sdk_mpp/ios_quick?role=MPP&product=Payment1&version=durian)
- [iOS launch](https://docs.alipayplus.com/alipayplus/alipayplus/sdk_mpp/ios_launch?role=MPP&product=Payment1&version=durian)
- [iOS decode](https://docs.alipayplus.com/alipayplus/alipayplus/sdk_mpp/ios_decode?role=MPP&product=Payment1&version=durian)
- [iOS handleAction](https://docs.alipayplus.com/alipayplus/alipayplus/sdk_mpp/ios_handle_action?role=MPP&product=Payment1&version=durian)
- [iOS getAuthCode](https://docs.alipayplus.com/alipayplus/alipayplus/sdk_mpp/ios_get_auth_code?role=MPP&product=Payment1&version=durian)
- [Android decode](https://docs.alipayplus.com/alipayplus/alipayplus/sdk_mpp/android_decode?pageVersion=5) — source of the `onSuccess`/`onFailure` mapping used above
- [Entry code and order code payment flow](https://docs.alipayplus.com/alipayplus/alipayplus/integration_merchant_mode_mpp/accept_payments?version=1.5.10&pageVersion=25)
