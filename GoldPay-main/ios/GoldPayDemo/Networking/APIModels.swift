/*
2026-12-01 - CN QR handleAction and callback decode flow.
*/

import Foundation

// MARK: - Shared

/// Minimal JSON tree for backend fields whose shape is owned by Alipay+.
enum JSONValue: Codable {
    case string(String)
    case number(Double)
    case bool(Bool)
    case object([String: JSONValue])
    case array([JSONValue])
    case null

    init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        if container.decodeNil() {
            self = .null
        } else if let value = try? container.decode(Bool.self) {
            self = .bool(value)
        } else if let value = try? container.decode(Double.self) {
            self = .number(value)
        } else if let value = try? container.decode(String.self) {
            self = .string(value)
        } else if let value = try? container.decode([String: JSONValue].self) {
            self = .object(value)
        } else if let value = try? container.decode([JSONValue].self) {
            self = .array(value)
        } else {
            throw DecodingError.dataCorruptedError(
                in: container,
                debugDescription: "Unsupported JSON value"
            )
        }
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        switch self {
        case .string(let value): try container.encode(value)
        case .number(let value): try container.encode(value)
        case .bool(let value): try container.encode(value)
        case .object(let value): try container.encode(value)
        case .array(let value): try container.encode(value)
        case .null: try container.encodeNil()
        }
    }
}

/// The result object returned by most GoldPay / Alipay+ endpoints.
struct APIResult: Codable, Equatable {
    var resultCode: String?
    var resultStatus: String?
    var resultMessage: String?

    /// Alipay+ uses "S" while some GoldPay endpoints also return "SUCCESS".
    var succeeded: Bool {
        let primary = (resultStatus ?? resultCode ?? "").uppercased()
        return primary == "S" || primary == "SUCCESS"
    }

    var failed: Bool {
        let primary = (resultStatus ?? resultCode ?? "").uppercased()
        return primary == "F" || primary == "FAILED"
    }
}

struct APIErrorResponse: Decodable {
    let status: String?
    let message: String?
}

struct HealthResponse: Decodable {
    let status: String?
}

// MARK: - Login

struct LoginRequest: Encodable {
    let username: String
    let password: String
}

struct LoginResponse: Decodable {
    let success: Bool
    let message: String?
    let user: User?

    struct User: Decodable, Equatable {
        let username: String
        let balance: Decimal?
    }
}

// MARK: - Payment code generation

struct PaymentCodeRequest: Encodable {
    let region: String
    let customerId: String
    let codeQuantity: String
    let env: Env

    struct Env: Encodable {
        let deviceTokenId: String
    }
}

struct PaymentCodeResponse: Decodable {
    let result: APIResult?
    let paymentCodeInfoList: [PaymentCodeInfo]?

    struct PaymentCodeInfo: Decodable, Identifiable {
        let paymentCode: String
        let codeValidityStartTime: String?
        let codeExpiryTime: String?

        var id: String { paymentCode }
    }
}

// MARK: - Payment status

struct PaymentStatusResponse: Decodable {
    let result: APIResult?
    let paymentId: String?
    let paymentTime: String?
    let customerId: String?
}

// MARK: - Merchant QR flow

struct ProcessQRRequest: Encodable {
    let codeValue: String
    let customerId: String
}

struct PaymentResponse: Decodable {
    let status: String?
    let message: String?
    let transactionId: String?
    let merchantName: String?
    let orderAmount: String?
    let exchangeRate: String?
    let alipayDiscount: String?
    let totalToPay: String?
    let paymentRequestId: String?
    let acDecodeConfig: JSONValue?
    let redirectUrl: String?
    let userAgent: String?
    let sdkActionPayload: String?

    /// Alipay+ code family (ORDER_CODE, STORE_CODE, …) when an SDK action is returned.
    let codeType: String?
    /// Alipay+ result envelope when HANDLE_BY_SDK carries a rejected payment.
    let resultCode: String?
    let resultMessage: String?

    // Push mode: userInitiatedPay decoded the code, GoldPay hosts the amount page.
    let mode: String?
    let pushPaymentId: String?
    let orderAmountValue: String?
    let orderCurrency: String?
    let paymentAmountValue: String?
    let paymentCurrency: String?
    let payToAmountValue: String?
    let payToCurrency: String?
    let minAmountValue: String?
    let minAmountCurrency: String?
    let maxAmountValue: String?
    let maxAmountCurrency: String?
    let paymentExpiryTime: String?
    let amountEditable: Bool?

