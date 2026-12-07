import SceneKit
import UIKit

/// The street's snack cart (간식 수레): a little pushcart with a striped awning, a griddle of
/// fish-shaped buns and a pot of rice cakes. It is parked at the road's left edge, clear of the
/// pavement's lamps and of the walk, its counter turned to the camera. The chick buys at its
/// right end (`stand`), seen side-on beside it. The cart is added with the walk, so the
/// street's own model stays as it was.
enum PiyakSnackCart {
    private typealias M = PiyakSnackModel

    /// The cart's centre on the road and its turn (its front, +z, faces the camera).
    static let at = SIMD2<Float>(-2.3, -6.4)
    static let yaw: Float = 0.2
    /// Where the chick stands to buy: at the counter's right end, facing along it.
    static var stand: SIMD2<Float> { at + right * 1.3 + front * 0.4 }
    static var standFacing: Float {
        let counter = at + front * 0.25 - stand
        return atan2(counter.x, counter.y)
    }
    private static var front: SIMD2<Float> { SIMD2(sin(yaw), cos(yaw)) }
    private static var right: SIMD2<Float> { SIMD2(cos(yaw), -sin(yaw)) }
    /// The cart with the handle, and room for the chick, as a box on the ground.
    private static let clearance = SIMD2<Float>(1.7, 1.1)

    /// Waypoints round the cart's right side, the open road, for a walk that would cross it:
    /// its front corner coming from or going toward the camera, its back corner from or to
    /// the far end of the street.
    static func detour(from start: SIMD2<Float>, to end: SIMD2<Float>) -> [SIMD2<Float>] {
        guard PiyakOutdoorBehavior.crosses(start, end, center: at, half: clearance) else { return [] }
        let corner = { (p: SIMD2<Float>) -> SIMD2<Float>? in
            if p.y > at.y + clearance.y { return at + clearance }
            if p.y < at.y - clearance.y { return at + SIMD2(clearance.x, -clearance.y) }
            return nil
        }
        var points: [SIMD2<Float>] = []
        for p in [corner(start), corner(end)].compactMap({ $0 }) where points.last != p { points.append(p) }
        return points
    }

