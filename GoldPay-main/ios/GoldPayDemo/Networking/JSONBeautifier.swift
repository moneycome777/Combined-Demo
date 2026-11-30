import Foundation

/// Lays JSON out as multi-line, four-space-indented text with the keys in the
/// order the server sent them.
///
/// `JSONSerialization` cannot do this: `.prettyPrinted` is fixed at two spaces,
/// and `[String: Any]` / `NSDictionary` lose the document order (`.sortedKeys`
/// only recovers alphabetical order). Logs are read by eye while comparing
/// request/response pairs, so both matter. Numbers are copied as written and
/// `true`/`false`/`null` stay unquoted; anything that is not valid JSON
/// returns nil and the caller keeps the raw body.
enum JSONBeautifier {
    static func prettyPrinted(
        _ text: String,
        indentWidth: Int = 4,
        redactingPassword: Bool = false
    ) -> String? {
        var parser = Parser(text)
        guard var value = parser.parse() else { return nil }
        if redactingPassword {
            value = value.redacting("password")
        }
        var output = ""
        write(value, indentWidth: indentWidth, level: 0, into: &output)
        return output
    }

    static func prettyPrinted(
        _ data: Data,
        indentWidth: Int = 4,
        redactingPassword: Bool = false
    ) -> String? {
        guard let text = String(data: data, encoding: .utf8) else { return nil }
        return prettyPrinted(text, indentWidth: indentWidth, redactingPassword: redactingPassword)
    }
}

// MARK: - Value tree

private indirect enum PrettyJSONValue {
    case object([(key: String, value: PrettyJSONValue)])
    case array([PrettyJSONValue])
    case string(String)
    case number(String)
    case bool(Bool)
    case null
}

private extension PrettyJSONValue {
    /// Replaces a top-level member's value, used to keep `/api/login`
    /// passwords out of the log.
    func redacting(_ key: String) -> PrettyJSONValue {
        guard case .object(var members) = self else { return self }
        for index in members.indices where members[index].key == key {
            members[index].value = .string("<redacted>")
        }
        return .object(members)
    }
}

// MARK: - Ordered parser

/// Recursive-descent parser over `[Character]`, so each object keeps the key
/// order it appeared in. Rejects trailing content, so a non-JSON body (plain
/// text, HTML error page) yields nil instead of a garbled layout.
private struct Parser {
    private let characters: [Character]
    private var index = 0

    init(_ text: String) {
        characters = Array(text)
    }

    mutating func parse() -> PrettyJSONValue? {
        skipWhitespace()
        guard let value = parseValue() else { return nil }
        skipWhitespace()
        guard index == characters.count else { return nil }
        return value
    }

    private mutating func parseValue() -> PrettyJSONValue? {
        skipWhitespace()
        guard index < characters.count else { return nil }
        switch characters[index] {
        case "{":
            return parseObject()
        case "[":
            return parseArray()
        case "\"":
            return parseString().map(PrettyJSONValue.string)
        case "t":
            return parseLiteral("true", .bool(true))
        case "f":
            return parseLiteral("false", .bool(false))
        case "n":
            return parseLiteral("null", .null)
        default:
            return parseNumber().map(PrettyJSONValue.number)
        }
    }

    private mutating func parseObject() -> PrettyJSONValue? {
        index += 1
        var members: [(key: String, value: PrettyJSONValue)] = []
        skipWhitespace()
        if index < characters.count, characters[index] == "}" {
            index += 1
            return .object(members)
        }
        while true {
            skipWhitespace()
            guard let key = parseString() else { return nil }
            skipWhitespace()
            guard index < characters.count, characters[index] == ":" else { return nil }
            index += 1
            guard let value = parseValue() else { return nil }
            members.append((key, value))
            skipWhitespace()
            guard index < characters.count else { return nil }
            if characters[index] == "," {
                index += 1
                continue
            }
            if characters[index] == "}" {
                index += 1
                return .object(members)
            }
            return nil
        }
    }

    private mutating func parseArray() -> PrettyJSONValue? {
        index += 1
        var values: [PrettyJSONValue] = []
        skipWhitespace()
        if index < characters.count, characters[index] == "]" {
            index += 1
            return .array(values)
        }
        while true {
            guard let value = parseValue() else { return nil }
            values.append(value)
            skipWhitespace()
            guard index < characters.count else { return nil }
            if characters[index] == "," {
                index += 1
                continue
            }
            if characters[index] == "]" {
                index += 1
                return .array(values)
            }
            return nil
        }
    }

