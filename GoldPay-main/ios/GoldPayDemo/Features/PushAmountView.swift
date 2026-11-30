import SwiftUI

/// GoldPay-hosted amount page for push mode.
///
/// `userInitiatedPay` already decoded the scanned code and returned the merchant
/// and currency; the payer types the amount here, then the app calls pushPayment.
/// The final result arrives later (notifyPushPayment), so the page polls the local
/// ledger and offers inquiryPushPayment while it waits.
struct PushAmountView: View {
    let draft: PaymentResponse

    @EnvironmentObject private var session: AppSession
    @Environment(\.dismiss) private var dismiss

    @State private var amount: String
    @State private var payAmount: String
    @State private var isSending = false
    @State private var status: PushPaymentStatus?
    @State private var errorMessage: String?
    @State private var pollTask: Task<Void, Never>?

    init(draft: PaymentResponse) {
        self.draft = draft
        _amount = State(initialValue: draft.paymentAmountValue ?? draft.payToAmountValue ?? "")
        _payAmount = State(initialValue: draft.payToAmountValue ?? "")
    }

    private var paymentCurrency: String { draft.paymentCurrency ?? "" }
    private var walletCurrency: String { draft.payToCurrency ?? draft.paymentCurrency ?? "" }
    private var needsWalletAmount: Bool {
        !paymentCurrency.isEmpty && !walletCurrency.isEmpty
            && paymentCurrency.uppercased() != walletCurrency.uppercased()
    }

