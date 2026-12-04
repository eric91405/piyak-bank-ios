import SceneKit
import simd

// The three places after the street. Same parts box as the street: everything is
// built from code, then baked into one mesh per material.

extension OutdoorBuilder {

    // MARK: - 2. Vegetable garden

    func farm() -> Layout {
        reseed(202)
        ground = { x, z in 0.1 * sin(x * 0.3 + 1) * cos(z * 0.25) + 0.06 * sin(z * 0.5 + x * 0.2) }
        let root = SCNNode()
        terrain(root, size: 90, cells: 40, tint: 0xA3D184, center: F3(0, 0, -10))
        farHills(root, tints: [0x9FD3A2, 0x8FC996, 0xAEDDAB], z: -70)
        clouds(root, [(-44, 20, -110, 4), (12, 24, -130, 5), (52, 18, -100, 3.6), (-10, 15, -85, 2.6)])
        pathRibbon(root, [F3(0.4, 0, 19), F3(-0.3, 0, 8), F3(0.2, 0, 0), F3(-0.2, 0, -8), F3(0.6, 0, -16)], width: 2.4)

        func bed(_ x: Float, _ crop: (SCNNode) -> Void) {
            put(box(2.1, 0.45, 13, 0.14, 0x9A6542), root, x, 0.22, -3.6)
            put(box(1.85, 0.08, 12.7, 0.05, 0x7A4E33), root, x, 0.47, -3.6)
            for k in 0..<9 { let c = SCNNode(); crop(c); put(c, root, x, 0.5, -9.4 + Float(k) * 1.45) }
        }
        bed(-3.0) { n in
            for k in 0..<3 {
                put(blob(F3(0.28, 0.22, 0.28), [0x9BE07A, 0xB3EA8C, 0x86D468][k], jitter: 0.1, subdiv: 0), n, rand(-0.2, 0.2), 0.12, rand(-0.2, 0.2))
            }
        }
        bed(-5.7) { n in
            put(blob(F3(0.5, 0.42, 0.5), 0x7DCB64, jitter: 0.08), n, 0, 0.35, 0)
            for a in 0..<4 {
                put(blob(F3(0.42, 0.1, 0.3), 0x93D676, jitter: 0.06, subdiv: 0), n, cos(Float(a) * 1.57) * 0.38, 0.15,
                    sin(Float(a) * 1.57) * 0.38, yaw: Float(a) * 1.57, roll: 0.3)
            }
        }
        bed(3.0) { n in
            put(ellipsoid(0.14, 0.12, 0.14, 0xF39A3E), n, 0, 0.04, 0)
            var leaves: [(F3, F3, F3)] = []
            for k in 0..<5 {
                let a = Float(k) * 1.25, d = F3(cos(a), 0, sin(a)), side = F3(-d.z, 0, d.x) * 0.06
                leaves.append((-side, side, d * 0.25 + F3(0, 0.75, 0)))
            }
            n.addChildNode(mesh(leaves, 0x4FAE5A, doubleSided: true))
        }
        bed(5.7) { n in
            put(box(0.07, 1.7, 0.07, 0.02, 0xC79A6B), n, 0, 0.85, 0)
            for (y, s) in [(Float(0.5), Float(0.42)), (1.0, 0.36), (1.4, 0.28)] {
                put(blob(F3(s, s * 0.8, s), 0x5BB653, jitter: 0.12, subdiv: 0), n, 0, y, 0)
            }
            for k in 0..<4 { put(ball(0.13, k == 3 ? 0xF7B84A : 0xF0594A), n, cos(Float(k) * 1.7) * 0.32, 0.55 + Float(k) * 0.25, sin(Float(k) * 1.7) * 0.3) }
        }
        // fence
        for z in stride(from: Float(-12), through: Float(5), by: 1.7) {
            for x: Float in [-7.6, 7.6] { put(box(0.18, 1.3, 0.18, 0.04, 0xC79A6B), root, x, height(x, z) + 0.6, z) }
        }
        for x in stride(from: Float(-7.6), through: Float(7.6), by: 1.6) where abs(x) > 1.6 {
            put(box(0.18, 1.3, 0.18, 0.04, 0xC79A6B), root, x, height(x, -12) + 0.6, -12)
        }
        for x: Float in [-7.6, 7.6] { for y: Float in [0.5, 1.0] { put(box(0.1, 0.12, 17, 0.03, 0xD9AD7E), root, x, y + 0.05, -3.5) } }
        for sx: Float in [-1, 1] { for y: Float in [0.5, 1.0] { put(box(6.0, 0.12, 0.1, 0.03, 0xD9AD7E), root, sx * 4.6, y + 0.05, -12) } }
        // sunflowers behind the back fence: a ring of petals round a seed head, leaves on the stem
        for x in stride(from: Float(-7), through: Float(7), by: 1.4) {
            let h = rand(2.2, 2.9), y = height(x, -13.2)
            put(prism(0.07, 0.055, h, 6, 0x5FAE66), root, x, y, -13.2)
            for (side, at): (Float, Float) in [(-1, 0.45), (1, 0.62)] {
                put(ellipsoid(0.34, 0.05, 0.17, 0x6DBB70), root, x + side * 0.3, y + h * at, -13.2, roll: side * 0.5)
            }
            let head = SCNNode()
            for k in 0..<11 {
                let a = Float(k) / 11 * 2 * .pi
                put(ellipsoid(0.2, 0.11, 0.05, 0xFFCB45), head, cos(a) * 0.36, sin(a) * 0.36, 0, roll: a)
            }
            put(ellipsoid(0.27, 0.27, 0.1, 0x9A6A45), head, 0, 0, 0.03)
            head.simdPosition = F3(x, y + h, -13.1)
            head.simdEulerAngles = F3(-0.2, rand(-0.3, 0.3), 0)
            root.addChildNode(head)
        }
        // scarecrow
        let scarecrow = SCNNode()
        put(box(0.16, 3.2, 0.16, 0.04, 0xA9744F), scarecrow, 0, 1.6, 0)
        put(box(2.3, 0.14, 0.14, 0.04, 0xA9744F), scarecrow, 0, 2.45, 0)
        put(box(1.1, 1.05, 0.5, 0.18, 0x7FB8E8), scarecrow, 0, 2.15, 0)
        put(box(0.3, 0.3, 0.52, 0.06, 0xFFB59A), scarecrow, 0.25, 2.0, 0.02)
        put(blob(F3(0.42, 0.42, 0.4), 0xF1DDAE, jitter: 0.05), scarecrow, 0, 3.05, 0)
        put(cyl(0.72, 0.06, 0xF2C65A), scarecrow, 0, 3.38, 0); put(cyl(0.34, 0.42, 0xF2C65A), scarecrow, 0, 3.6, 0)
        put(ball(0.05, 0x3B3A4A), scarecrow, -0.13, 3.1, 0.38); put(ball(0.05, 0x3B3A4A), scarecrow, 0.13, 3.1, 0.38)
        for sx: Float in [-1, 1] { put(funnel(0, 0.12, 0.35, 0xF2D27A), scarecrow, sx * 1.25, 2.45, 0, roll: sx * .pi / 2) }
        place(scarecrow, root, F3(-6.4, height(-6.4, -10.2), -10.2), yaw: 0.25)
        // barn and hay
        let barn = SCNNode()
        put(box(5.2, 3.6, 4.2, 0.12, 0xE46B5E), barn, 0, 1.8, 0)
        for s: Float in [-1, 1] { put(box(0.2, 3.3, 4.6, 0.06, 0x8C4A43), barn, s * 1.45, 4.35, 0, roll: s * -0.95) }
        barn.addChildNode(mesh([(F3(-2.6, 3.6, 2.11), F3(2.6, 3.6, 2.11), F3(0, 5.5, 2.11))], 0xE46B5E, outward: { _ in F3(0, 0, 1) }))
        put(box(1.8, 2.4, 0.1, 0.03, 0xFFF6EC), barn, 0, 1.2, 2.12)
        for s: Float in [-1, 1] { put(box(0.14, 2.8, 0.06, 0.02, 0xE46B5E), barn, 0, 1.2, 2.2, roll: s * 0.63) }
        place(barn, root, F3(10.5, height(10.5, -17), -17), yaw: -0.35)
        for (x, z) in [(Float(8.6), Float(-12.6)), (10.0, -12.0)] { put(cyl(0.75, 1.3, 0xF2D27A), root, x, height(x, z) + 0.75, z, roll: .pi / 2) }
        roundTree(root, F3(-12, 0, -16), scale: 1.1); roundTree(root, F3(14, 0, -6))
        pineTree(root, F3(-13, 0, -4)); roundTree(root, F3(-12.5, 0, 6), scale: 0.9, tint: 0x6FC765)
        bush(root, F3(10, 0, 4), scale: 0.9, flowers: 0xFFFFFF); bush(root, F3(-10, 0, 9), scale: 0.8, flowers: 0xFF8FB1)
        var placed = 0
        while placed < 60 {
            let x = rand(-22, 22), z = rand(-24, 16)
            if (abs(x) < 8.2 && z > -13.5 && z < 5.5) || abs(x) < 1.8 { continue }
            grassTuft(root, F3(x, 0, z), tint: next() > 0.5 ? 0x8CC673 : 0x97CF7C); placed += 1
        }
        // wild flowers along the path and a watering can by the first bed
        for (x, z, tint): (Float, Float, UInt) in [(-1.9, 8.6, 0xFFFFFF), (2.0, 10.4, 0xFFB7C8), (-2.2, 12.2, 0xFFE28A), (1.9, 6.4, 0xFFFFFF),
                                                    (-9.2, 3.0, 0xFFB7C8), (9.4, -1.5, 0xFFE28A), (2.3, 13.6, 0xD9C8FF)] {
            flower(root, F3(x, height(x, z), z), tint, height: 0.5)
            flower(root, F3(x + 0.4, height(x + 0.4, z + 0.3), z + 0.3), tint, height: 0.38)
        }
        let can = SCNNode()
        put(prism(0.3, 0.26, 0.5, 8, 0x8EC5E6), can, 0, 0, 0)
        put(prism(0.05, 0.04, 0.5, 6, 0x8EC5E6), can, 0.28, 0.18, 0, roll: -0.9)
        put(ellipsoid(0.1, 0.03, 0.1, 0x7AB3D6), can, 0.68, 0.5, 0, roll: -0.9)
        put(ring(0.17, 0.035, 0x7AB3D6), can, -0.3, 0.3, 0, pitch: .pi / 2)
        place(can, root, F3(-1.5, height(-1.5, 3.4), 3.4), yaw: 0.6)

        let spots = [
            PiyakOutdoorSpot(label: "반가워! 오늘도 함께해", x: -0.2, z: 2.2, facing: 0.3, pose: .greet, duration: 3.5),
            PiyakOutdoorSpot(label: "상추에 물 주는 중", x: -1.3, z: 0.5, facing: -.pi / 2, pose: .water, duration: 7),
            PiyakOutdoorSpot(label: "당근이 얼마나 컸나 보는 중", x: 1.3, z: -2.0, facing: .pi / 2, pose: .inspect, duration: 6),
            PiyakOutdoorSpot(label: "", x: 1.4, z: 3.8, facing: 0, pose: .pass, duration: 0),
            PiyakOutdoorSpot(label: "토마토를 따는 중", x: 5.7, z: 3.8, facing: .pi, pose: .inspect, duration: 6),
            PiyakOutdoorSpot(label: "", x: 1.4, z: 3.8, facing: 0, pose: .pass, duration: 0),
            PiyakOutdoorSpot(label: "해바라기를 올려다보는 중", x: 0.2, z: -10.0, facing: .pi, pose: .lookAround, duration: 5),
            PiyakOutdoorSpot(label: "쭉쭉, 기지개 켜는 중", x: 0.1, z: -4.5, facing: 0.2, pose: .stretch, duration: 4.5),
        ]
        return Layout(world: root, sky: [0xF0FAFF, 0xC9EAFF, 0x93D2FA], fog: 0xE3F4FF, fogStart: 45, fogEnd: 150,
                      light: Light(sun: 1000), home: SIMD2(-0.2, 2.2), homeYaw: 0.3, follow: 0.75,
                      walkLabel: "텃밭 길을 걷는 중", spots: spots, ground: ground)
    }

