import Foundation

struct NetworkLogEntry: Identifiable {
    let id = UUID()
    let date: Date
    let method: String
    let url: String
    let requestBody: String?
    let statusCode: Int?
    let responseBody: String?
    let errorMessage: String?
    let duration: TimeInterval

    var isSuccess: Bool {
        errorMessage == nil && (statusCode ?? 500) < 400
    }

    var path: String {
        guard let url = URL(string: url) else { return url }
        return url.path.isEmpty ? "/" : url.path
    }

    var summary: String {
        var lines = [
            "\(method) \(url)",
            "Status: \(statusCode.map(String.init) ?? "—")",
            "Duration: \(Int(duration * 1000)) ms"
        ]
        if let requestBody { lines.append("Request:\n\(requestBody)") }
        if let responseBody { lines.append("Response:\n\(responseBody)") }
        if let errorMessage { lines.append("Error:\n\(errorMessage)") }
        return lines.joined(separator: "\n\n")
    }
}

@MainActor
final class NetworkLog: ObservableObject {
    static let shared = NetworkLog()

    @Published private(set) var entries: [NetworkLogEntry] = []

    private let maximumEntries = 100

    private init() {}

    func record(_ entry: NetworkLogEntry) {
        entries.insert(entry, at: 0)
        if entries.count > maximumEntries {
            entries.removeLast(entries.count - maximumEntries)
        }
    }

    func clear() {
        entries.removeAll()
    }
}
