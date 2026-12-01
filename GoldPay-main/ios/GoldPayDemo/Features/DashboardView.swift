/*
2026-12-01 - CN QR handleAction and callback decode flow.
*/

import SwiftUI

struct DashboardView: View {
    @EnvironmentObject private var session: AppSession

    @State private var showScanner = false
    @State private var scannedCode: String?
    @State private var isProcessing = false
    @State private var paymentDraft: PaymentResponse?
    @State private var pushPayment: PaymentResponse?
    @State private var specialPayment: PaymentResponse?
    @State private var sdkFailureMessage: String?
    @State private var activeAlert: DashboardAlert?
    @State private var showSettings = false
    @State private var showLog = false
    @State private var showTransactions = false
    @State private var showGuide = false
    @State private var showLogoutConfirmation = false
    #if DEBUG
    @State private var didRunLaunchCode = false
    #endif

    var body: some View {
        NavigationStack {
            ZStack {
                AppBackground()

                ScrollView {
                    VStack(alignment: .leading, spacing: 22) {
                        header
                        balanceCard
                        actions
                        activity
                        developerTools
                        sandboxCard
                        footer
                    }
                    .frame(maxWidth: 640)
                    .frame(maxWidth: .infinity)
                    .padding(.horizontal, 20)
                    .padding(.top, 10)
                    .padding(.bottom, 36)
                }
            }
            .toolbar(.hidden, for: .navigationBar)
            .overlay {
                if isProcessing {
                    ProcessingOverlay(message: "Reading the merchant code…")
                }
            }
            .sheet(isPresented: $showScanner, onDismiss: handleScannerDismiss) {
                ScannerView(scannedCode: $scannedCode)
            }
            .sheet(item: $paymentDraft) { draft in
                NavigationStack {
                    PaymentConfirmationView(draft: draft)
                }
                .presentationDragIndicator(.visible)
            }
            .sheet(item: $pushPayment) { payment in
                NavigationStack {
                    PushAmountView(draft: payment)
                }
                .presentationDragIndicator(.visible)
            }
            .sheet(item: $specialPayment) { payment in
                NavigationStack {
                    PaymentSpecialView(
                        payment: payment,
                        failureMessage: sdkFailureMessage
                    ) { finished in
                        guard finished else { return }
                        Task { await session.refreshBalance() }
                    }
                }
                .presentationDragIndicator(.visible)
            }
            .sheet(isPresented: $showSettings) {
                NavigationStack { SettingsView() }
            }
            .sheet(isPresented: $showLog) {
                NavigationStack { NetworkLogView() }
            }
            .sheet(isPresented: $showTransactions) {
                NavigationStack { TransactionHistoryView() }
            }
            .sheet(isPresented: $showGuide) {
                NavigationStack { ClientSDKGuideView() }
            }
            .alert(item: $activeAlert) { alert in
                switch alert {
                case .error(let message):
                    return Alert(
                        title: Text("Could not start payment"),
                        message: Text(message),
                        dismissButton: .cancel(Text("OK"))
                    )
                case .sdkFinished:
                    return Alert(
                        title: Text("Alipay+ flow finished"),
                        message: Text("The in-app Alipay+ page was closed. Your wallet balance has been refreshed; if you completed the payment, the backend will confirm it."),
                        dismissButton: .cancel(Text("OK"))
                    )
                }
            }
            .confirmationDialog("Log out of GoldPay?", isPresented: $showLogoutConfirmation, titleVisibility: .visible) {
                Button("Log out", role: .destructive) {
                    session.logout()
                }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text("Your demo wallet stays on the backend.")
            }
            .onAppear {
                // The entry-code decode callback needs the logged-in session.
                DecodePaymentFlow.shared.session = session
                // CN QR: the SDK's getAuthCode callback needs the same session
                // so it can fetch an authorization code from the backend.
                AuthCodeProvider.shared.session = session
                #if DEBUG
                replayLaunchCodeIfRequested()
                replayScreenshotArguments()
                #endif
            }
        }
    }

    // MARK: - Header