    private mutating func parseString() -> String? {
        guard index < characters.count, characters[index] == "\"" else { return nil }
        index += 1
        var result = String()
        while index < characters.count {
            let character = characters[index]
            index += 1
            if character == "\"" { return result }
            guard character == "\\" else {
                result.append(character)
                continue
            }
            guard index < characters.count else { return nil }
            let escape = characters[index]
            index += 1
            switch escape {
            case "\"": result.append("\"")
            case "\\": result.append("\\")
            case "/": result.append("/")
            case "b": result.append("\u{08}")
            case "f": result.append("\u{0C}")
            case "n": result.append("\n")
            case "r": result.append("\r")
            case "t": result.append("\t")
            case "u":
                guard index + 4 <= characters.count,
                      let code = UInt32(String(characters[index..<index + 4]), radix: 16) else {
                    return nil
                }
                index += 4
                if (0xD800...0xDBFF).contains(code),
                   index + 6 <= characters.count,
                   characters[index] == "\\",
                   characters[index + 1] == "u",
                   let low = UInt32(String(characters[index + 2..<index + 6]), radix: 16),
                   (0xDC00...0xDFFF).contains(low) {
                    let combined = 0x10000 + ((code - 0xD800) << 10) + (low - 0xDC00)
                    if let scalar = Unicode.Scalar(combined) {
                        result.unicodeScalars.append(scalar)
                    }
                    index += 6
                } else if let scalar = Unicode.Scalar(code) {
                    result.unicodeScalars.append(scalar)
                } else {
                    return nil
                }
            default:
                return nil
            }
        }
        return nil
    }

    private mutating func parseNumber() -> String? {
        let start = index
        while index < characters.count, "-+.eE0123456789".contains(characters[index]) {
            index += 1
        }
        guard index > start else { return nil }
        return String(characters[start..<index])
    }

    private mutating func parseLiteral(_ literal: String, _ value: PrettyJSONValue) -> PrettyJSONValue? {
        let expected = Array(literal)
        guard index + expected.count <= characters.count,
              Array(characters[index..<index + expected.count]) == expected else {
            return nil
        }
        index += expected.count
        return value
    }

    private mutating func skipWhitespace() {
        while index < characters.count, characters[index] == " "
            || characters[index] == "\n"
            || characters[index] == "\r"
            || characters[index] == "\t" {
            index += 1
        }
    }
}

// MARK: - Layout

private func write(_ value: PrettyJSONValue, indentWidth: Int, level: Int, into output: inout String) {
    let newline = "\n" + String(repeating: " ", count: indentWidth * (level + 1))
    let closing = "\n" + String(repeating: " ", count: indentWidth * level)

    switch value {
    case .object(let members):
        guard !members.isEmpty else {
            output += "{}"
            return
        }
        output += "{"
        for (offset, member) in members.enumerated() {
            output += newline
            output += quoted(member.key)
            output += ": "
            write(member.value, indentWidth: indentWidth, level: level + 1, into: &output)
            if offset < members.count - 1 { output += "," }
        }
        output += closing + "}"
    case .array(let values):
        guard !values.isEmpty else {
            output += "[]"
            return
        }
        output += "["
        for (offset, element) in values.enumerated() {
            output += newline
            write(element, indentWidth: indentWidth, level: level + 1, into: &output)
            if offset < values.count - 1 { output += "," }
        }
        output += closing + "]"
    case .string(let text):
        output += quoted(text)
    case .number(let literal):
        output += literal
    case .bool(let flag):
        output += flag ? "true" : "false"
    case .null:
        output += "null"
    }
}

private func quoted(_ value: String) -> String {
    var output = "\""
    for scalar in value.unicodeScalars {
        switch scalar {
        case "\"": output += "\\\""
        case "\\": output += "\\\\"
        case "\n": output += "\\n"
        case "\r": output += "\\r"
        case "\t": output += "\\t"
        default:
            if scalar.value < 0x20 {
                output += String(format: "\\u%04x", scalar.value)
            } else {
                output.unicodeScalars.append(scalar)
            }
        }
    }
    return output + "\""
}
