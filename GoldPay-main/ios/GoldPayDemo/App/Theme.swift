import SwiftUI

enum GoldTheme {
    static let gold = Color(red: 0.84, green: 0.67, blue: 0.25)
    static let goldBright = Color(red: 0.98, green: 0.83, blue: 0.43)
    static let goldDeep = Color(red: 0.55, green: 0.40, blue: 0.10)
    static let ink = Color(red: 0.07, green: 0.07, blue: 0.09)
    static let inkSoft = Color(red: 0.12, green: 0.12, blue: 0.15)
    static let card = Color(red: 0.12, green: 0.12, blue: 0.145)
    static let cardElevated = Color(red: 0.16, green: 0.16, blue: 0.19)
    static let success = Color(red: 0.30, green: 0.78, blue: 0.50)
    static let danger = Color(red: 0.94, green: 0.38, blue: 0.35)

    static var goldGradient: LinearGradient {
        LinearGradient(
            colors: [goldBright, gold, Color(red: 0.72, green: 0.53, blue: 0.16)],
            startPoint: .topLeading,
            endPoint: .bottomTrailing
        )
    }

    static var heroBackground: LinearGradient {
        LinearGradient(
            colors: [Color(red: 0.16, green: 0.13, blue: 0.08), ink],
            startPoint: .top,
            endPoint: .bottom
        )
    }
}

struct AppBackground: View {
    var body: some View {
        ZStack {
            GoldTheme.ink
            RadialGradient(
                colors: [GoldTheme.gold.opacity(0.16), .clear],
                center: .topTrailing,
                startRadius: 20,
                endRadius: 520
            )
            RadialGradient(
                colors: [Color(red: 0.35, green: 0.24, blue: 0.05).opacity(0.22), .clear],
                center: .bottomLeading,
                startRadius: 30,
                endRadius: 480
            )
        }
        .ignoresSafeArea()
    }
}

enum ValueFormat {
    static func walletBalance(_ value: Decimal?) -> String {
        guard let value else { return "—" }
        let formatter = NumberFormatter()
        formatter.numberStyle = .decimal
        formatter.minimumFractionDigits = 2
        formatter.maximumFractionDigits = 2
        return formatter.string(from: NSDecimalNumber(decimal: value)) ?? "\(value)"
    }

    static func milliseconds(_ duration: TimeInterval) -> String {
        "\(Int((duration * 1000).rounded())) ms"
    }
}
