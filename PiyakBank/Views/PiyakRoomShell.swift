import SceneKit
import simd
#if canImport(UIKit)
import UIKit
private typealias ShellColor = UIColor
#else
import AppKit
private typealias ShellColor = NSColor
#endif

/// The other rooms (침실, 다락방) and the chosen furniture layout.
///
/// `PiyakScene` builds the classic room with the equipped decorations. For another room its
/// shell (floor, walls, door and window: every unnamed model) is swapped for that room's; the
/// decorations stay. Every room shares the floor size, the open front and the walk aisle, so
/// the chick's routine and the home framing work the same everywhere. `PiyakScene.swift` is
/// left alone: Android exports its meshes and checks its fingerprint.
enum PiyakRoomShell {
    private typealias V = SIMD3<Float>

    static func apply(to scene: SCNScene, layout: PiyakRoomLayout, theme: String?) {
        let root = scene.rootNode
        if layout.room != "room" {
            for node in root.childNodes where node.name == nil && node.camera == nil && node.light == nil {
                node.removeFromParentNode()
            }
            let shell = SCNNode(); shell.name = "room.shell"
            let palette = Palette(theme ?? "bg.cozy_cream")
            switch layout.room {
            case "bedroom": bedroom(shell, palette)
            case "attic": attic(shell, palette)
            default: break
            }
            // The new floor stays the first model, as the classic room's does.
            root.insertChildNode(shell, at: 0)
        }
        root.childNode(withName: "room.furniture", recursively: false)?.simdPosition = V(Float(layout.furniture.x), 0, Float(layout.furniture.z))
        root.childNode(withName: "room.prop", recursively: false)?.simdPosition = V(Float(layout.prop.x), 0, Float(layout.prop.z))
        if let wall = root.childNode(withName: "room.wall", recursively: false) {
            wall.simdPosition = V(Float(layout.wall.x), Float(layout.wall.y), Float(layout.wall.z))
            wall.simdEulerAngles.y = Float(layout.wall.yaw)
        }
    }

    /// The wallpaper and window colours of each background, as in the classic room.
    private struct Palette {
        let theme: String
        let wall: UInt
        let curtain: UInt
        let sky: UInt
        var night: Bool { theme == "bg.night_sky" }

        init(_ theme: String) {
            self.theme = theme
            switch theme {
            case "bg.night_sky": wall = 0x7880BC; curtain = 0xF3D79A; sky = 0x343C6B
            case "bg.sky_blue": wall = 0xBCE5F5; curtain = 0xFFF1BF; sky = 0xBDE7F4
            case "bg.sakura_pink": wall = 0xF8CEDE; curtain = 0xFFF7EE; sky = 0xD6EEF6
            case "bg.lavender": wall = 0xD8CCF4; curtain = 0xFFF0D2; sky = 0xDDD8F6
            case "bg.mint_garden": wall = 0xB9E6D0; curtain = 0xFFE7B5; sky = 0xCDEFF0
            case "bg.forest": wall = 0x9AC8AD; curtain = 0xF4E3B4; sky = 0xCDEBDD
            case "bg.ocean": wall = 0x9CDADA; curtain = 0xFDF6E6; sky = 0xBDE7F4
            case "bg.sunset": wall = 0xFAC69E; curtain = 0xE99C8B; sky = 0xFBC2A0
            default: wall = 0xF3E5CB; curtain = 0xF2B7A2; sky = 0xBDE7F4
            }
        }
    }

    private static let trim: UInt = 0xFFF8EA

    // MARK: - 침실

    private static func bedroom(_ root: SCNNode, _ palette: Palette) {
        floor(root, slab: 0xE9CBA8, gaps: 0xCDA984, boards: [0xF1D8B9, 0xEACFAD, 0xF4DCBE, 0xEDD3B2])
        walls(root, tint: palette.wall)
        // Striped wallpaper above a white chair rail.
        let stripe = mix(palette.wall, 0xFFFFFF, 0.32)
        for x in stride(from: Float(-2.05), through: 2.3, by: 0.4) {
            add(box(0.13, 1.66, 0.006, 0, stripe), to: root, at: (x, 1.81, -1.821))
        }
        for z in stride(from: Float(-1.65), through: 1.85, by: 0.4) where !(0.35...1.65).contains(z) {
            add(box(0.006, 1.66, 0.13, 0, stripe), to: root, at: (-2.251, 1.81, z))
        }
        wainscot(root, rail: 0.95, panel: 0xFFFCF5, door: 1.0)
        door(root, at: 1.0, tint: 0xF7EDE0, inset: 0xEEDCC8)
        sideWindow(root, z: -1.0, palette: palette)
        bed(root)
    }

