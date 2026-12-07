import SceneKit
import simd

// Each outdoor place keeps one prop of its own: the decor slot "<place>Prop"
// (`DecorSlot.streetProp` and so on). Props are built from the same clay parts as
// the places and baked in with them, and the chick stops by on its walk, so the
// following camera brings the prop into view.

extension PiyakScene {
    /// The item-preview lights and camera with an outdoor prop in place of a room item:
    /// the shop thumbnail and the item sheet's close-up are both drawn from this.
    static func propScene(_ id: String) -> SCNScene? {
        guard let prop = OutdoorBuilder().placeProp(id) else { return nil }
        let scene = make(equipped: [:], animated: false, icon: true)
        for node in scene.rootNode.childNodes where node.camera == nil && node.light == nil { node.removeFromParentNode() }
        scene.rootNode.addChildNode(prop.node)
        if let camera = scene.rootNode.childNodes.first(where: { $0.camera != nil }) {
            let (minimum, maximum) = prop.node.boundingBox
            let low = SIMD3<Float>(Float(minimum.x), Float(minimum.y), Float(minimum.z))
            let high = SIMD3<Float>(Float(maximum.x), Float(maximum.y), Float(maximum.z))
            let center = (low + high) * 0.5, extent = high - low
            let radius = max(extent.y * 0.6, (extent.x * extent.x + extent.z * extent.z).squareRoot() * 0.59)
            camera.camera?.orthographicScale = Double(max(radius + 0.1, 0.45))
            camera.position = SCNVector3(center.x + 2.7, center.y + 2.1, center.z + 6)
            camera.look(at: SCNVector3(center.x, center.y, center.z))
        }
        return scene
    }
}

extension OutdoorBuilder {
    struct PropSpot {
        /// Where the prop stands; its front (+z) turns by `yaw`.
        var x: Float, z: Float, yaw: Float
        /// Where the chick stands to look at it.
        var visit: (x: Float, z: Float, facing: Float)
        /// Waypoints after the visit, to walk back round things in the way.
        var detour: [(x: Float, z: Float)] = []
        /// The visit joins the walk right after this stop.
        var after: Int
    }

    /// One clear spot per place, big enough for its largest prop and off the walk.
    static func propSpot(_ place: String) -> PropSpot? {
        switch place {
        case "street": return PropSpot(x: -4.75, z: -2.4, yaw: .pi / 2, visit: (-2.9, -2.1, -1.35), after: 0)
        case "farm": return PropSpot(x: -3.7, z: 6.7, yaw: 0.45, visit: (-1.3, 6.3, -1.4), detour: [(-0.2, 3.0)], after: 0)
        case "roof": return PropSpot(x: -6.0, z: 3.8, yaw: 0.6, visit: (-3.4, 3.9, -1.4), after: 0)
        case "camp": return PropSpot(x: 1.6, z: -5.7, yaw: 0, visit: (4.6, -4.4, -1.75), after: 2)
        default: return nil
        }
    }

    /// The prop standing on y = 0 with its front towards +z, and what the chick does by it.
    func placeProp(_ id: String) -> (node: SCNNode, label: String, pose: PiyakOutdoorSpot.Pose)? {
        // Seeded by the id, so the app and the preview picture build the same shape.
        reseed(id.unicodeScalars.reduce(UInt64(7)) { $0 &* 31 &+ UInt64($1.value) })
        switch id {
        case "streetProp.mailbox": return (mailbox(), "우체통에 편지 넣는 중", .inspect)
        case "streetProp.flower_cart": return (flowerCart(), "꽃 수레에서 꽃 고르는 중", .inspect)
        case "streetProp.bicycle": return (bicycle(), "자전거 바퀴를 살펴보는 중", .inspect)
        case "streetProp.bungeoppang_stall": return (bungeoppangStall(), "붕어빵 냄새 맡는 중", .lookAround)
        case "farmProp.beehive": return (beehive(), "꿀벌 통을 살짝 들여다보는 중", .inspect)
        case "farmProp.pumpkin_cart": return (pumpkinCart(), "호박이 잘 익었나 보는 중", .inspect)
        case "farmProp.water_pump": return (waterPump(), "펌프로 물 긷는 중", .water)
        case "farmProp.pavilion": return (pavilion(), "원두막 그늘에서 쉬는 중", .rest)
        case "roofProp.telescope": return (telescope(), "망원경으로 하늘 보는 중", .lookAround)
        case "roofProp.grill": return (grill(), "바비큐 굽는 냄새 맡는 중", .inspect)
        case "roofProp.pool": return (pool(), "풀장 물 온도 재는 중", .stretch)
        case "roofProp.swing": return (swing(), "흔들 그네 옆에서 쉬는 중", .rest)
        case "campProp.firefly_jar": return (fireflyJars(), "반딧불이 병을 구경하는 중", .lookAround)
        case "campProp.guitar_chair": return (guitarChair(), "캠핑 의자 옆에서 쉬는 중", .rest)
        case "campProp.canoe": return (canoe(), "카누 타고 떠날 준비 중", .stretch)
        case "campProp.camper": return (camper(), "캠핑카 안을 들여다보는 중", .inspect)
        default: return nil
        }
    }

    // MARK: - Street

