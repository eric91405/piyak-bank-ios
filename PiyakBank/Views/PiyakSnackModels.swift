import SceneKit
import UIKit

/// The street's snacks and vending machine drinks, built from SceneKit shapes like everything else in the app.
/// Each model is centred on its origin, about a third of a unit tall, and shows its
/// best side to +z: the chick holds it out toward the viewer while eating.
/// Kept apart from the fingerprinted scene sources so item previews need no regeneration.
enum PiyakSnackModel {
    struct Look {
        /// Bits that fall off at each bite; for a can, the fizz that rises as it is drunk.
        let crumb: UInt
        /// Hot snacks give off a little steam while held.
        let steams: Bool
        /// A drink, and how it is had.
        var drink: Drink? = nil
    }

    /// Sipped through a straw (cartons), or tipped up to the beak (cans).
    enum Drink { case straw, can }

    static func look(_ id: String) -> Look {
        switch id {
        case "bungeoppang": Look(crumb: 0xE0A04E, steams: false)
        case "gyeranppang": Look(crumb: 0xF0C677, steams: false)
        case "hotteok": Look(crumb: 0xC98A3D, steams: true)
        case "eomuk": Look(crumb: 0xF2D3A2, steams: true)
        case "goguma": Look(crumb: 0xFFC94A, steams: true)
        case "tteokbokki": Look(crumb: 0xE8503A, steams: false)
        case "banana_milk", "strawberry_milk": Look(crumb: 0xFFFFFF, steams: false, drink: .straw)
        case "cider": Look(crumb: 0xE4F8FF, steams: false, drink: .can)
        case "sikhye": Look(crumb: 0xFFF6E2, steams: false, drink: .can)
        default: Look(crumb: 0xE0A04E, steams: false)
        }
    }

    static func make(_ id: String) -> SCNNode {
        let root = SCNNode()
        switch id {
        case "bungeoppang": bungeoppang(root)
        case "gyeranppang": gyeranppang(root)
        case "hotteok": hotteok(root)
        case "eomuk": eomuk(root)
        case "goguma": goguma(root)
        case "tteokbokki": tteokbokki(root)
        case "banana_milk": carton(root, tint: 0xFFD95A, fruit: 0xF2C230, straw: 0x7FB2EC)
        case "strawberry_milk": carton(root, tint: 0xFFA9C4, fruit: 0xE8506A, straw: 0xFFFFFF)
        case "cider": can(root, tint: 0x7FD68B, band: 0xFFFFFF, dots: 0x9FE3F2)
        case "sikhye": can(root, tint: 0xF2D9A6, band: 0xA4643C, dots: 0xFFFDF4)
        default: bungeoppang(root)
        }
        return root
    }

    // MARK: - Snacks

    /// A golden fish: plump body, a forked tail, a small eye and pressed scale ridges.
    private static func bungeoppang(_ root: SCNNode) {
        let gold: UInt = 0xD9953F, light: UInt = 0xEDB866
        add(ellipsoid(0.17, 0.11, 0.055, gold), root, 0.02, 0, 0)
        for side: Float in [-1, 1] {
            let fin = ellipsoid(0.075, 0.035, 0.035, gold)
            fin.simdEulerAngles.z = side * 0.6
            add(fin, root, -0.18, side * 0.045, 0)
        }
        add(sphere(0.016, 0x5A3418), root, 0.12, 0.03, 0.05)
        for (k, x) in [Float(-0.05), 0.0, 0.05].enumerated() {
            let ridge = ellipsoid(0.012, 0.06 - Float(k) * 0.006, 0.012, light)
            ridge.simdEulerAngles.z = 0.2
            add(ridge, root, x, -0.005, 0.048)
        }
        add(ellipsoid(0.05, 0.012, 0.01, light), root, 0.06, -0.06, 0.04)
    }

    /// An oval bun with a whole egg baked on top, tipped so the yolk shows.
    private static func gyeranppang(_ root: SCNNode) {
        let bun = SCNNode(); bun.simdEulerAngles.x = 0.55
        add(ellipsoid(0.15, 0.085, 0.12, 0xE2A85A), bun, 0, 0, 0)
        add(ellipsoid(0.12, 0.03, 0.095, 0xFFF6E8), bun, 0, 0.07, 0)
        add(ellipsoid(0.05, 0.03, 0.05, 0xFFC23A), bun, 0.01, 0.095, 0.01)
        root.addChildNode(bun)
    }