    /// A child-sized bed with its head on the back wall. Its seat is where the chick naps.
    private static func bed(_ root: SCNNode) {
        let x = Float(PiyakRooms.bed.x), z = Float(PiyakRooms.bed.z)
        let wood: UInt = 0xDDB892
        for dx: Float in [-0.62, 0.62] { for dz: Float in [-0.72, 0.72] {
            add(cylinder(0.05, 0.2, 0xB98F69), to: root, at: (x + dx, 0.1, z + dz))
        } }
        add(box(1.45, 0.2, 1.62, 0.06, wood), to: root, at: (x, 0.27, z - 0.01))
        add(box(1.36, 0.2, 1.5, 0.09, 0xFFF8EF), to: root, at: (x, 0.45, z - 0.04))
        // Headboard: a rounded arch with a heart, against the wall.
        var arch: [CGPoint] = [CGPoint(x: -0.72, y: 0), CGPoint(x: 0.72, y: 0)]
        for i in 0...24 {
            let a = Double(i) / 24 * .pi
            arch.append(CGPoint(x: cos(a) * 0.72, y: 0.7 + sin(a) * 0.26))
        }
        add(polygon(arch, depth: 0.1, tint: 0xE6C49E), to: root, at: (x, 0.22, -1.79))
        add(polygon(heartPoints(0.26), depth: 0.03, tint: 0xF1A8B6), to: root, at: (x, 0.86, -1.73))
        add(box(1.45, 0.4, 0.09, 0.04, 0xE6C49E), to: root, at: (x, 0.36, z + 0.79))
        // Pillow, then a thick quilt with a turned-down top.
        let pillow = box(0.66, 0.16, 0.36, 0.075, 0xFFFFFF); pillow.simdEulerAngles.x = -0.18
        add(pillow, to: root, at: (x, 0.62, -1.58))
        add(box(1.42, 0.15, 0.94, 0.05, 0xF5C3CD), to: root, at: (x, 0.6, z + 0.33))
        for (i, dz) in [Float(-0.24), 0.07, 0.38].enumerated() {
            for (j, dx) in [Float(-0.45), 0, 0.45].enumerated() where (i + j) % 2 == 0 {
                add(box(0.36, 0.006, 0.24, 0, 0xFADDE3), to: root, at: (x + dx, 0.676, z + 0.33 + dz))
            }
        }
        add(box(1.44, 0.16, 0.17, 0.06, 0xFFF0F3), to: root, at: (x, 0.62, z - 0.12))
        let seat = SCNNode(); seat.name = "interaction.bed"
        add(seat, to: root, at: (x + 0.03, 0.5, -1.25))
    }