    private func mailbox() -> SCNNode {
        let n = SCNNode()
        let red: UInt = 0xE8524A
        put(box(0.5, 0.08, 0.42, 0.03, 0x5A5868), n, 0, 0.04, 0)
        put(box(0.24, 0.8, 0.24, 0.04, 0x5A5868), n, 0, 0.45, 0)
        put(box(0.95, 1.1, 0.75, 0.1, red), n, 0, 1.33, 0)
        // the rounded top is a lying cylinder as wide as the box
        put(cyl(0.475, 0.75, red), n, 0, 1.88, 0, pitch: .pi / 2)
        put(box(0.56, 0.07, 0.05, 0.02, 0x3B3A4A), n, 0, 1.62, 0.38)
        put(box(0.34, 0.02, 0.26, 0, 0xFFFFFF), n, 0.04, 1.64, 0.47, pitch: 0.25)
        put(box(0.72, 0.22, 0.03, 0.02, 0xFFF6EC), n, 0, 1.18, 0.38)
        put(ball(0.08, 0xFFD36B), n, 0, 1.18, 0.4)
        return n
    }

    private func flowerCart() -> SCNNode {
        let n = SCNNode()
        let wood: UInt = 0xC98F5F, dark: UInt = 0x8E5F3E
        put(box(2.0, 0.45, 1.1, 0.06, wood), n, 0, 0.95, 0)
        put(box(2.06, 0.1, 1.16, 0.04, 0xE6B57E), n, 0, 1.2, 0)
        for z: Float in [-0.62, 0.62] {
            put(ring(0.42, 0.07, dark), n, -0.2, 0.48, z, pitch: .pi / 2)
            put(cyl(0.1, 0.12, dark), n, -0.2, 0.48, z, pitch: .pi / 2)
            for k in 0..<4 { put(box(0.05, 0.8, 0.04, 0, dark), n, -0.2, 0.48, z, roll: Float(k) * .pi / 4) }
        }
        for z: Float in [-0.42, 0.42] {
            put(box(0.1, 0.75, 0.1, 0.02, dark), n, 0.85, 0.37, z)
            put(box(0.8, 0.08, 0.08, 0.02, dark), n, -1.35, 1.02, z, roll: -0.12)
        }
        put(box(0.09, 0.09, 0.95, 0.03, 0xFFB59A), n, -1.74, 1.07, 0)
        let tints: [[UInt]] = [[0xFF8FB1, 0xFFFFFF], [0xFFE066, 0xFF9E7A], [0xCDBDFF, 0xFF8FB1]]
        for (i, x) in [Float(-0.6), 0, 0.6].enumerated() {
            put(prism(0.2, 0.26, 0.42, 8, 0x9FB7C9), n, x, 1.17, 0)
            put(blob(F3(0.26, 0.16, 0.26), 0x6CC45C, jitter: 0.1, subdiv: 0), n, x, 1.6, 0)
            for q in 0..<4 {
                let a = Float(q) * 1.6
                flower(n, F3(x + cos(a) * 0.12, 1.5, sin(a) * 0.12), tints[i][q % 2], height: 0.36 + Float(q % 2) * 0.12)
            }
        }
        // a little striped awning on two back poles
        for x: Float in [-0.95, 0.95] { put(box(0.07, 1.4, 0.07, 0.02, dark), n, x, 1.9, -0.5) }
        for k in 0..<5 {
            let x = -0.92 + Float(k) * 0.46, tint: UInt = k.isMultiple(of: 2) ? 0xFF9FB5 : 0xFFFFFF
            put(box(0.46, 0.06, 1.35, 0.02, tint), n, x, 2.62, 0.02, pitch: 0.2)
            put(ball(0.12, tint), n, x, 2.47, 0.66)
        }
        return n
    }

    private func bicycle() -> SCNNode {
        let n = SCNNode()
        let frame: UInt = 0x8FDCC2, tire: UInt = 0x4A4A55, steel: UInt = 0xD8D8E0
        for x: Float in [-0.85, 0.85] {
            put(ring(0.52, 0.07, tire), n, x, 0.6, 0, pitch: .pi / 2)
            put(ring(0.44, 0.025, steel), n, x, 0.6, 0, pitch: .pi / 2)
            put(ball(0.08, steel), n, x, 0.6, 0)
            for k in 0..<3 { put(box(0.025, 0.86, 0.025, 0, steel), n, x, 0.6, 0, roll: Float(k) * .pi / 3) }
        }
        let rear = F3(-0.85, 0.6, 0), crank = F3(-0.1, 0.55, 0), seat = F3(-0.38, 1.3, 0)
        let head = F3(0.55, 1.22, 0), front = F3(0.85, 0.6, 0)
        for (a, b) in [(rear, crank), (crank, seat), (seat, head), (crank, head), (head, front), (rear, seat)] {
            n.addChildNode(tube([a, b], radius: 0.05, tint: frame))
        }
        n.addChildNode(tube([crank, F3(-0.05, 0.02, 0.28)], radius: 0.03, tint: 0x6E6A7A))
        put(ellipsoid(0.24, 0.07, 0.13, 0x8E5F3E), n, -0.42, 1.38, 0)
        n.addChildNode(tube([head, F3(0.6, 1.5, 0)], radius: 0.045, tint: frame))
        put(box(0.07, 0.07, 0.7, 0.02, 0x6E6A7A), n, 0.6, 1.5, 0)
        for z: Float in [-0.36, 0.36] { put(box(0.1, 0.1, 0.16, 0.04, 0xFFB59A), n, 0.6, 1.5, z) }
        put(cyl(0.12, 0.06, 0x6E6A7A), n, -0.1, 0.55, 0, pitch: .pi / 2)
        put(box(0.16, 0.05, 0.1, 0.02, 0x3B3A4A), n, -0.1, 0.4, 0.14)
        // front basket with a baguette and flowers
        let basket = SCNNode()
        put(box(0.5, 0.34, 0.5, 0.06, 0xD9AD7E), basket, 0, 0, 0)
        put(box(0.54, 0.06, 0.54, 0.02, 0xC79A6B), basket, 0, 0.17, 0)
        put(ellipsoid(0.08, 0.36, 0.08, 0xE8B36A), basket, -0.08, 0.3, -0.05, roll: 0.35)
        flower(basket, F3(0.12, 0.12, 0.1), 0xFF8FB1, height: 0.3)
        flower(basket, F3(0.1, 0.12, -0.12), 0xFFE066, height: 0.26)
        put(basket, n, 0.98, 1.36, 0)
        return n
    }

