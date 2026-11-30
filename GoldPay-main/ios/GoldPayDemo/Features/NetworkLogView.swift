import SwiftUI
import UIKit

@MainActor
struct NetworkLogView: View {
    @ObservedObject private var log = NetworkLog.shared
    @ObservedObject private var behaviorLog = BehaviorLog.shared
    @Environment(\.dismiss) private var dismiss

    private enum LogTab: Hashable {
        case requests
        case behavior
    }

    @State private var tab: LogTab = .requests
    @State private var showClearConfirmation = false

    var body: some View {
        ZStack {
            AppBackground()

            VStack(spacing: 0) {
                Picker("Log type", selection: $tab) {
                    Text("Requests").tag(LogTab.requests)
                    Text("App & SDK").tag(LogTab.behavior)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.top, 10)
                .padding(.bottom, 6)

                if tab == .requests {
                    requestsList
                } else {
                    BehaviorLogList()
                }
            }
        }
        .navigationTitle("Logs")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarLeading) {
                Button("Done") { dismiss() }
            }
            ToolbarItem(placement: .navigationBarTrailing) {
                Button {
                    showClearConfirmation = true
                } label: {
                    Image(systemName: "trash")
                }
                .disabled(activeEntries.isEmpty)
            }
        }
        .confirmationDialog(
            tab == .requests ? "Clear all API request entries?" : "Clear all app & SDK log entries?",
            isPresented: $showClearConfirmation,
            titleVisibility: .visible
        ) {
            Button("Clear log", role: .destructive) {
                if tab == .requests {
                    log.clear()
                } else {
                    behaviorLog.clear()
                }
            }
            Button("Cancel", role: .cancel) {}
        }
    }

    private var activeEntries: [Any] {
        tab == .requests ? log.entries : behaviorLog.entries
    }

    @ViewBuilder
    private var requestsList: some View {
        if log.entries.isEmpty {
            EmptyStateView(
                icon: "list.bullet.rectangle.portrait",
                title: "No requests yet",
                message: "Log in, scan a code or open My Code. Every backend request is captured here, including raw response bodies."
            )
            .padding(20)
        } else {
            ScrollView {
                LazyVStack(spacing: 10) {
                    HStack {
                        Text("\(log.entries.count) requests · newest first")
                            .font(.caption)
                            .foregroundColor(.secondary)
                        Spacer()
                    }
                    .padding(.horizontal, 4)

                    ForEach(log.entries) { entry in
                        LogEntryCard(entry: entry, initiallyExpanded: expandAllOnLaunch)
                    }
                }
                .padding(16)
            }
        }
    }

    /// `-expandLogs` opens every request already expanded, so a screenshot shows
    /// the highlighted payloads without tapping. DEBUG only.
    private var expandAllOnLaunch: Bool {
        #if DEBUG
        return ProcessInfo.processInfo.arguments.contains("-expandLogs")
        #else
        return false
        #endif
    }
}

/// The "App & SDK" tab: every behavior log line the app emitted, including
/// forwarded Alipay+ SDK internals (entries whose text starts with "[SDK]").
private struct BehaviorLogList: View {
    @ObservedObject private var log = BehaviorLog.shared

    var body: some View {
        if log.entries.isEmpty {
            EmptyStateView(
                icon: "waveform.path.ecg.rectangle",
                title: "Nothing logged yet",
                message: "Sign in, scan, open the Alipay+ page — every tap, request and SDK event lands here, newest first."
            )
            .padding(20)
        } else {
            ScrollView {
                LazyVStack(spacing: 8) {
                    HStack {
                        Text("\(log.entries.count) events · newest first")
                            .font(.caption)
                            .foregroundColor(.secondary)
                        Spacer()
                        Button {
                            UIPasteboard.general.string = log.entries
                                .map { entry in
                                    "\(entry.date.formatted(date: .omitted, time: .standard)) [\(entry.category)] \(entry.message)"
                                }
                                .joined(separator: "\n")
                        } label: {
                            Label("Copy all", systemImage: "doc.on.doc")
                                .font(.caption.weight(.semibold))
                        }
                    }
                    .padding(.horizontal, 4)

                    ForEach(log.entries) { entry in
                        BehaviorLogRow(entry: entry)
                    }
                }
                .padding(16)
            }
        }
    }
}

private struct BehaviorLogRow: View {
    let entry: BehaviorLog.Entry

    @State private var copied = false

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                Text(entry.category)
                    .font(.system(size: 10, weight: .black, design: .monospaced))
                    .foregroundColor(categoryColor)
                    .padding(.horizontal, 7)
                    .padding(.vertical, 4)
                    .background(categoryColor.opacity(0.12), in: Capsule())

