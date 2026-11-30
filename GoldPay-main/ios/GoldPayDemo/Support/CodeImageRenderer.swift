import CoreImage
import CoreImage.CIFilterBuiltins
import SwiftUI
import UIKit

enum CodeImageRenderer {
    private static let context = CIContext(options: nil)

    static func qrCode(from string: String) -> UIImage? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(string.utf8)
        filter.correctionLevel = "M"
        guard let output = filter.outputImage else { return nil }

        let scaled = output.transformed(by: CGAffineTransform(scaleX: 12, y: 12))
        guard let cgImage = context.createCGImage(scaled, from: scaled.extent) else { return nil }
        return UIImage(cgImage: cgImage)
    }

    static func code128(from string: String) -> UIImage? {
        let filter = CIFilter.code128BarcodeGenerator()
        filter.message = Data(string.utf8)
        filter.quietSpace = 2
        guard let output = filter.outputImage else { return nil }

        let scaled = output.transformed(by: CGAffineTransform(scaleX: 4, y: 4))
        guard let cgImage = context.createCGImage(scaled, from: scaled.extent) else { return nil }
        return UIImage(cgImage: cgImage)
    }
}

struct CodeImageView: View {
    enum Style {
        case qr, barcode
    }

    let value: String
    let style: Style

    var body: some View {
        if let image = rendered {
            Image(uiImage: image)
                .resizable()
                .interpolation(.none)
                .scaledToFit()
        } else {
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .fill(Color.black.opacity(0.05))
                .overlay(
                    Image(systemName: "qrcode")
                        .font(.system(size: 30))
                        .foregroundColor(.gray)
                )
        }
    }

    private var rendered: UIImage? {
        switch style {
        case .qr:
            return CodeImageRenderer.qrCode(from: value)
        case .barcode:
            return CodeImageRenderer.code128(from: value)
        }
    }
}
