import Foundation
import Vision
import CoreGraphics
import ImageIO

/// 1.1.5 (121): reads the text in a photo or screenshot on the device itself (Vision), for Quick Add.
/// Nothing leaves the device.
enum TextFromImage {
    static func read(_ data: Data) async -> String {
        guard let src = CGImageSourceCreateWithData(data as CFData, nil),
              let image = CGImageSourceCreateImageAtIndex(src, 0, nil) else { return "" }
        let orientation: CGImagePropertyOrientation = {
            let props = CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [CFString: Any]
            let raw = props?[kCGImagePropertyOrientation] as? UInt32 ?? 1
            return CGImagePropertyOrientation(rawValue: raw) ?? .up
        }()
        return await withCheckedContinuation { cont in
            let request = VNRecognizeTextRequest { req, _ in
                let lines = (req.results as? [VNRecognizedTextObservation] ?? [])
                    .sorted { a, b in
                        // top to bottom, then left to right (Vision's origin is bottom-left)
                        abs(a.boundingBox.midY - b.boundingBox.midY) > 0.01
                            ? a.boundingBox.midY > b.boundingBox.midY
                            : a.boundingBox.minX < b.boundingBox.minX
                    }
                    .compactMap { $0.topCandidates(1).first?.string }
                cont.resume(returning: lines.joined(separator: "\n"))
            }
            request.recognitionLevel = .accurate
            request.usesLanguageCorrection = true
            request.automaticallyDetectsLanguage = true
            DispatchQueue.global(qos: .userInitiated).async {
                do {
                    try VNImageRequestHandler(cgImage: image, orientation: orientation).perform([request])
                } catch {
                    cont.resume(returning: "")
                }
            }
        }
    }
}
