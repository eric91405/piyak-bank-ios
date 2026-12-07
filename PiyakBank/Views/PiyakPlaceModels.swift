import SceneKit
import UIKit

/// The farm plot's crops and the campfire's marshmallow, built from SceneKit shapes like
/// the snacks. Kept apart from the fingerprinted scene sources so no preview changes.
enum PiyakCropModel {
    private typealias M = PiyakSnackModel

    // MARK: - Harvest (held up by the chick, shown in sheets and books)

    /// The harvested crop, centred, about a third of a unit tall, best side to +z.
    static func produce(_ id: String) -> SCNNode {
        let root = SCNNode()
        switch id {
        case "lettuce": lettuce(root)
        case "carrot": carrot(root)
        case "tomato": tomatoes(root)
        case "strawberry": strawberry(root)
        case "corn": cob(root)
        case "watermelon": watermelon(root)
        default: lettuce(root)
        }
        return root
    }

    private static func lettuce(_ root: SCNNode) {
        M.add(M.ellipsoid(0.11, 0.1, 0.11, 0xC5EE98), root, 0, 0.01, 0)
        for k in 0..<8 {
            let a = Float(k) / 8 * 2 * .pi
            let leaf = M.ellipsoid(0.1, 0.085, 0.045, k.isMultiple(of: 2) ? 0x8ED36B : 0x77C658)
            leaf.simdEulerAngles = SIMD3(0, -a, 0.55)
            let holder = SCNNode(); holder.simdEulerAngles.y = a
            M.add(leaf, holder, 0.1, -0.02, 0)
            root.addChildNode(holder)
        }
    }

    private static func carrot(_ root: SCNNode) {
        M.add(M.node(SCNCone(topRadius: 0.07, bottomRadius: 0.012, height: 0.34), 0xF39A3E), root, 0, -0.04, 0)
        for k in 0..<3 {
            let ridge = M.node(SCNTorus(ringRadius: 0.058 - CGFloat(k) * 0.014, pipeRadius: 0.006), 0xE0842C)
            M.add(ridge, root, 0, 0.06 - Float(k) * 0.07, 0)
        }
        for side: Float in [-1, 0, 1] {
            let leaf = M.ellipsoid(0.022, 0.12, 0.018, 0x5DBE55)
            leaf.simdEulerAngles.z = side * 0.4
            M.add(leaf, root, side * 0.035, 0.22, 0)
        }
    }

    private static func tomatoes(_ root: SCNNode) {
        let stem = M.cylinder(0.01, 0.2, 0x4FA34A); stem.simdEulerAngles.z = 0.3
        M.add(stem, root, 0.01, 0.1, -0.02)
        for (x, y, z) in [(Float(-0.065), Float(0.01), Float(0.02)), (0.065, 0.0, 0.03), (0.0, -0.09, 0.04), (0.01, 0.075, -0.03)] {
            M.add(M.sphere(0.068, 0xF0473A), root, x, y, z)
            let cap = M.ellipsoid(0.035, 0.008, 0.035, 0x4FA34A)
            M.add(cap, root, x, y + 0.066, z)
        }
    }

    private static func strawberry(_ root: SCNNode) {
        let body = M.sphere(0.1, 0xF0465A); body.simdScale = SIMD3(1, 1.05, 0.95)
        M.add(body, root, 0, 0.02, 0)
        M.add(M.node(SCNCone(topRadius: 0.085, bottomRadius: 0.012, height: 0.12), 0xF0465A), root, 0, -0.1, 0)
        for (x, y) in [(Float(-0.05), Float(0.04)), (0.0, 0.06), (0.05, 0.035), (-0.03, -0.02), (0.03, -0.03), (0.0, -0.08), (-0.06, -0.04), (0.06, -0.01)] {
            M.add(M.sphere(0.009, 0xFFE38A), root, x, y, sqrt(max(0, 0.0095 - x * x - y * y * 0.6)) + 0.002)
        }
        for k in 0..<5 {
            let a = Float(k) / 5 * 2 * .pi
            let holder = SCNNode(); holder.simdEulerAngles.y = a
            let leaf = M.ellipsoid(0.05, 0.012, 0.022, 0x4FB04A); leaf.simdEulerAngles.z = -0.35
            M.add(leaf, holder, 0.04, 0.115, 0)
            root.addChildNode(holder)
        }
        M.add(M.cylinder(0.01, 0.06, 0x4FA34A), root, 0, 0.15, 0)
    }

