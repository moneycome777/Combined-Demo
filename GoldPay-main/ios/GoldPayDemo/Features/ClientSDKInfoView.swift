import SwiftUI
import MPPAlipayPlusClient

struct ClientSDKGuideView: View {
    @Environment(\.dismiss) private var dismiss
    @State private var smokeTestMessage: String?

    private let endpointReference = """
POST /api/login
POST /api/payments/process-qr
POST /api/payments/scanQRPayment
POST /api/payment/generate
GET  /api/payment/status/{paymentMethodId}
POST /api/pay                (Alipay+ → backend)
POST /api/inquiryPayment     (Alipay+ → backend)
POST /api/refund             (Alipay+ → backend)
POST /api/cancel             (Alipay+ → backend)
POST /api/authCode           (app → backend, CN QR)
POST /aps/api/v1/authorizations/applyToken   (Alipay+ → backend)
"""

    private let integrationSnippet = """
// App startup — client ID only, never the RSA keys or API secret.
// mpmService and commonOAuthService are mandatory; MPPConfiguration is
// intentionally unset (see C14 in docs/alipay-plus-sdk-troubleshooting.md).
let client = MPPAlipayPlusClient.shared()
client.mpmService = AlipayPlusMPMService()
client.commonOAuthService = AuthCodeProvider.shared

// CN QR: the SDK asks the app for an authorization code.
// AuthCodeProvider answers with POST /api/authCode (28177813…, 5 min):
func getAuthCode(_ params: MPPCommonOAuthServiceParams,
                 completionHandler: @escaping (MPPCommonOAuthServiceResult?, Error?) -> Void) {
    let response = try await api.requestAuthCode(
        customerId: session.customerId,
        authClientId: params.authClientId,
        scopes: params.scopes)
    let result = MPPCommonOAuthServiceResult()
    result.authCode = response.authCode
    completionHandler(result, nil)   // SDK → Alipay+ server applyToken
}

// Backend returned REDIRECT → open the page in-app
let params = MPPLaunchParams()
params.url = draft.redirectUrl!
params.userAgent = draft.userAgent
params.acDecodeConfig = draft.acDecodeConfigJSON
params.title = draft.merchantName ?? "Alipay+"

MPPAlipayPlusClient.shared().launch(params) { _, error in
    if let error {
        // Show the retry sheet; do not fall back to Safari.
    }
}

// Backend returned HANDLE_BY_SDK → run the SDK action
let action = MPPActionParams()
action.sdkActionPayload = draft.sdkActionPayload!
MPPAlipayPlusClient.shared().handleAction(action) { _, error in
    if let error { /* show the retry sheet */ }
}
"""

