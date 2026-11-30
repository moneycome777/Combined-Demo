import SwiftUI

struct PaymentConfirmationView: View {
    let draft: PaymentResponse

    /// Called once when the view is closed. `true` means `/scanQRPayment` returned a
    /// successful result and the user acknowledged it. The decode flow uses this to
    /// know when to complete the SDK callback; the dashboard sheet ignores it.
    var onFinish: ((Bool) -> Void)?

    @EnvironmentObject private var session: AppSession
    @Environment(\.dismiss) private var dismiss

    @State private var isPaying = false
    @State private var response: QRPayResponse?
    @State private var errorMessage: String?

    var body: some View {
        ZStack {
            AppBackground()

            ScrollView {
                if let response {
                    PaymentResultView(
                        response: response,
                        onDone: { finishPayment(succeeded: response.succeeded) },
                        onRetry: {
                            withAnimation(.easeInOut(duration: 0.2)) {
                                self.response = nil
                                self.errorMessage = nil
                            }
                        }
                    )
                    .padding(.horizontal, 20)
                    .padding(.vertical, 24)
                } else {
                    summary
                        .padding(20)
                }
            }
        }
        .navigationTitle(response == nil ? "Confirm Payment" : "Payment Result")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarLeading) {
                if response == nil {
                    Button("Cancel") { finishPayment(succeeded: false) }
                }
            }
        }
    }

    private var summary: some View {
        VStack(spacing: 20) {
            merchantHeader
            amountCard
            detailsCard

            if let errorMessage {
                ErrorBanner(message: errorMessage)
            }

            Button(action: pay) {
                HStack(spacing: 9) {
                    if isPaying {
                        ProgressView()
                            .progressViewStyle(CircularProgressViewStyle(tint: GoldTheme.ink))
                    }
                    Text(isPaying ? "Processing payment…" : "Confirm & Pay")
                }
            }
            .buttonStyle(GoldButtonStyle())
            .disabled(isPaying || draft.paymentRequestId == nil)
            .opacity(draft.paymentRequestId == nil ? 0.5 : 1)

            InfoNote(
                icon: "arrow.down.left.arrow.up.right",
                text: "Confirming calls POST /api/payments/scanQRPayment and debits the customer wallet on the backend."
            )
        }
    }

    private var merchantHeader: some View {
        VStack(spacing: 10) {
            ZStack {
                Circle()
                    .fill(GoldTheme.gold.opacity(0.12))
                    .frame(width: 76, height: 76)
                Image(systemName: "storefront")
                    .font(.system(size: 31, weight: .semibold))
                    .foregroundColor(GoldTheme.goldBright)
            }

            Text(draft.merchantName ?? "Merchant")
                .font(.system(size: 22, weight: .bold, design: .rounded))
                .multilineTextAlignment(.center)

            Text("PAYMENT REQUEST")
                .font(.system(size: 10, weight: .bold, design: .rounded))
                .tracking(1.5)
                .foregroundColor(.secondary)

            if let status = draft.status {
                StatusPill(text: status, color: GoldTheme.success)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 6)
    }

    private var amountCard: some View {
        VStack(spacing: 6) {
            Text("TOTAL TO PAY")
                .font(.system(size: 10, weight: .bold, design: .rounded))
                .tracking(1.5)
                .foregroundColor(.secondary)

            Text(draft.totalToPay ?? draft.orderAmount ?? "—")
                .font(.system(size: 33, weight: .black, design: .rounded))
                .foregroundColor(GoldTheme.goldBright)
                .multilineTextAlignment(.center)
                .minimumScaleFactor(0.55)
                .lineLimit(2)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 20)
        .padding(.horizontal, 16)
        .background(GoldTheme.card, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .stroke(GoldTheme.gold.opacity(0.18), lineWidth: 1)
        )
    }

    private var detailsCard: some View {
        GoldCard {
            VStack(spacing: 12) {
                DetailRow(label: "Order amount", value: draft.orderAmount ?? "—")
                DetailRow(label: "Exchange rate", value: draft.exchangeRate ?? "—")
                DetailRow(label: "Alipay+ discount", value: draft.alipayDiscount ?? "—")
                DetailRow(label: "Payment request", value: draft.paymentRequestId ?? "—", monospaced: true)
                if let transactionID = draft.transactionId {
                    DetailRow(label: "Transaction", value: transactionID, monospaced: true)
                }
            }
        }
    }

    @MainActor
    private func finishPayment(succeeded: Bool) {
        AppLog.flow("confirmation closing (succeeded=\(succeeded))")
        dismiss()
        onFinish?(succeeded)
    }

    @MainActor
    private func pay() {
        guard !isPaying else { return }
        AppLog.ui("payment confirmation: Confirm & Pay tapped")
        guard let paymentRequestID = draft.paymentRequestId, !paymentRequestID.isEmpty else {
            AppLog.error("cannot pay: draft has no paymentRequestId")
            errorMessage = "The backend did not return a paymentRequestId, so this payment cannot be completed."
            return
        }

        errorMessage = nil
        isPaying = true
        AppLog.flow("scanQRPayment start paymentRequestId=\(paymentRequestID)")

        Task {
            defer { isPaying = false }

            do {
                guard let api = session.api else {
                    throw APIError.configuration("The backend URL is invalid. Open Settings and set a URL such as http://127.0.0.1:8080.")
                }

                let result = try await api.completeQRPayment(paymentRequestId: paymentRequestID)
                AppLog.flow(
                    "scanQRPayment done: succeeded=\(result.succeeded) "
                        + "paymentResult=\(result.paymentResult ?? "nil") paymentId=\(result.paymentId ?? "nil")"
                )
                record(result, paymentRequestID: paymentRequestID)
                withAnimation(.easeInOut(duration: 0.2)) {
                    response = result
                }

                if result.succeeded {
                    await session.refreshBalance()
                }
            } catch {
                AppLog.error("scanQRPayment failed: \(error.localizedDescription)")
                errorMessage = error.localizedDescription
            }
        }
    }

    @MainActor
    private func record(_ result: QRPayResponse, paymentRequestID: String) {
        let amountText: String = {
            if let total = draft.totalToPay, !total.isEmpty { return total }
            if let value = result.payToAmount {
                let currency = draft.payToCurrency ?? draft.paymentCurrency ?? ""
                return currency.isEmpty ? value : "\(value) \(currency)"
            }
            return result.orderAmount ?? draft.orderAmount ?? "—"
        }()

        let record = TransactionRecord(
            id: paymentRequestID,
            date: Date(),
            merchantName: draft.merchantName ?? "Merchant",
            amount: amountText,
            status: result.succeeded ? "SUCCESS" : "FAILED",
            // The decode flow passes an onFinish callback; the dashboard sheet does not.
            kind: onFinish == nil ? .qr : .decode,
            paymentRequestId: paymentRequestID,
            transactionId: draft.transactionId,
            paymentId: result.paymentId,
            orderAmount: draft.orderAmount,
            exchangeRate: result.exchangeRate ?? draft.exchangeRate,
            note: result.succeeded ? nil : result.failureMessage
        )
        TransactionHistory.shared.upsert(record)
        AppLog.flow("transaction history: \(record.status) \(record.amount) — \(record.merchantName)")
    }
}