    private func bungeoppangStall() -> SCNNode {
        let n = SCNNode()
        let tarp: UInt = 0xFF8A5B, cream: UInt = 0xFFF3E2
        // cart body on little wheels, a wooden counter on top
        put(box(2.4, 0.95, 1.1, 0.08, cream), n, 0, 0.78, 0)
        put(box(2.42, 0.16, 1.12, 0.04, 0xFF9FB5), n, 0, 0.55, 0)
        put(box(2.6, 0.1, 1.3, 0.04, 0xC98F5F), n, 0, 1.3, 0)
        for x: Float in [-0.8, 0.8] { for z: Float in [-0.58, 0.58] {
            put(ring(0.18, 0.06, 0x4A4A55), n, x, 0.24, z, pitch: .pi / 2)
            put(cyl(0.12, 0.08, 0x9AA3B5), n, x, 0.24, z, pitch: .pi / 2)
        } }
        // the fish mould with buns baking, and a tray of finished ones
        put(box(1.3, 0.16, 0.62, 0.05, 0x4A4A55), n, -0.4, 1.43, -0.12)
        for k in 0..<4 { put(fishBun(), n, -0.85 + Float(k) * 0.3, 1.54, -0.12) }
        put(box(0.85, 0.05, 0.5, 0.02, 0xFFFFFF), n, 0.75, 1.38, 0.22)
        for k in 0..<5 { put(fishBun(), n, 0.52 + Float(k % 3) * 0.24, 1.45 + Float(k / 3) * 0.06, 0.12 + Float(k / 3) * 0.16, yaw: 0.2) }
        // the tarp roof on four poles, with a scalloped front and a fish sign
        for x: Float in [-1.2, 1.2] { for z: Float in [-0.6, 0.6] { put(box(0.08, 1.5, 0.08, 0.02, 0x8E8A9A), n, x, 2.05, z) } }
        put(box(2.9, 0.12, 1.7, 0.05, tarp), n, 0, 2.85, 0, pitch: -0.08)
        for k in 0..<7 { put(ball(0.21, k.isMultiple(of: 2) ? tarp : cream), n, -1.26 + Float(k) * 0.42, 2.72, 0.86) }
        put(box(1.3, 0.45, 0.06, 0.04, 0xFFFFFF), n, 0, 2.38, 0.66)
        let sign = fishBun(); sign.simdScale = F3(repeating: 2.2)
        put(sign, n, 0, 2.38, 0.71, pitch: .pi / 2)
        return n
    }

    /// A golden fish-shaped bun lying flat, head towards +x.
    private func fishBun() -> SCNNode {
        let f = SCNNode()
        put(ellipsoid(0.12, 0.05, 0.08, 0xE8A84A), f, 0, 0, 0)
        put(funnel(0, 0.075, 0.11, 0xE8A84A), f, -0.15, 0, 0, roll: -.pi / 2)
        put(ball(0.016, 0x3B3A4A), f, 0.07, 0.03, 0.05)
        return f
    }

    // MARK: - Farm

    private func beehive() -> SCNNode {
        let n = SCNNode()
        let straw: UInt = 0xE8B65A, band: UInt = 0xDDA84E
        put(prism(0.55, 0.5, 0.6, 10, 0xA9744F), n, 0, 0, 0)
        put(cyl(0.48, 0.03, 0xE6C49A), n, 0, 0.6, 0)
        // the straw dome: coils that get smaller towards the top
        put(ellipsoid(0.44, 0.85, 0.44, straw), n, 0, 0.72, 0)
        for k in 0..<5 {
            let t = Float(k) / 5
            put(ring(CGFloat(0.46 * sqrt(max(0.05, 1 - t * t))), 0.1, k.isMultiple(of: 2) ? straw : band), n, 0, 0.72 + t * 0.85, 0)
        }
        put(ball(0.12, band), n, 0, 1.6, 0)
        put(box(0.22, 0.13, 0.08, 0.04, 0x5A3A2A), n, 0, 0.74, 0.43)
        for (x, y, z) in [(Float(0.62), Float(1.4), Float(0.3)), (-0.55, 1.75, 0.4), (0.3, 1.95, -0.3), (0.75, 1.05, 0.55)] {
            put(bee(), n, x, y, z, yaw: rand(0, 6))
        }
        // a pot of honey by the stump
        put(prism(0.17, 0.16, 0.26, 8, 0xF2B33D), n, 0.7, 0, 0.35)
        put(cyl(0.18, 0.05, 0xFFF6EC), n, 0.7, 0.28, 0.35)
        return n
    }

