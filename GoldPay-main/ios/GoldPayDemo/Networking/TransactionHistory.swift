import Foundation

/// One payment the app completed, kept on the device.
///
/// The demo backend runs H2 in memory with `ddl-auto=create`, so
/// `TRANSACTION_INFO` is dropped and recreated on every backend restart and a
/// server-side list would go blank each time. The device copy survives that.
/// The entity does generate one row per payment now
/// (`@GeneratedValue(strategy = IDENTITY)`), so moving this page onto a
/// `GET /api/wallet/transactions` endpoint later is a small change if server
/// truth is wanted instead.
struct TransactionRecord: Codable, Identifiable, Hashable {
    enum Kind: String, Codable {
        case qr      // scanQRPayment
        case push    // pushPayment in push mode
        case decode  // entry-code payment from inside the Alipay+ container

        var label: String {
            switch self {
            case .qr: return "QR payment"
            case .push: return "Push payment"
            case .decode: return "Entry code"
            }
        }

        var icon: String {
            switch self {
            case .qr: return "qrcode.viewfinder"
            case .push: return "arrow.up.forward.app"
            case .decode: return "link"
            }
        }
    }

    let id: String
    /// Kept from the first time the payment was seen, so a pending payment
    /// that later succeeds does not jump to the top of the list.
    var date: Date
    let merchantName: String
    var amount: String
    var status: String
    let kind: Kind
    let paymentRequestId: String?
    let transactionId: String?
    let paymentId: String?
    let orderAmount: String?
    let exchangeRate: String?
    var note: String?

    var succeeded: Bool {
        let value = status.uppercased()
        return value == "SUCCESS" || value == "S"
    }

    var pending: Bool {
        let value = status.uppercased()
        return value == "PENDING" || value == "PAYMENT_IN_PROCESS" || value == "PUSH_READY"
    }

    var failed: Bool {
        !succeeded && !pending
    }
}

/// Newest-first payment log persisted as JSON in Application Support.
@MainActor
final class TransactionHistory: ObservableObject {
    static let shared = TransactionHistory()

    @Published private(set) var records: [TransactionRecord] = []

    private let fileURL: URL
    private let encoder: JSONEncoder
    private let decoder: JSONDecoder

    private init() {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        self.encoder = encoder

        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        self.decoder = decoder

        let directory = FileManager.default
            .urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("GoldPay", isDirectory: true)
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        fileURL = directory.appendingPathComponent("transactions.json")

        load()
    }

    /// Inserts a record, or replaces the one with the same id so a pending
    /// push payment updates in place when the notify lands.
    func upsert(_ record: TransactionRecord) {
        if let index = records.firstIndex(where: { $0.id == record.id }) {
            var merged = record
            merged.date = records[index].date
            records[index] = merged
        } else {
            records.append(record)
        }
        records.sort { $0.date > $1.date }
        save()
    }

    func clear() {
        records.removeAll()
        save()
        AppLog.ui("transaction history cleared")
    }

    private func load() {
        guard let data = try? Data(contentsOf: fileURL),
              let decoded = try? decoder.decode([TransactionRecord].self, from: data) else {
            return
        }
        records = decoded.sorted { $0.date > $1.date }
        AppLog.ui("transaction history loaded: \(records.count) record(s)")
    }

    private func save() {
        guard let data = try? encoder.encode(records) else {
            AppLog.error("transaction history: could not encode \(records.count) record(s)")
            return
        }
        do {
            try data.write(to: fileURL, options: .atomic)
        } catch {
            AppLog.error("transaction history: write failed: \(error.localizedDescription)")
        }
    }
}
