/*
2026-12-01 - CN QR handleAction and callback decode flow.
*/


import Foundation
import UIKit
import SwiftUI
import MPPAlipayPlusClient
import MPPAlipayPlusClientMPM

/// Thin Swift facade over the bundled Alipay+ MPP client SDK (1.11.0).
///
/// The backend still identifies QR codes and returns REDIRECT / HANDLE_BY_SDK.
/// This facade only takes over the UI handoff: launch() opens the URL returned by
/// the backend inside the Alipay+ container in this app, and handleAction() starts
/// a client-SDK action. Nothing is opened in Safari.
enum AlipayPlusSDK {
    /// MPPLaunchResult is an empty marker and SDK errors have no typed code, so the
    /// facade turns the completion into outcomes the app can present honestly.
    enum Outcome {
        case completed
        case cancelled
        case failed(Error)
    }

    /// Public sandbox client ID. The backend's RSA keys and API secret never ship here.
    static let clientID = "SANDBOX_5YEU5A2ZUG8Z09059"

    /// Sandbox credentials still use the PROD environment value, per the SDK quick start.
    static let environment = "PROD"
    static let siteName = "GoldPay"
    static let version = "1.11.0"

    private static var isConfigured = false
    private static let mpmService = AlipayPlusMPMService()

    static var configurationSummary: String {
        "clientId \(clientID) · env \(environment) · site \(siteName) · SDK \(version)"
    }

    /// Safe to call more than once; only the first call installs the configuration.
    ///
    /// C14 A/B test (2026-10-20): the working RN reference bridge sets ONLY
    /// mpmService and never creates an MPPConfiguration. Our MPPConfiguration
    /// (clientId / envType / siteName / preferToPresent / rootVC /
    /// createCustomizedLeftItemBlock) is the main behavioral difference, and the
    /// amount-page Confirm button produced no decode call. So configuration is
    /// removed entirely to match the proven-good setup.
    static func configure() {
        AlipayPlusSDKLogs.enable()
        guard !isConfigured else { return }

        let client = MPPAlipayPlusClient.shared()
        client.mpmService = mpmService

        // CN QR: the SDK asks this service for a 28177813… authorization code,
        // which the app obtains from the GoldPay backend.
        //
        // setCommonOAuthService: is a runtime gate: it stores the object only
        // if it answers getAuthCode:completionHandler:, otherwise it stores
        // nil and the later MPPMpmGetAuthCodeAction fails with
        // PARAM_ILLEGAL: commonOAuthService is illegal (errorCode 1001).
        // Log the gate result explicitly — a stale app build that predates this
        // assignment produced exactly that error while the source looked right.
        let provider = AuthCodeProvider.shared
        let selector = NSSelectorFromString("getAuthCode:completionHandler:")
        let responds = provider.responds(to: selector)
        client.commonOAuthService = provider

        // The header has no nullability, so Swift sees the property as
        // non-optional even though the SDK can store nil. Read it through KVC,
        // which returns nil when the setter rejected the object.
        let stored = client.value(forKey: "commonOAuthService") != nil
        AppLog.sdk(
            "configure: mpmService + commonOAuthService installed; "
                + "providerResponds=\(responds) stored=\(stored) "
                + "provider=\(String(describing: type(of: provider))) "
                + "MPPConfiguration intentionally NOT set (C14 A/B)"
        )
        if !responds || !stored {
            AppLog.error(
                "configure: the Alipay+ SDK rejected commonOAuthService "
                    + "(responds=\(responds), stored=\(stored)) — "
                    + "getAuthCode will fail with PARAM_ILLEGAL (1001)"
            )
        }
        isConfigured = true
    }

    /// Confirms the SDK still holds the OAuth provider. Called right before
    /// launch() / handleAction(); re-installs it if something cleared it.
    private static func ensureCommonOAuthService(_ client: MPPAlipayPlusClient) {
        guard client.value(forKey: "commonOAuthService") == nil else { return }
        AppLog.error("commonOAuthService was nil before the SDK call; re-installing AuthCodeProvider")
        client.commonOAuthService = AuthCodeProvider.shared
        let stored = client.value(forKey: "commonOAuthService") != nil
        AppLog.sdk("commonOAuthService re-installed: stored=\(stored)")
    }