    private func bee() -> SCNNode {
        let b = SCNNode()
        put(ellipsoid(0.1, 0.08, 0.08, 0xFFCB45), b, 0, 0, 0)
        for x: Float in [-0.035, 0.03] { put(ellipsoid(0.018, 0.083, 0.083, 0x3B3A4A), b, x, 0, 0) }
        for side: Float in [-1, 1] { put(ellipsoid(0.05, 0.02, 0.07, 0xFFFFFF), b, -0.01, 0.07, side * 0.05, pitch: side * 0.4) }
        return b
    }

    private func pumpkinCart() -> SCNNode {
        let n = SCNNode()
        put(box(1.3, 0.5, 0.9, 0.12, 0x6FAEDB), n, 0, 0.8, 0)
        put(box(1.36, 0.08, 0.96, 0.03, 0x5A95C2), n, 0, 1.06, 0)
        put(ring(0.3, 0.09, 0x4A4A55), n, 0.85, 0.36, 0, pitch: .pi / 2)
        put(cyl(0.14, 0.14, 0x9AA3B5), n, 0.85, 0.36, 0, pitch: .pi / 2)
        for z: Float in [-0.3, 0.3] {
            n.addChildNode(tube([F3(0.85, 0.36, z * 0.4), F3(0.4, 0.6, z), F3(-1.3, 0.85, z)], radius: 0.04, tint: 0x8E5F3E))
            n.addChildNode(tube([F3(-0.45, 0.6, z), F3(-0.55, 0.0, z)], radius: 0.04, tint: 0x8E5F3E))
            put(box(0.22, 0.09, 0.09, 0.04, 0xFFB59A), n, -1.38, 0.86, z)
        }
        for (x, y, z, s) in [(Float(-0.25), Float(1.0), Float(-0.12), Float(1)), (0.25, 1.0, 0.15, 0.85), (0.02, 1.3, 0.0, 0.75)] {
            put(pumpkin(s), n, x, y, z, yaw: rand(0, 6))
        }
        put(pumpkin(1.35), n, 0.55, 0, 0.85, yaw: 0.4)
        return n
    }

    private func pumpkin(_ s: Float) -> SCNNode {
        let p = SCNNode()
        for k in 0..<6 {
            let a = Float(k) / 6 * 2 * .pi
            put(ellipsoid(0.16 * s, 0.24 * s, 0.24 * s, 0xF39A3E), p, cos(a) * 0.12 * s, 0.22 * s, sin(a) * 0.12 * s, yaw: -a)
        }
        put(prism(0.04 * s, 0.03 * s, 0.14 * s, 5, 0x6B8E3A), p, 0, 0.42 * s, 0)
        return p
    }

    private func waterPump() -> SCNNode {
        let n = SCNNode()
        // a ring of stones round a little pool
        put(cyl(0.74, 0.34, 0xA9B0BC), n, 0, 0.17, 0)
        for layer in 0..<2 {
            for k in 0..<12 {
                let a = (Float(k) + Float(layer) * 0.5) / 12 * 2 * .pi
                place(blob(F3(0.27, 0.19, 0.22), k.isMultiple(of: 2) ? 0xC3C9D2 : 0xB5BCC7, jitter: 0.15, subdiv: 0), n,
                      F3(cos(a) * 0.8, 0.15 + Float(layer) * 0.24, sin(a) * 0.8), yaw: -a)
            }
        }
        let water = cyl(0.68, 0.04, 0x8EC5E6)
        water.geometry?.materials = [material(0x8EC5E6, rough: 0.3, glow: 0x7FC6EE, power: 0.25)]
        put(water, n, 0, 0.44, 0)
        // the cast-iron hand pump on the back stones, its spout over the pool
        let pump = SCNNode()
        put(prism(0.17, 0.14, 1.3, 8, 0x4F7F6A), pump, 0, 0, 0)
        put(ball(0.18, 0x4F7F6A), pump, 0, 1.36, 0)
        pump.addChildNode(tube([F3(0, 1.05, 0.1), F3(0, 1.05, 0.45), F3(0, 0.9, 0.58)], radius: 0.065, tint: 0x4F7F6A))
        pump.addChildNode(tube([F3(0, 1.4, 0), F3(0, 1.85, -0.62)], radius: 0.045, tint: 0x3E6655))
        put(ball(0.08, 0xFFB59A), pump, 0, 1.87, -0.66)
        put(ball(0.05, 0x9EDCF5, glow: 0x9EDCF5, power: 0.4), pump, 0, 0.72, 0.6)
        put(pump, n, 0, 0.36, -0.66)
        // a bucket beside it
        put(prism(0.2, 0.25, 0.36, 8, 0x7FB2EC), n, 1.05, 0, 0.55)
        n.addChildNode(tube((0...6).map { i -> F3 in
            let a = Float(i) / 6 * .pi; return F3(1.05 + cos(a) * 0.24, 0.38 + sin(a) * 0.2, 0.55)
        }, radius: 0.015, tint: 0x6E6A7A))
        return n
    }

