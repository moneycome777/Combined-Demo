import Foundation
import os
import UIKit
import WebKit

/// Central behavior log for the GoldPay demo app.
///
/// Every meaningful app action (taps, navigation, network calls, SDK
/// handoffs, the entry-code decode flow) goes through here so the flow can
/// be followed step by step. Messages are written to the unified logging
/// system (Console.app / `simctl spawn ... log stream`) and mirrored to
/// stdout (Xcode console or `simctl launch --console-pty`).
///
/// Watch from a terminal while using the app:
/// ```
/// xcrun simctl spawn <udid> log stream --level debug \
///   --predicate 'subsystem == "com.goldpay.demo"'
/// ```
/// Every line is prefixed `[GoldPay][<CATEGORY>]` where the category is one
/// of UI / NET / SDK / FLOW / ERROR.
enum AppLog {
    private static let subsystem = Bundle.main.bundleIdentifier ?? "com.goldpay.demo"

    /// Buttons, sheets, navigation and other user-driven events.
    static func ui(_ message: String) { emit("UI", message) }

    /// Outgoing backend requests and their outcomes (APIClient).
    static func net(_ message: String) { emit("NET", message) }

    /// Alipay+ client-SDK facade events (launch / handleAction / container).
    static func sdk(_ message: String) { emit("SDK", message) }

    /// The entry-code decode/payment flow (DecodePaymentFlow).
    static func flow(_ message: String) { emit("FLOW", message) }

    /// Unexpected failures the payer will also see in the UI.
    static func error(_ message: String) { emit("ERROR", message) }

    /// Starts a named step with a rule above it, so the trail reads as blocks
    /// instead of one undifferentiated stream.
    static func section(_ title: String) {
        emit("FLOW", "\n────────── \(title) ──────────")
    }

    private static func emit(_ category: String, _ message: String) {
        // `privacy: .public` keeps URLs and payload summaries readable in the
        // unified log instead of being redacted as <private>.
        Logger(subsystem: subsystem, category: category).log("\(message, privacy: .public)")
        // stdout mirror so Xcode / `--console-pty` sessions show it too.
        print("[GoldPay][\(category)] \(message)")
        // In-app mirror so the Logs screen can show the exact same trail.
        BehaviorLog.shared.record(category: category, message: message)
    }
}

/// In-memory ring buffer of every `AppLog` line (app behavior + Alipay+ SDK
/// internals), shown on the in-app Logs screen. Entries are only mutated on
/// the main thread; recording from any thread is safe and preserves order by
/// the timestamp captured at record time.
final class BehaviorLog: ObservableObject {
    static let shared = BehaviorLog()

    struct Entry: Identifiable {
        let id = UUID()
        let date: Date
        let category: String
        let message: String
    }

    @Published private(set) var entries: [Entry] = []

    private let maximumEntries = 400

    private init() {}

    func record(category: String, message: String) {
        let entry = Entry(date: Date(), category: category, message: message)
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            self.entries.insert(entry, at: 0)
            if self.entries.count > self.maximumEntries {
                self.entries.removeLast(self.entries.count - self.maximumEntries)
            }
        }
    }

    func clear() {
        entries.removeAll()
    }
}

extension String {
    /// Clips long values (URLs, payloads) to a log-line friendly length.
    func clippedToLog(_ limit: Int = 300) -> String {
        count > limit ? String(prefix(limit)) + "…" : self
    }
}

/// Read-only diagnostics for the Alipay+ SDK's H5 container.
///
/// The entry-code `decode` handshake depends on the SDK injecting
/// `h5_bridge.js` / `h5_message_channel.js` as WKUserScripts and registering
/// its script message handlers on the container WKWebView. When the amount
/// page's confirm button "does nothing", three things must be told apart:
///
/// 1. the scripts were never injected (container misconfigured),
/// 2. the page called the bridge but native never received/logged it
///    (handler missing or broken), or
/// 3. the page never called the bridge at all (page-level JS problem).
///
/// `logContainerState` answers (1), `dumpInjectedScripts` writes the full
/// injected script sources to Documents (so they can be diffed against the
/// pristine bundle copies from the Mac — os_log truncates long strings), and
/// the page probe answers (2) vs (3) by recording every `AlipayJSBridge.*`
/// call, JS error and XHR/fetch the page makes while the container is open,
/// plus whether the native message handlers exist from the page's point of
/// view. The probe only wraps functions with pass-through wrappers; it never
/// changes page behavior.
@MainActor
enum SDKContainerDiagnostics {
    private static var probeTimer: Timer?
    private static var probeTicks = 0
    private static var lastInstallLog: String?
    private static var lastReadLog: String?

