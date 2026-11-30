import Foundation
import Security

/// Backend environments the demo can talk to. The app has exactly one base URL
/// at a time, so every endpoint (`process-qr`, `push`, `authCode`, balance…)
/// follows the selected environment — there is no per-endpoint branching.
enum BackendEnvironment: String, CaseIterable, Identifiable {
    case local
    case server

    var id: String { rawValue }

    var title: String {
        switch self {
        case .local: return "Local"
        case .server: return "Server"
        }
    }

    var badge: String {
        switch self {
        case .local: return "LOCAL"
        case .server: return "SERVER"
        }
    }

    var defaultURL: String {
        switch self {
        case .local: return AppSession.defaultBaseURL
        case .server: return ""
        }
    }

    var hint: String {
        switch self {
        case .local:
            return "Spring Boot on this Mac. Simulator uses 127.0.0.1; a physical iPhone needs the Mac's LAN IP."
        case .server:
            return "Your deployed backend. Enter its base URL without a trailing path, for example https://goldpay.example.com."
        }
    }
}

@MainActor
final class AppSession: ObservableObject {
    static let defaultBaseURL = "http://127.0.0.1:8080"
    static let defaultCustomerID = "12344321"

    @Published var user: LoginResponse.User?
    @Published var isAuthenticated = false
    @Published var isLoggingIn = false
    @Published var loginError: String?
    @Published var isRefreshingBalance = false

    /// True while the saved demo login is being re-validated against the backend
    /// at launch. RootView shows a progress screen instead of flashing LoginView.
    @Published private(set) var isRestoringSession = false

    @Published private(set) var environment: BackendEnvironment = .local
    /// Saved URL per environment, so switching back and forth never loses one.
    @Published private(set) var environmentURLs: [BackendEnvironment: String] = [:]

    @Published var baseURLString: String {
        didSet { UserDefaults.standard.set(baseURLString, forKey: Keys.baseURL) }
    }

    @Published var customerId: String {
        didSet { UserDefaults.standard.set(customerId, forKey: Keys.customerId) }
    }

    private struct Credentials {
        let username: String
        let password: String
    }

    /// Kept in memory for the balance refresh and session restore; the same pair
    /// is stored in the Keychain so a relaunch does not ask for the password again.
    private var credentials: Credentials?

    private enum Keys {
        static let baseURL = "goldpay.baseURL"
        static let customerId = "goldpay.customerId"
        static let environment = "goldpay.environment"
        static let localURL = "goldpay.localURL"
        static let serverURL = "goldpay.serverURL"
    }

    init() {
        let defaults = UserDefaults.standard
        let savedEnvironment = BackendEnvironment(rawValue: defaults.string(forKey: Keys.environment) ?? "") ?? .local
        // Earlier builds stored one URL. Adopt it as the current environment's URL
        // so an existing install keeps pointing where it did before.
        let legacyURL = defaults.string(forKey: Keys.baseURL)

        var urls: [BackendEnvironment: String] = [:]
        urls[.local] = defaults.string(forKey: Keys.localURL)
            ?? (savedEnvironment == .local ? legacyURL : nil)
            ?? BackendEnvironment.local.defaultURL
        urls[.server] = defaults.string(forKey: Keys.serverURL)
            ?? (savedEnvironment == .server ? legacyURL : nil)
            ?? BackendEnvironment.server.defaultURL
        environmentURLs = urls

        var initialEnvironment = savedEnvironment
        if (urls[initialEnvironment] ?? "").isEmpty {
            initialEnvironment = .local
        }
        environment = initialEnvironment
        baseURLString = urls[initialEnvironment] ?? Self.defaultBaseURL
        customerId = defaults.string(forKey: Keys.customerId) ?? Self.defaultCustomerID

        applyLaunchArguments()

        // A demo payer should not have to sign in again after every payment or
        // app relaunch (the Alipay+ container can earn the app a fresh process).
        // Restore the last session immediately and confirm it in the background.
        if let saved = CredentialStore.load() {
            credentials = Credentials(username: saved.username, password: saved.password)
            user = LoginResponse.User(username: saved.username, balance: nil)
            isAuthenticated = true
            isRestoringSession = true
            AppLog.ui("session restore: found a saved login for \(saved.username)")
            Task { await restoreSavedSession(saved) }
        }
    }

