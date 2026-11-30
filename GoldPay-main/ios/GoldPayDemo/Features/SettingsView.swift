import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var session: AppSession
    @Environment(\.dismiss) private var dismiss

    @State private var baseURL = ""
    @State private var customerID = ""
    @State private var environment: BackendEnvironment = .local
    @State private var lastEnvironment: BackendEnvironment = .local
    @State private var draftURLs: [BackendEnvironment: String] = [:]
    @State private var isTesting = false
    @State private var testResult: String?
    @State private var testSucceeded = false
    @State private var validationError: String?
    @State private var loaded = false

    var body: some View {
        ZStack {
            AppBackground()

            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    connectionCard
                    identityCard
                    aboutCard

                    if let validationError {
                        ErrorBanner(message: validationError)
                    }
                }
                .frame(maxWidth: 620)
                .frame(maxWidth: .infinity)
                .padding(20)
            }
        }
        .navigationTitle("Settings")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarLeading) {
                Button("Cancel") { dismiss() }
            }
            ToolbarItem(placement: .navigationBarTrailing) {
                Button("Save") { save() }
                    .fontWeight(.semibold)
            }
        }
        .onAppear {
            guard !loaded else { return }
            loaded = true
            environment = session.environment
            lastEnvironment = session.environment
            draftURLs = [
                .local: session.savedURL(for: .local),
                .server: session.savedURL(for: .server)
            ]
            baseURL = session.savedURL(for: session.environment)
            if baseURL.isEmpty { baseURL = session.baseURLString }
            customerID = session.customerId
        }
        .onChange(of: environment) { selected in
            draftURLs[lastEnvironment] = baseURL
            lastEnvironment = selected
            baseURL = draftURLs[selected] ?? session.savedURL(for: selected)
            if baseURL.isEmpty, selected == .local {
                baseURL = BackendEnvironment.local.defaultURL
            }
            testResult = nil
            validationError = nil
        }
    }

    // MARK: - Cards

    private var connectionCard: some View {
        GoldCard {
            VStack(alignment: .leading, spacing: 14) {
                Text("Backend connection")
                    .font(.headline)

                Picker("Environment", selection: $environment) {
                    ForEach(BackendEnvironment.allCases) { option in
                        Text(option.title).tag(option)
                    }
                }
                .pickerStyle(.segmented)

                Text(environment.hint)
                    .font(.footnote)
                    .foregroundColor(.secondary)
                    .fixedSize(horizontal: false, vertical: true)

                TextField(environment == .local ? BackendEnvironment.local.defaultURL : "https://your-server", text: $baseURL)
                    .keyboardType(.URL)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .foregroundColor(.primary)
                    .padding(13)
                    .background(inputBackground)

                HStack(spacing: 10) {
                    Button {
                        testConnection()
                    } label: {
                        HStack(spacing: 7) {
                            if isTesting {
                                ProgressView()
                                    .controlSize(.small)
                                    .tint(GoldTheme.goldBright)
                            } else {
                                Image(systemName: "bolt.horizontal")
                            }
                            Text(isTesting ? "Testing…" : "Test connection")
                        }
                    }
                    .buttonStyle(QuietButtonStyle())
                    .disabled(isTesting)

                    if environment == .local {
                        Button("Use localhost") {
                            baseURL = BackendEnvironment.local.defaultURL
                            testResult = nil
                        }
                        .buttonStyle(.plain)
                        .font(.caption.weight(.semibold))
                        .foregroundColor(.secondary)
                    }
                }

                if let testResult {
                    HStack(alignment: .top, spacing: 8) {
                        Image(systemName: testSucceeded ? "checkmark.circle.fill" : "xmark.circle.fill")
                            .font(.footnote)
                        Text(testResult)
                            .font(.footnote)
                            .fixedSize(horizontal: false, vertical: true)
                        Spacer(minLength: 0)
                    }
                    .foregroundColor(testSucceeded ? GoldTheme.success : GoldTheme.danger)
                    .padding(10)
                    .background(
                        (testSucceeded ? GoldTheme.success : GoldTheme.danger).opacity(0.09),
                        in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                    )
                }

                Text("Health check: GET /actuator/health")
                    .font(.system(size: 11, design: .monospaced))
                    .foregroundColor(.secondary.opacity(0.75))
            }
        }
    }

    private var identityCard: some View {
        GoldCard {
            VStack(alignment: .leading, spacing: 14) {
                Text("Wallet identity")
                    .font(.headline)

                Text("Sent as customerId when processing a merchant QR or requesting payment codes.")
                    .font(.footnote)
                    .foregroundColor(.secondary)
                    .fixedSize(horizontal: false, vertical: true)

                TextField(AppSession.defaultCustomerID, text: $customerID)
                    .keyboardType(.numbersAndPunctuation)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .foregroundColor(.primary)
                    .padding(13)
                    .background(inputBackground)

                InfoNote(
                    icon: "person.crop.circle",
                    text: "The backend seeds one wallet: customer 12344321 for the admin / password login."
                )
            }
        }
    }

    private var aboutCard: some View {
        GoldCard {
            VStack(alignment: .leading, spacing: 12) {
                Text("About this demo")
                    .font(.headline)

                DetailRow(label: "App", value: "GoldPayDemo 1.0")
                DetailRow(label: "Transport", value: "HTTP · no RSA signing")
                DetailRow(label: "Client SDK", value: "Not bundled")

                Text("This app calls the selected GoldPay Spring Boot backend directly. The web demo signs requests for Alipay+, but the current backend does not enforce those headers, so the iOS demo omits them.")
                    .font(.footnote)
                    .foregroundColor(.secondary)
                    .fixedSize(horizontal: false, vertical: true)

                Text("Private keys from the backend configuration are intentionally not embedded in this app.")
                    .font(.caption)
                    .foregroundColor(.secondary.opacity(0.8))
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private var inputBackground: some View {
        RoundedRectangle(cornerRadius: 12, style: .continuous)
            .fill(Color.white.opacity(0.055))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .stroke(Color.white.opacity(0.08), lineWidth: 1)
            )
    }

    // MARK: - Actions

    private func testConnection() {
        validationError = nil
        testResult = nil

        guard let api = APIClient(baseURLString: baseURL) else {
            testSucceeded = false
            testResult = "Enter a valid URL, for example http://127.0.0.1:8080."
            return
        }

        isTesting = true
        Task {
            let started = Date()
            do {
                let health = try await api.health()
                testSucceeded = true
                testResult = "Backend reachable — \(health.status ?? "UP") (\(ValueFormat.milliseconds(Date().timeIntervalSince(started))))."
            } catch {
                testSucceeded = false
                testResult = error.localizedDescription
            }
            isTesting = false
        }
    }

    private func save() {
        validationError = nil

        let trimmedURL = baseURL.trimmingCharacters(in: .whitespacesAndNewlines)
        if environment == .server && trimmedURL.isEmpty {
            validationError = "Enter the deployed server URL, for example https://goldpay.example.com."
            return
        }
        guard APIClient(baseURLString: AppSession.normalizedURL(trimmedURL)) != nil else {
            validationError = "Enter a valid backend URL, for example http://127.0.0.1:8080."
            return
        }

        let trimmedCustomer = customerID.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedCustomer.isEmpty else {
            validationError = "Customer ID cannot be empty."
            return
        }

        guard session.selectEnvironment(environment, url: trimmedURL) else {
            validationError = "Enter a valid backend URL, for example http://127.0.0.1:8080."
            return
        }
        session.customerId = trimmedCustomer
        // The active backend may have changed, so read the wallet it hosts.
        Task { await session.refreshBalance() }
        dismiss()
    }
}