    private func pavilion() -> SCNNode {
        let n = SCNNode()
        let wood: UInt = 0xC98F5F, dark: UInt = 0x8E5F3E, straw: UInt = 0xE8C76A
        for x: Float in [-1.15, 1.15] { for z: Float in [-1.0, 1.0] { put(box(0.2, 3.3, 0.2, 0.04, dark), n, x, 1.65, z) } }
        put(box(2.7, 0.2, 2.4, 0.05, wood), n, 0, 1.3, 0)
        for z in stride(from: Float(-0.96), through: 0.97, by: 0.32) { put(box(2.62, 0.03, 0.28, 0.01, 0xE6B57E), n, 0, 1.41, z) }
        // low rails on three sides; the front stays open for the ladder
        put(box(2.4, 0.08, 0.08, 0.02, dark), n, 0, 1.85, -1.0)
        for x: Float in [-1.15, 1.15] { put(box(0.08, 0.08, 2.0, 0.02, dark), n, x, 1.85, 0) }
        put(box(1.5, 0.03, 1.1, 0.01, 0xF2D27A), n, 0.1, 1.44, 0.05)
        // a striped watermelon on the mat
        put(ball(0.3, 0x5BB653), n, -0.35, 1.75, -0.2)
        for k in 0..<5 { put(ellipsoid(0.03, 0.305, 0.305, 0x2F7D3E), n, -0.35, 1.75, -0.2, yaw: Float(k) * .pi / 5) }
        put(box(0.45, 0.16, 0.26, 0.07, 0xFFF4E2), n, 0.55, 1.52, -0.45)
        // a straw roof in two tiers, with a ceiling under it
        put(box(2.6, 0.06, 2.3, 0.02, 0xD9B354), n, 0, 3.32, 0)
        put(lathe([(2.45, 0), (1.3, 0.68)], straw, segments: 4), n, 0, 3.3, 0, yaw: .pi / 4)
        put(lathe([(1.55, 0), (0, 1.0)], 0xDDB75C, segments: 4), n, 0, 3.82, 0, yaw: .pi / 4)
        put(ball(0.14, 0xC9A04A), n, 0, 4.82, 0)
        // ladder up the open front
        for x: Float in [-0.32, 0.32] { n.addChildNode(tube([F3(x, 0, 2.0), F3(x, 1.45, 1.18)], radius: 0.045, tint: dark)) }
        for k in 1...3 {
            let t = Float(k) / 4
            put(box(0.64, 0.06, 0.08, 0.02, wood), n, 0, 1.45 * t, 2.0 - 0.82 * t)
        }
        return n
    }

    // MARK: - Roof

    private func telescope() -> SCNNode {
        let n = SCNNode()
        let top = F3(0, 1.3, 0)
        for k in 0..<3 {
            let a = Float(k) / 3 * 2 * .pi + 0.5
            n.addChildNode(tube([top, F3(cos(a) * 0.6, 0, sin(a) * 0.6)], radius: 0.045, tint: 0x6E6A7A))
        }
        put(box(0.24, 0.22, 0.24, 0.06, 0x4A4A55), n, 0, 1.38, 0)
        let barrel = SCNNode()
        put(cyl(0.17, 1.4, 0xF4F0FF), barrel, 0, 0, 0)
        put(cyl(0.21, 0.2, 0xCDBDFF), barrel, 0, 0.66, 0)
        put(cyl(0.19, 0.06, 0xCDBDFF), barrel, 0, -0.2, 0)
        put(cyl(0.06, 0.26, 0x4A4A55), barrel, 0, -0.8, 0)
        put(cyl(0.05, 0.42, 0xFFD36B), barrel, 0.21, 0.12, 0)
        put(barrel, n, 0, 1.6, 0, pitch: -0.85)
        // a star map on a little easel beside it
        n.addChildNode(tube([F3(0.9, 0, 0.35), F3(0.95, 1.05, 0.1)], radius: 0.03, tint: 0xC98F5F))
        n.addChildNode(tube([F3(1.25, 0, 0.3), F3(0.95, 1.05, 0.1)], radius: 0.03, tint: 0xC98F5F))
        put(box(0.62, 0.5, 0.04, 0.02, 0x4A5AA8), n, 1.05, 0.75, 0.3, yaw: -0.2, pitch: -0.25)
        for (x, y) in [(Float(0.9), Float(0.85)), (1.05, 0.68), (1.2, 0.8), (1.12, 0.92), (0.97, 0.62)] {
            put(ball(0.03, 0xFFF4C2, glow: 0xFFF4C2, power: 0.6), n, x, y, 0.34 - (y - 0.75) * 0.25)
        }
        return n
    }

