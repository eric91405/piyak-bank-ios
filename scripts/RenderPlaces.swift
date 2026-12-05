import AppKit
import Foundation
import Metal
import SceneKit
import simd

/// Offscreen pictures of the outdoor places, drawn by the same code the app uses.
/// No simulator: this is for comparing looks quickly and for a contact sheet to review.
///
/// xcrun swiftc PiyakBank/Views/PiyakScene.swift PiyakBank/Views/PiyakOutdoorPaint.swift \
///   PiyakBank/Views/PiyakOutdoorMeshes.swift PiyakBank/Views/PiyakOutdoorScene.swift \
///   PiyakBank/Views/PiyakOutdoorPlaces.swift PiyakBank/Views/PiyakOutdoorDecor.swift \
///   scripts/RenderPlaces.swift -o /tmp/piyak-places
/// /tmp/piyak-places <output directory> [street|farm|roof|camp ...]
///
/// The panel sizes match the home screen's short and tall 3D panels. A Mac renders
/// shadows and bloom slightly differently from an iPhone, so the simulator and a real
/// device still need their own look.

/// Stand-in for the app's `PiyakPlace` (that file needs SwiftUI and the design tokens).
enum PiyakPlace: String, CaseIterable {
    case room, street, farm, roof, camp
    var isOutdoor: Bool { self != .room }
}

@main
struct RenderPlaces {
    struct Shot {
        let label: String
        let expanded: Bool
        /// nil stands at the home spot; otherwise the index into the place's stops.
        let spot: Int?
        let pose: String
    }

    static let small = CGSize(width: 780, height: 680)
    static let large = CGSize(width: 780, height: 930)

    static func main() throws {
        let arguments = Array(CommandLine.arguments.dropFirst())
        guard let output = arguments.first else {
            print("usage: piyak-places <output directory> [place ...]"); exit(64)
        }
        let folder = URL(fileURLWithPath: output)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let wanted = arguments.dropFirst().compactMap(PiyakPlace.init(rawValue:))
        let places = wanted.isEmpty ? PiyakPlace.allCases.filter(\.isOutdoor) : wanted
        let renderer = SCNRenderer(device: MTLCreateSystemDefaultDevice(), options: nil)
        let equipped = PiyakScene.defaultItems

        for place in places {
            guard let stage = PiyakOutdoorScene.make(place: place, equipped: equipped) else { continue }
            let stops = stage.spots.indices.filter { stage.spots[$0].pose != .pass }
            let middle = stops.count > 2 ? stops[stops.count / 2] : stops.last
            let shots = [
                Shot(label: "small · greeting", expanded: false, spot: nil, pose: "greet"),
                Shot(label: "small · walking", expanded: false, spot: middle, pose: "walk"),
                Shot(label: "large · greeting", expanded: true, spot: nil, pose: "greet"),
                Shot(label: "large · visiting", expanded: true, spot: stops.dropFirst().first, pose: "stand"),
            ]
            renderer.scene = stage.scene
            renderer.pointOfView = stage.camera.node
            var tiles: [(String, CGImage)] = []
            for (index, shot) in shots.enumerated() {
                pose(stage, shot)
                stage.camera.setExpanded(shot.expanded, animated: false)
                SCNTransaction.flush()
                let size = shot.expanded ? large : small
                // The first frame snaps the following camera; the second is the picture.
                _ = renderer.snapshot(atTime: Double(index), with: size, antialiasingMode: .multisampling4X)
                let image = renderer.snapshot(atTime: Double(index) + 0.1, with: size, antialiasingMode: .multisampling4X)
                guard let cg = image.cgImage(forProposedRect: nil, context: nil, hints: nil) else { continue }
                try png(cg).write(to: folder.appendingPathComponent("\(place.rawValue)-\(index).png"))
                tiles.append((shot.label, cg))
            }
            try jpeg(sheet(title: "\(place.rawValue) — \(stage.walkLabel)", tiles: tiles))
                .write(to: folder.appendingPathComponent("\(place.rawValue).jpg"))
            let (triangles, draws) = cost(stage.scene.rootNode)
            print("\(place.rawValue): \(triangles) triangles in \(draws) draws")
        }
    }