    var body: some View {
        ZStack {
            AppBackground()

            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    intro

                    SectionLabel(text: "Action types returned by process-qr")
                    actionCard(
                        icon: "checkmark.seal",
                        title: "HANDLE_BY_PSP",
                        status: "CONFIRM IN APP",
                        details: "The wallet itself handles the payment. GoldPay returns the merchant, amounts and a paymentRequestId. Show the confirmation screen, then call /api/payments/scanQRPayment to debit the wallet."
                    )
                    actionCard(
                        icon: "puzzlepiece.extension",
                        title: "HANDLE_BY_SDK",
                        status: "handleAction()",
                        details: "The payer must complete an action in the Alipay+ mobile SDK. GoldPay returns sdkActionPayload; the app immediately calls MPPAlipayPlusClient.handleAction so the action renders inside the app."
                    )
                    actionCard(
                        icon: "macwindow",
                        title: "REDIRECT",
                        status: "launch() IN-APP",
                        details: "Code identification returned an OPEN_URL action. GoldPay returns redirectUrl, userAgent and acDecodeConfig. The app passes them to MPPAlipayPlusClient.launch, so the Alipay+ container opens the page inside the app."
                    )

                    SectionLabel(text: "What this demo does")
                    GoldCard {
                        VStack(alignment: .leading, spacing: 10) {
                            numbered(1, "Login against POST /api/login with the seeded admin account.")
                            numbered(2, "Scan or paste a merchant code, then call POST /api/payments/process-qr with the wallet customerId.")
                            numbered(3, "REDIRECT calls AlipayPlusSDK.launch(); HANDLE_BY_SDK calls AlipayPlusSDK.handleAction(). Both render in-app through the bundled Alipay+ SDK.")
                            numbered(4, "HANDLE_BY_PSP shows the confirmation screen, then calls POST /api/payments/scanQRPayment.")
                            numbered(5, "Generate payer codes with POST /api/payment/generate and poll GET /api/payment/status/{paymentMethodId}.")
                            numbered(6, "CN QR: the SDK calls getAuthCode; the app fetches a 28177813… code from POST /api/authCode and returns it. Alipay+ then exchanges it at applyToken and opens the amount-input page.")
                        }
                    }

                    SectionLabel(text: "Bundled integration (Swift)")
                    GoldCard {
                        VStack(alignment: .leading, spacing: 10) {
                            Text(integrationSnippet)
                                .font(.system(size: 11, design: .monospaced))
                                .foregroundColor(GoldTheme.goldBright.opacity(0.9))
                                .textSelection(.enabled)
                                .fixedSize(horizontal: false, vertical: true)

                            InfoNote(
                                icon: "checkmark.seal",
                                text: "Alipay+ iOS SDK \(AlipayPlusSDK.version) is linked statically: MPPAlipayPlusClient, MPPAlipayPlusClientMPM, IAPMinContainer and IAPTinyLogger, plus IAPMinContainer.bundle. Other Linker Flags include -ObjC."
                            )

                            InfoNote(
                                icon: "info.circle",
                                text: "launch() and handleAction() reject a nil mpmService. This app assigns a retained MPPAlipayPlusClientMPMProtocol (decode → DecodePaymentFlow) and a commonOAuthService (getAuthCode → POST /api/authCode)."
                            )
                        }
                    }

                    #if DEBUG
                    SectionLabel(text: "Developer smoke test")
                    GoldCard {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("Calls launch() with https://example.com to confirm the bundled Alipay+ container opens inside the app. Real payment URLs still come from process-qr.")
                                .font(.footnote)
                                .foregroundColor(.secondary)
                                .fixedSize(horizontal: false, vertical: true)

                            Button("Launch SDK container") {
                                runSDKSmokeTest()
                            }
                            .buttonStyle(QuietButtonStyle())

                            Button("Test getAuthCode (backend round trip)") {
                                runAuthCodeSmokeTest()
                            }
                            .buttonStyle(QuietButtonStyle())

                            if let smokeTestMessage {
                                Text(smokeTestMessage)
                                    .font(.caption)
                                    .foregroundColor(GoldTheme.goldBright)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                        }
                    }
                    #endif

                    SectionLabel(text: "Endpoints used")
                    GoldCard {
                        VStack(alignment: .leading, spacing: 10) {
                            Text(endpointReference)
                                .font(.system(size: 11, design: .monospaced))
                                .foregroundColor(.primary.opacity(0.9))
                                .textSelection(.enabled)
                                .fixedSize(horizontal: false, vertical: true)

                            CopyButton(text: endpointReference, label: "Copy endpoint list")
                        }
                    }

                    SectionLabel(text: "Troubleshooting and limits")
                    GoldCard {
                        VStack(alignment: .leading, spacing: 12) {
                            bullet("Backend must reach open-sea-global.alipayplus.com. Code generation and QR identification fail without Alipay+ sandbox connectivity.")
                            bullet("Simulator uses http://127.0.0.1:8080. A physical iPhone needs the Mac's LAN IP and both devices on the same network.")
                            bullet("A signed, supported merchant QR code is required in the real sandbox. Test IDs such as 88888888 and 77777777 are server-side hooks in /api/pay, not merchant codes.")
                            bullet("launch() needs the URL produced by a real OPEN_URL result. This demo never opens that URL in Safari; if launch fails, the SDK handoff sheet offers a retry and shows the raw parameters.")
                            bullet("The SDK requires an mpmService before launch. Without one, launch() fails with PARAM_ILLEGAL: mpmService is illegal. Set MPPAlipayPlusClient.shared().mpmService before configuring the client.")
                            bullet("The mpmService decode callback is implemented by DecodePaymentFlow: it sends codeValue to process-qr and calls the decode completion only after the wallet cashier succeeds or fails.")
                            bullet("Set MPPConfiguration.createCustomizedLeftItemBlock with the SDK's closeTarget/closeSel. Some SDK pages otherwise have no visible close button and the payer is trapped.")
                            bullet("-ObjC is required when linking the static MPP frameworks; without it the launch/handleAction categories can be stripped and end in an unrecognized selector. IAPMinContainer.bundle must also be in Copy Bundle Resources or the H5 page can open blank.")
                            bullet("getAuthCode is wired: AuthCodeProvider returns a 28177813… code from POST /api/authCode. A+ cannot call an unhosted backend, so only the client half (SDK → app → backend) runs locally; use the CN QR auth page in the web portal to simulate applyToken.")
                            bullet("This client sends no RSA signature. The web demo signs requests, but the backend interceptor is currently disabled.")
                            bullet("The status endpoint matches paymentMethodId. Generated payment codes may remain PENDING even after a successful payment.")
                        }
                    }

                    Button("Done") { dismiss() }
                        .buttonStyle(GoldButtonStyle())
                        .padding(.top, 4)
                }
                .frame(maxWidth: 620)
                .frame(maxWidth: .infinity)
                .padding(20)
            }
        }
        .navigationTitle("Client SDK Guide")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button("Done") { dismiss() }
            }
        }
    }

    private var intro: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                ZStack {
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .fill(GoldTheme.gold.opacity(0.13))
                    Image(systemName: "shippingbox")
                        .font(.system(size: 24, weight: .semibold))
                        .foregroundColor(GoldTheme.goldBright)
                }
                .frame(width: 52, height: 52)

                VStack(alignment: .leading, spacing: 2) {
                    Text("Client SDK handoff")
                        .font(.system(size: 21, weight: .bold, design: .rounded))
                    Text("How the backend and mobile SDK divide the work")
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
            }

            Text("The backend identifies the code. When Alipay+ asks for a client action, this app hands control to the bundled iOS SDK instead of redirecting to an external browser.")
                .font(.footnote)
                .foregroundColor(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private func actionCard(icon: String, title: String, status: String, details: String) -> some View {
        GoldCard {
            VStack(alignment: .leading, spacing: 9) {
                HStack(spacing: 10) {
                    Image(systemName: icon)
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundColor(GoldTheme.goldBright)
                    Text(title)
                        .font(.system(size: 14, weight: .bold, design: .monospaced))
                    Spacer()
                    StatusPill(text: status, color: GoldTheme.goldBright)
                }
                Text(details)
                    .font(.footnote)
                    .foregroundColor(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private func numbered(_ number: Int, _ text: String) -> some View {
        HStack(alignment: .top, spacing: 10) {
            Text("\(number)")
                .font(.system(size: 11, weight: .bold, design: .rounded))
                .foregroundColor(GoldTheme.ink)
                .frame(width: 20, height: 20)
                .background(GoldTheme.goldBright, in: Circle())
            Text(text)
                .font(.footnote)
                .foregroundColor(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private func bullet(_ text: String) -> some View {
        HStack(alignment: .top, spacing: 9) {
            Circle()
                .fill(GoldTheme.gold)
                .frame(width: 5, height: 5)
                .padding(.top, 5)
            Text(text)
                .font(.footnote)
                .foregroundColor(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private func runSDKSmokeTest() {
        smokeTestMessage = "Opening the Alipay+ container…"
        AlipayPlusSDK.launch(
            url: "https://example.com",
            userAgent: nil,
            acDecodeConfig: nil,
            title: "SDK smoke test"
        ) { outcome in
            switch outcome {
            case .completed:
                smokeTestMessage = "The Alipay+ container was opened inside the app and completed."
            case .cancelled:
                smokeTestMessage = "The Alipay+ container was opened inside the app and then closed."
            case .failed(let error):
                smokeTestMessage = "launch() failed: \(error.localizedDescription)"
            }
        }
    }

    /// Exercises the same callback the SDK invokes during a CN QR launch:
    /// provider → POST /api/authCode → 28177813… result. This proves the
    /// client/backend half even before a real CN code reaches the SDK.
    private func runAuthCodeSmokeTest() {
        smokeTestMessage = "Requesting an auth code from the backend…"
        let params = MPPCommonOAuthServiceParams()
        params.authClientId = AlipayPlusSDK.clientID
        params.scopes = ["auth_base"]

        AuthCodeProvider.shared.getAuthCode(params) { result, error in
            DispatchQueue.main.async {
                if let result {
                    let code = result.authCode
                    smokeTestMessage = "getAuthCode → \(code) (\(code.count) chars). "
                        + "The SDK would now hand this to Alipay+ for applyToken."
                } else {
                    smokeTestMessage = "getAuthCode failed: \(error?.localizedDescription ?? "unknown error")"
                }
            }
        }
    }
}

// MARK: - SDK handoff fallback

/// Shown only when `launch()` / `handleAction()` reports an error. It keeps the
/// raw backend parameters visible for debugging and lets the payer retry without
/// ever opening an external browser.
struct PaymentSpecialView: View {
    let payment: PaymentResponse
    var failureMessage: String?
    var onFinished: (Bool) -> Void = { _ in }

    @Environment(\.dismiss) private var dismiss
    @State private var isOpening = false
    @State private var errorText: String?
    @State private var finished = false

    private var isSDK: Bool { payment.requiresClientSDK }

    var body: some View {
        ZStack {
            AppBackground()

            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    header

                    if let failureMessage {
                        InfoNote(
                            icon: "exclamationmark.triangle",
                            text: failureMessage,
                            tint: GoldTheme.danger
                        )
                    }

                    if isSDK {
                        payloadCard
                    } else {
                        redirectCard
                    }

                    detailsCard

                    if let errorText {
                        InfoNote(
                            icon: "xmark.octagon",
                            text: errorText,
                            tint: GoldTheme.danger
                        )
                    }

                    if finished {
                        InfoNote(
                            icon: "checkmark.seal",
                            text: "The Alipay+ page was closed. Your balance has been refreshed; the backend will confirm the payment if it succeeded.",
                            tint: GoldTheme.success
                        )
                    }

                    Button {
                        handoff()
                    } label: {
                        HStack(spacing: 8) {
                            if isOpening {
                                ProgressView()
                                    .controlSize(.small)
                                    .tint(GoldTheme.ink)
                            }
                            Text(isOpening ? "Opening…" : retryTitle)
                        }
                    }
                    .buttonStyle(GoldButtonStyle())
                    .disabled(isOpening || finished)

                    Button("Done") { dismiss() }
                        .buttonStyle(QuietButtonStyle())
                }
                .frame(maxWidth: 620)
                .frame(maxWidth: .infinity)
                .padding(20)
            }
        }
        .navigationTitle("Alipay+ Handoff")
        .navigationBarTitleDisplayMode(.inline)
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 12) {
            ZStack {
                Circle()
                    .fill(GoldTheme.gold.opacity(0.13))
                    .frame(width: 72, height: 72)
                Image(systemName: isSDK ? "puzzlepiece.extension" : "macwindow")
                    .font(.system(size: 30, weight: .semibold))
                    .foregroundColor(GoldTheme.goldBright)
            }

            Text(isSDK ? "The backend returned HANDLE_BY_SDK" : "The backend returned REDIRECT")
                .font(.system(size: 22, weight: .bold, design: .rounded))

            Text(
                isSDK
                    ? "The action is rendered by the Alipay+ SDK inside this app. Retry if the container failed to start."
                    : "The URL is opened by MPPAlipayPlusClient.launch() in the in-app Alipay+ container. It is not sent to Safari."
            )
            .font(.footnote)
            .foregroundColor(.secondary)
            .fixedSize(horizontal: false, vertical: true)
        }
    }

    private var retryTitle: String {
        isSDK ? "Continue in Alipay+" : "Open in Alipay+"
    }

    private var payloadCard: some View {
        GoldCard {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("sdkActionPayload")
                        .font(.system(size: 12, weight: .bold, design: .monospaced))
                        .foregroundColor(.secondary)
                    Spacer()
                    CopyButton(text: payloadText)
                }

                ScrollView {
                    Text(payloadText)
                        .font(.system(size: 11, design: .monospaced))
                        .foregroundColor(.primary.opacity(0.9))
                        .textSelection(.enabled)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                .frame(maxHeight: 240)
                .padding(10)
                .background(Color.black.opacity(0.25), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
        }
    }

    private var redirectCard: some View {
        GoldCard {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    Text("redirectUrl")
                        .font(.system(size: 12, weight: .bold, design: .monospaced))
                        .foregroundColor(.secondary)
                    Spacer()
                    if let redirect = payment.redirectUrl, !redirect.isEmpty {
                        CopyButton(text: redirect, label: "Copy URL")
                    }
                }

                Text(payment.redirectUrl ?? "No redirectUrl was returned.")
                    .font(.system(size: 12, design: .monospaced))
                    .textSelection(.enabled)
                    .fixedSize(horizontal: false, vertical: true)

                if let userAgent = payment.userAgent, !userAgent.isEmpty {
                    DetailRow(label: "User agent", value: userAgent, monospaced: true)
                }

                if let config = payment.acDecodeConfigPrettyJSON {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("acDecodeConfig")
                            .font(.system(size: 12, weight: .bold, design: .monospaced))
                            .foregroundColor(.secondary)

                        ScrollView {
                            Text(config)
                                .font(.system(size: 11, design: .monospaced))
                                .foregroundColor(.primary.opacity(0.9))
                                .textSelection(.enabled)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .frame(maxHeight: 180)
                        .padding(10)
                        .background(Color.black.opacity(0.25), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                }
            }
        }
    }

    private var detailsCard: some View {
        GoldCard {
            VStack(spacing: 12) {
                DetailRow(label: "Backend status", value: payment.status ?? "—", monospaced: true)
                DetailRow(label: "Message", value: payment.message ?? "—")
                DetailRow(label: "Merchant", value: payment.merchantName ?? "—")
                DetailRow(label: "Order amount", value: payment.orderAmount ?? "—")
                DetailRow(label: "Payment request", value: payment.paymentRequestId ?? "—", monospaced: true)
            }
        }
    }

    private func handoff() {
        guard !isOpening else { return }

        errorText = nil
        isOpening = true

        let completion: (AlipayPlusSDK.Outcome) -> Void = { outcome in
            isOpening = false
            switch outcome {
            case .failed(let error):
                errorText = error.localizedDescription
            case .completed, .cancelled:
                finished = true
                onFinished(true)
            }
        }

        if isSDK {
            let payload = payment.sdkActionPayload?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            guard !payload.isEmpty else {
                isOpening = false
                errorText = "No sdkActionPayload was returned. Check the backend log."
                return
            }
            AlipayPlusSDK.handleAction(
                payload: payload,
                title: payment.merchantName ?? "Alipay+",
                completion: completion
            )
        } else {
            let url = payment.redirectUrl?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            guard !url.isEmpty else {
                isOpening = false
                errorText = "No redirectUrl was returned. Check the backend log."
                return
            }
            AlipayPlusSDK.launch(
                url: url,
                userAgent: payment.userAgent,
                acDecodeConfig: payment.acDecodeConfigJSON,
                title: payment.merchantName ?? "Alipay+",
                completion: completion
            )
        }
    }

    private var payloadText: String {
        guard let payload = payment.sdkActionPayload, !payload.isEmpty else {
            return "No sdkActionPayload was returned."
        }
        return JSONBeautifier.prettyPrinted(payload) ?? payload
    }
}