    /// A flat round pancake facing the viewer, a sugar-filling seam and honey drops.
    private static func hotteok(_ root: SCNNode) {
        let cake = SCNNode(); cake.simdEulerAngles.x = 1.25
        add(ellipsoid(0.16, 0.035, 0.16, 0xC98A3D), cake, 0, 0, 0)
        add(ellipsoid(0.11, 0.02, 0.11, 0xE0A653), cake, 0, 0.022, 0)
        add(ellipsoid(0.05, 0.012, 0.035, 0x7A4316), cake, 0.03, 0.035, -0.02)
        root.addChildNode(cake)
        for (x, y) in [(Float(-0.09), Float(-0.14)), (0.06, -0.15)] {
            let drop = sphere(0.018, 0xE89A2A); drop.simdScale = SIMD3(1, 1.4, 1)
            add(drop, root, x, y, 0.03)
        }
    }

    /// Folded fish cake threaded on a skewer.
    private static func eomuk(_ root: SCNNode) {
        add(cylinder(0.01, 0.48, 0xE8CFA0), root, 0, -0.04, 0)
        for k in 0..<3 {
            let fold = ellipsoid(0.11, 0.05, 0.035, k % 2 == 0 ? 0xF2D3A2 : 0xEBC48C)
            fold.simdEulerAngles.z = k % 2 == 0 ? 0.18 : -0.18
            add(fold, root, k % 2 == 0 ? 0.02 : -0.02, 0.1 - Float(k) * 0.085, 0)
        }
    }

    /// A roasted sweet potato, broken open at one end to show the yellow inside.
    private static func goguma(_ root: SCNNode) {
        let potato = SCNNode(); potato.simdEulerAngles.z = 0.45
        add(ellipsoid(0.18, 0.075, 0.075, 0x8E3B5A), potato, 0, 0, 0)
        add(ellipsoid(0.03, 0.068, 0.068, 0xFFC94A), potato, 0.165, 0, 0)
        add(ellipsoid(0.04, 0.02, 0.012, 0x5E2238), potato, -0.05, 0.04, 0.06)
        root.addChildNode(potato)
    }

    /// Saucy rice cakes in a striped paper cup, with a pick stuck in.
    private static func tteokbokki(_ root: SCNNode) {
        let cup = SCNCone(topRadius: 0.12, bottomRadius: 0.085, height: 0.15)
        add(node(cup, 0xFFFDF6), root, 0, -0.06, 0)
        let band = SCNTorus(ringRadius: 0.108, pipeRadius: 0.012)
        add(node(band, 0xF06A6A), root, 0, -0.04, 0)
        add(ellipsoid(0.11, 0.03, 0.11, 0xD8402C), root, 0, 0.015, 0)
        for (x, z, yaw, tilt) in [(Float(-0.04), Float(0.03), Float(0.4), Float(1.2)), (0.04, 0.04, -0.5, 1.35),
                                   (0.0, -0.03, 1.4, 1.1), (0.05, -0.02, 0.9, 1.5)] {
            let cake = node(SCNCapsule(capRadius: 0.025, height: 0.11), 0xF0563E)
            cake.simdEulerAngles = SIMD3(tilt, yaw, 0)
            add(cake, root, x, 0.04, z)
        }
        let pick = cylinder(0.006, 0.2, 0xD9B27C); pick.simdEulerAngles.z = -0.35
        add(pick, root, 0.05, 0.1, 0.02)
    }

    // MARK: - Drinks

    /// A milk carton with a gable top, a white label with a round fruit mark, and a straw
    /// leaning back toward whoever holds it (-z), so its tip meets the beak.
    private static func carton(_ root: SCNNode, tint: UInt, fruit: UInt, straw: UInt) {
        add(node(SCNBox(width: 0.16, height: 0.2, length: 0.12, chamferRadius: 0.018), tint), root, 0, -0.04, 0)
        add(node(SCNBox(width: 0.166, height: 0.08, length: 0.126, chamferRadius: 0.012), 0xFFFFFF), root, 0, -0.05, 0)
        add(ellipsoid(0.032, 0.032, 0.008, fruit), root, 0, -0.05, 0.064)
        for side: Float in [-1, 1] {
            let panel = node(SCNBox(width: 0.158, height: 0.012, length: 0.088, chamferRadius: 0.004), tint)
            panel.simdEulerAngles.x = side * 0.72
            add(panel, root, 0, 0.088, side * 0.03)
        }
        add(node(SCNBox(width: 0.158, height: 0.03, length: 0.014, chamferRadius: 0.004), tint), root, 0, 0.12, 0)
        let tube = cylinder(0.011, 0.17, straw)
        tube.simdEulerAngles.x = -0.35
        add(tube, root, 0, 0.17, -0.03)
    }