    // MARK: - 3. Rooftop garden

    func roof() -> Layout {
        reseed(303)
        ground = { _, _ in 0.05 }
        let root = SCNNode()
        let tiles = SCNBox(width: 20, height: 0.1, length: 24, chamferRadius: 0)
        tiles.materials = [tileMaterial(0xE9E3D9, 0xDED7CC, grout: 0xD2CABD, repeats: (5, 6))]
        put(SCNNode(geometry: tiles), root, 0, 0, 0)
        put(box(20.4, 30, 24.4, 0.2, 0xE8DFD2), root, 0, -15.06, 0)
        put(box(20.4, 1.2, 0.45, 0.08, 0xEFE8DC), root, 0, 0.6, -12)
        for sx: Float in [-1, 1] { put(box(0.45, 1.2, 24.4, 0.08, 0xEFE8DC), root, sx * 10, 0.6, 0) }
        put(box(20.8, 0.16, 0.7, 0.05, 0xF8F3EA), root, 0, 1.25, -12)
        for sx: Float in [-1, 1] { put(box(0.7, 0.16, 24.8, 0.05, 0xF8F3EA), root, sx * 10, 1.25, 0) }
        // skyline
        let tints: [UInt] = [0xF7D9C4, 0xCFE3F5, 0xE3D9F7, 0xF5E6B8, 0xCDEBDD, 0xF7D3DC]
        var k = 0
        while k < 40 {
            let x = rand(-130, 130), z = rand(-170, -48)
            let w = rand(8, 15), d = rand(8, 14), h = rand(-14, 9) + (next() > 0.8 ? 9 : 0)
            let tint = tints[k % tints.count]
            tower(root, x: x, z: z, w: w, d: d, h: h, tint: tint)
            k += 1
        }
        for sx: Float in [-1, 1] { for j in 0..<5 {
            let z = Float(j) * -14 + 10, w = rand(6, 9), h = rand(-9, -2.5)
            tower(root, x: sx * rand(21, 27), z: z, w: w, d: 9, h: h, tint: tints[(j + (sx > 0 ? 2 : 0)) % tints.count], cap: true)
        } }
        // the low sun and evening clouds
        put(ball(11, 0xFFE2B0, glow: 0xFFD9A0, power: 0.9), root, -46, 7, -230)
        clouds(root, [(-70, 34, -190, 9), (30, 44, -210, 11), (95, 30, -170, 8), (-10, 58, -220, 9)], tint: 0xFFE4DC, glow: 0xFFD2CC)
        // wooden platform with cushion and tea
        let platform = SCNNode()
        put(box(3.6, 0.32, 2.7, 0.06, 0xD9A066), platform, 0, 0.75, 0)
        for z in stride(from: Float(-1.1), through: Float(1.1), by: 0.55) { put(box(3.5, 0.04, 0.42, 0.02, 0xE6B57E), platform, 0, 0.93, z) }
        for (x, z) in [(Float(-1.6), Float(-1.2)), (1.6, -1.2), (-1.6, 1.2), (1.6, 1.2)] { put(box(0.24, 0.62, 0.24, 0.04, 0x9C6A47), platform, x, 0.31, z) }
        put(box(1.1, 0.24, 1.1, 0.11, 0xFF9FB5), platform, -0.7, 1.07, 0)
        put(box(0.8, 0.06, 0.55, 0.02, 0xB07A4F), platform, 0.9, 0.98, 0.2)
        put(cyl(0.16, 0.22, 0x8FDCC2), platform, 0.8, 1.12, 0.2); put(cyl(0.08, 0.12, 0xFFFFFF), platform, 1.12, 1.07, 0.3)
        place(platform, root, F3(-5.2, 0.05, -2.6), yaw: 0.2)
        // water tank
        let tank = SCNNode()
        for (x, z) in [(Float(-0.9), Float(-0.9)), (0.9, -0.9), (-0.9, 0.9), (0.9, 0.9)] { put(box(0.18, 1.6, 0.18, 0.03, 0x9AA3B5), tank, x, 0.8, z) }
        put(box(2.2, 0.16, 2.2, 0.04, 0x9AA3B5), tank, 0, 1.65, 0)
        put(cyl(1.15, 2.0, 0x9BC9E8), tank, 0, 2.75, 0); put(funnel(0, 1.2, 0.5, 0x86B8DD), tank, 0, 4.0, 0)
        place(tank, root, F3(-7.4, 0.05, -9.4))
        // laundry line
        let p1 = F3(1.6, 0, -8.6), p2 = F3(8.6, 0, -6.8)
        for p in [p1, p2] { put(box(0.14, 3.0, 0.14, 0.03, 0x8E8A9A), root, p.x, 1.55, p.z); put(box(0.9, 0.12, 0.12, 0.03, 0x8E8A9A), root, p.x, 3.0, p.z) }
        root.addChildNode(tube((0...12).map { i -> F3 in
            let t = Float(i) / 12; var q = p1 + (p2 - p1) * t; q.y = 2.95 - 0.45 * 4 * t * (1 - t); return q
        }, radius: 0.02, tint: 0xF5F5F5))
        let direction = simd_normalize(p2 - p1), lineYaw = -atan2(direction.z, direction.x)
        for (t, w, h, tint) in [(Float(0.14), Float(0.95), Float(1.0), UInt(0x8FDCC2)), (0.32, 0.8, 1.15, 0xFFFFFF),
                                (0.5, 0.95, 0.95, 0xFFB59A), (0.68, 0.5, 0.5, 0xFFE066), (0.84, 0.9, 1.0, 0xCDBDFF)] {
            var q = p1 + (p2 - p1) * t; q.y = 2.95 - 0.45 * 4 * t * (1 - t)
            put(box(CGFloat(w), CGFloat(h), 0.05, 0.02, tint), root, q.x, q.y - h / 2, q.z, yaw: lineYaw)
            put(box(0.06, 0.16, 0.08, 0.01, 0xC9A47A), root, q.x, q.y, q.z, yaw: lineYaw)
        }
        // pots
        func pot(_ x: Float, _ z: Float, _ kind: Int) {
            let n = SCNNode()
            n.addChildNode(prism(0.38, 0.5, 0.75, 8, 0xD97B54))
            put(prism(0.56, 0.56, 0.14, 8, 0xC86A45), n, 0, 0.72, 0)
            switch kind {
            case 0: put(blob(F3(0.75, 0.65, 0.75), 0x6CC45C), n, 0, 1.35, 0)
            case 1:
                let cactus = SCNCapsule(capRadius: 0.24, height: 1.3); cactus.radialSegmentCount = 12
                cactus.materials = [material(0x5DBB63, rough: 0.72)]
                put(SCNNode(geometry: cactus), n, 0, 1.4, 0); put(ball(0.1, 0xFF8FB1), n, 0, 2.08, 0)
            default:
                for q in 0..<5 { flower(n, F3(cos(Float(q) * 1.3) * 0.22, 0.75, sin(Float(q) * 1.3) * 0.22), [0xFF8FB1, 0xFFE066, 0xFFFFFF][q % 3], height: 0.5) }
            }
            place(n, root, F3(x, 0.05, z), yaw: rand(0, 6))
        }
        for (i, z) in [Float(-3.5), -0.5, 2.5, 5.5, 8.5].enumerated() { pot(9.0, z, i % 3) }
        for (i, x) in [Float(-2.2), 0.6, 3.4].enumerated() { pot(x, -11.0, (i + 1) % 3) }
        pot(-9.0, 4.5, 2); pot(-9.0, 7.5, 0)
        // string lights in an X over the roof
        for (a, b) in [(F3(-9.7, 0, -11.7), F3(9.7, 0, 7.5)), (F3(9.7, 0, -11.7), F3(-9.7, 0, 7.5))] {
            for p in [a, b] { put(box(0.1, 4.0, 0.1, 0.02, 0x6E6A7A), root, p.x, 2.05, p.z) }
            stringLights(root, from: a + F3(0, 4.0, 0), to: b + F3(0, 4.0, 0), sag: 1.2, every: 0.9)
        }
        // front: deck chairs, low table, planter box, mat
        func deckChair(_ p: F3, _ yaw: Float, _ tint: UInt) {
            let n = SCNNode()
            put(box(0.98, 0.2, 1.5, 0.09, tint), n, 0, 0.5, 0.15, pitch: -0.1)
            put(box(0.98, 0.2, 1.1, 0.09, tint), n, 0, 0.92, -0.72, pitch: -1.0)
            put(box(0.7, 0.16, 0.34, 0.07, 0xFFF6E8), n, 0, 1.2, -0.84, pitch: -1.0)
            for (x, z) in [(Float(-0.4), Float(0.75)), (0.4, 0.75), (-0.4, -0.55), (0.4, -0.55)] { put(prism(0.06, 0.05, 0.46, 6, 0xC08D62), n, x, 0, z) }
            place(n, root, p, yaw: yaw)
        }
        deckChair(F3(-1.9, 0.05, 7.8), 2.75, 0x8FDCC2); deckChair(F3(0.6, 0.05, 8.3), 3.0, 0xFFB59A)
        let table = SCNNode(); put(cyl(0.55, 0.08, 0xFFFFFF), table, 0, 0.62, 0); put(cyl(0.06, 0.6, 0x6E6A7A), table, 0, 0.3, 0)
        put(cyl(0.12, 0.2, 0xFFE066), table, 0.15, 0.76, 0.05); put(ball(0.12, 0xFF9E7A), table, -0.2, 0.75, -0.1)
        place(table, root, F3(-0.6, 0.05, 9.2))
        let planter = SCNNode(); put(box(3.6, 0.7, 0.9, 0.08, 0xB9825A), planter, 0, 0.35, 0)
        for k in 0..<6 { put(blob(F3(0.42, 0.36, 0.42), [0x6CC45C, 0x82D066][k % 2]), planter, -1.5 + Float(k) * 0.6, 0.85, 0) }
        for k in 0..<5 { flower(planter, F3(-1.2 + Float(k) * 0.6, 0.7, 0.2), [0xFF8FB1, 0xFFE066, 0xFFFFFF, 0xCDBDFF, 0xFF9E7A][k], height: 0.6) }
        place(planter, root, F3(5.4, 0.05, 8.4), yaw: -0.35)
        put(box(1.6, 0.05, 1.0, 0.02, 0xCDBDFF), root, 3.2, 0.08, 5.4, yaw: 0.3)
        pot(-2.6, 10.4, 2); pot(3.0, 10.6, 0)

        let spots = [
            PiyakOutdoorSpot(label: "반가워! 오늘도 함께해", x: 0.2, z: 1.4, facing: 0.4, pose: .greet, duration: 3.5),
            PiyakOutdoorSpot(label: "평상 앞에서 쉬는 중", x: -4.4, z: -0.3, facing: 0.35, pose: .rest, duration: 8),
            PiyakOutdoorSpot(label: "빨래가 잘 말랐나 보는 중", x: 4.6, z: -5.6, facing: .pi, pose: .inspect, duration: 6),
            PiyakOutdoorSpot(label: "화분에 물 주는 중", x: 7.5, z: 2.5, facing: .pi / 2, pose: .water, duration: 7),
            PiyakOutdoorSpot(label: "매트 위에서 기지개 켜는 중", x: 3.2, z: 5.4, facing: 0.3, pose: .stretch, duration: 5),
            PiyakOutdoorSpot(label: "도시 풍경을 구경하는 중", x: 0.0, z: -9.0, facing: .pi, pose: .lookAround, duration: 6),
        ]
        return Layout(world: root, sky: [0xFFE6C4, 0xF8CBBE, 0xC6C3F0, 0x9FB7EE], fog: 0xFBE3D3, fogStart: 40, fogEnd: 170,
                      light: Light(sun: 980, sunColor: 0xFFE0B2, ambient: 430, ambientColor: 0xFFEBDD,
                                   angles: F3(-0.62, -0.95, 0), fill: 0xC9CCFF, fillPower: 240),
                      home: SIMD2(0.2, 1.4), homeYaw: 0.4, follow: 0.75,
                      walkLabel: "옥상을 한 바퀴 도는 중", spots: spots, ground: ground)
    }

