import Foundation
import IAPTinyLogger

/// Bridges the Alipay+ client SDK's own internal logging (`IAPTinyLogger`)
/// into the app's unified behavior log.
///
/// The SDK never prints to the console by default. Its frameworks record
/// event / exception / diagnose logs through `IAPTinyLogger` and only hand
/// them to observers that were registered by the host app. `enable()` turns
/// that recording on and installs `SDKLogObserver`, so every internal SDK
/// message (container lifecycle, H5 bridge traffic, hook matching, decode
/// dispatch) appears in the same places as the app's own logs:
/// Console.app / `log stream`, the Xcode console, and the in-app Logs screen.
///
/// Reference: Alipay+ docs "iOS SDK quick start / Decode payment" —
/// `[IAPTinyLogger setLogEnabled:YES forType:IAPTinyLogTypeEvent];`
enum AlipayPlusSDKLogs {
    /// Idempotent; safe to call at app startup before any SDK use.
    static func enable() {
        // Note: the Swift importer drops the "Type" suffix, so the ObjC
        // `setLogEnabled:forType:` becomes `setLogEnabled(_:for:)` in Swift.
        IAPTinyLogger.setLogEnabled(true, for: .event)
        IAPTinyLogger.setLogEnabled(true, for: .exception)
        IAPTinyLogger.setLogEnabled(true, for: .diagnose)
        IAPTinyLogger.addObserver(SDKLogObserver.shared)
        AppLog.sdk("IAPTinyLogger enabled (event/exception/diagnose) + observer installed")
    }
}

/// Receives every `IAPTinyLog` the SDK records and forwards it to `AppLog`.
private final class SDKLogObserver: NSObject, IAPTinyLogObserverProtocol {
    static let shared = SDKLogObserver()

    func logger(_ logger: IAPTinyLogger, didCollect log: IAPTinyLog) {
        var parts: [String] = ["name=\(log.name)"]

        switch log.type {
        case .event: parts.append("type=event")
        case .exception: parts.append("type=exception")
        case .diagnose: parts.append("type=diagnose")
        @unknown default: parts.append("type=unknown(\(log.type.rawValue))")
        }

        if let tag = log.tag, !tag.isEmpty {
            parts.append("tag=\(tag)")
        }

        if let parameters = log.parameters as? [String: Any], !parameters.isEmpty {
            // Diagnose logs carry the human-readable message under a fixed key.
            if let message = parameters[IAPTinyLogParameterDiagnoseMessage] as? String {
                parts.append("message=\(message)")
            }
            if let level = parameters[IAPTinyLogParameterDiagnoseLevel] as? String {
                parts.append("level=\(level)")
            }
            let printed = parameters
                .map { key, value in "\(key)=\(value)" }
                .joined(separator: ", ")
            parts.append("params={\(printed.clippedToLog(600))}")
        }

        AppLog.sdk("[SDK] \(parts.joined(separator: " "))")
    }
}
