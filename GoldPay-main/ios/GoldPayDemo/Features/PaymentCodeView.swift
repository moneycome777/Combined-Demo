import SwiftUI
import UIKit

struct PaymentCodeView: View {
    @EnvironmentObject private var session: AppSession
    @State private var codes: [PaymentCodeResponse.PaymentCodeInfo] = []
    @State private var currentIndex = 0
    @State private var secondsRemaining = 30
    @State private var isLoading = true
    @State private var errorMessage: String?
    @State private var statusLine: String?
    @State private var paymentDetected = false
    @State private var sessionID = UUID()
    @State private var showLog = false
    @State private var copiedCode = false

    private let rotationSeconds = 30
    private let batchSize = 5

    var body: some View {
        ZStack {
            AppBackground()

            ScrollView {
                VStack(spacing: 18) {
                    if isLoading {
                        loadingCard
                    } else if let errorMessage {
                        errorCard(errorMessage)
                    } else if let code = currentCode {
                        codeCard(code)

                        if paymentDetected {
                            Button {
                                dismiss()
                            } label: {
                                Text("Done")
                            }
                            .buttonStyle(GoldButtonStyle())
                        }
                    } else {
                        GoldCard {
                            EmptyStateView(
                                icon: "qrcode",
                                title: "No code available",
                                message: "The backend returned an empty code list. Generate a new code to try again."
                            )
                        }
                    }

                    if !isLoading, errorMessage == nil, !codes.isEmpty {
                        footerNotes
                    }
                }
                .frame(maxWidth: 560)
                .frame(maxWidth: .infinity)
                .padding(20)
            }
        }
        .navigationTitle("My Code")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.visible, for: .navigationBar)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button {
                    refresh()
                } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .disabled(isLoading)
                .accessibilityLabel("Generate a new payment code")
            }
        }
        .task(id: sessionID) {
            await runSession()
        }
        .sheet(isPresented: $showLog) {
            NavigationStack { NetworkLogView() }
        }
    }

    @Environment(\.dismiss) private var dismiss

    // MARK: - Derived state

    private var currentCode: PaymentCodeResponse.PaymentCodeInfo? {
        guard codes.indices.contains(currentIndex) else { return nil }
        return codes[currentIndex]
    }

    private var isExhausted: Bool {
        !codes.isEmpty && currentIndex == codes.count - 1 && secondsRemaining <= 0 && !paymentDetected
    }

    private var countdownFraction: CGFloat {
        guard !isExhausted else { return 0 }
        return CGFloat(min(max(secondsRemaining, 0), rotationSeconds)) / CGFloat(rotationSeconds)
    }

    // MARK: - Cards

    private var loadingCard: some View {
        GoldCard {
            VStack(spacing: 14) {
                ProgressView()
                    .progressViewStyle(CircularProgressViewStyle(tint: GoldTheme.goldBright))
                    .scaleEffect(1.2)
                Text("Requesting payment codes")
                    .font(.headline)
                Text("Your backend is calling the Alipay+ sandbox. This can take a few seconds.")
                    .font(.footnote)
                    .foregroundColor(.secondary)
                    .multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 22)
        }
    }

    private func errorCard(_ message: String) -> some View {
        GoldCard {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 10) {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .foregroundColor(GoldTheme.danger)
                    Text("Could not generate a code")
                        .font(.headline)
                }

                Text(shortened(message))
                    .font(.footnote)
                    .foregroundColor(.secondary)
                    .textSelection(.enabled)

                InfoNote(
                    icon: "server.rack",
                    text: "Make sure the backend is running and can reach the Alipay+ sandbox. The full response is in the API Log."
                )

                HStack(spacing: 10) {
                    Button("Try Again") { refresh() }
                        .buttonStyle(QuietButtonStyle())
                    Button("Open API Log") { showLog = true }
                        .buttonStyle(QuietButtonStyle())
                    Spacer()
                }
            }
        }
    }

    private func codeCard(_ code: PaymentCodeResponse.PaymentCodeInfo) -> some View {
        VStack(spacing: 16) {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 3) {
                    Text("PAYMENT CODE")
                        .font(.system(size: 10, weight: .bold, design: .rounded))
                        .tracking(1.5)
                        .foregroundColor(.black.opacity(0.45))
                    Text("Show this to the cashier")
                        .font(.system(size: 18, weight: .bold, design: .rounded))
                        .foregroundColor(.black)
                }

                Spacer()

                countdownBadge
            }

            ZStack {
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .fill(Color.white)

                CodeImageView(value: code.paymentCode, style: .qr)
                    .frame(width: 235, height: 235)

                BrandMark(size: 40)
                    .padding(7)
                    .background(Color.white, in: Circle())
            }
            .frame(height: 265)
            .accessibilityLabel("Payment QR code")

            CodeImageView(value: code.paymentCode, style: .barcode)
                .frame(height: 54)
                .frame(maxWidth: .infinity)
                .padding(.horizontal, 8)

            HStack(spacing: 10) {
                Text(code.paymentCode)
                    .font(.system(size: 12, weight: .semibold, design: .monospaced))
                    .foregroundColor(.black.opacity(0.65))
                    .lineLimit(1)
                    .truncationMode(.middle)

                Spacer()

                Button {
                    UIPasteboard.general.string = code.paymentCode
                    copiedCode = true
                    DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) {
                        copiedCode = false
                    }
                } label: {
                    Label(copiedCode ? "Copied" : "Copy", systemImage: copiedCode ? "checkmark" : "doc.on.doc")
                        .font(.caption.weight(.semibold))
                        .foregroundColor(GoldTheme.goldDeep)
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 4)

            HStack(spacing: 6) {
                ForEach(codes.indices, id: \.self) { index in
                    Circle()
                        .fill(index == currentIndex ? GoldTheme.goldDeep : Color.black.opacity(0.12))
                        .frame(width: index == currentIndex ? 8 : 6, height: index == currentIndex ? 8 : 6)
                }

                Spacer()

                Text("\(min(currentIndex + 1, codes.count)) / \(codes.count)")
                    .font(.system(size: 11, weight: .semibold, design: .rounded))
                    .foregroundColor(.black.opacity(0.4))
            }
            .padding(.horizontal, 4)

            statusArea
        }
        .padding(20)
        .background(Color.white, in: RoundedRectangle(cornerRadius: 26, style: .continuous))
        .shadow(color: .black.opacity(0.35), radius: 26, x: 0, y: 12)
    }

    private var countdownBadge: some View {
        HStack(spacing: 7) {
            Circle()
                .trim(from: 0, to: countdownFraction)
                .stroke(GoldTheme.goldDeep, style: StrokeStyle(lineWidth: 3, lineCap: .round))
                .frame(width: 18, height: 18)
                .rotationEffect(.degrees(-90))

            Text(isExhausted ? "Expired" : "\(max(secondsRemaining, 0))s")
                .font(.system(size: 12, weight: .bold, design: .rounded))
                .foregroundColor(.black.opacity(0.62))
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(Color.black.opacity(0.045), in: Capsule())
    }

    @ViewBuilder
    private var statusArea: some View {
        if paymentDetected {
            HStack(spacing: 8) {
                Image(systemName: "checkmark.seal.fill")
                    .foregroundColor(GoldTheme.success)
                Text(statusLine ?? "Payment received")
                    .font(.footnote.weight(.semibold))
                    .foregroundColor(GoldTheme.success)
                Spacer()
            }
            .padding(10)
            .background(GoldTheme.success.opacity(0.1), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        } else if isExhausted {
            VStack(spacing: 10) {
                Text("This batch has expired.")
                    .font(.footnote.weight(.semibold))
                    .foregroundColor(.black.opacity(0.6))
                Button("Generate new code") { refresh() }
                    .buttonStyle(GoldButtonStyle())
            }
        } else {
            HStack(spacing: 8) {
                Circle()
                    .fill(GoldTheme.goldDeep.opacity(0.55))
                    .frame(width: 6, height: 6)
                Text(statusLine ?? "Waiting for the merchant to scan…")
                    .font(.footnote)
                    .foregroundColor(.black.opacity(0.52))
                Spacer()
            }
        }
    }

    private var footerNotes: some View {
        VStack(alignment: .leading, spacing: 10) {
            InfoNote(
                icon: "clock.arrow.circlepath",
                text: "Codes rotate every 30 seconds, five per batch. Requesting a new batch calls the Alipay+ sandbox again."
            )
            InfoNote(
                icon: "person.text.rectangle",
                text: "Customer ID \(session.customerId) · region MY · POST /api/payment/generate"
            )
            InfoNote(
                icon: "waveform.path.ecg",
                text: "Status polling is best-effort. This demo backend looks up paymentMethodId, so a generated code may stay pending even after a merchant completes the payment. Check the backend logs for the authoritative result."
            )
        }
    }

    // MARK: - Session lifecycle

    @MainActor
    private func runSession() async {
        codes = []
        currentIndex = 0
        secondsRemaining = rotationSeconds
        errorMessage = nil
        statusLine = nil
        paymentDetected = false
        isLoading = true

        guard let api = session.api else {
            errorMessage = "The backend URL is invalid. Open Settings and enter a URL such as http://127.0.0.1:8080."
            isLoading = false
            return
        }

        do {
            let response = try await api.generatePaymentCode(
                customerId: session.customerId,
                region: "MY",
                quantity: batchSize
            )
            guard !Task.isCancelled else { return }

            if let result = response.result,
               let resultCode = result.resultCode,
               !["SUCCESS", "S"].contains(resultCode.uppercased()) {
                errorMessage = result.resultMessage ?? "The backend rejected the code request (code \(resultCode))."
                isLoading = false
                return
            }

            let generated = response.paymentCodeInfoList ?? []
            guard !generated.isEmpty else {
                errorMessage = "The backend returned success but no paymentCodeInfoList."
                isLoading = false
                return
            }

            codes = generated
            isLoading = false
            await runDisplayLoop()
        } catch is CancellationError {
            return
        } catch {
            guard !Task.isCancelled else { return }
            errorMessage = error.localizedDescription
            isLoading = false
        }
    }

    @MainActor
    private func runDisplayLoop() async {
        while !Task.isCancelled && !paymentDetected {
            for remaining in stride(from: rotationSeconds, through: 1, by: -1) {
                if Task.isCancelled || paymentDetected { return }

                secondsRemaining = remaining

                if remaining % 5 == 0 {
                    await pollStatus()
                    if Task.isCancelled || paymentDetected { return }
                }

                try? await Task.sleep(nanoseconds: 1_000_000_000)
            }

            if Task.isCancelled || paymentDetected { return }

            secondsRemaining = 0

            if currentIndex + 1 < codes.count {
                currentIndex += 1
                secondsRemaining = rotationSeconds
                statusLine = nil
            } else {
                return
            }
        }
    }

    @MainActor
    private func pollStatus() async {
        guard let code = currentCode?.paymentCode, let api = session.api else { return }

        do {
            let response = try await api.paymentStatus(paymentMethodId: code)
            guard !Task.isCancelled, let result = response.result else { return }

            if result.succeeded {
                paymentDetected = true
                statusLine = "Payment received — refreshing your balance."
                await session.refreshBalance()
            } else if result.failed {
                statusLine = result.resultMessage ?? "Payment failed."
            }
        } catch {
            // Status polling is best-effort; a transient failure must not hide the code.
        }
    }

    private func refresh() {
        guard !isLoading else { return }
        isLoading = true
        errorMessage = nil
        codes = []
        currentIndex = 0
        secondsRemaining = rotationSeconds
        paymentDetected = false
        statusLine = nil
        copiedCode = false
        sessionID = UUID()
    }

    private func shortened(_ message: String) -> String {
        message.count > 700 ? String(message.prefix(700)) + "…" : message
    }
}