    /// A city block with windows; facades share one picture repeated by size.
    private func tower(_ root: SCNNode, x: Float, z: Float, w: Float, d: Float, h: Float, tint: UInt, cap: Bool = true) {
        let geometry = SCNBox(width: CGFloat(w), height: CGFloat(h + 30), length: CGFloat(d), chamferRadius: 0)
        geometry.materials = [windowMaterial(tint)]
        put(SCNNode(geometry: geometry), root, x, (h - 30) / 2, z)
        if cap { put(box(CGFloat(w + 0.4), 0.35, CGFloat(d + 0.4), 0.1, Self.darker(tint, 0.85)), root, x, h + 0.17, z) }
    }

    private func windowMaterial(_ tint: UInt) -> SCNMaterial {
        let key = "window/\(tint)"
        if let cached = materials[key] { return cached }
        let material = SCNMaterial()
        material.lightingModel = .physicallyBased; material.roughness.contents = 0.9; material.metalness.contents = 0
        material.diffuse.contents = OutdoorPaint.image(width: 64, height: 64) { context in
            context.setFillColor(Self.color(tint).cgColor); context.fill(CGRect(x: 0, y: 0, width: 64, height: 64))
            for (x, y) in [(10, 10), (38, 10), (10, 38), (38, 38)] {
                OutdoorPaint.fillRounded(context, CGRect(x: x, y: y, width: 16, height: 18), radius: 2, 0xF4FAFF)
            }
        }
        material.diffuse.wrapS = .repeat; material.diffuse.wrapT = .repeat
        material.name = "uv.world"
        materials[key] = material
        return material
    }