    private func grill() -> SCNNode {
        let n = SCNNode()
        let red: UInt = 0xE46B5E
        for k in 0..<3 {
            let a = Float(k) / 3 * 2 * .pi + 0.3
            n.addChildNode(tube([F3(cos(a) * 0.25, 0.85, sin(a) * 0.25), F3(cos(a) * 0.5, 0, sin(a) * 0.5)], radius: 0.04, tint: 0x4A4A55))
        }
        put(lathe([(0, 0), (0.3, 0.03), (0.5, 0.15), (0.6, 0.33), (0.62, 0.45)], red, segments: 20), n, 0, 0.8, 0)
        put(ring(0.62, 0.035, 0x6E6A7A), n, 0, 1.25, 0)
        put(cyl(0.6, 0.02, 0x3B3A4A), n, 0, 1.2, 0)
        for k in -4...4 {
            let x = Float(k) * 0.12
            put(box(0.025, 0.025, CGFloat(2 * sqrt(0.36 - x * x)), 0, 0xC9CCD6), n, x, 1.23, 0)
        }
        // sausages, corn and a skewer on the grate
        for (x, z) in [(Float(-0.25), Float(-0.2)), (-0.05, -0.25), (0.15, -0.2)] { put(ellipsoid(0.07, 0.06, 0.2, 0xC8644A), n, x, 1.29, z) }
        put(ellipsoid(0.2, 0.08, 0.08, 0xFFD447), n, 0.0, 1.3, 0.2, yaw: 0.2)
        n.addChildNode(tube([F3(-0.4, 1.28, 0.05), F3(0.42, 1.28, 0.12)], radius: 0.012, tint: 0xC9CCD6))
        for (k, tint) in [UInt(0x6CC45C), 0xA0523D, 0xFFFFFF, 0xA0523D, 0xFF9E7A].enumerated() {
            put(ball(0.065, tint), n, -0.28 + Float(k) * 0.14, 1.31, 0.06 + Float(k) * 0.012)
        }
        // the open lid stands up behind the bowl
        let lid = SCNNode()
        // Seen from the front, the open lid shows its inside, so it is drawn on both sides.
        let dome = lathe([(0.62, 0), (0.56, 0.2), (0.4, 0.36), (0, 0.44)], red, segments: 20)
        dome.geometry = dome.geometry?.copy() as? SCNGeometry
        dome.geometry?.materials = [material(red, rough: 0.86, doubleSided: true)]
        put(dome, lid, 0, 0, 0.62)
        put(box(0.3, 0.06, 0.06, 0.03, 0x4A4A55), lid, 0, 0.47, 0.62)
        put(lid, n, 0, 1.25, -0.62, pitch: -1.45)
        // a side shelf with a plate
        put(box(0.5, 0.05, 0.38, 0.02, 0xC98F5F), n, 0.86, 1.08, 0)
        put(cyl(0.16, 0.03, 0xFFFFFF), n, 0.86, 1.12, 0)
        return n
    }

    private func pool() -> SCNNode {
        let n = SCNNode()
        put(cyl(1.25, 0.06, 0x7FB2EC), n, 0, 0.03, 0)
        put(ring(1.22, 0.2, 0x7FB2EC), n, 0, 0.2, 0)
        put(ring(1.22, 0.2, 0xFFFFFF), n, 0, 0.56, 0)
        let water = cyl(1.12, 0.04, 0x9EE6F5)
        water.geometry?.materials = [material(0x9EE6F5, rough: 0.3, glow: 0x7FD3F0, power: 0.2)]
        put(water, n, 0, 0.5, 0)
        // a rubber duck and a float ring on the water
        let duck = SCNNode()
        put(ellipsoid(0.22, 0.15, 0.17, 0xFFD447), duck, 0, 0, 0)
        put(ball(0.12, 0xFFD447), duck, 0.12, 0.17, 0)
        put(ellipsoid(0.07, 0.03, 0.05, 0xFF9E7A), duck, 0.25, 0.16, 0)
        for z: Float in [-0.06, 0.06] { put(ball(0.022, 0x3B3A4A), duck, 0.19, 0.22, z) }
        put(duck, n, 0.35, 0.56, 0.25, yaw: -0.8)
        put(ring(0.24, 0.08, 0xFF8FB1), n, -0.45, 0.55, -0.3)
        // a beach ball and a towel beside the pool
        put(ball(0.3, 0xFFFFFF), n, 1.55, 0.3, 0.75)
        put(ring(0.3, 0.035, 0xFF8A5B), n, 1.55, 0.3, 0.75)
        put(ring(0.3, 0.035, 0x7FB2EC), n, 1.55, 0.3, 0.75, pitch: .pi / 2)
        put(ring(0.3, 0.035, 0xFFE066), n, 1.55, 0.3, 0.75, roll: .pi / 2)
        let towel = SCNNode()
        for k in 0..<4 { put(box(0.24, 0.03, 0.6, 0.01, k.isMultiple(of: 2) ? 0xFFB59A : 0xFFF4E2), towel, -0.36 + Float(k) * 0.24, 0, 0) }
        put(towel, n, -1.35, 0.03, 1.25, yaw: 0.5)
        return n
    }

    private func swing() -> SCNNode {
        let n = SCNNode()
        let frame: UInt = 0xF4F0EA
        for x: Float in [-1.35, 1.35] {
            for z: Float in [-0.75, 0.75] { n.addChildNode(tube([F3(x, 2.5, 0), F3(x, 0, z)], radius: 0.06, tint: frame)) }
        }
        put(box(2.9, 0.12, 0.12, 0.04, frame), n, 0, 2.5, 0)
        // the seat hangs on ropes from the top bar
        let seatY: Float = 0.75
        for x: Float in [-0.85, 0.85] {
            n.addChildNode(tube([F3(x, 2.45, 0), F3(x, seatY + 0.05, 0.25)], radius: 0.02, tint: 0xD8C8AE))
            n.addChildNode(tube([F3(x, 2.45, 0), F3(x, seatY + 0.6, -0.28)], radius: 0.02, tint: 0xD8C8AE))
        }
        put(box(1.9, 0.12, 0.6, 0.04, 0xD9A066), n, 0, seatY, 0)
        put(box(1.9, 0.6, 0.1, 0.04, 0xD9A066), n, 0, seatY + 0.35, -0.3, pitch: -0.2)
        put(box(0.75, 0.14, 0.5, 0.07, 0x8FDCC2), n, -0.45, seatY + 0.12, 0.02)
        put(box(0.75, 0.14, 0.5, 0.07, 0xFFB59A), n, 0.45, seatY + 0.12, 0.02)
        put(box(0.5, 0.42, 0.14, 0.07, 0xFFE066), n, 0.35, seatY + 0.38, -0.17, pitch: -0.2)
        // a striped canopy on top
        for k in 0..<6 {
            put(box(0.5, 0.07, 1.55, 0.02, k.isMultiple(of: 2) ? 0xFFB59A : 0xFFFFFF), n, -1.25 + Float(k) * 0.5, 2.68, 0, pitch: 0.12)
        }
        return n
    }