    /// `-env local|server` and `-baseURL <url>` are DEBUG-only overrides for
    /// scripts. They apply to this launch only and never overwrite the saved choice.
    private func applyLaunchArguments() {
        #if DEBUG
        let arguments = ProcessInfo.processInfo.arguments

        if let index = arguments.firstIndex(of: "-env"), arguments.count > index + 1,
           let requested = BackendEnvironment(rawValue: arguments[index + 1].lowercased()) {
            let url = environmentURLs[requested] ?? ""
            if url.isEmpty {
                AppLog.error("launch argument -env \(requested.rawValue) ignored: no saved URL for it")
            } else {
                environment = requested
                baseURLString = url
                AppLog.ui("launch argument -env \(requested.rawValue): backend \(url)")
            }
        }

        if let index = arguments.firstIndex(of: "-baseURL"), arguments.count > index + 1 {
            let raw = arguments[index + 1].trimmingCharacters(in: .whitespacesAndNewlines)
            let normalized = Self.normalizedURL(raw)
            if APIClient(baseURLString: normalized) != nil {
                baseURLString = normalized
                AppLog.ui("launch argument -baseURL: backend \(normalized)")
            } else {
                AppLog.error("launch argument -baseURL ignored: '\(raw)' is not a valid URL")
            }
        }
        #endif
    }

    var api: APIClient? {
        APIClient(baseURLString: baseURLString)
    }

    // MARK: - Environments

    func savedURL(for environment: BackendEnvironment) -> String {
        environmentURLs[environment] ?? ""
    }

    /// Saves the URL for `environment`, makes it active, and points every request
    /// at it. Returns false when the URL is not usable.
    @discardableResult
    func selectEnvironment(_ environment: BackendEnvironment, url: String) -> Bool {
        let normalized = Self.normalizedURL(url)
        guard APIClient(baseURLString: normalized) != nil else { return false }

        environmentURLs[environment] = normalized
        UserDefaults.standard.set(normalized, forKey: Self.key(for: environment))
        self.environment = environment
        UserDefaults.standard.set(environment.rawValue, forKey: Keys.environment)
        baseURLString = normalized
        AppLog.ui("backend environment -> \(environment.rawValue) (\(normalized))")
        return true
    }

    static func normalizedURL(_ raw: String) -> String {
        var value = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if !value.lowercased().hasPrefix("http://") && !value.lowercased().hasPrefix("https://") {
            value = "http://" + value
        }
        while value.hasSuffix("/") {
            value.removeLast()
        }
        return value
    }

    private static func key(for environment: BackendEnvironment) -> String {
        switch environment {
        case .local: return Keys.localURL
        case .server: return Keys.serverURL
        }
    }

    var displayName: String {
        user?.username ?? "Guest"
    }

    func login(username: String, password: String) async {
        guard !isLoggingIn else { return }

        loginError = nil
        guard let api else {
            loginError = "The backend URL is invalid. Open Settings and enter a URL such as http://127.0.0.1:8080."
            AppLog.error("login aborted: invalid base URL '\(baseURLString)'")
            return
        }

        AppLog.net("login start user=\(username) backend=\(baseURLString)")
        isLoggingIn = true
        defer { isLoggingIn = false }

        do {
            let response = try await api.login(username: username, password: password)
            if response.success, let user = response.user {
                self.user = user
                self.isAuthenticated = true
                self.credentials = Credentials(username: username, password: password)
                CredentialStore.save(username: username, password: password)
                AppLog.net("login ok: user=\(user.username) balance=\(String(describing: user.balance)) customer=\(customerId)")
            } else {
                self.loginError = response.message ?? "Invalid username or password."
                AppLog.error("login rejected: \(response.message ?? "no message")")
            }
        } catch {
            loginError = error.localizedDescription
            AppLog.error("login failed: \(error.localizedDescription)")
        }
    }