    // MARK: - 4. Forest camp at dusk

    func camp() -> Layout {
        reseed(404)
        ground = { x, z in 0.12 * sin(x * 0.28 + 1) * cos(z * 0.23) + 0.07 * sin(z * 0.45 + x * 0.2) }
        let root = SCNNode()
        terrain(root, size: 90, cells: 40, tint: 0x86C36A, center: F3(0, 0, -10))
        // clearing
        // The clearing is laid in rings that follow the ground, so the grass never shows through it.
        var clearing: [(F3, F3, F3)] = []
        let center = F3(0.2, 0, -0.4)
        let rings = 6, spokes = 24
        func patch(_ ring: Int, _ i: Int) -> F3 {
            let a = Float(i % spokes) / Float(spokes) * 2 * .pi
            let r = (7.0 + 0.6 * sin(3 * a) + 0.4 * sin(7 * a + 1)) * Float(ring) / Float(rings)
            let x = center.x + cos(a) * r, z = center.z + sin(a) * r * 0.85
            return F3(x, height(x, z) + 0.05, z)
        }
        for i in 0..<spokes {
            clearing.append((patch(0, 0), patch(1, i), patch(1, i + 1)))
            for ring in 1..<rings {
                clearing += [(patch(ring, i), patch(ring + 1, i), patch(ring + 1, i + 1)),
                             (patch(ring, i), patch(ring + 1, i + 1), patch(ring, i + 1))]
            }
        }
        root.addChildNode(mesh(clearing, 0xCDA77B, outward: { _ in F3(0, 1, 0) }, rough: 0.95))
        // two rows of rounded ridges, the farther one paler, with the moon and first stars above
        for (x, h, w): (Float, Float, Float) in [(-95, 9, 46), (-40, 13, 52), (20, 10, 48), (75, 14, 54), (125, 9, 44)] {
            place(blob(F3(w, h, 22), 0xB3A2DC, jitter: 0.1, subdiv: 2, flatBottom: true), root, F3(x, 1.5, -150 + rand(-6, 6)))
        }
        for (x, h, w): (Float, Float, Float) in [(-70, 6, 38), (-15, 8, 44), (45, 6.5, 40), (100, 7.5, 40)] {
            place(blob(F3(w, h, 18), 0x9585C8, jitter: 0.1, subdiv: 2, flatBottom: true), root, F3(x, 1, -108 + rand(-6, 6)))
        }
        // the visible sky is a narrow band above the ridges, so the moon and stars sit low in it
        put(ball(4.2, 0xFFF6DC, glow: 0xFFF1C8, power: 0.9), root, 34, 20, -190)
        for _ in 0..<24 { put(ball(CGFloat(rand(0.22, 0.4)), 0xFFFBE8, glow: 0xFFF6D2, power: 1.0), root, rand(-110, 110), rand(15, 34), -185) }
        clouds(root, [(-52, 19, -170, 4.5), (84, 17, -160, 4)], tint: 0xF3C3D2, glow: 0xE9A9C0)
        var trees = 0
        while trees < 30 {
            let a = rand(0, 6.28), r = rand(10, 26)
            let x = center.x + cos(a) * r, z = center.z + sin(a) * r
            if z > 7 && abs(x) < 9 { continue }
            if next() > 0.25 { pineTree(root, F3(x, 0, z), scale: rand(0.9, 1.4)) } else { roundTree(root, F3(x, 0, z), scale: rand(0.8, 1.1), tint: 0x58AE62) }
            trees += 1
        }
        // tent: one curved skin over a ridge, a round door and guy ropes
        let tent = SCNNode()
        func arch(_ t: Float, _ z: Float, _ grow: Float = 1) -> F3 {
            // t runs 0…1 from the left hem over the ridge to the right hem
            let a = (t - 0.5) * .pi
            return F3(sin(a) * 2.0 * grow, pow(cos(a), 0.8) * 2.5 * grow, z)
        }
        var skin: [(F3, F3, F3)] = [], ends: [(F3, F3, F3)] = []
        let steps = 14
        for i in 0..<steps {
            let t0 = Float(i) / Float(steps), t1 = Float(i + 1) / Float(steps)
            for (z0, z1) in [(Float(-1.9), Float(0)), (0, 1.9)] {
                skin += [(arch(t0, z0), arch(t1, z1), arch(t1, z0)), (arch(t0, z0), arch(t0, z1), arch(t1, z1))]
            }
            for z: Float in [-1.9, 1.9] { ends.append((F3(0, 0, z), arch(t0, z), arch(t1, z))) }
        }
        tent.addChildNode(mesh(skin, 0xF7A562, outward: { c in F3(c.x, c.y, 0) }, doubleSided: true))
        tent.addChildNode(mesh(ends, 0xFFD9A8, outward: { c in F3(0, 0, c.z) }, glow: 0xFFC98F, power: 0.22, faceted: true))
        var doorway: [(F3, F3, F3)] = []
        for i in 0..<steps {
            let t0 = Float(i) / Float(steps), t1 = Float(i + 1) / Float(steps)
            doorway.append((F3(0, 0, 1.93), arch(t0, 1.93, 0.52), arch(t1, 1.93, 0.52)))
        }
        tent.addChildNode(mesh(doorway, 0x7A4A38, outward: { _ in F3(0, 0, 1) }, faceted: true))
        tent.addChildNode(tube((0...steps).map { arch(Float($0) / Float(steps), 1.92) }, radius: 0.07, tint: 0xFFE9C9))
        for (x, z): (Float, Float) in [(-3.0, 2.4), (3.0, 2.4), (-3.0, -2.4), (3.0, -2.4)] {
            tent.addChildNode(tube([arch(x < 0 ? 0.22 : 0.78, z < 0 ? -1.7 : 1.7), F3(x, 0.05, z)], radius: 0.02, tint: 0xFFF4E2))
            put(prism(0.06, 0.04, 0.3, 6, 0xC89B72), tent, x, 0, z)
        }
        place(tent, root, F3(-4.6, height(-4.6, -2.8), -2.8), yaw: 0.55)
        // campfire
        let fireAt = F3(2.7, 0, 2.3)
        let fire = SCNNode()
        for i in 0..<9 {
            let a = Float(i) / 9 * 2 * .pi
            place(blob(F3(0.32, 0.22, 0.28), i.isMultiple(of: 2) ? 0xA9A4B8 : 0xC1BCCE, jitter: 0.15, subdiv: 0), fire, F3(cos(a) * 0.95, 0.12, sin(a) * 0.95), yaw: a)
        }
        for i in 0..<3 { put(cyl(0.13, 1.1, 0x9A6A48), fire, 0, 0.22, 0, yaw: Float(i) * 1.05, roll: .pi / 2 - 0.22) }
        // flames: three teardrops, the hottest in the middle
        for (r, h, c, x, z): (Float, Float, UInt, Float, Float) in [(0.4, 1.2, 0xFF7E33, 0, 0), (0.26, 0.85, 0xFFAE3D, 0.14, 0.1), (0.24, 0.7, 0xFFAE3D, -0.16, -0.06), (0.15, 0.55, 0xFFE08A, 0, 0.04)] {
            put(lathe([(0, 0), (r * 0.7, h * 0.06), (r, h * 0.26), (r * 0.82, h * 0.5), (r * 0.42, h * 0.76), (r * 0.12, h * 0.94), (0, h)], c, segments: 12, glow: c, power: 0.6),
                fire, x, 0.2, z)
        }
        place(fire, root, F3(fireAt.x, height(fireAt.x, fireAt.z) + 0.05, fireAt.z))
        let fireLight = SCNNode(); fireLight.light = SCNLight()
        if let l = fireLight.light {
            l.type = .omni; l.color = Self.color(0xFFA65A); l.intensity = 55
            l.attenuationStartDistance = 0.6; l.attenuationEndDistance = 6.5; l.attenuationFalloffExponent = 2
        }
        fireLight.simdPosition = F3(fireAt.x, 1.7, fireAt.z)
        // log seats
        for (p, yaw) in [(F3(5.2, 0, 3.4), Float(1.1)), (F3(3.4, 0, 5.0), Float(0.1))] {
            let log = SCNNode()
            put(cyl(0.38, 2.2, 0xA8714A), log, 0, 0, 0)
            for end: Float in [-1, 1] {
                put(cyl(0.33, 0.04, 0xE6C49A), log, 0, end * 1.1, 0); put(cyl(0.16, 0.05, 0xD4AC80), log, 0, end * 1.1, 0)
            }
            put(log, root, p.x, height(p.x, p.z) + 0.36, p.z, yaw: yaw, roll: .pi / 2)
        }
        // hammock between two trees
        let ta = F3(6.4, 0, -5.8), tb = F3(10.4, 0, -3.0)
        roundTree(root, ta, scale: 0.95, tint: 0x5DB566); roundTree(root, tb, scale: 0.9, tint: 0x67BC6B)
        let ha = ta + F3(0.5, 2.5, 0.35), hb = tb + F3(-0.5, 2.5, -0.35)
        var hammock: [(F3, F3, F3)] = []
        let side = simd_normalize(simd_cross(hb - ha, F3(0, 1, 0))) * 0.55
        func curve(_ t: Float) -> F3 { var q = ha + (hb - ha) * t; q.y -= 4 * t * (1 - t); return q }
        for i in 0..<10 {
            let t0 = Float(i) / 10, t1 = Float(i + 1) / 10
            let w0 = 0.35 + 0.65 * sin(t0 * .pi), w1 = 0.35 + 0.65 * sin(t1 * .pi)
            hammock += [(curve(t0) - side * w0, curve(t0) + side * w0, curve(t1) + side * w1),
                        (curve(t0) - side * w0, curve(t1) + side * w1, curve(t1) - side * w1)]
        }
        root.addChildNode(mesh(hammock, 0x8FDCC2, doubleSided: true))
        for (p, t) in [(ha, ta), (hb, tb)] { root.addChildNode(tube([p, t + F3(0, 3.0, 0)], radius: 0.03, tint: 0xF5EBDC)) }
        // lantern on a post next to the tent
        let postY = height(-1.9, -1.4)
        put(box(0.12, 2.8, 0.12, 0.03, 0x7A5638), root, -1.9, postY + 1.4, -1.4)
        put(box(0.7, 0.1, 0.1, 0.02, 0x7A5638), root, -1.6, postY + 2.75, -1.4)
        put(box(0.34, 0.46, 0.34, 0.06, 0xFFE08A, glow: 0xFFD36B, power: 1.4), root, -1.35, postY + 2.35, -1.4)
        // firewood
        for r in 0..<3 { for k in 0..<(3 - r) {
            put(prism(0.17, 0.17, 1.3, 6, 0x9C6A47), root, -7.4 + Float(k) * 0.36 + Float(r) * 0.18, height(-7.4, 1.2) + 0.18 + Float(r) * 0.3, 1.2, yaw: 0.3, pitch: .pi / 2)
        } }
        mushroom(root, F3(-2.6, 0, 4.4), scale: 1.1); mushroom(root, F3(-3.1, 0, 4.9), scale: 0.8); mushroom(root, F3(7.6, 0, 1.6))
        bush(root, F3(-8, 0, 6), scale: 0.9); bush(root, F3(8.6, 0, 6.4), scale: 0.8, flowers: 0xFFE066)
        rock(root, F3(-5.6, 0, 3.6), F3(0.6, 0.4, 0.5), tint: 0xB5B0C4); rock(root, F3(6.4, 0, -0.6), F3(0.8, 0.5, 0.7), tint: 0xB5B0C4)
        var tufts = 0
        while tufts < 70 {
            let x = rand(-20, 20), z = rand(-20, 14)
            if simd_distance(F3(x, 0, z * 1.15), F3(center.x, 0, center.z)) < 7.5 { continue }
            grassTuft(root, F3(x, 0, z), tint: next() > 0.5 ? 0x6FB84F : 0x7FC35C); tufts += 1
        }
        for _ in 0..<14 { put(ball(CGFloat(rand(0.04, 0.06)), 0xFFF3A0, glow: 0xFFF08A, power: 1.3), root, rand(-8, 9), rand(0.8, 3.2), rand(-6, 6)) }
        // front: picnic blanket, backpack, cooler, flowers
        let blanket = SCNNode()
        for i in 0..<4 { for j in 0..<3 { put(box(0.6, 0.04, 0.6, 0.01, (i + j).isMultiple(of: 2) ? 0xFFD36B : 0xFFF4E2), blanket, Float(i) * 0.6 - 0.9, 0, Float(j) * 0.6 - 0.6) } }
        put(cyl(0.14, 0.24, 0xFF9E7A), blanket, 0.5, 0.14, 0.1); put(cyl(0.11, 0.05, 0xFFFFFF), blanket, -0.3, 0.05, 0.3)
        put(box(0.5, 0.16, 0.36, 0.05, 0xFFD36B), blanket, -0.4, 0.1, -0.3)
        place(blanket, root, F3(-3.4, height(-3.4, 6.6) + 0.04, 6.6), yaw: 0.25)
        let pack = SCNNode()
        put(box(0.7, 0.95, 0.45, 0.18, 0x5FA5D9), pack, 0, 0.47, 0); put(box(0.5, 0.36, 0.14, 0.08, 0x4A8BC2), pack, 0, 0.36, 0.26)
        put(box(0.74, 0.18, 0.5, 0.08, 0xFFD36B), pack, 0, 1.0, 0)
        place(pack, root, F3(-5.0, height(-5.0, 5.4), 5.4), yaw: 0.7)
        let cooler = SCNNode()
        put(box(1.0, 0.62, 0.62, 0.1, 0x8FDCC2), cooler, 0, 0.31, 0); put(box(1.04, 0.14, 0.66, 0.06, 0xFFFFFF), cooler, 0, 0.66, 0)
        place(cooler, root, F3(4.6, height(4.6, 7.2), 7.2), yaw: -0.4)
        for (p, c) in [(F3(-1.6, 0, 9.4), UInt(0xFF8FB1)), (F3(2.2, 0, 9.8), 0xFFE066), (F3(6.8, 0, 8.8), 0xFFFFFF), (F3(-6.6, 0, 8.6), 0xCDBDFF)] {
            for q in 0..<5 { flower(root, F3(p.x + cos(Float(q) * 1.7) * 0.45, height(p.x, p.z), p.z + sin(Float(q) * 1.7) * 0.35), c, height: 0.55) }
        }
        bush(root, F3(-8.4, 0, 9.6), flowers: 0xFF8FB1); bush(root, F3(8.8, 0, 10.4), scale: 1.1)
        rock(root, F3(0.8, 0, 10.6), F3(0.7, 0.45, 0.6), tint: 0xB5B0C4)
        mushroom(root, F3(5.6, 0, 9.4), scale: 1.2)

        let spots = [
            PiyakOutdoorSpot(label: "반가워! 오늘도 함께해", x: 0.5, z: 1.4, facing: 0.4, pose: .greet, duration: 3.5),
            PiyakOutdoorSpot(label: "모닥불 옆에서 불 쬐는 중", x: 0.6, z: 3.2, facing: 1.85, pose: .rest, duration: 8),
            PiyakOutdoorSpot(label: "", x: 1.2, z: 0.4, facing: 0, pose: .pass, duration: 0),
            PiyakOutdoorSpot(label: "해먹 앞에서 기지개 켜는 중", x: 7.0, z: -3.0, facing: -2.36, pose: .stretch, duration: 5),
            PiyakOutdoorSpot(label: "텐트 안을 들여다보는 중", x: -3.1, z: -0.4, facing: -2.57, pose: .inspect, duration: 6),
            PiyakOutdoorSpot(label: "랜턴 불빛을 구경하는 중", x: -0.9, z: -0.5, facing: -2.1, pose: .lookAround, duration: 5),
            PiyakOutdoorSpot(label: "피크닉 매트에서 책 읽는 중", x: -2.4, z: 5.6, facing: 0.3, pose: .read, duration: 8),
        ]
        return Layout(world: root, sky: [0xFFC59A, 0xF0A9B8, 0xA98FD0, 0x6F72C2], fog: 0xEDB8C0, fogStart: 30, fogEnd: 120,
                      light: Light(sun: 620, sunColor: 0xFFC79A, ambient: 430, ambientColor: 0xD9D2FF,
                                   angles: F3(-0.62, -1.0, 0), fill: 0xC3BEFF, fillPower: 240, shadow: 0x4A3F7A, shadowStrength: 0.55),
                      home: SIMD2(0.5, 1.4), homeYaw: 0.4, follow: 0.75,
                      walkLabel: "숲속 캠핑장을 걷는 중", spots: spots, ground: ground, extraLights: [fireLight])
    }