    // Used only to make this value Identifiable for sheet presentation.
    private let localID = UUID()

    var requiresClientSDK: Bool { status?.uppercased() == "HANDLE_BY_SDK" }
    var requiresRedirect: Bool { status?.uppercased() == "REDIRECT" }
    var requiresPush: Bool { status?.uppercased() == "PUSH_READY" || mode?.uppercased() == "PUSH" }
    var requiresConfirmation: Bool { !requiresClientSDK && !requiresRedirect && !requiresPush }

    var pushCurrency: String { paymentCurrency ?? payToCurrency ?? orderCurrency ?? "" }
    var pushAmountEditable: Bool { amountEditable ?? (paymentAmountValue == nil) }

    /// MPPLaunchParams.acDecodeConfig is a string, while the backend exposes the
    /// decoded Alipay+ object as JSON. Re-encode it before handing it to the SDK.
    var acDecodeConfigJSON: String? {
        guard let acDecodeConfig,
              let data = try? JSONEncoder().encode(acDecodeConfig) else {
            return nil
        }
        return String(data: data, encoding: .utf8)
    }

    var acDecodeConfigPrettyJSON: String? {
        guard let acDecodeConfig,
              let data = try? JSONEncoder().encode(acDecodeConfig) else {
            return nil
        }
        return JSONBeautifier.prettyPrinted(data)
    }
}

extension PaymentResponse: Identifiable {
    var id: String { paymentRequestId ?? localID.uuidString }
}

// MARK: - Push mode

/// POST /api/payments/push — the payer confirmed the amount on GoldPay's page.
struct PushPaymentRequest: Encodable {
    let paymentId: String
    let paymentRequestId: String?
    let customerId: String
    let amount: String
    let currency: String?
    /// Amount in the wallet currency, when it differs from the payment currency.
    let payAmount: String?
}

/// Local and Alipay+ push-payment status (confirm / status / inquiry).
struct PushPaymentStatus: Decodable {
    let status: String?
    let message: String?
    let paymentId: String?
    let paymentRequestId: String?
    let customerId: String?
    let amount: String?
    let currency: String?
    let paymentTime: String?
    let transactionId: String?
    let result: APIResult?

    var isSuccess: Bool { status?.uppercased() == "SUCCESS" }
    var isPending: Bool { (status?.uppercased() ?? "PENDING") == "PENDING" }
    var isFailed: Bool { status?.uppercased() == "FAILED" }
}

// MARK: - CN QR auth code flow

/// Step 4 of the CN QR flow: the app asks its own backend for a short-lived
/// authorization code (28177813…) to hand back to the Alipay+ client SDK.
struct AuthCodeRequest: Encodable {
    let customerId: String
    let authClientId: String?
    let scopes: [String]?
}

struct AuthCodeResponse: Decodable {
    let result: APIResult?
    let authCode: String?
    let authClientId: String?
    let scopes: [String]?
    let expiresIn: Int?
    let expiresAt: String?

    var succeeded: Bool { result?.succeeded ?? false }
}

struct QRPayRequest: Encodable {
    let paymentRequestId: String
}

struct QRPayResponse: Decodable {
    let paymentResult: String?
    let payToAmount: String?
    let orderAmount: String?
    let exchangeRate: String?
    let result: APIResult?
    let paymentId: String?
    let paymentTime: String?
    let customerId: String?

    // The backend has returned several different casings for this key.
    private let aPlusDiscount: String?
    private let aplusDiscount: String?
    private let upperAPlusDiscount: String?

    enum CodingKeys: String, CodingKey {
        case paymentResult
        case payToAmount
        case orderAmount
        case exchangeRate
        case result
        case paymentId
        case paymentTime
        case customerId
        case aPlusDiscount
        case aplusDiscount
        case upperAPlusDiscount = "APlusDiscount"
    }

    var discount: String? {
        aPlusDiscount ?? aplusDiscount ?? upperAPlusDiscount
    }

    var succeeded: Bool {
        if let result {
            if result.failed { return false }
            if result.succeeded { return true }
        }
        if let paymentResult, paymentResult.caseInsensitiveCompare("Payment successful") == .orderedSame {
            return true
        }
        return false
    }

    var failureMessage: String? {
        if succeeded { return nil }
        if let paymentResult, !paymentResult.isEmpty, paymentResult != "-" {
            return paymentResult
        }
        return result?.resultMessage ?? "Payment was not completed."
    }
}