    /// The bedroom window sits in the left wall, over the bed.
    private static func sideWindow(_ root: SCNNode, z: Float, palette: Palette) {
        let y: Float = 1.66, w: Float = 1.1, h: Float = 1.0, wall: Float = -2.25
        add(box(0.03, CGFloat(h + 0.1), CGFloat(w + 0.1), 0, palette.sky), to: root, at: (wall, y, z))
        if palette.night {
            add(sphere(0.12, 0xF7E2A0, glow: 0x6B5A2A), to: root, at: (wall + 0.03, y + 0.2, z + 0.2))
            for (dz, dy) in [(Float(-0.3), Float(0.25)), (-0.12, -0.18), (0.32, -0.25), (-0.38, -0.05)] {
                add(sphere(0.022, 0xFFF5CE, glow: 0x8A7A40), to: root, at: (wall + 0.03, y + dy, z + dz))
            }
        } else {
            for (dz, dy, s) in [(Float(-0.18), Float(0.2), Float(1)), (0.25, -0.12, 0.7)] {
                for (oz, oy, r) in [(Float(-0.1), Float(0), Float(0.09)), (0.02, 0.04, 0.12), (0.14, 0, 0.08)] {
                    add(ellipsoid(0.02, r * s, r * s * 1.4, 0xFFFFFF), to: root, at: (wall + 0.025, y + dy + oy * s, z + dz + oz * s))
                }
            }
        }
        for side: Float in [-1, 1] {
            add(box(0.18, 0.14, CGFloat(w + 0.28), 0.05, trim), to: root, at: (wall + 0.07, y + side * (h / 2 + 0.05), z))
            add(box(0.18, CGFloat(h + 0.28), 0.14, 0.05, trim), to: root, at: (wall + 0.07, y, z + side * (w / 2 + 0.05)))
        }
        add(box(0.05, CGFloat(h), 0.05, 0.018, trim), to: root, at: (wall + 0.1, y, z))
        add(box(0.05, 0.05, CGFloat(w), 0.018, trim), to: root, at: (wall + 0.1, y + 0.1, z))
        // A short rod with two gathered curtains.
        let rod = y + h / 2 + 0.2
        root.addChildNode(strut(V(wall + 0.2, rod, z - w / 2 - 0.4), V(wall + 0.2, rod, z + w / 2 + 0.4), radius: 0.024, tint: 0xC9A27E))
        for side: Float in [-1, 1] {
            add(sphere(0.045, 0xC9A27E), to: root, at: (wall + 0.2, rod, z + side * (w / 2 + 0.4)))
            for fold in 0..<3 {
                let fz = z + side * (w / 2 + 0.08 + Float(fold) * 0.1)
                add(capsule(0.06, 1.28, mix(palette.curtain, 0xFFFFFF, fold == 1 ? 0.15 : 0)), to: root,
                    at: (wall + 0.2 - Float(fold % 2) * 0.03, rod - 0.66, fz))
            }
            add(ellipsoid(0.07, 0.035, 0.2, darker(palette.curtain, 0.88)), to: root, at: (wall + 0.24, rod - 0.75, z + side * (w / 2 + 0.18)))
        }
    }

    // MARK: - 다락방

    /// The ceiling over the left wall (`PiyakRooms.atticCeiling`), in model units.
    private static let slope = Float(PiyakRooms.atticCeiling(1) - PiyakRooms.atticCeiling(0))
    private static let ridgeX = Float(PiyakRooms.atticRidge)
    private static func ceiling(_ x: Float) -> Float { Float(PiyakRooms.atticCeiling(Double(x))) }

    private static func attic(_ root: SCNNode, _ palette: Palette) {
        floor(root, slab: 0xC99D72, gaps: 0xA77C57, boards: [0xD7AD83, 0xCDA279, 0xDBB289, 0xD1A67D])
        // The low wall on the left, with a plate along its top.
        let plank: UInt = 0xDDB78E
        add(box(0.15, 1.2, 3.9, 0.04, plank), to: root, at: (-2.33, 0.57, 0))
        for y: Float in [0.3, 0.6, 0.9] {
            add(box(0.006, 0.022, 3.76, 0, 0xC59D73), to: root, at: (-2.252, y, 0))
        }
        add(box(0.24, 0.13, 3.96, 0.04, 0xB98C60), to: root, at: (-2.29, 1.14, 0))
        add(box(0.07, 0.15, 3.76, 0.028, trim), to: root, at: (-2.22, 0.062, 0))
        // The gable wall, painted in the room's colour, with trim up its two slopes.
        let peak = ceiling(ridgeX), right = peak - (2.4 - ridgeX) * slope
        let gable = [CGPoint(x: -2.4, y: -0.03), CGPoint(x: 2.4, y: -0.03), CGPoint(x: 2.4, y: CGFloat(right)),
                     CGPoint(x: CGFloat(ridgeX), y: CGFloat(peak)), CGPoint(x: -2.4, y: CGFloat(ceiling(-2.4)))]
        add(polygon(gable, depth: 0.15, tint: palette.wall), to: root, at: (0, 0, -1.9))
        add(box(4.6, 0.15, 0.07, 0.028, trim), to: root, at: (0.05, 0.062, -1.79))
        for (from, to) in [(SIMD2<Float>(-2.4, ceiling(-2.4)), SIMD2<Float>(ridgeX, peak)),
                           (SIMD2<Float>(ridgeX, peak), SIMD2<Float>(2.45, right - 0.0375))] {
            add(beam(from, to, thickness: 0.1, depth: 0.2, tint: trim, drop: 0.03), to: root, at: (0, 0, -1.86))
        }
        roof(root)
        roundWindow(root, palette: palette)
        telescope(root)
        fairyLights(root, peak: peak)
        // Moving boxes in the low corner and the hatch the ladder comes up through.
        let low = Float(PiyakRooms.boxes.x), deep = Float(PiyakRooms.boxes.z)
        add(box(0.62, 0.46, 0.56, 0.03, 0xD9AF79), to: root, at: (low, 0.23, deep))
        add(box(0.63, 0.012, 0.12, 0, 0xEFD9AE), to: root, at: (low, 0.462, deep))
        let top = box(0.46, 0.34, 0.42, 0.03, 0xCFA36C); top.simdEulerAngles.y = 0.35
        add(top, to: root, at: (low + 0.06, 0.63, deep - 0.02))
        add(box(0.6, 0.02, 0.72, 0.01, 0x8E6A4A), to: root, at: (-1.5, 0.002, 1.35))
        add(box(0.5, 0.03, 0.62, 0.012, 0xB78C62), to: root, at: (-1.5, 0.012, 1.35))
        let ring = torus(0.06, 0.013, 0x8C7457); add(ring, to: root, at: (-1.5, 0.03, 1.55))
    }