    // MARK: - Nature props

    func terrain(_ root: SCNNode, size: Float, cells: Int, tint: UInt, center: F3) {
        var triangles: [(F3, F3, F3)] = []
        let step = size / Float(cells)
        func p(_ i: Int, _ j: Int) -> F3 {
            let x = center.x - size / 2 + Float(i) * step, z = center.z - size / 2 + Float(j) * step
            return F3(x, height(x, z), z)
        }
        for i in 0..<cells { for j in 0..<cells {
            let a = p(i, j), b = p(i + 1, j), c = p(i, j + 1), d = p(i + 1, j + 1)
            triangles += [(a, c, d), (a, d, b)]
        } }
        root.addChildNode(mesh(triangles, tint, outward: { _ in F3(0, 1, 0) }, rough: 0.95))
    }

    func farHills(_ root: SCNNode, tints: [UInt], z: Float) {
        for (k, x) in [Float(-60), -25, 10, 45, 75].enumerated() {
            place(blob(F3(rand(18, 26), rand(5, 9), rand(10, 14)), tints[k % tints.count], jitter: 0.1, subdiv: 1, flatBottom: true),
                  root, F3(x, -2, z + rand(-10, 10)))
        }
    }

    func pineTree(_ root: SCNNode, _ p: F3, scale: Float = 1) {
        let t = SCNNode()
        t.addChildNode(prism(0.38, 0.3, 1.8, 6, 0x9C6A47))
        place(spike(2.3, 2.8, 7, 0x3FA36A), t, F3(0, 1.4, 0))
        place(spike(1.8, 2.4, 7, 0x4CB073), t, F3(0, 2.9, 0))
        place(spike(1.2, 2.0, 7, 0x5BBE7E), t, F3(0, 4.2, 0))
        place(t, root, F3(p.x, height(p.x, p.z) - 0.1, p.z), yaw: rand(0, 6), scale: scale)
    }

