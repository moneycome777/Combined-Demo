import SwiftUI

struct RootView: View {
    @EnvironmentObject private var session: AppSession

    var body: some View {
        Group {
            if session.isRestoringSession {
                SessionRestoreView()
                    .transition(.opacity)
            } else if session.isAuthenticated, session.user != nil {
                DashboardView()
                    .transition(.opacity)
            } else {
                LoginView()
                    .transition(.opacity)
            }
        }
        .animation(.easeInOut(duration: 0.25), value: session.isAuthenticated)
        .onAppear {
            #if DEBUG
            // Simulator helper: sign in without touching the screen, so a
            // repeatable run can start with
            //   xcrun simctl launch booted com.goldpay.demo -demoLogin
            if ProcessInfo.processInfo.arguments.contains("-demoLogin"),
               !session.isAuthenticated,
               !session.isLoggingIn {
                AppLog.ui("launch argument -demoLogin: signing in with the seeded demo wallet")
                Task { await session.login(username: "admin", password: "password") }
            }
            #endif
        }
    }
}

/// Shown for the moment it takes to re-validate the Keychain login, so a
/// relaunch does not flash the password screen at a payer who is still signed in.
private struct SessionRestoreView: View {
    var body: some View {
        ZStack {
            AppBackground()

            VStack(spacing: 14) {
                BrandMark(size: 54)
                ProgressView()
                    .tint(GoldTheme.goldBright)
                Text("Restoring your GoldPay session…")
                    .font(.callout)
                    .foregroundColor(.secondary)
            }
        }
    }
}
