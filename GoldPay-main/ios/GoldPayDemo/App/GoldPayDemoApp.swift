import SwiftUI

@main
struct GoldPayDemoApp: App {
    @StateObject private var session = AppSession()

    init() {
        AlipayPlusSDK.configure()
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(session)
                .preferredColorScheme(.dark)
                .tint(GoldTheme.goldBright)
        }
    }
}