    private static func cob(_ root: SCNNode) {
        let ear = SCNNode(); ear.simdEulerAngles.z = 0.35
        M.add(M.node(SCNCapsule(capRadius: 0.062, height: 0.32), 0xF7D04A), ear, 0, 0, 0)
        for row in 0..<4 {
            for k in 0..<3 {
                M.add(M.sphere(0.016, 0xFFE07A), ear, Float(k - 1) * 0.034, 0.09 - Float(row) * 0.055, 0.052)
            }
        }
        for side: Float in [-1, 1] {
            let husk = M.ellipsoid(0.045, 0.16, 0.03, 0x7CC95A)
            husk.simdEulerAngles.z = side * 0.28
            M.add(husk, ear, side * 0.06, -0.06, 0.01)
        }
        root.addChildNode(ear)
    }

    private static func watermelon(_ root: SCNNode) {
        M.add(M.ellipsoid(0.19, 0.16, 0.17, 0x6CC152), root, 0, 0, 0)
        for k in 0..<6 {
            let stripe = M.ellipsoid(0.196, 0.166, 0.028, 0x2F7D32)
            stripe.simdEulerAngles.y = Float(k) / 6 * .pi
            M.add(stripe, root, 0, 0, 0)
        }
        M.add(M.cylinder(0.012, 0.05, 0x8A6A3A), root, 0, 0.17, 0)
    }

    // MARK: - The plot in the farm

    /// A raised wooden bed with soil, a sign post, and `plant` at the soil's top.
    static func plot() -> (root: SCNNode, plant: SCNNode, sign: SCNNode, sparkle: SCNNode) {
        let root = SCNNode()
        let wood: UInt = 0xB07A4F
        for z: Float in [-0.6, 0.6] { M.add(board(1.6, 0.36, 0.14, wood), root, 0, 0.18, z) }
        for x: Float in [-0.73, 0.73] { M.add(board(0.14, 0.36, 1.06, wood), root, x, 0.18, 0) }
        M.add(board(1.46, 0.06, 1.08, 0x6E4630), root, 0, 0.3, 0)
        for (x, z) in [(Float(-0.45), Float(-0.3)), (0.4, 0.28), (-0.1, 0.35), (0.42, -0.32)] {
            M.add(M.ellipsoid(0.12, 0.035, 0.1, 0x7A5038), root, x, 0.33, z)
        }
        let plant = SCNNode(); plant.simdPosition = SIMD3(0, 0.33, 0)
        root.addChildNode(plant)
        // A little sign at the front corner shows what grows here.
        let sign = SCNNode(); sign.simdPosition = SIMD3(-0.62, 0, 0.66)
        M.add(M.cylinder(0.025, 0.72, 0xC79A6B), sign, 0, 0.36, 0)
        M.add(board(0.38, 0.3, 0.04, 0xFFF3D6), sign, 0, 0.74, 0.01)
        let badge = SCNNode(); badge.name = "sign.picture"; badge.simdPosition = SIMD3(0, 0.74, 0.07)
        sign.addChildNode(badge)
        root.addChildNode(sign)
        // Shown when the crop is ready: a soft golden twinkle above it.
        let sparkle = SCNNode()
        for (k, spin) in [Float(0), .pi / 4].enumerated() {
            let star = SCNNode()
            for axis in 0..<2 {
                let ray = M.node(SCNBox(width: 0.06, height: 0.3 - CGFloat(k) * 0.1, length: 0.03, chamferRadius: 0.015), 0xFFD84A)
                ray.geometry?.firstMaterial?.lightingModel = .constant
                ray.simdEulerAngles.z = Float(axis) * .pi / 2
                star.addChildNode(ray)
            }
            star.simdEulerAngles.z = spin
            sparkle.addChildNode(star)
        }
        sparkle.isHidden = true
        root.addChildNode(sparkle)
        return (root, plant, sign, sparkle)
    }

    /// How tall the plant at `stage` stands above the soil, for the twinkle.
    static func height(_ id: String, stage: Int) -> Float {
        guard stage >= 3 else { return [0.1, 0.25, 0.5][max(0, stage)] }
        switch id {
        case "tomato": return 1.2
        case "corn": return 1.6
        case "watermelon": return 0.45
        case "strawberry", "lettuce": return 0.35
        default: return 0.55
        }
    }