    // MARK: - Camp

    private func fireflyJars() -> SCNNode {
        let n = SCNNode()
        put(prism(0.55, 0.5, 0.55, 10, 0xA9744F), n, 0, 0, 0)
        put(cyl(0.48, 0.03, 0xE6C49A), n, 0, 0.56, 0)
        for (x, z, s) in [(Float(-0.18), Float(0.05), Float(1)), (0.24, -0.14, 0.8), (0.2, 0.28, 0.62)] {
            let jar = SCNNode()
            put(lathe([(0, 0), (0.2, 0), (0.24, 0.05), (0.24, 0.42), (0.18, 0.52), (0.14, 0.56), (0, 0.56)], 0xFFF6C8,
                      segments: 14, rough: 0.4, glow: 0xFFE680, power: 0.85), jar, 0, 0, 0)
            put(cyl(0.155, 0.08, 0xC9A47A), jar, 0, 0.6, 0)
            jar.addChildNode(tube((0...6).map { i -> F3 in
                let a = Float(i) / 6 * .pi; return F3(cos(a) * 0.15, 0.64 + sin(a) * 0.14, 0)
            }, radius: 0.012, tint: 0x8D8799))
            for k in 0..<4 {
                put(ball(0.03, 0xFFFFE0, glow: 0xFFFFB0, power: 1.4), jar, cos(Float(k) * 1.9) * 0.245, 0.15 + Float(k) * 0.08, sin(Float(k) * 1.9) * 0.245)
            }
            place(jar, n, F3(x, 0.58, z), yaw: rand(0, 6), scale: s * 1.4)
        }
        for _ in 0..<8 { put(ball(0.045, 0xFFF3A0, glow: 0xFFF08A, power: 1.3), n, rand(-0.9, 0.9), rand(1.2, 2.1), rand(-0.6, 0.7)) }
        return n
    }

    private func guitarChair() -> SCNNode {
        let n = SCNNode()
        let frame: UInt = 0x4A4A55, cloth: UInt = 0xFF9E7A
        for x: Float in [-0.45, 0.45] {
            n.addChildNode(tube([F3(x, 0, 0.4), F3(x, 0.55, -0.35)], radius: 0.035, tint: frame))
            n.addChildNode(tube([F3(x, 0, -0.4), F3(x, 0.55, 0.35)], radius: 0.035, tint: frame))
            n.addChildNode(tube([F3(x, 0.55, -0.35), F3(x, 1.28, -0.58)], radius: 0.035, tint: frame))
            n.addChildNode(tube([F3(x * 1.12, 0.78, 0.28), F3(x, 0.55, 0.35)], radius: 0.03, tint: frame))
            put(box(0.1, 0.06, 0.6, 0.02, 0x8E5F3E), n, x * 1.12, 0.8, 0.0)
        }
        put(box(0.92, 0.07, 0.72, 0.03, cloth), n, 0, 0.55, 0, pitch: 0.08)
        put(box(0.92, 0.74, 0.06, 0.03, cloth), n, 0, 0.95, -0.47, pitch: -0.3)
        put(box(0.93, 0.14, 0.065, 0.02, 0xFFF4E2), n, 0, 1.12, -0.52, pitch: -0.3)
        put(cyl(0.08, 0.16, 0xFFFFFF), n, 0.52, 0.9, 0.2)
        // an acoustic guitar leaning on the armrest
        let guitar = SCNNode()
        put(ellipsoid(0.36, 0.42, 0.11, 0xE6A065), guitar, 0, 0.42, 0)
        put(ellipsoid(0.27, 0.3, 0.11, 0xE6A065), guitar, 0, 0.88, 0)
        put(cyl(0.1, 0.03, 0x5A3A2A), guitar, 0, 0.7, 0.1, pitch: .pi / 2)
        put(box(0.18, 0.05, 0.03, 0.01, 0x5A3A2A), guitar, 0, 0.36, 0.1)
        put(box(0.1, 0.85, 0.06, 0.02, 0x8E5F3E), guitar, 0, 1.5, 0)
        put(box(0.15, 0.25, 0.07, 0.03, 0x5A3A2A), guitar, 0, 2.0, 0)
        put(guitar, n, -0.8, 0.02, 0.3, yaw: 0.45, roll: -0.22)
        guitar.simdScale = F3(repeating: 0.66)
        return n
    }