    /// The sloping ceiling, seen from below: boards along the room and three rafters.
    private static func roof(_ root: SCNNode) {
        let start = SIMD2<Float>(-2.47, ceiling(-2.47)), end = SIMD2<Float>(ridgeX + 0.05, ceiling(ridgeX + 0.05))
        let board = beam(start, end, thickness: 0.09, depth: 3.95, tint: 0xEACDA6, drop: -0.045)
        board.castsShadow = false
        root.addChildNode(board)
        let along = simd_normalize(end - start), normal = SIMD2<Float>(-along.y, along.x)
        var s: Float = 0.45
        while s < simd_length(end - start) - 0.2 {
            let p = start + along * s - normal * 0.004
            let line = box(0.11, 0.004, 3.9, 0, 0xD7B48B); line.simdEulerAngles.z = atan2(along.y, along.x)
            line.castsShadow = false
            add(line, to: root, at: (p.x, p.y, 0))
            s += 0.42
        }
        for z: Float in [-1.25, 0, 1.25] {
            let rafter = beam(start + along * 0.05, end, thickness: 0.16, depth: 0.15, tint: 0xBD9064, drop: 0.08)
            rafter.castsShadow = false
            rafter.simdPosition.z = z
            root.addChildNode(rafter)
        }
        let ridge = box(0.2, 0.2, 3.98, 0.05, 0xB0845A); ridge.castsShadow = false
        add(ridge, to: root, at: (ridgeX, ceiling(ridgeX) - 0.06, 0))
        // A fascia on the open front edge.
        add(beam(start, end, thickness: 0.13, depth: 0.08, tint: 0xF2DDBE, drop: 0.02), to: root, at: (0, 0, 1.97))
    }

    private static func roundWindow(_ root: SCNNode, palette: Palette) {
        let x = Float(PiyakRooms.atticWindow.x), y = Float(PiyakRooms.atticWindow.y)
        let r = Float(PiyakRooms.atticWindow.radius), wall: Float = -1.82
        let sky = cylinder(CGFloat(r + 0.02), 0.02, 0x2F3A6C); sky.simdEulerAngles.x = .pi / 2
        add(sky, to: root, at: (x, y, wall))
        add(sphere(0.085, 0xF8E3A0, glow: 0x7A6530), to: root, at: (x + 0.17, y + 0.16, wall + 0.02))
        add(sphere(0.07, 0x2F3A6C), to: root, at: (x + 0.21, y + 0.19, wall + 0.035))
        for (dx, dy, s) in [(Float(-0.2), Float(0.14), Float(1)), (-0.05, 0.27, 0.7), (0.22, -0.18, 0.85), (-0.24, -0.16, 0.6), (0.05, -0.05, 0.6)] {
            add(polygon(starPoints(0.04 * CGFloat(s)), depth: 0.01, tint: 0xFFF3C4, glow: 0x8A7A40), to: root, at: (x + dx, y + dy, wall + 0.025))
        }
        let frame = torus(CGFloat(r + 0.02), 0.065, 0xF3E3C8); frame.simdEulerAngles.x = .pi / 2
        add(frame, to: root, at: (x, y, wall + 0.05))
        add(box(0.035, CGFloat(r * 2), 0.03, 0.012, 0xF3E3C8), to: root, at: (x, y, wall + 0.06))
        add(box(CGFloat(r * 2), 0.035, 0.03, 0.012, 0xF3E3C8), to: root, at: (x, y, wall + 0.06))
        add(box(0.74, 0.07, 0.2, 0.03, 0xF6E6CB), to: root, at: (x, y - r - 0.1, wall + 0.1))
    }