    /// Opens the backend redirectUrl inside the Alipay+ in-app container.
    /// The completion fires when the container is closed or fails to start.
    static func launch(
        url: String,
        userAgent: String?,
        acDecodeConfig: String?,
        title: String?,
        completion: @escaping (Outcome) -> Void
    ) {
        configure()
        let launchURL = url.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !launchURL.isEmpty else {
            completion(.failed(sdkError("The backend returned an empty redirect URL.")))
            return
        }

        let client = MPPAlipayPlusClient.shared()
        ensureCommonOAuthService(client)

        // The redirect URL is opened exactly as the backend returned it. Every
        // parameter the Alipay+ entry page needs (including paymentCurrency)
        // belongs to the merchant code and travels with it.
        let params = MPPLaunchParams()
        params.url = launchURL
        params.userAgent = walletUserAgent(nonEmpty(userAgent))
        params.acDecodeConfig = nonEmpty(acDecodeConfig)
        params.title = nonEmpty(title) ?? "Alipay+"

        AppLog.sdk(
            "launch: url=\(params.url.clippedToLog()) userAgent=\(params.userAgent?.clippedToLog(200) ?? "nil") "
                + "acDecodeConfig=\(params.acDecodeConfig ?? "nil") title=\(params.title ?? "nil")"
        )
        client.launch(params) { _, error in
            AppLog.sdk("launch: container finished (error=\(error?.localizedDescription ?? "none"))")
            let outcome = classify(error)
            DispatchQueue.main.async { completion(outcome) }
        }
    }

    /// Starts an action returned as sdkActionPayload by the backend.
    static func handleAction(
        payload: String,
        title: String?,
        completion: @escaping (Outcome) -> Void
    ) {
        configure()
        guard !payload.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            completion(.failed(sdkError("The backend returned an empty sdkActionPayload.")))
            return
        }

        let client = MPPAlipayPlusClient.shared()
        ensureCommonOAuthService(client)

        let params = MPPActionParams()
        params.sdkActionPayload = payload
        params.title = nonEmpty(title) ?? "Alipay+"

        AppLog.sdk("handleAction: payload=\(payload.clippedToLog()) title=\(params.title ?? "nil")")
        client.handleAction(params) { _, error in
            AppLog.sdk("handleAction: container finished (error=\(error?.localizedDescription ?? "none"))")
            let outcome = classify(error)
            DispatchQueue.main.async { completion(outcome) }
        }
    }

    /// The SDK reports closing the container as USER_CANCEL: user closed h5.
    /// That is a normal end to the flow, not a failure to open the page.
    private static func classify(_ error: Error?) -> Outcome {
        guard let error else { return .completed }
        if error.localizedDescription.uppercased().contains("USER_CANCEL") {
            return .cancelled
        }
        return .failed(error)
    }

    private static func nonEmpty(_ value: String?) -> String? {
        guard let trimmed = value?.trimmingCharacters(in: .whitespacesAndNewlines), !trimmed.isEmpty else {
            return nil
        }
        return trimmed
    }

    /// Builds the userAgent that MPPLaunchParams.userAgent actually requires.
    ///
    /// C14 root cause (verified against the live sandbox on 2026-10-22):
    /// MPPAlipayPlusClientMPM composes the container's agent as
    /// "<userAgent> AlipayConnect  iapconnectsdk/<version> MPPAlipayPlusClient MPPContainer"
    /// and IAPMinContainer assigns it to WKWebView.customUserAgent. So this field is a
    /// *prefix*, not the whole agent — it must already be a real device UA.
    ///
    /// The backend's code identification returns only the bare marker AlipayConnect.
    /// Passed through verbatim, navigator.userAgent ends up with no device or OS token at
    /// all. The Alipay+ entry page forwards navigator.userAgent to the acquirer's
    /// ac.testacquirer.biz.prepare, which derives env.osType from it; with no OS token the
    /// follow-up payments/pay fails with PARAM_ILLEGAL: osType is null, no paymentUrl
    /// comes back, and the page — which has no error handler — does nothing when Confirm is
    /// tapped. decode is therefore never called.
    static func walletUserAgent(_ marker: String?) -> String {
        let device = UIDevice.current
        let osVersion = device.systemVersion.replacingOccurrences(of: ".", with: "_")
        let isPad = device.userInterfaceIdiom == .pad
        let deviceToken = isPad
            ? "iPad; CPU OS \(osVersion) like Mac OS X"
            : "iPhone; CPU iPhone OS \(osVersion) like Mac OS X"
        let base = "Mozilla/5.0 (\(deviceToken)) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148"

        guard let marker, !marker.isEmpty else {
            AppLog.sdk("userAgent: no marker from the backend, using the device agent only")
            return base
        }
        // A real wallet agent already carries the marker; never duplicate it, and never let a
        // bare marker stand in for the whole agent.
        if marker.lowercased().hasPrefix("mozilla/") {
            AppLog.sdk("userAgent: backend already sent a full agent, using it as-is")
            return marker
        }
        AppLog.sdk("userAgent: device agent + backend marker '\(marker)' (bare marker alone breaks osType, C14)")
        return "\(base) \(marker)"
    }

    private static func sdkError(_ message: String) -> NSError {
        NSError(
            domain: "GoldPay.AlipayPlusSDK",
            code: -1,
            userInfo: [NSLocalizedDescriptionKey: message]
        )
    }

    fileprivate static func topViewController() -> UIViewController? {
        let scenes = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
        let scene = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first
        guard let scene else { return nil }

        let window = scene.windows.first(where: \.isKeyWindow) ?? scene.windows.first
        var controller = window?.rootViewController
        while let presented = controller?.presentedViewController {
            controller = presented
        }
        return controller
    }
}