    private var header: some View {
        HStack(spacing: 12) {
            BrandMark(size: 42)

            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 7) {
                    Text("GoldPay")
                        .font(.system(size: 23, weight: .bold, design: .rounded))

                    Text(session.environment.badge)
                        .font(.system(size: 9, weight: .bold, design: .rounded))
                        .tracking(1)
                        .foregroundColor(session.environment == .local ? GoldTheme.goldBright : GoldTheme.success)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 3)
                        .background(
                            Capsule().fill(
                                (session.environment == .local ? GoldTheme.gold : GoldTheme.success).opacity(0.14)
                            )
                        )
                }
                Text("Welcome back, \(session.displayName)")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }

            Spacer()

            Button {
                showLogoutConfirmation = true
            } label: {
                Image(systemName: "rectangle.portrait.and.arrow.right")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(.secondary)
                    .frame(width: 38, height: 38)
                    .background(GoldTheme.card, in: Circle())
                    .overlay(Circle().stroke(Color.white.opacity(0.06), lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Log out")
        }
        .padding(.top, 6)
    }

    // MARK: - Balance

    private var balanceCard: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack {
                Label("Wallet balance", systemImage: "wallet.pass")
                    .font(.subheadline.weight(.semibold))
                    .foregroundColor(GoldTheme.ink.opacity(0.72))

                Spacer()

                Button {
                    Task { await session.refreshBalance() }
                } label: {
                    HStack(spacing: 5) {
                        if session.isRefreshingBalance {
                            ProgressView()
                                .controlSize(.small)
                                .tint(GoldTheme.ink)
                        } else {
                            Image(systemName: "arrow.clockwise")
                        }
                        Text("Refresh")
                    }
                    .font(.caption.weight(.bold))
                    .foregroundColor(GoldTheme.ink.opacity(0.78))
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(Color.white.opacity(0.22), in: Capsule())
                }
                .buttonStyle(.plain)
                .disabled(session.isRefreshingBalance)
            }

            Text(ValueFormat.walletBalance(session.user?.balance))
                .font(.system(size: 38, weight: .black, design: .rounded))
                .foregroundColor(GoldTheme.ink)
                .minimumScaleFactor(0.5)
                .lineLimit(1)

            HStack(alignment: .bottom) {
                VStack(alignment: .leading, spacing: 3) {
                    Text("CUSTOMER ID")
                        .font(.system(size: 9, weight: .bold, design: .rounded))
                        .tracking(1.1)
                        .foregroundColor(GoldTheme.ink.opacity(0.55))
                    Text(session.customerId)
                        .font(.system(size: 13, weight: .semibold, design: .monospaced))
                        .foregroundColor(GoldTheme.ink.opacity(0.82))
                }

                Spacer()

                Text("SANDBOX")
                    .font(.system(size: 10, weight: .black, design: .rounded))
                    .tracking(1)
                    .foregroundColor(GoldTheme.ink.opacity(0.72))
                    .padding(.horizontal, 9)
                    .padding(.vertical, 5)
                    .background(GoldTheme.ink.opacity(0.1), in: Capsule())
            }
        }
        .padding(20)
        .background(GoldTheme.goldGradient, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .stroke(Color.white.opacity(0.28), lineWidth: 1)
        )
        .shadow(color: GoldTheme.gold.opacity(0.22), radius: 24, x: 0, y: 12)
    }

    // MARK: - Actions

    private var actions: some View {
        HStack(spacing: 14) {
            Button {
                AppLog.ui("Scan to Pay tile tapped")
                scannedCode = nil
                showScanner = true
            } label: {
                ActionTile(
                    icon: "qrcode.viewfinder",
                    title: "Scan to Pay",
                    subtitle: "Read a merchant QR code"
                )
            }
            .buttonStyle(.plain)

            NavigationLink {
                PaymentCodeView()
                    .toolbar(.visible, for: .navigationBar)
            } label: {
                ActionTile(
                    icon: "qrcode",
                    title: "My Code",
                    subtitle: "Show a payment code"
                )
            }
            .buttonStyle(.plain)
            .simultaneousGesture(TapGesture().onEnded {
                AppLog.ui("My Code tile tapped")
            })
        }
    }

    // MARK: - Activity

    private var activity: some View {
        ActivitySection()
    }

    // MARK: - Developer tools

    private var developerTools: some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionLabel(text: "Developer tools")

            VStack(spacing: 0) {
                Button {
                    AppLog.ui("Client SDK Guide row tapped")
                    showGuide = true
                } label: {
                    ToolRow(
                        icon: "shippingbox",
                        title: "Client SDK Guide",
                        subtitle: "handleAction, redirects and endpoints"
                    )
                    .padding(.vertical, 12)
                }
                .buttonStyle(.plain)

                divider

                Button {
                    AppLog.ui("Logs row tapped (App & SDK + requests)")
                    showLog = true
                } label: {
                    ToolRow(
                        icon: "list.bullet.rectangle.portrait",
                        title: "Logs",
                        subtitle: "App & SDK behavior trail · raw requests"
                    )
                    .padding(.vertical, 12)
                }
                .buttonStyle(.plain)

                divider

                Button {
                    AppLog.ui("Settings row tapped")
                    showSettings = true
                } label: {
                    ToolRow(
                        icon: "gearshape",
                        title: "Settings",
                        subtitle: "Backend URL and customer ID"
                    )
                    .padding(.vertical, 12)
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 2)
            .background(GoldTheme.card, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .stroke(Color.white.opacity(0.06), lineWidth: 1)
            )
        }
    }

    private var divider: some View {
        Rectangle()
            .fill(Color.white.opacity(0.06))
            .frame(height: 1)
            .padding(.leading, 48)
    }

    // MARK: - Sandbox info

    private var sandboxCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionLabel(text: "Sandbox")

            GoldCard {
                VStack(alignment: .leading, spacing: 12) {
                    DetailRow(label: "Login", value: "admin / password")
                    DetailRow(label: "Customer ID", value: session.customerId, monospaced: true)
                    DetailRow(label: "Backend", value: session.baseURLString, monospaced: true)

                    InfoNote(
                        icon: "network",
                        text: "Scanning calls the live Alipay+ sandbox through your backend. The Mac running the backend needs internet access and a valid sandbox merchant QR code."
                    )
                }
            }
        }
    }

    private var footer: some View {
        Text("GoldPay iOS demo · Talks to the GoldPay backend only")
            .font(.caption2)
            .foregroundColor(.secondary.opacity(0.65))
            .frame(maxWidth: .infinity)
            .padding(.top, 2)
    }

    // MARK: - Flow

    #if DEBUG
    /// Replays a merchant code supplied on the command line, so the CN QR
    /// handshake can be exercised in the Simulator without a camera:
    ///
    ///     xcrun simctl launch booted com.goldpay.demo -openCode "<code>"
    ///
    /// Combine with -demoLogin on a fresh install, or rely on the saved
    /// Keychain session on later launches.
    private func replayLaunchCodeIfRequested() {
        guard !didRunLaunchCode else { return }
        let arguments = ProcessInfo.processInfo.arguments
        guard let index = arguments.firstIndex(of: "-openCode"), arguments.count > index + 1 else { return }

        let code = arguments[index + 1].trimmingCharacters(in: .whitespacesAndNewlines)
        guard !code.isEmpty else { return }

        didRunLaunchCode = true
        AppLog.ui("launch argument -openCode: replaying a \(code.count)-char merchant code")
        Task { await process(code: code) }
    }

    /// Opens a screen straight from a launch argument so a screenshot can be
    /// captured without tapping:
    ///
    ///     xcrun simctl launch booted com.goldpay.demo -showTransactions
    ///     xcrun simctl launch booted com.goldpay.demo -showLogs
    private func replayScreenshotArguments() {
        let arguments = ProcessInfo.processInfo.arguments
        if arguments.contains("-showTransactions") {
            AppLog.ui("launch argument -showTransactions: opening the history sheet")
            showTransactions = true
        }
        if arguments.contains("-showLogs") {
            AppLog.ui("launch argument -showLogs: opening the log sheet")
            showLog = true
        }
    }
    #endif

    private func handleScannerDismiss() {
        guard let code = scannedCode else { return }
        scannedCode = nil
        AppLog.ui("scanner sheet dismissed with a code, processing…")
        Task { await process(code: code) }
    }

    @MainActor
    private func process(code: String) async {
        let trimmed = code.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }

        AppLog.section("SCAN  merchant code → process-qr")
        isProcessing = true
        defer { isProcessing = false }

        do {
            guard let api = session.api else {
                throw APIError.configuration("The backend URL is invalid. Open Settings and set a URL such as http://127.0.0.1:8080.")
            }

            let draft = try await api.processQR(codeValue: trimmed, customerId: session.customerId)
            AppLog.flow(
                "process-qr → status=\(draft.status ?? "nil") "
                    + "codeType=\(draft.codeType ?? "nil") "
                    + "resultCode=\(draft.resultCode ?? "nil") "
                    + "paymentRequestId=\(draft.paymentRequestId ?? "nil") "
                    + "payload=\(draft.sdkActionPayload?.clippedToLog(80) ?? "nil")"
            )

            if draft.requiresRedirect {
                try openRedirectInsideApp(draft)
                return
            }

            if draft.requiresClientSDK {
                try openSDKActionInsideApp(draft)
                return
            }

            if draft.requiresPush {
                guard draft.pushPaymentId != nil else {
                    throw APIError.configuration("The backend prepared a push payment without a paymentId. \(draft.message ?? "")")
                }
                AppLog.flow("push mode: showing GoldPay's amount page for paymentId \(draft.pushPaymentId ?? "?")")
                pushPayment = draft
                return
            }

            guard draft.paymentRequestId != nil else {
                throw APIError.configuration("The backend did not return a paymentRequestId. Status: \(draft.status ?? "unknown"). \(draft.message ?? "")")
            }

            AppLog.flow("showing GoldPay confirmation for order \(draft.paymentRequestId ?? "?")")
            paymentDraft = draft
        } catch {
            AppLog.error("scan flow failed: \(error.localizedDescription)")
            activeAlert = .error(error.localizedDescription)
        }
    }

    /// The backend's redirectUrl is opened by the Alipay+ SDK inside this app.
    /// It is never handed to Safari or another external browser.
    @MainActor
    private func openRedirectInsideApp(_ draft: PaymentResponse) throws {
        let url = draft.redirectUrl?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard !url.isEmpty else {
            throw APIError.configuration("The backend returned REDIRECT without a redirectUrl. Check the backend log for the OPEN_URL result.")
        }

        AppLog.section("SDK  launch Alipay+ container")
        AppLog.sdk(
            "launch() url=\(url.clippedToLog()) userAgent=\(draft.userAgent ?? "nil") "
                + "acDecodeConfig=\(draft.acDecodeConfigJSON ?? "nil") title=\(draft.merchantName ?? "Alipay+")"
        )
        specialPayment = nil
        SDKContainerDiagnostics.startPageProbe()
        AlipayPlusSDK.launch(
            url: url,
            userAgent: draft.userAgent,
            acDecodeConfig: draft.acDecodeConfigJSON,
            title: draft.merchantName ?? "Alipay+"
        ) { outcome in
            SDKContainerDiagnostics.stopPageProbe()
            switch outcome {
            case .failed(let error):
                AppLog.error("launch completed with failure: \(error.localizedDescription)")
                self.sdkFailureMessage = "The Alipay+ page could not be opened: \(error.localizedDescription)"
                self.specialPayment = draft
            case .completed, .cancelled:
                let closedHow: String
                if case .cancelled = outcome { closedHow = "user closed" } else { closedHow = "completed" }
                AppLog.sdk("launch container closed (\(closedHow))")
                Task { await session.refreshBalance() }
                // The entry-code decode flow already showed the real payment result
                // in its own cashier, so the generic "flow finished" alert is noise.
                if DecodePaymentFlow.shared.didHandlePaymentInDecode {
                    AppLog.flow("payment was completed inside decode; skipping generic finished alert")
                    DecodePaymentFlow.shared.clearHandledPaymentFlag()
                } else {
                    activeAlert = .sdkFinished
                }
            }
        }

        // The entry-code decode handshake lives inside the SDK's WKWebView.
        // Log what user scripts and message handlers the container actually
        // installed, and dump the full injected script sources to Documents so
        // a dead confirm button can be told apart from a broken JS bridge.
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) {
            SDKContainerDiagnostics.logContainerState(tag: "after-launch+1.5s")
            SDKContainerDiagnostics.dumpInjectedScripts(tag: "after-launch")
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 6.0) {
            SDKContainerDiagnostics.logContainerState(tag: "after-launch+6s")
        }
    }

    /// HANDLE_BY_SDK actions are started with the same SDK, using the payload
    /// returned by the backend instead of a URL.
    @MainActor
    private func openSDKActionInsideApp(_ draft: PaymentResponse) throws {
        let payload = draft.sdkActionPayload?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard !payload.isEmpty else {
            throw APIError.configuration("The backend returned HANDLE_BY_SDK without an sdkActionPayload. Check the backend log for the Alipay+ response.")
        }

        AppLog.section("SDK  run sdkActionPayload")
        AppLog.sdk(
            "scan path → handleAction() codeType=\(draft.codeType ?? "nil") "
                + "resultCode=\(draft.resultCode ?? "nil") "
                + "payload=\(payload.clippedToLog()) title=\(draft.merchantName ?? "Alipay+")"
        )
        specialPayment = nil
        AlipayPlusSDK.handleAction(
            payload: payload,
            title: draft.merchantName ?? "Alipay+"
        ) { outcome in
            switch outcome {
            case .failed(let error):
                AppLog.error("handleAction failed: \(error.localizedDescription)")
                self.sdkFailureMessage = "The Alipay+ action could not be started: \(error.localizedDescription)"
                self.specialPayment = draft
            case .completed, .cancelled:
                AppLog.sdk("handleAction container closed")
                Task { await session.refreshBalance() }
                activeAlert = .sdkFinished
            }
        }

        DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) {
            SDKContainerDiagnostics.logContainerState(tag: "after-action+1.5s")
        }
    }
}

private enum DashboardAlert: Identifiable {
    case error(String)
    case sdkFinished

    var id: String {
        switch self {
        case .error(let message): return "error-\(message)"
        case .sdkFinished: return "sdk-finished"
        }
    }
}