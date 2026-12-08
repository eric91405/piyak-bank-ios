// What the app's small model files (the snack cart, snacks, crops) need to compile for
// the Mac tool unchanged. They `import UIKit` for colours and pictures; this module is
// given to them under that name (`-module-alias UIKit=PiyakModelSupport`, see SCENE.md).
// The shared scene sources must not see it: they choose AppKit where UIKit is missing.
@_exported import AppKit

public typealias UIColor = NSColor
public typealias UIImage = NSImage

public final class UIScreen {
    public static let main = UIScreen()
    /// The pictures of snacks and crops are drawn at 120 points; twice that in pixels.
    public let scale: CGFloat = 2
}

public extension NSImage {
    enum Orientation { case up }
    var cgImage: CGImage? { cgImage(forProposedRect: nil, context: nil, hints: nil) }
    convenience init(cgImage: CGImage, scale: CGFloat, orientation: Orientation) {
        self.init(cgImage: cgImage, size: NSSize(width: CGFloat(cgImage.width) / scale, height: CGFloat(cgImage.height) / scale))
    }
}

/// Stand-in for the walk: `PiyakSnackCart.detour` asks it whether a path crosses the cart,
/// which nothing in the tool walks. The real test is ported in the Android core.
public enum PiyakOutdoorBehavior {
    public static func crosses(_ a: SIMD2<Float>, _ b: SIMD2<Float>, center: SIMD2<Float>, half: SIMD2<Float>) -> Bool { false }
}