    /// The crop in the plot: 0 seed mound, 1 sprout, 2 young plant, 3 ready to pick.
    static func plant(_ id: String, stage: Int) -> SCNNode {
        let root = SCNNode()
        switch stage {
        case ..<1:
            M.add(M.ellipsoid(0.16, 0.06, 0.16, 0x5E3A26), root, 0, 0.02, 0)
            for x: Float in [-0.05, 0.05] { M.add(M.sphere(0.018, 0xE9D8A6), root, x, 0.07, 0.02) }
        case 1:
            for x: Float in id == "corn" || id == "watermelon" ? [0] : [-0.32, 0.32] { sprout(root, x) }
        case 2:
            young(id, root)
        default:
            mature(id, root)
        }
        return root
    }

    private static func sprout(_ root: SCNNode, _ x: Float) {
        M.add(M.cylinder(0.018, 0.16, 0x8ED36B), root, x, 0.08, 0)
        for side: Float in [-1, 1] {
            let leaf = M.ellipsoid(0.08, 0.018, 0.045, 0x9BDB76)
            leaf.simdEulerAngles.z = side * 0.45
            M.add(leaf, root, x + side * 0.065, 0.17, 0)
        }
    }

    private static func leafy(_ root: SCNNode, x: Float, z: Float = 0, size: Float, tint: UInt = 0x6CC45C) {
        for k in 0..<5 {
            let a = Float(k) / 5 * 2 * .pi
            let holder = SCNNode(); holder.simdEulerAngles.y = a
            let leaf = M.ellipsoid(0.17 * size, 0.03 * size, 0.08 * size, k.isMultiple(of: 2) ? tint : 0x7FCF66)
            leaf.simdEulerAngles.z = 0.55
            M.add(leaf, holder, 0.12 * size, 0.1 * size, 0)
            holder.simdPosition = SIMD3(x, 0, z)
            root.addChildNode(holder)
        }
    }

    private static func young(_ id: String, _ root: SCNNode) {
        switch id {
        case "corn":
            M.add(M.cylinder(0.035, 0.7, 0x7FC95E), root, 0, 0.35, 0)
            for (y, side) in [(Float(0.3), Float(1)), (0.48, -1), (0.62, 1)] {
                let leaf = M.ellipsoid(0.26, 0.02, 0.05, 0x6CC45C); leaf.simdEulerAngles.z = side * -0.5
                M.add(leaf, root, side * 0.18, y, 0)
            }
        case "tomato":
            M.add(M.cylinder(0.03, 0.8, 0xC79A6B), root, 0, 0.4, -0.12)
            for y: Float in [0.25, 0.5] { M.add(M.ellipsoid(0.2, 0.15, 0.2, 0x5BB653), root, 0, y, 0) }
        case "watermelon":
            leafy(root, x: 0, size: 1.2)
            M.add(M.ellipsoid(0.08, 0.065, 0.07, 0x7FCB5E), root, 0.22, 0.06, 0.25)
        default:
            leafy(root, x: -0.3, size: 0.85)
            leafy(root, x: 0.3, size: 0.85)
        }
    }