                Spacer(minLength: 6)

                Text(entry.date.formatted(date: .omitted, time: .standard))
                    .font(.caption2)
                    .foregroundColor(.secondary)

                Image(systemName: copied ? "checkmark" : "doc.on.doc")
                    .font(.system(size: 10, weight: .bold))
                    .foregroundColor(copied ? GoldTheme.success : .secondary.opacity(0.7))
            }

            Text(entry.message)
                .font(.system(size: 11, design: .monospaced))
                .foregroundColor(.primary.opacity(0.88))
                .textSelection(.enabled)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(12)
        .background(GoldTheme.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .stroke(Color.white.opacity(0.055), lineWidth: 1)
        )
        .contentShape(Rectangle())
        .onTapGesture {
            UIPasteboard.general.string = entry.message
            copied = true
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.2) { copied = false }
        }
    }

    private var categoryColor: Color {
        switch entry.category {
        case "UI": return Color(red: 0.42, green: 0.72, blue: 0.98)
        case "NET": return Color(red: 0.35, green: 0.78, blue: 0.72)
        case "SDK": return Color(red: 0.72, green: 0.51, blue: 0.98)
        case "FLOW": return GoldTheme.goldBright
        case "ERROR": return GoldTheme.danger
        default: return .secondary
        }
    }
}

private struct LogEntryCard: View {
    let entry: NetworkLogEntry

    @State private var isExpanded: Bool
    @State private var copied = false

    init(entry: NetworkLogEntry, initiallyExpanded: Bool = false) {
        self.entry = entry
        _isExpanded = State(initialValue: initiallyExpanded)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button {
                withAnimation(.easeInOut(duration: 0.18)) {
                    isExpanded.toggle()
                }
            } label: {
                header
            }
            .buttonStyle(.plain)

            if isExpanded {
                if let request = entry.requestBody {
                    payloadSection("REQUEST", body: request)
                }
                if let response = entry.responseBody {
                    payloadSection("RESPONSE", body: response)
                }
                if let error = entry.errorMessage {
                    payloadSection("ERROR", body: error, titleColor: GoldTheme.danger)
                }

                HStack(spacing: 10) {
                    Text(entry.date.formatted(date: .abbreviated, time: .standard))
                        .font(.caption2)
                        .foregroundColor(.secondary)

                    Spacer()

                    Button {
                        UIPasteboard.general.string = entry.summary
                        copied = true
                        DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) {
                            copied = false
                        }
                    } label: {
                        Label(copied ? "Copied" : "Copy entry", systemImage: copied ? "checkmark" : "doc.on.doc")
                            .font(.caption.weight(.semibold))
                            .foregroundColor(GoldTheme.goldBright)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .padding(14)
        .background(GoldTheme.card, in: RoundedRectangle(cornerRadius: 15, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 15, style: .continuous)
                .stroke(Color.white.opacity(0.055), lineWidth: 1)
        )
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                Text(entry.method)
                    .font(.system(size: 10, weight: .black, design: .monospaced))
                    .foregroundColor(methodColor)
                    .padding(.horizontal, 7)
                    .padding(.vertical, 4)
                    .background(methodColor.opacity(0.12), in: Capsule())

                Text(entry.path)
                    .font(.system(size: 12, weight: .semibold, design: .monospaced))
                    .foregroundColor(.primary)
                    .lineLimit(1)
                    .truncationMode(.middle)

                Spacer(minLength: 6)

                Text(statusText)
                    .font(.system(size: 11, weight: .bold, design: .monospaced))
                    .foregroundColor(statusColor)

                Image(systemName: isExpanded ? "chevron.up" : "chevron.down")
                    .font(.system(size: 10, weight: .bold))
                    .foregroundColor(.secondary.opacity(0.7))
            }

            HStack(spacing: 6) {
                Text(entry.date, style: .time)
                Text("·")
                Text(ValueFormat.milliseconds(entry.duration))
                if let statusCode = entry.statusCode {
                    Text("·")
                    Text("HTTP \(statusCode)")
                }
                Spacer()
            }
            .font(.caption2)
            .foregroundColor(.secondary)
        }
        .contentShape(Rectangle())
    }

    private func payloadSection(_ title: String, body: String, titleColor: Color = .secondary) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                Text(title)
                    .font(.system(size: 9, weight: .bold, design: .rounded))
                    .tracking(1.2)
                    .foregroundColor(titleColor)

                Spacer()

