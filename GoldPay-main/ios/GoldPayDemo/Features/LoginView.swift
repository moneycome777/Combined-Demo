import SwiftUI

struct LoginView: View {
    @EnvironmentObject private var session: AppSession

    @State private var username = "admin"
    @State private var password = "password"
    @State private var showSettings = false
    @FocusState private var focusedField: Field?

    private enum Field {
        case username, password
    }

    var body: some View {
        ZStack {
            AppBackground()

            ScrollView {
                VStack(spacing: 24) {
                    header
                    loginCard
                    demoNote
                    settingsButton
                }
                .frame(maxWidth: 520)
                .frame(maxWidth: .infinity)
                .padding(.horizontal, 24)
                .padding(.top, 54)
                .padding(.bottom, 36)
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .sheet(isPresented: $showSettings) {
            NavigationStack {
                SettingsView()
            }
        }
    }

    private var header: some View {
        VStack(spacing: 14) {
            BrandMark(size: 78)

            VStack(spacing: 6) {
                Text("GoldPay")
                    .font(.system(size: 42, weight: .black, design: .serif))
                    .foregroundStyle(GoldTheme.goldGradient)

                Text("Alipay+ wallet sandbox")
                    .font(.system(size: 13, weight: .semibold, design: .rounded))
                    .tracking(1.6)
                    .textCase(.uppercase)
                    .foregroundColor(.secondary)
            }
        }
    }

    private var loginCard: some View {
        GoldCard {
            VStack(alignment: .leading, spacing: 18) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Sign in")
                        .font(.system(size: 24, weight: .bold, design: .rounded))
                    Text("Use the demo wallet seeded in the local Spring Boot backend.")
                        .font(.footnote)
                        .foregroundColor(.secondary)
                }

                VStack(alignment: .leading, spacing: 8) {
                    fieldLabel("Username")
                    TextField("admin", text: $username)
                        .textContentType(.username)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .submitLabel(.next)
                        .focused($focusedField, equals: .username)
                        .onSubmit { focusedField = .password }
                        .foregroundColor(.primary)
                        .padding(14)
                        .background(inputBackground)
                }

                VStack(alignment: .leading, spacing: 8) {
                    fieldLabel("Password")
                    SecureField("password", text: $password)
                        .textContentType(.password)
                        .submitLabel(.go)
                        .focused($focusedField, equals: .password)
                        .onSubmit(signIn)
                        .foregroundColor(.primary)
                        .padding(14)
                        .background(inputBackground)
                }

                if let error = session.loginError, !error.isEmpty {
                    ErrorBanner(message: error)
                }

                Button(action: signIn) {
                    HStack(spacing: 9) {
                        if session.isLoggingIn {
                            ProgressView()
                                .progressViewStyle(CircularProgressViewStyle(tint: GoldTheme.ink))
                        }
                        Text(session.isLoggingIn ? "Signing in…" : "Sign in")
                    }
                }
                .buttonStyle(GoldButtonStyle())
                .disabled(!canSubmit || session.isLoggingIn)
                .opacity(canSubmit && !session.isLoggingIn ? 1 : 0.55)
                .padding(.top, 2)
            }
        }
    }

    private var demoNote: some View {
        InfoNote(
            icon: "person.crop.circle.badge.checkmark",
            text: "Demo account: admin / password · Wallet customer ID \(session.customerId)."
        )
    }

    private var settingsButton: some View {
        Button {
            showSettings = true
        } label: {
            HStack(spacing: 8) {
                Image(systemName: "gearshape")
                Text("Backend: \(session.baseURLString)")
                    .lineLimit(1)
                    .truncationMode(.middle)
            }
            .font(.caption)
            .foregroundColor(.secondary)
            .padding(.horizontal, 14)
            .padding(.vertical, 9)
            .background(Color.white.opacity(0.05), in: Capsule())
        }
        .buttonStyle(.plain)
    }

    private var canSubmit: Bool {
        !username.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !password.isEmpty
    }

    private var inputBackground: some View {
        RoundedRectangle(cornerRadius: 12, style: .continuous)
            .fill(Color.white.opacity(0.055))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .stroke(Color.white.opacity(0.08), lineWidth: 1)
            )
    }

    private func fieldLabel(_ text: String) -> some View {
        Text(text)
            .font(.caption.weight(.semibold))
            .foregroundColor(.secondary)
    }

    private func signIn() {
        AppLog.ui("Sign in button tapped")
        focusedField = nil
        Task {
            await session.login(username: username, password: password)
        }
    }
}