    static func make() -> SCNNode {
        let root = SCNNode()
        root.name = "snackCart"
        let red: UInt = 0xEF7B63, cream: UInt = 0xFFF4DE, wood: UInt = 0xD9A774, dark: UInt = 0x5B4A45
        // The cabinet on wheels, with a cream band and a handle at the left end.
        M.add(box(1.7, 0.72, 0.78, red), root, 0, 0.62, 0)
        M.add(box(1.72, 0.12, 0.8, cream), root, 0, 0.5, 0)
        for x: Float in [-0.42, 0.42] { M.add(box(0.62, 0.42, 0.03, Self.darker(red)), root, x, 0.66, 0.4) }
        for x: Float in [-0.42, 0.42] { M.add(M.sphere(0.03, cream), root, x + 0.2, 0.66, 0.43) }
        for z: Float in [-0.43, 0.43] {
            let wheel = M.node(SCNCylinder(radius: 0.24, height: 0.08), dark)
            wheel.simdEulerAngles.x = .pi / 2
            M.add(wheel, root, 0.35, 0.24, z)
            let hub = M.node(SCNCylinder(radius: 0.08, height: 0.1), cream)
            hub.simdEulerAngles.x = .pi / 2
            M.add(hub, root, 0.35, 0.24, z)
        }
        M.add(M.cylinder(0.05, 0.26, dark), root, -0.7, 0.13, 0)
        let handle = M.node(SCNCapsule(capRadius: 0.035, height: 0.78), dark)
        handle.simdEulerAngles.x = .pi / 2
        M.add(handle, root, -1.08, 0.92, 0)
        for z: Float in [-0.36, 0.36] {
            let arm = M.cylinder(0.03, 0.3, dark); arm.simdEulerAngles.z = .pi / 2
            M.add(arm, root, -0.95, 0.92, z)
        }
        // The counter, a hot griddle with fish-shaped buns, and a pot of rice cakes.
        M.add(box(1.86, 0.07, 0.92, wood), root, 0, 1.01, 0)
        M.add(box(0.8, 0.06, 0.5, 0x4A4140), root, -0.4, 1.07, 0.06)
        for (k, x) in [Float(-0.64), -0.4, -0.16].enumerated() {
            let bun = PiyakSnackModel.make("bungeoppang")
            bun.simdScale = SIMD3(repeating: 0.85)
            bun.simdEulerAngles = SIMD3(-.pi / 2, Float(k) * 0.25 - 0.25, 0)
            M.add(bun, root, x, 1.13, 0.1)
        }
        let pot = M.node(SCNCylinder(radius: 0.22, height: 0.16), 0xC9CED6)
        M.add(pot, root, 0.42, 1.13, 0.06)
        M.add(M.cylinder(0.2, 0.02, 0xE2503F), root, 0.42, 1.21, 0.06)
        for k in 0..<6 {
            let a = Float(k) / 6 * 2 * .pi
            let cake = M.node(SCNCapsule(capRadius: 0.025, height: 0.12), 0xFFE8D6)
            cake.simdEulerAngles = SIMD3(.pi / 2, a, 0)
            M.add(cake, root, 0.42 + cos(a) * 0.1, 1.23, 0.06 + sin(a) * 0.1)
        }
        // Skewers of fish cake standing in a cup at the right corner.
        M.add(M.cylinder(0.08, 0.18, 0xF6E3C6), root, 0.75, 1.13, -0.22)
        for k in 0..<3 {
            let stick = M.cylinder(0.008, 0.36, 0xE6C79A)
            stick.simdEulerAngles.z = Float(k - 1) * 0.18
            M.add(stick, root, 0.75 + Float(k - 1) * 0.04, 1.3, -0.22)
            let cake = box(0.1, 0.14, 0.03, 0xE9B77A)
            cake.simdEulerAngles.z = Float(k - 1) * 0.18
            M.add(cake, root, 0.75 + Float(k - 1) * 0.07, 1.4, -0.22)
        }
        // Steam over the pot and the griddle.
        for (k, p) in [SIMD3<Float>(0.42, 1.42, 0.06), SIMD3(0.36, 1.62, 0.1), SIMD3(-0.4, 1.32, 0.1)].enumerated() {
            let puff = M.sphere(CGFloat(0.09 - Float(k) * 0.015), 0xFFFFFF)
            puff.geometry?.firstMaterial?.lightingModel = .constant
            puff.opacity = 0.7
            M.add(puff, root, p.x, p.y, p.z)
        }
        // Four posts and a striped awning, tipped a little toward the customer.
        for x: Float in [-0.86, 0.86] { for z: Float in [-0.4, 0.4] { M.add(M.cylinder(0.03, 1.1, cream), root, x, 1.58, z) } }
        let awning = SCNNode(); awning.simdPosition = SIMD3(0, 2.16, 0.02); awning.simdEulerAngles.x = 0.16
        let stripes = 7
        for i in 0..<stripes {
            let x = -1.0 + (Float(i) + 0.5) * 2.0 / Float(stripes)
            M.add(box(CGFloat(2.0 / Float(stripes)) + 0.002, 0.06, 1.12, i.isMultiple(of: 2) ? red : 0xFFFFFF), awning, x, 0, 0)
            let scallop = M.node(SCNCylinder(radius: CGFloat(1.0 / Float(stripes)), height: 0.05), i.isMultiple(of: 2) ? red : 0xFFFFFF)
            scallop.simdEulerAngles.x = .pi / 2; scallop.simdScale = SIMD3(1, 1, 0.5)
            M.add(scallop, awning, x, -0.05, 0.56)
        }
        root.addChildNode(awning)
        // A sign on the awning's front, and a red lantern at the left corner.
        let board = box(0.86, 0.34, 0.05, cream)
        M.add(board, root, 0, 2.44, 0.42)
        let text = SCNText(string: "간식", extrusionDepth: 0.02)
        text.font = .systemFont(ofSize: 1, weight: .heavy); text.flatness = 0.1
        let label = M.node(text, red)
        let (low, high) = label.boundingBox
        label.pivot = SCNMatrix4MakeTranslation((low.x + high.x) / 2, (low.y + high.y) / 2, 0)
        label.simdScale = SIMD3(repeating: 0.24)
        M.add(label, root, 0, 2.44, 0.45)
        M.add(M.cylinder(0.008, 0.2, dark), root, -0.86, 1.98, 0.5)
        let lantern = M.ellipsoid(0.11, 0.14, 0.11, 0xE8513F)
        lantern.geometry?.firstMaterial?.emission.contents = UIColor(red: 1, green: 0.45, blue: 0.3, alpha: 1)
        lantern.geometry?.firstMaterial?.emission.intensity = 0.55
        M.add(lantern, root, -0.86, 1.8, 0.5)
        for y: Float in [1.67, 1.93] { M.add(M.cylinder(0.06, 0.03, 0xF2C14E), root, -0.86, y, 0.5) }
        return root
    }

    private static func box(_ x: CGFloat, _ y: CGFloat, _ z: CGFloat, _ tint: UInt) -> SCNNode {
        M.node(SCNBox(width: x, height: y, length: z, chamferRadius: min(x, y, z) * 0.22), tint)
    }

    private static func darker(_ tint: UInt) -> UInt {
        let r = (tint >> 16) & 255, g = (tint >> 8) & 255, b = tint & 255
        return (r * 85 / 100) << 16 | (g * 85 / 100) << 8 | (b * 85 / 100)
    }
}
