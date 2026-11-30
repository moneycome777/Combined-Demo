import SwiftUI
import UIKit

/// Dashboard entry point: a single row that opens the payment log.
@MainActor
struct ActivitySection: View {
    @ObservedObject private var history = TransactionHistory.shared

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionLabel(text: "Activity")

            NavigationLink {
                TransactionHistoryView()
                    .toolbar(.visible, for: .navigationBar)
            } label: {
                ToolRow(
                    icon: "clock.arrow.circlepath",
                    title: "Transactions",
                    subtitle: subtitle
                )
                .padding(.horizontal, 16)
                .padding(.vertical, 13)
                .background(GoldTheme.card, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 20, style: .continuous)
                        .stroke(Color.white.opacity(0.06), lineWidth: 1)
                )
            }
            .buttonStyle(.plain)
            .simultaneousGesture(TapGesture().onEnded {
                AppLog.ui("Transactions row tapped")
            })
        }
    }

    private var subtitle: String {
        guard let latest = history.records.first else { return "No payments recorded yet" }
        let count = history.records.count
        return "\(count) payment\(count == 1 ? "" : "s") · last \(latest.amount)"
    }
}

@MainActor
struct TransactionHistoryView: View {
    @ObservedObject private var history = TransactionHistory.shared

    @State private var showClearConfirmation = false

