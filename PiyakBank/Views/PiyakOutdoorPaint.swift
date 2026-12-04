import CoreGraphics
import SceneKit
#if canImport(UIKit)
import UIKit
typealias OutdoorColor = UIColor
#else
import AppKit
typealias OutdoorColor = NSColor
#endif

/// Small pictures drawn in code (sky, paving, soft shadows). Core Graphics only, so
/// the same source also renders the places offscreen on a Mac for visual checks.
enum OutdoorPaint {
    static func color(_ hex: UInt, _ alpha: CGFloat = 1) -> OutdoorColor {
        OutdoorColor(red: CGFloat((hex >> 16) & 255) / 255, green: CGFloat((hex >> 8) & 255) / 255,
                     blue: CGFloat(hex & 255) / 255, alpha: alpha)
    }

    /// Draws with the origin at the top-left, like a UIKit image context.
    static func image(width: Int, height: Int, _ draw: (CGContext) -> Void) -> CGImage? {
        guard let space = CGColorSpace(name: CGColorSpace.sRGB),
              let context = CGContext(data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 0,
                                      space: space, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return nil }
        context.translateBy(x: 0, y: CGFloat(height)); context.scaleBy(x: 1, y: -1)
        draw(context)
        return context.makeImage()
    }

    static func fillRounded(_ context: CGContext, _ rect: CGRect, radius: CGFloat, _ tint: UInt, alpha: CGFloat = 1) {
        context.setFillColor(color(tint, alpha).cgColor)
        context.addPath(CGPath(roundedRect: rect, cornerWidth: radius, cornerHeight: radius, transform: nil))
        context.fillPath()
    }

    /// Top-to-bottom gradient over the whole picture.
    static func vertical(_ context: CGContext, height: Int, topToBottom colors: [UInt]) {
        let list = colors.map { color($0).cgColor } as CFArray
        guard let space = CGColorSpace(name: CGColorSpace.sRGB),
              let gradient = CGGradient(colorsSpace: space, colors: list, locations: nil) else { return }
        context.drawLinearGradient(gradient, start: .zero, end: CGPoint(x: 0, y: CGFloat(height)), options: [])
    }
}