    func bush(_ root: SCNNode, _ p: F3, scale: Float = 1, flowers: UInt? = nil) {
        let b = SCNNode()
        place(blob(F3(1.3, 1.0, 1.2), 0x6CC45C, flatBottom: true), b, F3(0, 0.5, 0))
        place(blob(F3(0.9, 0.8, 0.9), 0x82D066, flatBottom: true), b, F3(0.9, 0.4, 0.3))
        place(blob(F3(0.8, 0.7, 0.8), 0x5BB653, flatBottom: true), b, F3(-0.8, 0.35, 0.2))
        if let flowers {
            for _ in 0..<5 {
                let a = rand(0, 6.28), r = rand(0.4, 1.1)
                place(blob(F3(0.17, 0.15, 0.17), flowers, jitter: 0.05, subdiv: 0), b, F3(cos(a) * r, rand(1.0, 1.35), sin(a) * r + 0.3))
            }
        }
        place(b, root, F3(p.x, height(p.x, p.z), p.z), yaw: rand(0, 6), scale: scale)
    }

    func rock(_ root: SCNNode, _ p: F3, _ s: F3, tint: UInt = 0xC3C9D2) {
        place(blob(s, tint, jitter: 0.18, subdiv: 0, flatBottom: true), root, F3(p.x, height(p.x, p.z) + s.y * 0.15, p.z), yaw: rand(0, 6))
    }

