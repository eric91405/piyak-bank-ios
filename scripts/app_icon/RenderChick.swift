import AppKit
import Foundation
import Metal
import SceneKit
import simd

/// Renders the app-icon chick (mint hoodie bust) from the app's own model, `PiyakScene.swift`.
/// No Blender and no Android export: the same SceneKit geometry and clay materials as the app.
///
/// xcrun swiftc PiyakBank/Views/PiyakScene.swift scripts/app_icon/RenderChick.swift -o /tmp/piyak-icon-chick
/// /tmp/piyak-icon-chick /tmp/piyak-icon-master.png        # add --preview for a quick 640 px check
/// python3 scripts/app_icon/make_icons.py /tmp/piyak-icon-master.png
///
/// The output is a 2400x2400 RGBA PNG on a transparent background; make_icons.py adds the
/// background, the sparkles and the dark / tinted / watch variants.
@main
struct RenderChick {
    static let items = ["bodyFront": "bodyFront.hoodie_mint"]
    /// Chick yaw; the camera sits 16 degrees to its right, as in the earlier icon.
    static let turnDegrees: Float = 8
    /// The master frame is `frame` units wide at the target. make_icons.py keeps the central
    /// 2.22 / 2.6 of it for iOS and 2.5 / 2.6 for the watch.
    static let camera = (target: SIMD3<Float>(0, 1.5, 0), azimuth: Float(16), elevation: Float(9),
                         distance: Float(9), frame: Float(2.8))

    /// Soft key from the upper left, lavender fill, two rims that lift the silhouette off the
    /// purple background, and a faint light from below so the chin and hoodie do not go dark.
    static let lights: [(position: SIMD3<Float>, intensity: CGFloat, tint: UInt, shadow: Bool)] = [
        (SIMD3(-3.0, 5.5, 5.5), 900, 0xFFF9EC, true),
        (SIMD3(5.2, 1.8, 4.5), 330, 0xECE8FF, false),
        (SIMD3(2.8, 3.8, -4.8), 520, 0xFFFFFF, false),
        (SIMD3(-3.2, 2.8, -4.2), 330, 0xEDE6FF, false),
        (SIMD3(0.0, -2.2, 4.3), 150, 0xFFEAD0, false),
    ]
    static let ambient: (intensity: CGFloat, tint: UInt) = (400, 0xFFF8EE)

    static func main() throws {
        let arguments = Array(CommandLine.arguments.dropFirst())
        guard let output = arguments.first(where: { !$0.hasPrefix("--") }) else {
            print("usage: piyak-icon-chick <output.png> [--preview]"); exit(64)
        }
        let side = arguments.contains("--preview") ? 640 : 2400

        let scene = PiyakScene.make(equipped: items, animated: false, icon: true)
        scene.background.contents = NSColor.clear
        // Keep the model only; the icon has its own camera and lights.
        for node in scene.rootNode.childNodes where node.camera != nil || node.light != nil { node.removeFromParentNode() }
        guard let chick = scene.rootNode.childNode(withName: "piyak", recursively: false) else {
            print("The scene has no chick."); exit(1)
        }
        chick.simdEulerAngles.y = turnDegrees * .pi / 180

        let eye = SCNNode(); eye.camera = SCNCamera()
        eye.camera?.fieldOfView = CGFloat(2 * atan(camera.frame / 2 / camera.distance) * 180 / .pi)
        eye.camera?.zNear = 0.1; eye.camera?.zFar = 60
        let azimuth = camera.azimuth * .pi / 180, elevation = camera.elevation * .pi / 180
        eye.simdPosition = camera.target + camera.distance
            * SIMD3(sin(azimuth) * cos(elevation), sin(elevation), cos(azimuth) * cos(elevation))
        eye.look(at: SCNVector3(camera.target))
        scene.rootNode.addChildNode(eye)

        let fill = SCNNode(); fill.light = SCNLight(); fill.light?.type = .ambient
        fill.light?.intensity = ambient.intensity; fill.light?.color = color(ambient.tint)
        scene.rootNode.addChildNode(fill)
        for entry in lights {
            let node = SCNNode(); node.light = SCNLight()
            guard let light = node.light else { continue }
            light.type = .directional; light.intensity = entry.intensity; light.color = color(entry.tint)
            if entry.shadow {
                // Fixed projection: the automatic one draws nothing in some renderers.
                light.castsShadow = true; light.shadowMode = .forward
                light.shadowColor = color(0x5A4A8C, alpha: 0.3)
                light.shadowRadius = 12; light.shadowSampleCount = 32
                light.shadowMapSize = CGSize(width: 4096, height: 4096)
                light.automaticallyAdjustsShadowProjection = false
                light.orthographicScale = 2.4; light.zNear = 1; light.zFar = 30
            }
            node.simdPosition = camera.target + simd_normalize(entry.position - camera.target) * 12
            node.look(at: SCNVector3(camera.target))
            scene.rootNode.addChildNode(node)
        }

        let renderer = SCNRenderer(device: MTLCreateSystemDefaultDevice(), options: nil)
        renderer.scene = scene; renderer.pointOfView = eye
        let image = renderer.snapshot(atTime: 0, with: CGSize(width: side, height: side), antialiasingMode: .multisampling4X)
        guard let picture = image.cgImage(forProposedRect: nil, context: nil, hints: nil),
              let data = NSBitmapImageRep(cgImage: picture).representation(using: .png, properties: [:]) else {
            print("The render failed."); exit(1)
        }
        try data.write(to: URL(fileURLWithPath: output))
        print("Wrote \(picture.width)x\(picture.height) master to \(output)")
    }

    static func color(_ hex: UInt, alpha: CGFloat = 1) -> NSColor {
        NSColor(srgbRed: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255,
                blue: CGFloat(hex & 0xFF) / 255, alpha: alpha)
    }
}