    /// Call 1–2 s after `launch()` / `handleAction()` so the container has
    /// been created, and again later if the page navigates.
    static func logContainerState(tag: String) {
        let webViews = allWebViews()
        guard !webViews.isEmpty else {
            AppLog.sdk("container[\(tag)]: no WKWebView is on screen")
            return
        }
        for (index, webView) in webViews.enumerated() {
            let controller = webView.configuration.userContentController
            // Note: registered script message handler names have no public API;
            // the in-page probe reports their presence from the JS side
            // (window.webkit.messageHandlers.PSDBRIDGEMESSAGEHANDLER, ...).

            let scripts = controller.userScripts
            let summary: String
            if scripts.isEmpty {
                summary = "none injected"
            } else {
                summary = scripts.map { script in
                    let phase = script.injectionTime == .atDocumentStart ? "docStart" : "docEnd"
                    let head = script.source
                        .replacingOccurrences(of: "\n", with: " ")
                        .trimmingCharacters(in: .whitespaces)
                        .prefix(72)
                    return "\(phase) len=\(script.source.count) head=\"\(head)\""
                }
                .joined(separator: " || ")
            }
            let url = webView.url?.absoluteString.prefix(120) ?? "<nil>"
            AppLog.sdk(
                "container[\(tag)]: webView#\(index) url=\(url) "
                    + "userScripts=\(scripts.count) -> \(summary)"
            )
        }
    }

    /// Writes the full source of every injected user script into the app's
    /// Documents directory and logs the absolute path. Pull them from the Mac
    /// with `xcrun simctl get_app_container booted com.goldpay.demo data`.
    static func dumpInjectedScripts(tag: String) {
        guard let documents = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first else {
            AppLog.error("container[\(tag)]: no Documents directory for the script dump")
            return
        }
        let safeTag = tag.replacingOccurrences(of: "/", with: "-")
        for (index, webView) in allWebViews().enumerated() {
            for (scriptIndex, script) in webView.configuration.userContentController.userScripts.enumerated() {
                let file = documents.appendingPathComponent("goldpay-injected-\(safeTag)-w\(index)-s\(scriptIndex).js")
                do {
                    try script.source.write(to: file, atomically: true, encoding: .utf8)
                    AppLog.sdk("container[\(tag)]: dumped webView#\(index) script#\(scriptIndex) (\(script.source.count) chars) → \(file.path)")
                } catch {
                    AppLog.error("container[\(tag)]: script dump failed: \(error.localizedDescription)")
                }
            }
        }
    }

    /// Installs the in-page probe and polls it every 2 s (max 45 ticks ≈ 90 s).
    /// Stops automatically when the container disappears; `stopPageProbe()`
    /// should also be called when `launch()` / `handleAction()` completes.
    static func startPageProbe() {
        stopPageProbe()
        probeTicks = 0
        lastInstallLog = nil
        lastReadLog = nil
        AppLog.sdk("page probe: starting (install + poll every 2s)")
        probeTick()
        let timer = Timer(timeInterval: 2.0, repeats: true) { _ in
            Task { @MainActor in probeTick() }
        }
        RunLoop.main.add(timer, forMode: .common)
        probeTimer = timer
    }

    static func stopPageProbe() {
        probeTimer?.invalidate()
        probeTimer = nil
    }

    private static func probeTick() {
        probeTicks += 1
        if probeTicks > 45 {
            stopPageProbe()
            AppLog.sdk("page probe: stopped (tick limit reached)")
            return
        }
        guard let webView = allWebViews().first else {
            AppLog.sdk("page probe tick#\(probeTicks): no WKWebView on screen → stopping")
            stopPageProbe()
            return
        }
        // Install is idempotent; on a fresh document it returns the page state.
        webView.evaluateJavaScript(installProbeJS) { result, error in
            Task { @MainActor in
                if let error {
                    AppLog.error("page probe tick#\(probeTicks) install error: \(error.localizedDescription)")
                    return
                }
                if let text = result as? String, text != lastInstallLog {
                    lastInstallLog = text
                    AppLog.sdk("page probe tick#\(probeTicks) install: \(text)")
                }
            }
        }
        webView.evaluateJavaScript(readProbeJS) { result, error in
            Task { @MainActor in
                if let error {
                    AppLog.error("page probe tick#\(probeTicks) read error: \(error.localizedDescription)")
                    return
                }
                if let text = result as? String, text != lastReadLog {
                    lastReadLog = text
                    AppLog.sdk("page probe tick#\(probeTicks) state: \(text)")
                }
            }
        }
    }

