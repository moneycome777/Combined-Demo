import Foundation

enum APIError: LocalizedError {
    case configuration(String)
    case transport(String)
    case server(status: Int, message: String)
    case decoding(message: String)

    var errorDescription: String? {
        switch self {
        case .configuration(let message):
            return message
        case .transport(let message):
            return message
        case .server(let status, let message):
            return "Backend returned HTTP \(status). \(message)"
        case .decoding(let message):
            return "Could not read the backend response. \(message) Open the API Log for the raw payload."
        }
    }
}

/// Thin async/await client for the local GoldPay Spring Boot backend.
/// This app intentionally calls the backend directly — no Alipay+ mobile SDK is bundled.
struct APIClient {
    let baseURL: URL
    private let session: URLSession

    init?(baseURLString: String) {
        var raw = baseURLString.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !raw.isEmpty else { return nil }

        if !raw.lowercased().hasPrefix("http://") && !raw.lowercased().hasPrefix("https://") {
            raw = "http://" + raw
        }
        while raw.hasSuffix("/") {
            raw.removeLast()
        }
        guard let url = URL(string: raw), let host = url.host, !host.isEmpty else {
            return nil
        }

        baseURL = url
        let configuration = URLSessionConfiguration.default
        configuration.timeoutIntervalForRequest = 45
        configuration.timeoutIntervalForResource = 90
        configuration.waitsForConnectivity = false
        configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
        session = URLSession(configuration: configuration)
    }

    // MARK: - Endpoints

    func login(username: String, password: String) async throws -> LoginResponse {
        let body = try JSONEncoder().encode(LoginRequest(username: username, password: password))
        return try await send(method: "POST", path: ["api", "login"], body: body)
    }

    /// Reads the wallet balance without replaying the demo login.
    /// Same response envelope as `login`, so `LoginResponse` is reused.
    func walletBalance(customerId: String) async throws -> LoginResponse {
        try await send(
            method: "GET",
            path: ["api", "wallet", "balance"],
            queryItems: [URLQueryItem(name: "customerId", value: customerId)]
        )
    }

    func generatePaymentCode(customerId: String, region: String, quantity: Int) async throws -> PaymentCodeResponse {
        let request = PaymentCodeRequest(
            region: region,
            customerId: customerId,
            codeQuantity: String(quantity),
            env: PaymentCodeRequest.Env(deviceTokenId: customerId)
        )
        let body = try JSONEncoder().encode(request)
        return try await send(method: "POST", path: ["api", "payment", "generate"], body: body)
    }

    func paymentStatus(paymentMethodId: String) async throws -> PaymentStatusResponse {
        try await send(method: "GET", path: ["api", "payment", "status", paymentMethodId])
    }

    func processQR(codeValue: String, customerId: String) async throws -> PaymentResponse {
        let body = try JSONEncoder().encode(ProcessQRRequest(codeValue: codeValue, customerId: customerId))
        return try await send(method: "POST", path: ["api", "payments", "process-qr"], body: body)
    }

    func completeQRPayment(paymentRequestId: String) async throws -> QRPayResponse {
        let body = try JSONEncoder().encode(QRPayRequest(paymentRequestId: paymentRequestId))
        return try await send(method: "POST", path: ["api", "payments", "scanQRPayment"], body: body)
    }

    // MARK: - Push mode

    /// Sends pushPayment to Alipay+ after the payer confirmed the amount.
    func confirmPushPayment(
        paymentId: String,
        paymentRequestId: String?,
        customerId: String,
        amount: String,
        currency: String?,
        payAmount: String?
    ) async throws -> PushPaymentStatus {
        let request = PushPaymentRequest(
            paymentId: paymentId,
            paymentRequestId: paymentRequestId,
            customerId: customerId,
            amount: amount,
            currency: currency,
            payAmount: payAmount
        )
        let body = try JSONEncoder().encode(request)
        return try await send(method: "POST", path: ["api", "payments", "push"], body: body)
    }

    /// Local ledger status only — safe to poll while waiting for notifyPushPayment.
    func pushPaymentStatus(paymentId: String) async throws -> PushPaymentStatus {
        try await send(method: "GET", path: ["api", "payments", "push", paymentId])
    }

    /// Asks Alipay+ directly (inquiryPushPayment) when the notify has not arrived.
    func inquirePushPayment(paymentId: String) async throws -> PushPaymentStatus {
        let body = try JSONEncoder().encode(["paymentId": paymentId])
        return try await send(method: "POST", path: ["api", "payments", "push", "inquiry"], body: body)
    }

    /// Asks the GoldPay backend for a CN QR authorization code. The Alipay+
    /// client SDK calls this indirectly through `AuthCodeProvider`.
    func requestAuthCode(
        customerId: String,
        authClientId: String?,
        scopes: [String]?
    ) async throws -> AuthCodeResponse {
        let body = try JSONEncoder().encode(
            AuthCodeRequest(customerId: customerId, authClientId: authClientId, scopes: scopes)
        )
        return try await send(method: "POST", path: ["api", "authCode"], body: body)
    }

    func health() async throws -> HealthResponse {
        try await send(method: "GET", path: ["actuator", "health"])
    }

    // MARK: - Transport

    private func makeURL(path: [String], queryItems: [URLQueryItem] = []) -> URL? {
        var url = baseURL
        for component in path {
            url.appendPathComponent(component)
        }
        guard var components = URLComponents(url: url, resolvingAgainstBaseURL: false) else {
            return nil
        }
        if !queryItems.isEmpty {
            components.queryItems = queryItems
        }
        return components.url
    }