    /// Re-validates the Keychain login once at launch. A rejected password clears
    /// the saved login; an unreachable backend keeps it, so a sleeping Mac does
    /// not turn into a forced sign-in.
    private func restoreSavedSession(_ saved: CredentialStore.SavedCredentials) async {
        defer { isRestoringSession = false }
        guard let api else { return }

        do {
            let response = try await api.login(username: saved.username, password: saved.password)
            if response.success, let user = response.user {
                self.user = user
                AppLog.net("session restored: user=\(user.username) balance=\(String(describing: user.balance))")
            } else {
                AppLog.error("saved session rejected: \(response.message ?? "no message")")
                clearLocalSession()
                loginError = "Your saved session is no longer valid. Sign in again."
            }
        } catch {
            AppLog.error(
                "saved session kept, backend unreachable during restore: \(error.localizedDescription)"
            )
        }
    }

    /// Reads the wallet balance without re-running the login endpoint.
    ///
    /// This used to call `/api/login` again (the backend had no balance
    /// endpoint), which made every completed payment look like a fresh login in
    /// the backend log and the portal. `/api/wallet/balance` reads the wallet
    /// directly.
    func refreshBalance() async {
        guard let api, !isRefreshingBalance else { return }

        AppLog.net("balance refresh start customer=\(customerId)")
        isRefreshingBalance = true
        defer { isRefreshingBalance = false }

        do {
            let response = try await api.walletBalance(customerId: customerId)
            if response.success, let updatedUser = response.user {
                user = updatedUser
                AppLog.net("balance refreshed: balance=\(String(describing: updatedUser.balance))")
            } else {
                AppLog.error("balance refresh rejected: \(response.message ?? "no message")")
            }
        } catch {
            AppLog.error("balance refresh failed: \(error.localizedDescription)")
        }
    }

    func logout() {
        AppLog.ui("logout")
        clearLocalSession()
        loginError = nil
    }

    /// Forgets the in-memory and Keychain session but leaves the demo wallet
    /// (and the base URL / customer ID) on the backend and in UserDefaults.
    private func clearLocalSession() {
        CredentialStore.clear()
        user = nil
        isAuthenticated = false
        credentials = nil
    }
}

/// Keychain wrapper for the demo login pair.
///
/// The GoldPay demo backend has no token/session endpoint, so staying signed in
/// means replaying the same demo credentials. Storing a password in
/// UserDefaults would leave it in a readable plist, so it goes to the Keychain
/// instead (`AfterFirstUnlockThisDeviceOnly`: available to the app in the
/// background, never synced to iCloud or another device).
enum CredentialStore {
    struct SavedCredentials {
        let username: String
        let password: String
    }

    private static let service = "com.goldpay.demo.session"
    private static let account = "demo-login"

    private static var baseQuery: [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account
        ]
    }

    static func save(username: String, password: String) {
        guard let data = try? JSONEncoder().encode(["username": username, "password": password]) else {
            AppLog.error("credential save skipped: could not encode the login")
            return
        }

        // Replace any previous entry so a different demo user cannot linger.
        SecItemDelete(baseQuery as CFDictionary)

        var attributes = baseQuery
        attributes[kSecValueData as String] = data
        attributes[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly

        let status = SecItemAdd(attributes as CFDictionary, nil)
        if status == errSecSuccess {
            AppLog.ui("credential save: login for \(username) stored in the Keychain")
        } else {
            AppLog.error("credential save failed: OSStatus \(status)")
        }
    }

    static func load() -> SavedCredentials? {
        var query = baseQuery
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne

        var result: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        guard status == errSecSuccess,
              let data = result as? Data,
              let payload = try? JSONDecoder().decode([String: String].self, from: data),
              let username = payload["username"], !username.isEmpty,
              let password = payload["password"] else {
            return nil
        }
        return SavedCredentials(username: username, password: password)
    }

    static func clear() {
        let status = SecItemDelete(baseQuery as CFDictionary)
        if status == errSecSuccess {
            AppLog.ui("credential clear: saved login removed from the Keychain")
        }
    }
}
