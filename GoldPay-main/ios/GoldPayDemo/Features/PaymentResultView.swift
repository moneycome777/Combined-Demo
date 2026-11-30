import SwiftUI

struct PaymentResultView: View {
    let response: QRPayResponse
    var onDone: () -> Void
    var onRetry: (() -> Void)?

    private var succeeded: Bool { response.succeeded }
    private var accent: Color { succeeded ? GoldTheme.success : GoldTheme.danger }

    var body: some View {
        VStack(spacing: 22) {
            statusHeader
            detailsCard

            if succeeded {
                InfoNote(
                    icon: "checkmark.seal",
                    text: "The wallet balance was refreshed and the backend sent the payment notification.",
                    tint: GoldTheme.success
                )
            }

            VStack(spacing: 10) {
                Button("Done", action: onDone)
                    .buttonStyle(GoldButtonStyle())

                if !succeeded, let onRetry {
                    Button("Try Again", action: onRetry)
                        .buttonStyle(QuietButtonStyle())
                }
            }
        }
    }

    private var statusHeader: some View {
        VStack(spacing: 14) {
            ZStack {
                Circle()
                    .fill(accent.opacity(0.13))
                    .frame(width: 94, height: 94)
                Image(systemName: succeeded ? "checkmark" : "xmark")
                    .font(.system(size: 38, weight: .bold))
                    .foregroundColor(accent)
            }

            VStack(spacing: 8) {
                Text(succeeded ? "Payment successful" : "Payment not completed")
                    .font(.system(size: 24, weight: .bold, design: .rounded))
                    .multilineTextAlignment(.center)

                if let amount = response.payToAmount ?? response.orderAmount, !amount.isEmpty {
                    Text(amount)
                        .font(.system(size: 31, weight: .black, design: .rounded))
                        .foregroundColor(succeeded ? GoldTheme.goldBright : .primary)
                        .multilineTextAlignment(.center)
                        .minimumScaleFactor(0.6)
                        .lineLimit(2)
                }

                if !succeeded, let message = response.failureMessage {
                    Text(message)
                        .font(.footnote)
                        .foregroundColor(GoldTheme.danger)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 8)
                }
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 4)
    }

    private var detailsCard: some View {
        GoldCard {
            VStack(spacing: 12) {
                DetailRow(label: "Payment result", value: response.paymentResult ?? "—")
                DetailRow(label: "Paid amount", value: response.payToAmount ?? "—")
                DetailRow(label: "Order amount", value: response.orderAmount ?? "—")
                DetailRow(label: "Exchange rate", value: response.exchangeRate ?? "—")

                if let discount = response.discount, !discount.isEmpty {
                    DetailRow(label: "Alipay+ discount", value: discount)
                }

                DetailRow(label: "Payment ID", value: response.paymentId ?? "—", monospaced: true)

                if let time = response.paymentTime, !time.isEmpty {
                    DetailRow(label: "Payment time", value: time, monospaced: true)
                }

                if let customer = response.customerId, !customer.isEmpty {
                    DetailRow(label: "Customer", value: customer, monospaced: true)
                }

                DetailRow(
                    label: "Result code",
                    value: response.result?.resultCode ?? (succeeded ? "SUCCESS" : "FAILED"),
                    monospaced: true
                )
            }
        }
    }
}