    private static func mature(_ id: String, _ root: SCNNode) {
        switch id {
        case "lettuce":
            for x: Float in [-0.34, 0.34] {
                let head = produce("lettuce"); head.simdScale = SIMD3(repeating: 1.55); head.simdPosition = SIMD3(x, 0.13, 0)
                root.addChildNode(head)
            }
        case "carrot":
            for x: Float in [-0.42, 0, 0.42] {
                M.add(M.cylinder(0.075, 0.06, 0xF39A3E), root, x, 0.02, 0)
                for side: Float in [-1, -0.3, 0.4, 1] {
                    let frond = M.ellipsoid(0.035, 0.2, 0.025, 0x5DBE55)
                    frond.simdEulerAngles = SIMD3(side * 0.15, 0, side * 0.42)
                    M.add(frond, root, x + side * 0.06, 0.22, 0)
                }
            }
        case "tomato":
            M.add(M.cylinder(0.03, 1.15, 0xC79A6B), root, 0, 0.57, -0.15)
            for (y, s) in [(Float(0.3), Float(0.26)), (0.62, 0.23), (0.92, 0.18)] {
                M.add(M.ellipsoid(s, s * 0.8, s, 0x5BB653), root, 0, y, 0)
            }
            for (x, y, z) in [(Float(-0.2), Float(0.36), Float(0.18)), (0.22, 0.5, 0.15), (-0.12, 0.72, 0.2), (0.16, 0.84, 0.12),
                              (0.05, 0.3, 0.26), (-0.22, 0.58, 0.06)] {
                M.add(M.sphere(0.075, 0xF0473A), root, x, y, z)
            }
        case "strawberry":
            for x: Float in [-0.32, 0.32] {
                leafy(root, x: x, size: 0.8, tint: 0x4FB04A)
                for (dx, dz) in [(Float(-0.18), Float(0.16)), (0.16, 0.2), (0.0, -0.2)] {
                    let berry = produce("strawberry"); berry.simdScale = SIMD3(repeating: 0.72)
                    berry.simdPosition = SIMD3(x + dx, 0.07, dz)
                    root.addChildNode(berry)
                }
            }
        case "corn":
            for x: Float in [-0.32, 0.32] {
                M.add(M.cylinder(0.04, 1.5, 0x8BCB5E), root, x, 0.75, 0)
                for (y, side) in [(Float(0.35), Float(1)), (0.6, -1), (0.85, 1), (1.1, -1)] {
                    let leaf = M.ellipsoid(0.32, 0.02, 0.06, 0x6CC45C); leaf.simdEulerAngles.z = side * -0.45
                    M.add(leaf, root, x + side * 0.22, y, 0)
                }
                let ear = produce("corn"); ear.simdScale = SIMD3(repeating: 1.1)
                ear.simdPosition = SIMD3(x + 0.08, 0.78, 0.07); ear.simdEulerAngles.z = -0.2
                root.addChildNode(ear)
                for k in 0..<3 {
                    let tassel = M.ellipsoid(0.02, 0.1, 0.02, 0xE2B866); tassel.simdEulerAngles.z = Float(k - 1) * 0.5
                    M.add(tassel, root, x, 1.56, 0)
                }
            }
        case "watermelon":
            for (x, z) in [(Float(-0.5), Float(-0.3)), (0.5, 0.3), (-0.45, 0.35), (0.48, -0.32)] {
                let leaf = M.ellipsoid(0.17, 0.03, 0.13, 0x5BB653); leaf.simdEulerAngles.y = x * z * 4
                M.add(leaf, root, x, 0.03, z)
            }
            let melon = produce("watermelon"); melon.simdScale = SIMD3(repeating: 1.9); melon.simdPosition = SIMD3(0, 0.28, 0.02)
            root.addChildNode(melon)
        default:
            leafy(root, x: 0, size: 1)
        }
    }

    private static func board(_ x: CGFloat, _ y: CGFloat, _ z: CGFloat, _ tint: UInt) -> SCNNode {
        M.node(SCNBox(width: x, height: y, length: z, chamferRadius: min(x, y, z) * 0.25), tint)
    }

    /// The crop's picture for the plot sheet and the harvest book.
    @MainActor static func thumbnail(_ id: String, points: CGFloat = 120) -> UIImage? {
        M.picture(key: "crop." + id, points: points) { produce(id) }
    }
}

/// The campfire's roasting stick: a long stick with a marshmallow near its tip.
enum PiyakCampModel {
    static let stickLength: Float = 1.3

    /// The stick runs along +z from the holder's origin (the wing); the marshmallow is its last child.
    static func stick() -> (holder: SCNNode, marshmallow: SCNNode) {
        let holder = SCNNode()
        let stick = PiyakSnackModel.cylinder(0.018, CGFloat(stickLength), 0x9A6A48)
        stick.simdEulerAngles.x = .pi / 2
        stick.simdPosition = SIMD3(0, 0, stickLength / 2)
        holder.addChildNode(stick)
        let marshmallow = PiyakSnackModel.node(SCNCapsule(capRadius: 0.075, height: 0.19), 0xFFFBF2)
        marshmallow.simdEulerAngles.x = .pi / 2
        marshmallow.simdPosition = SIMD3(0, 0, stickLength - 0.12)
        holder.addChildNode(marshmallow)
        return (holder, marshmallow)
    }

    /// White, then golden, then toasty brown as it roasts (0...1).
    static func toast(_ p: Double) -> UIColor {
        let stops: [(Double, (CGFloat, CGFloat, CGFloat))] = [(0, (1, 0.985, 0.95)), (0.55, (0.95, 0.77, 0.42)), (1, (0.72, 0.47, 0.24))]
        let p = min(1, max(0, p))
        for i in 1..<stops.count where p <= stops[i].0 {
            let (a, ca) = stops[i - 1], (b, cb) = stops[i]
            let f = CGFloat((p - a) / (b - a))
            return UIColor(red: ca.0 + (cb.0 - ca.0) * f, green: ca.1 + (cb.1 - ca.1) * f, blue: ca.2 + (cb.2 - ca.2) * f, alpha: 1)
        }
        return UIColor(red: 0.72, green: 0.47, blue: 0.24, alpha: 1)
    }
}