    var body: some View {
        ZStack {
            AppBackground()

            if history.records.isEmpty {
                EmptyStateView(
                    icon: "clock.arrow.circlepath",
                    title: "No transactions yet",
                    message: "Payments you complete in this app appear here, with the amount, merchant and Alipay+ ids."
                )
                .padding(20)
            } else {
                list
            }
        }
        .navigationTitle("Transactions")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button {
                    showClearConfirmation = true
                } label: {
                    Image(systemName: "trash")
                }
                .disabled(history.records.isEmpty)
            }
        }
        .confirmationDialog(
            "Clear all recorded transactions?",
            isPresented: $showClearConfirmation,
            titleVisibility: .visible
        ) {
            Button("Clear history", role: .destructive) {
                history.clear()
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("This only clears the copy stored on this device.")
        }
    }

    private var list: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 16) {
                ForEach(grouped, id: \.day) { group in
                    VStack(alignment: .leading, spacing: 8) {
                        SectionLabel(text: dayLabel(group.day))

                        ForEach(group.records) { record in
                            NavigationLink {
                                TransactionDetailView(record: record)
                                    .toolbar(.visible, for: .navigationBar)
                            } label: {
                                TransactionRow(record: record)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
            .padding(16)
        }
    }

    private var grouped: [(day: Date, records: [TransactionRecord])] {
        let calendar = Calendar.current
        let byDay = Dictionary(grouping: history.records) { calendar.startOfDay(for: $0.date) }
        return byDay
            .map { (day: $0.key, records: $0.value.sorted { $0.date > $1.date }) }
            .sorted { $0.day > $1.day }
    }

    private func dayLabel(_ day: Date) -> String {
        let calendar = Calendar.current
        if calendar.isDateInToday(day) { return "Today" }
        if calendar.isDateInYesterday(day) { return "Yesterday" }
        return day.formatted(date: .abbreviated, time: .omitted)
    }
}

private struct TransactionRow: View {
    let record: TransactionRecord

    var body: some View {
        HStack(spacing: 12) {
            ZStack {
                Circle()
                    .fill(record.tint.opacity(0.14))
                    .frame(width: 38, height: 38)
                Image(systemName: record.kind.icon)
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(record.tint)
            }

            VStack(alignment: .leading, spacing: 3) {
                Text(record.merchantName)
                    .font(.subheadline.weight(.semibold))
                    .foregroundColor(.primary)
                    .lineLimit(1)

                HStack(spacing: 5) {
                    Text(record.kind.label)
                    Text("·")
                    Text(record.date.formatted(date: .omitted, time: .shortened))
                }
                .font(.caption2)
                .foregroundColor(.secondary)
            }

            Spacer(minLength: 8)

            VStack(alignment: .trailing, spacing: 5) {
                Text(record.amount)
                    .font(.system(size: 14, weight: .bold, design: .rounded))
                    .foregroundColor(.primary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)

                StatusPill(text: record.status, color: record.tint)
            }
        }
        .padding(14)
        .background(GoldTheme.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .stroke(Color.white.opacity(0.055), lineWidth: 1)
        )
        .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}

private struct TransactionDetailView: View {
    let record: TransactionRecord

    var body: some View {
        ZStack {
            AppBackground()

            ScrollView {
                VStack(spacing: 18) {
                    header
                    details
                    ids
                    if let note = record.note, !note.isEmpty {
                        InfoNote(icon: "exclamationmark.bubble", text: note, tint: record.tint)
                    }
                }
                .padding(20)
            }
        }
        .navigationTitle("Transaction")
        .navigationBarTitleDisplayMode(.inline)
    }

    private var header: some View {
        VStack(spacing: 10) {
            ZStack {
                Circle()
                    .fill(record.tint.opacity(0.12))
                    .frame(width: 76, height: 76)
                Image(systemName: record.kind.icon)
                    .font(.system(size: 31, weight: .semibold))
                    .foregroundColor(record.tint)
            }

            Text(record.merchantName)
                .font(.system(size: 21, weight: .bold, design: .rounded))
                .multilineTextAlignment(.center)

            Text(record.amount)
                .font(.system(size: 32, weight: .black, design: .rounded))
                .foregroundColor(record.tint)
                .minimumScaleFactor(0.55)
                .lineLimit(1)

            StatusPill(text: record.status, color: record.tint)
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 6)
    }

    private var details: some View {
        GoldCard {
            VStack(spacing: 12) {
                DetailRow(label: "Date", value: record.date.formatted(date: .abbreviated, time: .standard))
                DetailRow(label: "Type", value: record.kind.label)
                DetailRow(label: "Status", value: record.status, monospaced: true)
                if let orderAmount = record.orderAmount {
                    DetailRow(label: "Order amount", value: orderAmount)
                }
                if let exchangeRate = record.exchangeRate {
                    DetailRow(label: "Exchange rate", value: exchangeRate)
                }
            }
        }
    }

    private var ids: some View {
        GoldCard {
            VStack(spacing: 12) {
                if let value = record.paymentRequestId {
                    DetailRow(label: "paymentRequestId", value: value, monospaced: true)
                }
                if let value = record.transactionId {
                    DetailRow(label: "transactionId", value: value, monospaced: true)
                }
                if let value = record.paymentId {
                    DetailRow(label: "paymentId", value: value, monospaced: true)
                }

                HStack {
                    Spacer()
                    CopyButton(text: copyableText, label: "Copy details")
                }
            }
        }
    }

    private var copyableText: String {
        var lines = [
            "merchant: \(record.merchantName)",
            "amount: \(record.amount)",
            "status: \(record.status)",
            "type: \(record.kind.label)",
            "date: \(record.date.formatted(date: .abbreviated, time: .standard))"
        ]
        if let value = record.paymentRequestId { lines.append("paymentRequestId: \(value)") }
        if let value = record.transactionId { lines.append("transactionId: \(value)") }
        if let value = record.paymentId { lines.append("paymentId: \(value)") }
        if let value = record.orderAmount { lines.append("orderAmount: \(value)") }
        if let value = record.exchangeRate { lines.append("exchangeRate: \(value)") }
        if let value = record.note, !value.isEmpty { lines.append("note: \(value)") }
        return lines.joined(separator: "\n")
    }
}

private extension TransactionRecord {
    var tint: Color {
        if succeeded { return GoldTheme.success }
        if pending { return GoldTheme.goldBright }
        return GoldTheme.danger
    }
}