    /// A small telescope on a tripod, its tube along the back wall and aimed at the round window.
    private static func telescope(_ root: SCNNode) {
        let x = Float(PiyakRooms.telescopeStand.x), z = Float(PiyakRooms.telescopeStand.z)
        let head = V(x, 0.9, z)
        // Feet front left, front right and back (`PiyakRooms.telescope`).
        for i in 0..<3 {
            let a = Float(i) * 2 * .pi / 3 + .pi / 6
            root.addChildNode(strut(head, V(x + cos(a) * 0.26, 0, z + sin(a) * 0.26), radius: 0.022, tint: 0xA9825F))
        }
        add(sphere(0.06, 0x8C6B4E), to: root, at: (head.x, head.y, head.z))
        let window = PiyakRooms.atticWindow
        var flat = V(Float(window.x), 0, -1.82) - V(x, 0, z); flat.y = 0
        let along = simd_normalize(flat)
        let eye = head - along * 0.38 + V(0, 0.04, 0), lens = head + along * 0.28 + V(0, 0.32, 0)
        root.addChildNode(strut(head, (eye + lens) / 2, radius: 0.025, tint: 0x8C6B4E))
        root.addChildNode(strut(eye, lens, radius: 0.075, tint: 0x7DA6CC))
        let toward = simd_normalize(lens - eye)
        root.addChildNode(strut(lens - toward * 0.02, lens + toward * 0.06, radius: 0.092, tint: 0xE2B85C))
        root.addChildNode(strut(eye + toward * 0.07, eye + toward * 0.13, radius: 0.08, tint: 0xE2B85C))
        root.addChildNode(strut(eye + toward * 0.02, eye - toward * 0.08, radius: 0.034, tint: 0x4E4A5E))
    }

    /// Warm little bulbs along the gable's peak, above the wall decoration and the window.
    private static func fairyLights(_ root: SCNNode, peak: Float) {
        let tints: [(UInt, UInt)] = [(0xFFE59B, 0x8A6A20), (0xFFBCCB, 0x7A3448), (0xB9F0D9, 0x2E6A52)]
        var points: [V] = []
        for i in 0...32 {
            let x = -0.2 + Float(i) / 32 * 2.3
            let edge = x < ridgeX ? ceiling(x) : peak - (x - ridgeX) * slope
            let sag = 0.06 * abs(sin(Float(i) / 32 * .pi * 3))
            points.append(V(x, edge - 0.17 - sag, -1.75))
        }
        for (a, b) in zip(points, points.dropFirst()) {
            root.addChildNode(strut(a, b, radius: 0.006, tint: 0x6F8A5E))
        }
        for (i, point) in points.enumerated() where i % 4 == 2 {
            let (tint, glow) = tints[(i / 4) % tints.count]
            add(ellipsoid(0.035, 0.05, 0.035, tint, glow: glow), to: root, at: (point.x, point.y - 0.05, point.z + 0.01))
        }
    }

    // MARK: - Shared parts

    private static func floor(_ root: SCNNode, slab: UInt, gaps: UInt, boards: [UInt]) {
        add(box(4.8, 0.3, 3.9, 0.14, slab), to: root, at: (0, -0.18, 0))
        add(box(4.5, 0.012, 3.6, 0, gaps), to: root, at: (0, -0.026, -0.01))
        for i in 0..<8 {
            add(box(0.535, 0.03, 3.6, 0.012, boards[i % boards.count]), to: root, at: (-2.25 + 0.28125 + Float(i) * 0.5625, -0.017, -0.01))
        }
    }