    private func send<T: Decodable>(
        method: String,
        path: [String],
        queryItems: [URLQueryItem] = [],
        body: Data? = nil
    ) async throws -> T {
        guard let url = makeURL(path: path, queryItems: queryItems) else {
            throw APIError.configuration("The backend URL is invalid. Open Settings and enter a URL such as http://127.0.0.1:8080.")
        }

        var request = URLRequest(url: url)
        request.httpMethod = method
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let body {
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            request.httpBody = body
        }

        let started = Date()
        let requestText = prettyString(from: body, redactingPassword: url.path.hasSuffix("/api/login"))
        AppLog.net(
            "────────── REQUEST  \(method) \(url.path) ──────────\n"
                + url.absoluteString
                + (requestText.map { "\nbody:\n\($0.clippedToLog(4000))" } ?? "")
        )
        do {
            let (data, response) = try await session.data(for: request)
            let duration = Date().timeIntervalSince(started)
            let http = response as? HTTPURLResponse
            let rawResponse = prettyString(from: data)

            AppLog.net(
                "────────── RESPONSE  \(http?.statusCode ?? -1)  \(method) \(url.path) "
                    + " \(Int(duration * 1000))ms  \(data.count)B ──────────"
                    + (rawResponse.map { "\nbody:\n\($0.clippedToLog(4000))" } ?? "")
            )

            await record(
                method: method,
                url: url,
                requestBody: request.httpBody,
                statusCode: http?.statusCode,
                responseBody: rawResponse,
                errorMessage: nil,
                duration: duration
            )

            guard let http else {
                throw APIError.transport("The backend did not return an HTTP response. Check the Base URL in Settings.")
            }
            guard (200..<300).contains(http.statusCode) else {
                let message = serverMessage(from: data) ?? "No error details were returned."
                // A plain-text 500 from /api/payment/generate can be very long.
                let trimmed = message.count > 900 ? String(message.prefix(900)) + "…" : message
                AppLog.error("\(http.statusCode) \(method) \(url.path): \(trimmed.clippedToLog())")
                throw APIError.server(status: http.statusCode, message: trimmed)
            }

            do {
                return try JSONDecoder().decode(T.self, from: data)
            } catch {
                throw APIError.decoding(message: error.localizedDescription)
            }
        } catch let error as APIError {
            throw error
        } catch {
            let duration = Date().timeIntervalSince(started)
            let message = transportMessage(for: error)
            AppLog.error(
                "────────── RESPONSE  ✗  \(method) \(url.path)  \(Int(duration * 1000))ms ──────────\n"
                    + message
            )
            await record(
                method: method,
                url: url,
                requestBody: request.httpBody,
                statusCode: nil,
                responseBody: nil,
                errorMessage: message,
                duration: duration
            )
            throw APIError.transport(message)
        }
    }

    private func record(
        method: String,
        url: URL,
        requestBody: Data?,
        statusCode: Int?,
        responseBody: String?,
        errorMessage: String?,
        duration: TimeInterval
    ) async {
        let requestText = prettyString(
            from: requestBody,
            redactingPassword: url.path.hasSuffix("/api/login")
        )
        let entry = NetworkLogEntry(
            date: Date(),
            method: method,
            url: url.absoluteString,
            requestBody: requestText,
            statusCode: statusCode,
            responseBody: responseBody,
            errorMessage: errorMessage,
            duration: duration
        )
        await NetworkLog.shared.record(entry)
    }

    // MARK: - Formatting helpers

    private func serverMessage(from data: Data) -> String? {
        if let decoded = try? JSONDecoder().decode(APIErrorResponse.self, from: data),
           let message = decoded.message,
           !message.isEmpty {
            return message
        }
        if let text = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines),
           !text.isEmpty {
            return text
        }
        return nil
    }

    private func prettyString(from data: Data?, redactingPassword: Bool = false) -> String? {
        guard let data, !data.isEmpty else { return nil }

        if let pretty = JSONBeautifier.prettyPrinted(data, redactingPassword: redactingPassword) {
            return clipped(pretty)
        }

        if let text = String(data: data, encoding: .utf8) {
            return clipped(text)
        }
        return "<\(data.count) bytes>"
    }

    private func clipped(_ text: String) -> String {
        text.count > 12_000 ? String(text.prefix(12_000)) + "\n… (truncated)" : text
    }

    private func transportMessage(for error: Error) -> String {
        let nsError = error as NSError
        if nsError.domain == NSURLErrorDomain {
            switch nsError.code {
            case NSURLErrorCannotConnectToHost, NSURLErrorCannotFindHost, NSURLErrorNetworkConnectionLost:
                return "Could not connect to \(baseURL.absoluteString). Make sure the GoldPay backend is running, then check Base URL in Settings. Simulator: http://127.0.0.1:8080 — physical iPhone: http://<your-Mac-LAN-IP>:8080."
            case NSURLErrorTimedOut:
                return "The backend at \(baseURL.absoluteString) timed out. It may be busy waiting on the Alipay+ sandbox. Try again and check the backend console."
            case NSURLErrorNotConnectedToInternet:
                return "The device reports no internet connection. A physical iPhone still needs Wi-Fi to reach your Mac."
            case NSURLErrorAppTransportSecurityRequiresSecureConnection:
                return "iOS blocked this HTTP request (App Transport Security). Rebuild with the demo Info.plist."
            default:
                break
            }
        }
        return "Network error: \(error.localizedDescription)"
    }
}