    /// A drink can: a coloured body, a label band with dots, a silver lid, rim and tab.
    private static func can(_ root: SCNNode, tint: UInt, band: UInt, dots: UInt) {
        add(cylinder(0.075, 0.23, tint), root, 0, -0.005, 0)
        add(cylinder(0.0765, 0.075, band), root, 0, -0.02, 0)
        for k in 0..<5 {
            let a = Float(k) / 5 * 1.6 - 0.8
            add(sphere(0.011, dots), root, sin(a) * 0.077, -0.02 + Float(k % 2) * 0.02 - 0.01, cos(a) * 0.077)
        }
        add(cylinder(0.066, 0.014, 0xD8DEE6), root, 0, 0.114, 0)
        add(node(SCNTorus(ringRadius: 0.067, pipeRadius: 0.007), 0xC4CBD4), root, 0, 0.12, 0)
        add(node(SCNTorus(ringRadius: 0.068, pipeRadius: 0.006), 0xC4CBD4), root, 0, -0.12, 0)
        add(node(SCNBox(width: 0.03, height: 0.005, length: 0.045, chamferRadius: 0.002), 0xB3BBC6), root, 0, 0.124, 0.022)
    }

    // MARK: - Pictures for menus and books

    @MainActor private static var pictures: [String: UIImage] = [:]

    /// The snack drawn once, off screen, on a clear background. Cached for the session.
    @MainActor static func thumbnail(_ id: String, points: CGFloat = 120) -> UIImage? {
        picture(key: "snack." + id, points: points) { make(id) }
    }

    /// Draws a small model (about a third of a unit, centred) on a clear background,
    /// once per key for the session. Crops use it too.
    @MainActor static func picture(key: String, points: CGFloat = 120, build: () -> SCNNode) -> UIImage? {
        let cacheKey = key + "@\(Int(points))"
        if let cached = pictures[cacheKey] { return cached }
        let scene = SCNScene()
        scene.background.contents = UIColor.clear
        let model = build()
        model.simdEulerAngles.y += -0.32
        scene.rootNode.addChildNode(model)
        let camera = SCNNode(); camera.camera = SCNCamera()
        camera.camera?.usesOrthographicProjection = true
        camera.camera?.orthographicScale = 0.26
        camera.simdPosition = SIMD3(0, 0.55, 2.2)
        camera.look(at: SCNVector3(0, 0, 0))
        scene.rootNode.addChildNode(camera)
        let ambient = SCNNode(); ambient.light = SCNLight(); ambient.light?.type = .ambient
        ambient.light?.intensity = 420; ambient.light?.color = UIColor(red: 1, green: 0.96, blue: 0.88, alpha: 1)
        scene.rootNode.addChildNode(ambient)
        let sun = SCNNode(); sun.light = SCNLight(); sun.light?.type = .directional; sun.light?.intensity = 800
        sun.simdPosition = SIMD3(1.5, 2.5, 2); sun.look(at: SCNVector3(0, 0, 0))
        scene.rootNode.addChildNode(sun)
        let renderer = SCNRenderer(device: MTLCreateSystemDefaultDevice(), options: nil)
        renderer.scene = scene
        renderer.pointOfView = camera
        let scale = UIScreen.main.scale
        let image = renderer.snapshot(atTime: 0, with: CGSize(width: points * scale, height: points * scale),
                                      antialiasingMode: .multisampling4X)
        let picture = image.cgImage.map { UIImage(cgImage: $0, scale: scale, orientation: .up) } ?? image
        pictures[cacheKey] = picture
        return picture
    }

    // MARK: - Parts

    static func add(_ child: SCNNode, _ parent: SCNNode, _ x: Float, _ y: Float, _ z: Float) {
        child.simdPosition = SIMD3(x, y, z); parent.addChildNode(child)
    }
    static func ellipsoid(_ x: Float, _ y: Float, _ z: Float, _ tint: UInt) -> SCNNode {
        let shape = SCNSphere(radius: 1); shape.segmentCount = 24
        let n = node(shape, tint); n.simdScale = SIMD3(x, y, z); return n
    }
    static func sphere(_ radius: CGFloat, _ tint: UInt) -> SCNNode {
        let shape = SCNSphere(radius: radius); shape.segmentCount = 16; return node(shape, tint)
    }
    static func cylinder(_ radius: CGFloat, _ height: CGFloat, _ tint: UInt) -> SCNNode {
        node(SCNCylinder(radius: radius, height: height), tint)
    }
    static func node(_ geometry: SCNGeometry, _ tint: UInt) -> SCNNode {
        let material = SCNMaterial()
        material.diffuse.contents = UIColor(red: CGFloat((tint >> 16) & 255) / 255, green: CGFloat((tint >> 8) & 255) / 255,
                                            blue: CGFloat(tint & 255) / 255, alpha: 1)
        material.lightingModel = .physicallyBased; material.roughness.contents = 0.7
        geometry.materials = [material]
        return SCNNode(geometry: geometry)
    }
}