    private static func walls(_ root: SCNNode, tint: UInt) {
        add(box(4.8, 2.95, 0.15, 0.05, tint), to: root, at: (0, 1.18, -1.9))
        add(box(0.15, 2.95, 3.9, 0.05, tint), to: root, at: (-2.33, 1.18, 0))
        add(box(4.86, 0.09, 0.21, 0.04, trim), to: root, at: (0, 2.665, -1.9))
        add(box(0.21, 0.09, 3.96, 0.04, trim), to: root, at: (-2.33, 2.665, 0))
    }

    /// Panelling to the rail with a skirting board, in two runs either side of the door.
    private static func wainscot(_ root: SCNNode, rail: Float, panel: UInt, door: Float) {
        add(box(4.6, CGFloat(rail), 0.04, 0.012, panel), to: root, at: (0.05, rail / 2 - 0.01, -1.806))
        add(box(4.6, 0.07, 0.075, 0.03, trim), to: root, at: (0.05, rail, -1.79))
        add(box(4.6, 0.15, 0.07, 0.028, trim), to: root, at: (0.05, 0.062, -1.79))
        for (from, to): (Float, Float) in [(-1.82, door - 0.53), (door + 0.53, 1.9)] {
            let length = CGFloat(to - from), middle = (from + to) / 2
            add(box(0.04, CGFloat(rail), length, 0.012, panel), to: root, at: (-2.236, rail / 2 - 0.01, middle))
            add(box(0.075, 0.07, length, 0.03, trim), to: root, at: (-2.22, rail, middle))
            add(box(0.07, 0.15, length, 0.028, trim), to: root, at: (-2.22, 0.062, middle))
        }
    }

    private static func door(_ root: SCNNode, at z: Float, tint: UInt, inset: UInt) {
        add(box(0.07, 2.0, 1.04, 0.03, trim), to: root, at: (-2.235, 0.97, z))
        add(box(0.06, 1.86, 0.86, 0.03, tint), to: root, at: (-2.20, 0.92, z))
        for y: Float in [0.48, 1.36] {
            add(box(0.03, y < 1 ? 0.62 : 0.72, 0.62, 0.02, inset), to: root, at: (-2.172, y, z))
        }
        add(sphere(0.052, 0xF0CB6A), to: root, at: (-2.14, 0.93, z - 0.3))
    }

    /// A box lying along a line in the x–y plane (a slope, a rafter), hanging `drop` below it.
    private static func beam(_ from: SIMD2<Float>, _ to: SIMD2<Float>, thickness: CGFloat, depth: CGFloat,
                             tint: UInt, drop: Float) -> SCNNode {
        let along = to - from, length = simd_length(along), normal = SIMD2<Float>(-along.y, along.x) / length
        let model = box(CGFloat(length), thickness, depth, min(thickness, depth) * 0.3, tint)
        let middle = (from + to) / 2 - normal * drop
        model.simdPosition = V(middle.x, middle.y, 0)
        model.simdEulerAngles.z = atan2(along.y, along.x)
        let holder = SCNNode(); holder.addChildNode(model)
        return holder
    }

    /// A round rod between two points.
    private static func strut(_ a: V, _ b: V, radius: CGFloat, tint: UInt) -> SCNNode {
        let length = simd_length(b - a)
        let model = cylinder(radius, CGFloat(length), tint)
        model.simdPosition = (a + b) / 2
        let up = V(0, 1, 0), direction = simd_normalize(b - a)
        let axis = simd_cross(up, direction)
        let angle = acos(max(-1, min(1, simd_dot(up, direction))))
        if simd_length(axis) > 1e-5 { model.simdOrientation = simd_quatf(angle: angle, axis: simd_normalize(axis)) }
        else if direction.y < 0 { model.simdOrientation = simd_quatf(angle: .pi, axis: V(1, 0, 0)) }
        return model
    }

    private static func starPoints(_ radius: CGFloat) -> [CGPoint] {
        (0..<10).map { i in
            let a = Double(i) * .pi / 5 + .pi / 2; let r = i % 2 == 0 ? radius : radius * 0.48
            return CGPoint(x: cos(a) * r, y: sin(a) * r)
        }
    }

