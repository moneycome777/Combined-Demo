import Foundation
import MPPAlipayPlusClient

/// Implements the Alipay+ client-SDK `getAuthCode` contract used by the CN QR flow.
///
/// Flow (steps 3–5 of the CN QR handshake):
///
/// 1. The payer scans a CN code; the backend identifies it and the app calls
///    `launch()` on the Alipay+ client SDK.
/// 2. The Alipay+ page inside the SDK container asks the wallet for an
///    authorization code through `commonOAuthService`.
/// 3. This provider asks the GoldPay backend (`POST /api/authCode`) for a
///    short-lived `28177813…` code and returns it to the SDK.
/// 4. Alipay+ server exchanges that code at `applyToken` for an access token
///    and customer ID, then opens the amount-input page.
///
/// The authorization code is short-lived (5-minute TTL, one-time use) and is
/// logged in full: the code is needed to replay the handshake while testing.
final class AuthCodeProvider: NSObject, MPPAlipayPlusClientCommonOAuthProtocol {

    static let shared = AuthCodeProvider()

    /// Assigned by DashboardView when it appears. The SDK calls `getAuthCode`
    /// while the SDK container is open on top of the dashboard.
    @MainActor weak var session: AppSession?

    private override init() {
        super.init()
    }

    func getAuthCode(
        _ params: MPPCommonOAuthServiceParams,
        completionHandler: @escaping (MPPCommonOAuthServiceResult?, Error?) -> Void
    ) {
        let scopes = params.scopes
        AppLog.section("SDK getAuthCode  CN auth code requested by Alipay+")
        AppLog.flow(
            "getAuthCode requested by SDK: authClientId=\(params.authClientId) "
                + "scopes=\(scopes.isEmpty ? "none" : scopes.joined(separator: ","))"
        )

        Task { @MainActor in
            guard let session, let api = session.api else {
                AppLog.error("getAuthCode: no logged-in session; cannot issue an auth code")
                completionHandler(nil, authError("Sign in to GoldPay before starting a CN QR payment."))
                return
            }

            do {
                let response = try await api.requestAuthCode(
                    customerId: session.customerId,
                    authClientId: params.authClientId,
                    scopes: scopes
                )

                guard response.succeeded,
                      let authCode = response.authCode?.trimmingCharacters(in: .whitespacesAndNewlines),
                      !authCode.isEmpty else {
                    let message = response.result?.resultMessage ?? "The backend did not return an auth code."
                    AppLog.error("getAuthCode rejected: \(message)")
                    completionHandler(nil, authError(message))
                    return
                }

                let result = MPPCommonOAuthServiceResult()
                result.authCode = authCode
                // The backend echoes the scopes it authorized; report them as
                // granted. CN QR only requests the base payment scope.
                result.authSuccessScopes = response.scopes ?? scopes
                result.authErrorScopes = nil

                AppLog.flow(
                    "getAuthCode → \(authCode) "
                        + "(\(authCode.count) chars, expiresIn=\(response.expiresIn ?? -1)s) returned to SDK"
                )
                completionHandler(result, nil)
            } catch {
                AppLog.error("getAuthCode backend call failed: \(error.localizedDescription)")
                completionHandler(nil, authError(error.localizedDescription))
            }
        }
    }

    /// Errors use the SDK's domain so a failure surfaces as a normal SDK error
    /// instead of an opaque wallet error.
    private func authError(_ message: String) -> NSError {
        NSError(
            domain: MPPErrorDomain,
            code: MPPErrorSystemError,
            userInfo: [NSLocalizedDescriptionKey: message]
        )
    }
}