    /// Wraps every public function on `window.AlipayJSBridge`, XHR.open and
    /// fetch with pass-through recorders, and captures page JS errors.
    /// Returns a JSON snapshot of the bridge/handler/startupParams state.
    private static let installProbeJS = #"""
(function(){
  if (window.__goldpayProbeInstalled === true) { return 'probe-already-installed'; }
  window.__goldpayProbeInstalled = true;
  window.__goldpayCalls = [];
  window.__goldpayErrors = [];
  window.__goldpayNet = [];
  window.__goldpayBridgeReady = false;
  try {
    window.addEventListener('error', function(e){
      window.__goldpayErrors.push('error:' + (e.message || e) + ' @' + (e.filename || '') + ':' + (e.lineno || ''));
    });
    window.addEventListener('unhandledrejection', function(e){
      window.__goldpayErrors.push('rejection:' + String(e.reason).slice(0, 300));
    });
    document.addEventListener('AlipayJSBridgeReady', function(){ window.__goldpayBridgeReady = true; });
  } catch(_) {}
  var b = window.AlipayJSBridge;
  var wrapped = [];
  if (b && typeof b === 'object') {
    for (var k in b) {
      try {
        if (!Object.prototype.hasOwnProperty.call(b, k)) { continue; }
        if (typeof b[k] === 'function' && k.charAt(0) !== '_' && !b[k].__goldpayWrapped) {
          (function(name, orig){
            var w = function(){
              try {
                var a = '';
                try { a = JSON.stringify(arguments[0]); } catch(_) { a = String(arguments[0]); }
                window.__goldpayCalls.push(name + ' ' + String(a).slice(0, 300));
              } catch(_) {}
              return orig.apply(this, arguments);
            };
            w.__goldpayWrapped = true;
            b[name] = w;
            wrapped.push(name);
          })(k, b[k]);
        }
      } catch(_) {}
    }
  }
  try {
    var origOpen = XMLHttpRequest.prototype.open;
    XMLHttpRequest.prototype.open = function(m, u){
      try {
        var uu = String(u);
        window.__goldpayNet.push('XHR ' + m + ' ' + uu.slice(0, 220));
        if (uu.indexOf('mgw.htm') > -1) {
          var xhr = this;
          this.addEventListener('loadend', function(){
            try {
              var body = '';
              try { body = String(xhr.responseText || ''); } catch(_) { body = '<no text>'; }
              window.__goldpayNet.push('XHR-RESP ' + xhr.status + ' ' + body.slice(0, 400));
            } catch(_) {}
          });
        }
      } catch(_) {}
      return origOpen.apply(this, arguments);
    };
    if (typeof window.fetch === 'function' && !window.fetch.__goldpayWrapped) {
      var origFetch = window.fetch;
      var wf = function(u){
        var url = '';
        try { url = String(typeof u === 'string' ? u : (u && u.url)); } catch(_) {}
        try { window.__goldpayNet.push('FETCH ' + url.slice(0, 220)); } catch(_) {}
        var p = origFetch.apply(this, arguments);
        // The entry page swallows gateway failures (it only checks `success`, with no else
        // branch), so capture the acquirer's reply to make a dead Confirm button explainable.
        if (url.indexOf('mgw.htm') > -1) {
          try {
            p.then(function(resp){
              try {
                resp.clone().text().then(function(t){
                  window.__goldpayNet.push('FETCH-RESP ' + resp.status + ' ' + String(t).slice(0, 400));
                });
              } catch(_) {}
            })['catch'](function(e){
              try { window.__goldpayNet.push('FETCH-ERR ' + String(e).slice(0, 200)); } catch(_) {}
            });
          } catch(_) {}
        }
        return p;
      };
      wf.__goldpayWrapped = true;
      window.fetch = wf;
    }
  } catch(_) {}
  return JSON.stringify({
    bridge: typeof window.AlipayJSBridge,
    wrapped: wrapped,
    ua: String(navigator.userAgent).slice(0, 260),
    startupKeys: Object.keys(window.ALIPAYH5STARTUPPARAMS || {}),
    bridgeStartupKeys: Object.keys((window.AlipayJSBridge && window.AlipayJSBridge.startupParams) || {}),
    msgHandler: !!(window.webkit && window.webkit.messageHandlers && window.webkit.messageHandlers.PSDBRIDGEMESSAGEHANDLER),
    domReadyHandler: !!(window.webkit && window.webkit.messageHandlers && window.webkit.messageHandlers.PSDBRIDGEDOMREADY),
    iframeFallback: !!document.getElementById('__AlipayJSBridgeIframe'),
    readyState: document.readyState,
    url: String(document.location.href).slice(0, 220)
  });
})()
"""#

    private static let readProbeJS = #"""
(function(){
  return JSON.stringify({
    probe: window.__goldpayProbeInstalled === true,
    ready: window.__goldpayBridgeReady === true,
    readyState: document.readyState,
    url: String(document.location.href).slice(0, 220),
    calls: (window.__goldpayCalls || []).slice(-8),
    errors: (window.__goldpayErrors || []).slice(-8),
    net: (window.__goldpayNet || []).slice(-14)
  });
})()
"""#

    private static func allWebViews() -> [WKWebView] {
        var result: [WKWebView] = []
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        for scene in scenes {
            for window in scene.windows {
                result.append(contentsOf: window.deepSubviews().compactMap { $0 as? WKWebView })
            }
        }
        return result
    }
}

private extension UIView {
    func deepSubviews() -> [UIView] {
        var all: [UIView] = [self]
        for subview in subviews {
            all.append(contentsOf: subview.deepSubviews())
        }
        return all
    }
}