    private static func heartPoints(_ size: CGFloat) -> [CGPoint] {
        (0..<48).map { i in
            let t = Double(i) * .pi * 2 / 48
            return CGPoint(x: 16 * pow(sin(t), 3) / 32 * size,
                           y: (13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t)) / 32 * size)
        }
    }

    private static func polygon(_ points: [CGPoint], depth: CGFloat, tint: UInt, glow: UInt? = nil) -> SCNNode {
        #if canImport(UIKit)
        let path = UIBezierPath()
        if let first = points.first { path.move(to: first) }
        for point in points.dropFirst() { path.addLine(to: point) }
        #else
        let path = NSBezierPath()
        if let first = points.first { path.move(to: first) }
        for point in points.dropFirst() { path.line(to: point) }
        #endif
        path.close()
        let shape = SCNShape(path: path, extrusionDepth: depth)
        shape.chamferRadius = min(depth * 0.3, 0.014)
        return node(shape, tint, glow: glow)
    }

    private static func color(_ hex: UInt) -> ShellColor {
        ShellColor(red: CGFloat((hex >> 16) & 255) / 255, green: CGFloat((hex >> 8) & 255) / 255,
                   blue: CGFloat(hex & 255) / 255, alpha: 1)
    }

    private static func mix(_ a: UInt, _ b: UInt, _ t: Float) -> UInt {
        func channel(_ shift: UInt) -> UInt {
            let x = Float((a >> shift) & 255), y = Float((b >> shift) & 255)
            return UInt((x + (y - x) * t).rounded()) << shift
        }
        return channel(16) | channel(8) | channel(0)
    }

    private static func darker(_ value: UInt, _ factor: Float) -> UInt { mix(value, 0, 1 - factor) }

    private static func node(_ geometry: SCNGeometry, _ tint: UInt, glow: UInt? = nil) -> SCNNode {
        let material = SCNMaterial(); material.diffuse.contents = color(tint)
        material.lightingModel = .physicallyBased; material.roughness.contents = 0.72
        material.metalness.contents = 0
        if let glow { material.emission.contents = color(glow) }
        geometry.materials = [material]
        return SCNNode(geometry: geometry)
    }

    private static func box(_ x: CGFloat, _ y: CGFloat, _ z: CGFloat, _ bevel: CGFloat, _ tint: UInt) -> SCNNode {
        let safeBevel = min(max(0, bevel), min(x, min(y, z)) * 0.45)
        let geometry = SCNBox(width: x, height: y, length: z, chamferRadius: safeBevel)
        geometry.chamferSegmentCount = safeBevel > 0 ? 4 : 1
        return node(geometry, tint)
    }

    private static func sphere(_ radius: CGFloat, _ tint: UInt, glow: UInt? = nil) -> SCNNode {
        let geometry = SCNSphere(radius: radius); geometry.segmentCount = 24
        return node(geometry, tint, glow: glow)
    }

    private static func ellipsoid(_ x: Float, _ y: Float, _ z: Float, _ tint: UInt, glow: UInt? = nil) -> SCNNode {
        let result = sphere(1, tint, glow: glow); result.simdScale = V(x, y, z); return result
    }

    private static func cylinder(_ radius: CGFloat, _ height: CGFloat, _ tint: UInt) -> SCNNode {
        let geometry = SCNCylinder(radius: radius, height: height); geometry.radialSegmentCount = 32
        return node(geometry, tint)
    }

    private static func capsule(_ radius: CGFloat, _ height: CGFloat, _ tint: UInt) -> SCNNode {
        let geometry = SCNCapsule(capRadius: radius, height: max(height, radius * 2)); geometry.radialSegmentCount = 16
        return node(geometry, tint)
    }

    private static func torus(_ ring: CGFloat, _ pipe: CGFloat, _ tint: UInt) -> SCNNode {
        node(SCNTorus(ringRadius: ring, pipeRadius: pipe), tint)
    }

    private static func add(_ node: SCNNode, to parent: SCNNode, at position: (Float, Float, Float)) {
        node.simdPosition = V(position.0, position.1, position.2); parent.addChildNode(node)
    }
}