    private func canoe() -> SCNNode {
        let n = SCNNode()
        let half: Float = 1.7, sections = 14, around = 8
        func point(_ i: Int, _ j: Int, inset: Float) -> F3 {
            let t = Float(i) / Float(sections) * 2 - 1
            let w = (0.46 - inset) * pow(max(0, 1 - t * t), 0.55)
            let d = (0.36 - inset) * pow(max(0, 1 - t * t), 0.35)
            let a = Float(j) / Float(around) * .pi
            return F3(t * (half - inset), 0.62 + 0.18 * pow(abs(t), 4) - sin(a) * d, cos(a) * w)
        }
        var outer: [(F3, F3, F3)] = [], inner: [(F3, F3, F3)] = []
        for i in 0..<sections { for j in 0..<around {
            for (inset, list) in [(Float(0), 0), (0.05, 1)] {
                let a = point(i, j, inset: inset), b = point(i + 1, j, inset: inset)
                let c = point(i + 1, j + 1, inset: inset), d = point(i, j + 1, inset: inset)
                if list == 0 { outer += [(a, b, c), (a, c, d)] } else { inner += [(a, b, c), (a, c, d)] }
            }
        } }
        n.addChildNode(mesh(outer, 0xE46B5E, outward: { F3(0, $0.y - 0.7, $0.z) }, doubleSided: true))
        n.addChildNode(mesh(inner, 0xE6B57E, outward: { F3(0, 0.7 - $0.y, -$0.z) }, doubleSided: true))
        for j in [0, around] { n.addChildNode(tube((0...sections).map { point($0, j, inset: 0) }, radius: 0.04, tint: 0x9C6A47)) }
        for x: Float in [-0.55, 0.55] {
            let t = x / half, w = 0.44 * pow(1 - t * t, 0.55)
            put(box(0.14, 0.05, CGFloat(2 * w), 0.02, 0xC98F5F), n, x, 0.56, 0)
        }
        // two logs under the hull and a paddle on the ground
        for x: Float in [-0.8, 0.8] { put(cyl(0.13, 1.0, 0xA8714A), n, x, 0.13, 0, pitch: .pi / 2) }
        put(box(1.4, 0.05, 0.06, 0.02, 0xC98F5F), n, -0.1, 0.04, 0.85, yaw: 0.15)
        put(ellipsoid(0.3, 0.03, 0.13, 0xE6B57E), n, 0.75, 0.04, 0.75, yaw: 0.15)
        return n
    }

    private func camper() -> SCNNode {
        let n = SCNNode()
        let cream: UInt = 0xFFF4E2, mint: UInt = 0x8FDCC2, warm: UInt = 0xFFE9A8
        put(box(3.6, 2.0, 1.9, 0.45, cream), n, 0, 1.5, 0)
        put(box(3.64, 0.72, 1.94, 0.3, mint), n, 0, 0.86, 0)
        put(box(3.66, 0.08, 1.96, 0.03, 0xFFB59A), n, 0, 1.26, 0)
        put(box(0.6, 0.18, 0.6, 0.06, 0xF4F0EA), n, -0.6, 2.55, 0)
        // warm windows, and a door with a round one
        for (x, w) in [(Float(-1.05), CGFloat(0.8)), (1.15, 0.7)] {
            put(box(w + 0.12, 0.66, 0.04, 0.05, 0xFFFFFF), n, x, 1.85, 0.95)
            put(box(w, 0.54, 0.05, 0.05, warm, glow: 0xFFD98A, power: 0.7), n, x, 1.85, 0.96)
        }
        put(box(0.72, 1.45, 0.05, 0.08, 0x6CC0A0), n, 0.1, 1.22, 0.96)
        let porthole = ball(0.13, warm, glow: 0xFFD98A, power: 0.7); porthole.simdScale = F3(1, 1, 0.3)
        put(porthole, n, 0.1, 1.62, 0.99)
        put(ball(0.045, 0xFFE066), n, 0.36, 1.15, 1.0)
        // wheels and the tow hitch
        for z: Float in [-0.98, 0.98] {
            put(cyl(0.38, 0.22, 0x3B3A4A), n, 0.35, 0.38, z, pitch: .pi / 2)
            put(cyl(0.18, 0.24, 0xD8D8E0), n, 0.35, 0.38, z, pitch: .pi / 2)
        }
        n.addChildNode(tube([F3(-1.75, 0.55, -0.45), F3(-2.5, 0.45, 0), F3(-1.75, 0.55, 0.45)], radius: 0.05, tint: 0x6E6A7A))
        put(prism(0.06, 0.05, 0.45, 6, 0x6E6A7A), n, -2.4, 0, 0)
        // a striped awning over the door, lit with a string of lights
        for k in 0..<5 {
            put(box(0.48, 0.06, 1.2, 0.02, k.isMultiple(of: 2) ? 0xFFB59A : 0xFFFFFF), n, -0.86 + Float(k) * 0.48, 2.28, 1.55, pitch: 0.16)
        }
        for x: Float in [-1.05, 1.05] { put(box(0.06, 2.2, 0.06, 0.02, 0x8E8A9A), n, x, 1.1, 2.1) }
        stringLights(n, from: F3(-1.05, 2.12, 2.12), to: F3(1.05, 2.12, 2.12), sag: 0.25, every: 0.3)
        // a step, a mat and a potted plant by the door
        put(box(0.7, 0.1, 0.35, 0.03, 0x9AA3B5), n, 0.1, 0.35, 1.15)
        put(box(1.0, 0.03, 0.7, 0.01, 0xCDBDFF), n, 0.1, 0.02, 1.75)
        put(prism(0.2, 0.24, 0.36, 8, 0xD97B54), n, 0.8, 0, 1.3)
        put(blob(F3(0.3, 0.28, 0.3), 0x6CC45C), n, 0.8, 0.55, 1.3)
        return n
    }
}