/// Implements the entry-code decode step of the Alipay+ MPM flow.
///
/// After the payer confirms an amount on the Alipay+ amount-input page, the SDK
/// calls decode with the code value. Per the SDK contract:
///
/// 1. The MPP converts the code into an order by calling its own backend
///    (POST /api/payments/process-qr), never Alipay+ directly.
/// 2. actionType = HANDLE_BY_SDK -> put sdkActionPayload into
///    MPPDecodeServiceResult and complete immediately; the SDK renders the action.
/// 3. Otherwise show the wallet cashier (the GoldPay confirmation page) on top of
///    the amount page and complete the callback only after /scanQRPayment
///    finishes, so the SDK page closes at the right moment.
@MainActor
final class DecodePaymentFlow {
    static let shared = DecodePaymentFlow()

    /// The logged-in session. DashboardView assigns this when it appears; decode
    /// needs the customer ID and backend URL to build the order.
    weak var session: AppSession?

    /// Set when this flow showed the wallet cashier and finished it. DashboardView
    /// uses it to suppress the generic "Alipay+ flow finished" alert, because the
    /// payer already saw the real payment result in the confirmation page.
    private(set) var didHandlePaymentInDecode = false

    /// Clears the suppression flag once DashboardView has consumed it, so the next
    /// URL launch reports its own outcome again.
    func clearHandledPaymentFlag() {
        didHandlePaymentInDecode = false
    }

    private var completion: ((MPPDecodeServiceResult?, Error?) -> Void)?
    private var didFinish = false
    private var presentedHost: UIViewController?

