import SwiftUI

struct ScannerView: View {
    @Environment(\.dismiss) private var dismiss
    @Binding var scannedCode: String?

    @State private var manualCode = ""
    @State private var cameraError: String?
    @FocusState private var manualFieldFocused: Bool

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()

            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    header
                    scannerFrame

                    if cameraError == nil {
                        Text("Align the merchant QR code inside the frame. It is read automatically.")
                            .font(.footnote)
                            .foregroundColor(.secondary)
                    }

                    manualEntry
                    hint
                }
                .padding(.horizontal, 20)
                .padding(.top, 14)
                .padding(.bottom, 30)
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .preferredColorScheme(.dark)
    }

    private var header: some View {
        HStack(alignment: .top) {
            VStack(alignment: .leading, spacing: 3) {
                Text("Scan to Pay")
                    .font(.system(size: 26, weight: .bold, design: .rounded))
                Text("Point the camera at a merchant QR code")
                    .font(.footnote)
                    .foregroundColor(.secondary)
            }

            Spacer()

            Button {
                dismiss()
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundColor(.primary)
                    .frame(width: 34, height: 34)
                    .background(Color.white.opacity(0.08), in: Circle())
            }
            .buttonStyle(.plain)
        }
    }

    private var scannerFrame: some View {
        ZStack {
            if let cameraError {
                VStack(spacing: 12) {
                    Image(systemName: "video.slash")
                        .font(.system(size: 34, weight: .light))
                        .foregroundColor(GoldTheme.goldBright)
                    Text("Camera unavailable")
                        .font(.headline)
                    Text(cameraError)
                        .font(.footnote)
                        .foregroundColor(.secondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 22)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                CameraScannerView(
                    onCode: handleScannedCode,
                    onError: { message in
                        withAnimation(.easeInOut) {
                            cameraError = message
                        }
                    }
                )

                ScannerReticle()
                    .padding(38)
                    .allowsHitTesting(false)
            }
        }
        .frame(height: 320)
        .frame(maxWidth: .infinity)
        .background(Color.white.opacity(0.035))
        .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .stroke(GoldTheme.gold.opacity(0.28), lineWidth: 1)
        )
    }

    private var manualEntry: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Enter the code manually")
                .font(.subheadline.weight(.semibold))

            HStack(spacing: 10) {
                TextField("Merchant QR code value", text: $manualCode)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.go)
                    .focused($manualFieldFocused)
                    .onSubmit(submitManualCode)
                    .foregroundColor(.primary)
                    .padding(13)
                    .background(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .fill(Color.white.opacity(0.065))
                            .overlay(
                                RoundedRectangle(cornerRadius: 12, style: .continuous)
                                    .stroke(Color.white.opacity(0.09), lineWidth: 1)
                            )
                    )

                Button(action: submitManualCode) {
                    Text("Pay")
                }
                .buttonStyle(GoldButtonStyle())
                .frame(width: 84)
                .disabled(manualCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                .opacity(manualCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? 0.5 : 1)
            }
        }
        .padding(16)
        .background(GoldTheme.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .stroke(Color.white.opacity(0.06), lineWidth: 1)
        )
    }

    private var hint: some View {
        InfoNote(
            icon: "lightbulb",
            text: "The Simulator has no camera. Paste the merchant code string here instead. Real scans still require a valid Alipay+ sandbox QR code and backend connectivity."
        )
    }

    private func handleScannedCode(_ value: String) {
        let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, scannedCode == nil else { return }
        AppLog.ui("merchant code captured (\(trimmed.count) chars): \(trimmed.clippedToLog())")
        scannedCode = trimmed
        dismiss()
    }

    private func submitManualCode() {
        AppLog.ui("manual entry: Pay tapped with \(manualCode.count)-char code")
        manualFieldFocused = false
        handleScannedCode(manualCode)
    }
}

struct ScannerReticle: View {
    var color: Color = GoldTheme.goldBright
    var length: CGFloat = 30
    var lineWidth: CGFloat = 3

    var body: some View {
        GeometryReader { proxy in
            let rect = CGRect(origin: .zero, size: proxy.size).insetBy(dx: lineWidth / 2, dy: lineWidth / 2)

            Path { path in
                // Top left
                path.move(to: CGPoint(x: rect.minX, y: rect.minY + length))
                path.addLine(to: CGPoint(x: rect.minX, y: rect.minY))
                path.addLine(to: CGPoint(x: rect.minX + length, y: rect.minY))
                // Top right
                path.move(to: CGPoint(x: rect.maxX - length, y: rect.minY))
                path.addLine(to: CGPoint(x: rect.maxX, y: rect.minY))
                path.addLine(to: CGPoint(x: rect.maxX, y: rect.minY + length))
                // Bottom right
                path.move(to: CGPoint(x: rect.maxX, y: rect.maxY - length))
                path.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
                path.addLine(to: CGPoint(x: rect.maxX - length, y: rect.maxY))
                // Bottom left
                path.move(to: CGPoint(x: rect.minX + length, y: rect.maxY))
                path.addLine(to: CGPoint(x: rect.minX, y: rect.maxY))
                path.addLine(to: CGPoint(x: rect.minX, y: rect.maxY - length))
            }
            .stroke(color, style: StrokeStyle(lineWidth: lineWidth, lineCap: .round, lineJoin: .round))
        }
    }
}