    func mushroom(_ root: SCNNode, _ p: F3, scale: Float = 1) {
        let m = SCNNode()
        m.addChildNode(prism(0.14, 0.11, 0.42, 6, 0xFFF4E2))
        place(blob(F3(0.36, 0.22, 0.36), 0xEF6C5C, jitter: 0.05, subdiv: 1, flatBottom: true), m, F3(0, 0.46, 0))
        for k in 0..<3 {
            let a = Float(k) * 2.1
            place(blob(F3(0.06, 0.03, 0.06), 0xFFFFFF, jitter: 0, subdiv: 0), m, F3(cos(a) * 0.18, 0.62, sin(a) * 0.18))
        }
        place(m, root, F3(p.x, height(p.x, p.z), p.z), yaw: rand(0, 6), scale: scale)
    }

    func grassTuft(_ root: SCNNode, _ p: F3, tint: UInt = 0x7FCB5B) {
        var triangles: [(F3, F3, F3)] = []
        for k in 0..<4 {
            let a = Float(k) * 1.6 + rand(0, 0.5)
            let h = rand(0.35, 0.7), lean = rand(0.05, 0.2)
            let d = F3(cos(a), 0, sin(a)), side = F3(-d.z, 0, d.x) * 0.07
            triangles.append((-side, side, d * lean + F3(0, h, 0)))
        }
        place(mesh(triangles, tint, doubleSided: true), root, F3(p.x, height(p.x, p.z), p.z), yaw: rand(0, 6))
    }