    /// Stands the chick at a stop with a simple still pose (the app animates these).
    static func pose(_ stage: PiyakOutdoorStage, _ shot: Shot) {
        let chick = stage.chick
        var x = stage.home.x, z = stage.home.y, yaw = stage.homeYaw
        if let index = shot.spot {
            let spot = stage.spots[index]
            x = spot.x; z = spot.z; yaw = spot.facing
        }
        if shot.pose == "walk" { yaw = .pi * 0.92 }
        chick.simdPosition = SIMD3(x, stage.ground(x, z) + 0.02, z)
        chick.simdEulerAngles = SIMD3(0, yaw, 0)
        let wing = chick.childNode(withName: "wing.right", recursively: true)
        let head = chick.childNode(withName: "headRig", recursively: true)
        if rest == nil { rest = (wing?.simdEulerAngles ?? .zero, head?.simdEulerAngles ?? .zero) }
        wing?.simdEulerAngles = rest?.0 ?? .zero
        head?.simdEulerAngles = rest?.1 ?? .zero
        if shot.pose == "greet" {
            wing?.simdEulerAngles.z += 1.6
            head?.simdEulerAngles.z = -0.12
        }
    }
    nonisolated(unsafe) static var rest: (SIMD3<Float>, SIMD3<Float>)?

    static func cost(_ root: SCNNode) -> (Int, Int) {
        var triangles = 0, draws = 0
        root.enumerateHierarchy { node, _ in
            guard let geometry = node.geometry, !node.isHidden else { return }
            draws += geometry.elements.count
            triangles += geometry.elements.reduce(0) { $0 + $1.primitiveCount }
        }
        return (triangles, draws)
    }

    static func sheet(title: String, tiles: [(String, CGImage)]) -> CGImage {
        let gap = 16, header = 44, caption = 30, height = 600
        let widths = tiles.map { Int(Double($0.1.width) / Double($0.1.height) * Double(height)) }
        let width = widths.reduce(gap, { $0 + $1 + gap })
        let total = header + height + caption + gap
        let context = CGContext(data: nil, width: width, height: total, bitsPerComponent: 8, bytesPerRow: 0,
                                space: CGColorSpace(name: CGColorSpace.sRGB)!,
                                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        context.setFillColor(NSColor(white: 0.95, alpha: 1).cgColor)
        context.fill(CGRect(x: 0, y: 0, width: width, height: total))
        let graphics = NSGraphicsContext(cgContext: context, flipped: false)
        NSGraphicsContext.saveGraphicsState(); NSGraphicsContext.current = graphics
        let titleFont = NSFont.systemFont(ofSize: 20, weight: .semibold), labelFont = NSFont.systemFont(ofSize: 14)
        (title as NSString).draw(at: CGPoint(x: gap, y: total - header + 10),
                                 withAttributes: [.font: titleFont, .foregroundColor: NSColor.darkGray])
        var x = gap
        for (index, tile) in tiles.enumerated() {
            let rect = CGRect(x: x, y: caption + gap / 2, width: widths[index], height: height)
            context.draw(tile.1, in: rect)
            (tile.0 as NSString).draw(at: CGPoint(x: x + 4, y: 6), withAttributes: [.font: labelFont, .foregroundColor: NSColor.darkGray])
            x += widths[index] + gap
        }
        NSGraphicsContext.restoreGraphicsState()
        return context.makeImage()!
    }

    static func png(_ image: CGImage) -> Data {
        NSBitmapImageRep(cgImage: image).representation(using: .png, properties: [:]) ?? Data()
    }
    static func jpeg(_ image: CGImage) -> Data {
        NSBitmapImageRep(cgImage: image).representation(using: .jpeg, properties: [.compressionFactor: 0.9]) ?? Data()
    }
}