                if JSONSyntaxHighlighter.looksLikeJSON(body) {
                    Text("JSON")
                        .font(.system(size: 8, weight: .black, design: .rounded))
                        .tracking(1)
                        .foregroundColor(GoldTheme.success.opacity(0.9))
                        .padding(.horizontal, 5)
                        .padding(.vertical, 2)
                        .background(GoldTheme.success.opacity(0.12), in: Capsule())
                }
            }

            ScrollView {
                Text(JSONSyntaxHighlighter.attributed(body))
                    .lineSpacing(2)
                    .textSelection(.enabled)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .frame(maxHeight: 240)
        }
        .padding(10)
        .background(Color.black.opacity(0.25), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
    }

    private var methodColor: Color {
        entry.method == "GET"
            ? Color(red: 0.42, green: 0.72, blue: 0.98)
            : GoldTheme.goldBright
    }

    private var statusText: String {
        if entry.errorMessage != nil { return "ERROR" }
        return entry.statusCode.map(String.init) ?? "—"
    }

    private var statusColor: Color {
        if entry.errorMessage != nil { return GoldTheme.danger }
        guard let statusCode = entry.statusCode else { return .secondary }
        return (200..<300).contains(statusCode) ? GoldTheme.success : GoldTheme.danger
    }
}

/// Colours a JSON payload so keys, strings, numbers and literals are told apart
/// at a glance. Anything that is not a JSON object/array is returned as plain
/// monospaced text.
private enum JSONSyntaxHighlighter {
    private static let font = Font.system(size: 11, design: .monospaced)
    private static let keyFont = Font.system(size: 11, weight: .semibold, design: .monospaced)

    private static let keyColor = Color(red: 0.55, green: 0.78, blue: 1.00)
    private static let stringColor = Color(red: 0.62, green: 0.86, blue: 0.62)
    private static let numberColor = Color(red: 0.98, green: 0.83, blue: 0.43)
    private static let literalColor = Color(red: 0.79, green: 0.67, blue: 0.98)
    private static let punctuationColor = Color.white.opacity(0.42)

    static func looksLikeJSON(_ text: String) -> Bool {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.hasPrefix("{") || trimmed.hasPrefix("[")
    }

    static func attributed(_ text: String) -> AttributedString {
        guard looksLikeJSON(text) else {
            var plain = AttributedString(text)
            plain.font = font
            plain.foregroundColor = .primary.opacity(0.88)
            return plain
        }

        var output = AttributedString()
        var index = text.startIndex

        while index < text.endIndex {
            let character = text[index]

            if character == "\"" {
                let end = closingQuote(in: text, from: index)
                var chunk = AttributedString(String(text[index..<end]))
                let isKey = isFollowedByColon(in: text, from: end)
                chunk.font = isKey ? keyFont : font
                chunk.foregroundColor = isKey ? keyColor : stringColor
                output.append(chunk)
                index = end
            } else if character.isNumber || character == "-" {
                var end = index
                while end < text.endIndex, "0123456789.eE+-".contains(text[end]) {
                    end = text.index(after: end)
                }
                var chunk = AttributedString(String(text[index..<end]))
                chunk.font = font
                chunk.foregroundColor = numberColor
                output.append(chunk)
                index = end
            } else if character.isLetter {
                var end = index
                while end < text.endIndex, text[end].isLetter {
                    end = text.index(after: end)
                }
                let word = String(text[index..<end])
                var chunk = AttributedString(word)
                chunk.font = font
                chunk.foregroundColor = ["true", "false", "null"].contains(word)
                    ? literalColor
                    : punctuationColor
                output.append(chunk)
                index = end
            } else {
                var chunk = AttributedString(String(character))
                chunk.font = font
                chunk.foregroundColor = punctuationColor
                output.append(chunk)
                index = text.index(after: index)
            }
        }

        return output
    }

    /// Returns the index just past the closing quote, honouring `\"` escapes.
    private static func closingQuote(in text: String, from start: String.Index) -> String.Index {
        var index = text.index(after: start)
        var escaped = false
        while index < text.endIndex {
            let character = text[index]
            if escaped {
                escaped = false
            } else if character == "\\" {
                escaped = true
            } else if character == "\"" {
                return text.index(after: index)
            }
            index = text.index(after: index)
        }
        return text.endIndex
    }

    private static func isFollowedByColon(in text: String, from start: String.Index) -> Bool {
        var index = start
        while index < text.endIndex, text[index] == " " || text[index] == "\t" {
            index = text.index(after: index)
        }
        return index < text.endIndex && text[index] == ":"
    }
}