    func pathRibbon(_ root: SCNNode, _ points: [F3], width: Float) {
        var samples: [F3] = []
        for i in 0..<(points.count - 1) {
            let p0 = points[max(0, i - 1)], p1 = points[i], p2 = points[i + 1], p3 = points[min(points.count - 1, i + 2)]
            for s in 0..<10 {
                let t = Float(s) / 10, t2 = t * t, t3 = t2 * t
                let a: F3 = p1 * 2
                let b: F3 = (p2 - p0) * t
                let c2: F3 = p0 * 2 - p1 * 5
                let c: F3 = (c2 + p2 * 4 - p3) * t2
                let d2: F3 = p1 * 3 - p0
                let d: F3 = (d2 - p2 * 3 + p3) * t3
                let sum: F3 = a + b + c + d
                samples.append(sum * 0.5)
            }
        }
        samples.append(points[points.count - 1])
        func side(_ i: Int) -> (F3, F3) {
            let a = samples[max(0, i - 1)], b = samples[min(samples.count - 1, i + 1)]
            var d = b - a; d.y = 0; d = simd_normalize(d)
            let wobble: Float = 1 + 0.12 * sin(Float(i) * 0.9)
            let normal: F3 = F3(-d.z, 0, d.x) * (width * 0.5 * wobble)
            var l = samples[i] - normal, r = samples[i] + normal
            l.y = height(l.x, l.z) + 0.04; r.y = height(r.x, r.z) + 0.04
            return (l, r)
        }
        var triangles: [(F3, F3, F3)] = []
        for i in 0..<(samples.count - 1) {
            let (l0, r0) = side(i), (l1, r1) = side(i + 1)
            triangles += [(l0, r0, r1), (l0, r1, l1)]
        }
        root.addChildNode(mesh(triangles, 0xEFDDB3, outward: { _ in F3(0, 1, 0) }, rough: 0.95))
        for i in stride(from: 3, to: samples.count - 1, by: 4) {
            let (l, r) = side(i)
            rock(root, next() > 0.5 ? l : r, F3(0.22, 0.14, 0.2), tint: 0xE2D6C2)
        }
    }
}