    /// Entry point called by AlipayPlusMPMService.decode. Must be given the SDK's
    /// payCompletionHandler unchanged and may only complete it once.
    func handle(
        params: MPPDecodeServiceParams,
        payCompletionHandler: @escaping (MPPDecodeServiceResult?, Error?) -> Void
    ) {
        didFinish = false
        didHandlePaymentInDecode = false
        completion = payCompletionHandler

        AppLog.section("SDK decode  entry code → wallet order")
        AppLog.flow(
            "decode invoked by SDK: codeValue=\(params.codeValue.clippedToLog()) "
                + "passThroughInfo=\(params.passThroughInfo.clippedToLog())"
        )

        guard let session, let api = session.api else {
            finish(nil, flowError("You are not logged in, so this entry code cannot be processed."))
            return
        }

        let customerID = session.customerId
        Task {
            do {
                let draft = try await api.processQR(codeValue: params.codeValue, customerId: customerID)
                AppLog.flow(
                    "decode process-qr → status=\(draft.status ?? "nil") "
                        + "codeType=\(draft.codeType ?? "nil") "
                        + "resultCode=\(draft.resultCode ?? "nil") "
                        + "paymentRequestId=\(draft.paymentRequestId ?? "nil") "
                        + "payload=\(draft.sdkActionPayload?.clippedToLog(80) ?? "nil")"
                )

                if draft.status == "HANDLE_BY_SDK" {
                    AppLog.flow(
                        "decode path → completing the SDK decode callback "
                            + "(codeType=\(draft.codeType ?? "nil"), resultCode=\(draft.resultCode ?? "nil"))"
                    )
                    let result = MPPDecodeServiceResult()
                    result.sdkActionPayload = draft.sdkActionPayload ?? ""
                    finish(result, nil)
                    return
                }

                guard let paymentRequestID = draft.paymentRequestId, !paymentRequestID.isEmpty else {
                    AppLog.error("decode: backend returned no order (\(draft.status ?? "unknown")) — completing with error")
                    finish(
                        nil,
                        flowError(
                            "The backend returned no order for this entry code. "
                                + "Status: \(draft.status ?? "unknown"). \(draft.message ?? "")"
                        )
                    )
                    return
                }

                AppLog.flow("decode: order \(paymentRequestID) ready → presenting GoldPay cashier over the SDK page")
                presentConfirmation(draft, session: session)
            } catch {
                AppLog.error("decode process-qr failed: \(error.localizedDescription)")
                finish(nil, error)
            }
        }
    }

    /// Shows the wallet cashier over the Alipay+ amount page.
    private func presentConfirmation(_ draft: PaymentResponse, session: AppSession) {
        let confirmation = PaymentConfirmationView(draft: draft) { [weak self] succeeded in
            self?.confirmationFinished(succeeded: succeeded)
        }

        let host = UIHostingController(
            rootView: NavigationStack {
                confirmation
            }
            .environmentObject(session)
        )
        host.modalPresentationStyle = .formSheet
        presentedHost = host

        guard let presenter = AlipayPlusSDK.topViewController() else {
            AppLog.error("decode: no presenter view controller for the cashier")
            finish(nil, flowError("No view controller is available to show the payment confirmation."))
            return
        }
        presenter.present(host, animated: true)
        AppLog.flow("cashier presented over the SDK container")
    }

    /// Runs after the cashier is closed. Success completes the SDK flow so the
    /// amount page closes; cancel/failure returns an error so the SDK aborts.
    private func confirmationFinished(succeeded: Bool) {
        AppLog.flow("decode: cashier finished (succeeded=\(succeeded)) → completing SDK callback")
        didHandlePaymentInDecode = true
        let host = presentedHost
        presentedHost = nil

        let complete: @MainActor () -> Void = { [weak self] in
            guard let self else { return }
            if succeeded {
                self.finish(MPPDecodeServiceResult(), nil)
            } else {
                self.finish(
                    nil,
                    NSError(
                        domain: MPPErrorDomain,
                        code: MPPErrorUserCancel,
                        userInfo: [NSLocalizedDescriptionKey: "Payment was not completed in the wallet cashier."]
                    )
                )
            }
        }

        if let host {
            host.dismiss(animated: true, completion: complete)
        } else {
            complete()
        }
    }

    /// Completes the SDK callback exactly once.
    private func finish(_ result: MPPDecodeServiceResult?, _ error: Error?) {
        guard !didFinish else { return }
        didFinish = true
        let completion = self.completion
        self.completion = nil
        completion?(result, error)
    }

    private func flowError(_ message: String) -> NSError {
        NSError(
            domain: "GoldPay.DecodeFlow",
            code: -2,
            userInfo: [NSLocalizedDescriptionKey: message]
        )
    }
}

/// MPPAlipayPlusClient.mpmService is mandatory before launch() / handleAction().
/// decode is the entry-code hook: it forwards to DecodePaymentFlow on the main
/// actor so the backend order and wallet cashier can run inside the SDK flow.
private final class AlipayPlusMPMService: NSObject, MPPAlipayPlusClientMPMProtocol {
    func decode(
        _ params: MPPDecodeServiceParams,
        payCompletionHandler: @escaping (MPPDecodeServiceResult?, Error?) -> Void
    ) {
        Task { @MainActor in
            DecodePaymentFlow.shared.handle(
                params: params,
                payCompletionHandler: payCompletionHandler
            )
        }
    }
}