    var body: some View {
        ZStack {
            AppBackground()

            ScrollView {
                VStack(spacing: 20) {
                    header

                    if let status {
                        statusCard(status)
                    } else {
                        amountCard
                        detailsCard
                        if let errorMessage {
                            ErrorBanner(message: errorMessage)
                        }
                        sendButton
                    }

                    InfoNote(
                        icon: "arrow.up.forward.app",
                        text: "Sending calls POST /api/payments/push → Alipay+ pushPayment. The wallet is debited only when notifyPushPayment (or inquiryPushPayment) reports SUCCESS."
                    )
                }
                .padding(20)
            }
        }
        .navigationTitle(status == nil ? "Enter Amount" : "Push Payment")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarLeading) {
                Button(status == nil ? "Cancel" : "Close") {
                    pollTask?.cancel()
                    dismiss()
                }
            }
        }
        .onDisappear { pollTask?.cancel() }
    }

    private var header: some View {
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

            Text("PUSH PAYMENT")
                .font(.system(size: 10, weight: .bold, design: .rounded))
                .tracking(1.5)
                .foregroundColor(.secondary)

            StatusPill(text: status?.status ?? "PUSH_READY", color: GoldTheme.goldBright)
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 6)
    }

    private var amountCard: some View {
        VStack(spacing: 12) {
            Text(draft.pushAmountEditable ? "AMOUNT TO PAY" : "ORDER AMOUNT")
                .font(.system(size: 10, weight: .bold, design: .rounded))
                .tracking(1.5)
                .foregroundColor(.secondary)

            HStack(alignment: .firstTextBaseline, spacing: 8) {
                if draft.pushAmountEditable {
                    TextField("0.00", text: $amount)
                        .keyboardType(.decimalPad)
                        .multilineTextAlignment(.center)
                        .font(.system(size: 38, weight: .black, design: .rounded))
                        .foregroundColor(GoldTheme.goldBright)
                } else {
                    Text(amount.isEmpty ? "—" : amount)
                        .font(.system(size: 38, weight: .black, design: .rounded))
                        .foregroundColor(GoldTheme.goldBright)
                }
                if !paymentCurrency.isEmpty {
                    Text(paymentCurrency)
                        .font(.system(size: 18, weight: .bold, design: .rounded))
                        .foregroundColor(.secondary)
                }
            }

            if let min = draft.minAmountValue, let max = draft.maxAmountValue {
                Text("Allowed: \(min) – \(max) \(paymentCurrency)")
                    .font(.footnote)
                    .foregroundColor(.secondary)
            } else if let min = draft.minAmountValue {
                Text("Minimum: \(min) \(paymentCurrency)")
                    .font(.footnote)
                    .foregroundColor(.secondary)
            } else if let max = draft.maxAmountValue {
                Text("Maximum: \(max) \(paymentCurrency)")
                    .font(.footnote)
                    .foregroundColor(.secondary)
            }

            if needsWalletAmount {
                VStack(spacing: 6) {
                    Text("WALLET AMOUNT (\(walletCurrency))")
                        .font(.system(size: 10, weight: .bold, design: .rounded))
                        .tracking(1.2)
                        .foregroundColor(.secondary)
                    TextField("0.00", text: $payAmount)
                        .keyboardType(.decimalPad)
                        .multilineTextAlignment(.center)
                        .font(.system(size: 20, weight: .semibold, design: .rounded))
                        .foregroundColor(GoldTheme.goldBright)
                }
                .padding(.top, 4)
            }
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
                DetailRow(label: "Merchant", value: draft.merchantName ?? "—")
                if let order = draft.orderAmount {
                    DetailRow(label: "Order amount", value: order)
                }
                if let rate = draft.exchangeRate {
                    DetailRow(label: "Exchange rate", value: rate)
                }
                DetailRow(label: "Payment request", value: draft.paymentRequestId ?? "—", monospaced: true)
                DetailRow(label: "paymentId", value: draft.pushPaymentId ?? "—", monospaced: true)
                if let expiry = draft.paymentExpiryTime {
                    DetailRow(label: "Expires", value: expiry, monospaced: true)
                }
            }
        }
    }

    private var sendButton: some View {
        Button(action: send) {
            HStack(spacing: 9) {
                if isSending {
                    ProgressView()
                        .progressViewStyle(CircularProgressViewStyle(tint: GoldTheme.ink))
                }
                Text(isSending ? "Sending pushPayment…" : "Send pushPayment")
            }
        }
        .buttonStyle(GoldButtonStyle())
        .disabled(isSending || draft.pushPaymentId == nil)
        .opacity(draft.pushPaymentId == nil ? 0.5 : 1)
    }

    private func statusCard(_ status: PushPaymentStatus) -> some View {
        VStack(spacing: 16) {
            GoldCard {
                VStack(spacing: 12) {
                    DetailRow(label: "Status", value: status.status ?? "—", monospaced: true)
                    if let value = status.amount {
                        DetailRow(label: "Amount", value: "\(value) \(status.currency ?? paymentCurrency)")
                    }
                    if let code = status.result?.resultCode {
                        DetailRow(
                            label: "Alipay+ result",
                            value: "\(code) \(status.result?.resultStatus ?? "")",
                            monospaced: true
                        )
                    }
                    if let message = status.message {
                        DetailRow(label: "Message", value: message)
                    }
                    if let time = status.paymentTime {
                        DetailRow(label: "paymentTime", value: time, monospaced: true)
                    }
                    DetailRow(label: "paymentId", value: status.paymentId ?? draft.pushPaymentId ?? "—", monospaced: true)
                }
            }

            if status.isPending {
                Button(action: inquire) {
                    HStack(spacing: 9) {
                        if isSending {
                            ProgressView()
                                .progressViewStyle(CircularProgressViewStyle(tint: GoldTheme.ink))
                        }
                        Text("Check with Alipay+")
                    }
                }
                .buttonStyle(GoldButtonStyle())
                .disabled(isSending)

                Text("Waiting for notifyPushPayment. This page checks the ledger every 2 seconds; use the portal to simulate Alipay+'s callback.")
                    .font(.footnote)
                    .foregroundColor(.secondary)
                    .multilineTextAlignment(.center)
            } else {
                Button("Done") {
                    pollTask?.cancel()
                    dismiss()
                }
                .buttonStyle(GoldButtonStyle())
            }
        }
    }

    @MainActor
    private func send() {
        guard !isSending else { return }
        guard let paymentId = draft.pushPaymentId, !paymentId.isEmpty else {
            errorMessage = "The backend did not return a paymentId for this push payment."
            return
        }

        let typed = amount.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let typedValue = Decimal(string: typed), typedValue > 0 else {
            errorMessage = "Enter an amount greater than zero."
            return
        }
        if let min = draft.minAmountValue, let minValue = Decimal(string: min), typedValue < minValue {
            errorMessage = "Amount must be at least \(min) \(paymentCurrency)."
            return
        }
        if let max = draft.maxAmountValue, let maxValue = Decimal(string: max), typedValue > maxValue {
            errorMessage = "Amount must be at most \(max) \(paymentCurrency)."
            return
        }

        var walletAmount: String?
        if needsWalletAmount {
            let typedWallet = payAmount.trimmingCharacters(in: .whitespacesAndNewlines)
            guard let walletValue = Decimal(string: typedWallet), walletValue > 0 else {
                errorMessage = "Enter the wallet amount in \(walletCurrency)."
                return
            }
            walletAmount = typedWallet
        }

        errorMessage = nil
        isSending = true
        AppLog.flow("pushPayment start paymentId=\(paymentId) amount=\(typed) \(paymentCurrency)");

        Task {
            defer { isSending = false }
            do {
                guard let api = session.api else {
                    throw APIError.configuration("The backend URL is invalid. Open Settings and set a URL such as http://127.0.0.1:8080.")
                }
                let result = try await api.confirmPushPayment(
                    paymentId: paymentId,
                    paymentRequestId: draft.paymentRequestId,
                    customerId: session.customerId,
                    amount: typed,
                    currency: paymentCurrency.isEmpty ? nil : paymentCurrency,
                    payAmount: walletAmount
                )
                AppLog.flow(
                    "pushPayment response: status=\(result.status ?? "nil") "
                        + "message=\(result.message ?? "nil")"
                )
                withAnimation(.easeInOut(duration: 0.2)) {
                    status = result
                }
                record(result, typedAmount: typed)
                if result.isSuccess {
                    await session.refreshBalance()
                } else if result.isPending {
                    startPolling(paymentId: paymentId)
                }
            } catch {
                AppLog.error("pushPayment failed: \(error.localizedDescription)")
                errorMessage = error.localizedDescription
            }
        }
    }

    @MainActor
    private func inquire() {
        guard !isSending, let paymentId = draft.pushPaymentId else { return }
        isSending = true
        Task {
            defer { isSending = false }
            do {
                guard let api = session.api else { return }
                let updated = try await api.inquirePushPayment(paymentId: paymentId)
                AppLog.flow("inquiryPushPayment: status=\(updated.status ?? "nil")")
                withAnimation(.easeInOut(duration: 0.2)) {
                    status = updated
                }
                record(updated)
                if updated.isSuccess {
                    await session.refreshBalance()
                }
            } catch {
                AppLog.error("inquiryPushPayment failed: \(error.localizedDescription)")
                errorMessage = error.localizedDescription
            }
        }
    }

    /// Mirrors the payment into the on-device history, which survives the
    /// in-memory H2 reset when the backend restarts.
    @MainActor
    private func record(_ status: PushPaymentStatus, typedAmount: String? = nil) {
        guard let paymentId = status.paymentId ?? draft.pushPaymentId, !paymentId.isEmpty else { return }

        let value = status.amount ?? typedAmount ?? amount
        let currency = status.currency ?? paymentCurrency
        let amountText = currency.isEmpty ? value : "\(value) \(currency)"

        let record = TransactionRecord(
            id: paymentId,
            date: Date(),
            merchantName: draft.merchantName ?? "Merchant",
            amount: amountText,
            status: (status.status ?? "PENDING").uppercased(),
            kind: .push,
            paymentRequestId: status.paymentRequestId ?? draft.paymentRequestId,
            transactionId: status.transactionId,
            paymentId: paymentId,
            orderAmount: draft.orderAmount,
            exchangeRate: draft.exchangeRate,
            note: status.isFailed ? status.message : nil
        )
        TransactionHistory.shared.upsert(record)
        AppLog.flow("transaction history: \(record.status) \(record.amount) — \(record.merchantName)")
    }

    private func startPolling(paymentId: String) {
        pollTask?.cancel()
        pollTask = Task {
            for _ in 0..<30 {
                try? await Task.sleep(nanoseconds: 2_000_000_000)
                if Task.isCancelled { return }
                guard let api = session.api else { return }
                guard let current = try? await api.pushPaymentStatus(paymentId: paymentId) else { continue }
                if current.isPending { continue }
                await MainActor.run {
                    withAnimation(.easeInOut(duration: 0.2)) {
                        status = current
                    }
                    record(current)
                }
                if current.isSuccess {
                    await session.refreshBalance()
                }
                return
            }
        }
    }
}
