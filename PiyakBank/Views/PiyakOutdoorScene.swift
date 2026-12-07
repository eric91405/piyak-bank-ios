import SceneKit
import simd

/// One stop on the chick's walk through an outdoor place.
struct PiyakOutdoorSpot {
    /// `pass` only walks through, to route around beds and furniture.
    /// `dance` and `comfort` are only played on request (말 걸기).
    enum Pose { case greet, cheer, lookAround, stretch, water, read, inspect, rest, pass, dance, comfort }
    var label: String
    var x: Float
    var z: Float
    /// Heading in radians; 0 faces the camera side (+z).
    var facing: Float
    var pose: Pose
    var duration: TimeInterval
}

/// A built outdoor place: the scene, the chick inside it and where it walks.
final class PiyakOutdoorStage {
    let scene: SCNScene
    let chick: SCNNode
    let camera: PiyakOutdoorCamera
    let spots: [PiyakOutdoorSpot]
    let walkLabel: String
    let home: SIMD2<Float>
    let homeYaw: Float
    let ground: (Float, Float) -> Float

    fileprivate init(scene: SCNScene, chick: SCNNode, camera: PiyakOutdoorCamera, spots: [PiyakOutdoorSpot],
                     walkLabel: String, home: SIMD2<Float>, homeYaw: Float, ground: @escaping (Float, Float) -> Float) {
        self.scene = scene; self.chick = chick; self.camera = camera; self.spots = spots
        self.walkLabel = walkLabel; self.home = home; self.homeYaw = homeYaw; self.ground = ground
    }
}

/// Follows the walking chick from behind the panel. The close framing suits the
/// short panel, the wide one shows the whole place in the expanded panel.
final class PiyakOutdoorCamera {
    struct Framing {
        var eye: SIMD3<Float>
        var look: SIMD3<Float>
        var fov: CGFloat
    }
    static let close = Framing(eye: [2.6, 4.3, 14.6], look: [0.1, 2.0, -1.2], fov: 35)
    static let wide = Framing(eye: [2.0, 8.6, 20.5], look: [0.1, 1.2, -6.0], fov: 44)

    let node: SCNNode
    private weak var chick: SCNNode?
    private let anchor: SIMD3<Float>
    private let follow: Float
    private let lock = NSLock()
    private var framing = PiyakOutdoorCamera.close
    private var eye: SIMD3<Float>?
    private var look: SIMD3<Float>?
    private var snap = true
    private(set) var expanded: Bool?

    fileprivate init(chick: SCNNode, anchor: SIMD3<Float>, follow: Float) {
        self.chick = chick; self.anchor = anchor; self.follow = follow
        node = SCNNode(); node.name = "camera"
        let camera = SCNCamera()
        camera.zNear = 0.5; camera.zFar = 260
        camera.wantsHDR = true; camera.wantsExposureAdaptation = false; camera.exposureOffset = 0.15
        // A little glow on lamps and flames only. No lens blur: it smeared the clay shapes and
        // looked different on every renderer.
        camera.bloomIntensity = 0.14; camera.bloomThreshold = 0.95; camera.bloomBlurRadius = 5
        camera.saturation = 1.0; camera.contrast = 0.0
        node.camera = camera
        let constraint = SCNTransformConstraint(inWorldSpace: true) { [weak self] _, transform in
            self?.solve() ?? transform
        }
        node.constraints = [constraint]
        apply(framing)
        if let pose = solve() { node.transform = pose }
    }

    /// `animated` eases the camera to the new framing; otherwise the next frame shows it.
    func setExpanded(_ expanded: Bool, animated: Bool) {
        guard self.expanded != expanded else { return }
        let first = self.expanded == nil
        self.expanded = expanded
        let next = expanded ? Self.wide : Self.close
        lock.lock(); framing = next; if first || !animated { snap = true }; lock.unlock()
        SCNTransaction.begin()
        SCNTransaction.animationDuration = animated && !first ? 0.45 : 0
        apply(next)
        SCNTransaction.commit()
    }

    private func apply(_ framing: Framing) {
        node.camera?.fieldOfView = framing.fov
    }

    private func solve() -> SCNMatrix4? {
        guard let chick else { return nil }
        let position = chick.presentation.simdWorldPosition
        let target = anchor + (position - anchor) * follow
        lock.lock(); defer { lock.unlock() }
        let wantedEye = target + framing.eye, wantedLook = target + framing.look
        if snap || eye == nil || look == nil {
            eye = wantedEye; look = wantedLook; snap = false
        } else {
            eye = eye! + (wantedEye - eye!) * 0.08
            look = look! + (wantedLook - look!) * 0.08
        }
        let from = eye!, to = look!
        let back = simd_normalize(from - to)
        let right = simd_normalize(simd_cross(SIMD3<Float>(0, 1, 0), back))
        let up = simd_cross(back, right)
        let matrix = simd_float4x4(columns: (SIMD4(right, 0), SIMD4(up, 0), SIMD4(back, 0), SIMD4(from, 1)))
        return SCNMatrix4(matrix)
    }
}

enum PiyakOutdoorScene {
    static func make(place: PiyakPlace, equipped: [String: String]) -> PiyakOutdoorStage? {
        let builder = OutdoorBuilder()
        var layout: OutdoorBuilder.Layout
        switch place {
        case .street: layout = builder.street()
        case .farm: layout = builder.farm()
        case .roof: layout = builder.roof()
        case .camp: layout = builder.camp()
        case .room, .bedroom, .attic: return nil
        }
        // The place's own prop (decor slot "<place>Prop"), baked in with the place,
        // and a stop by it on the walk so the camera brings it into view.
        if let id = equipped[place.rawValue + "Prop"], let spot = OutdoorBuilder.propSpot(place.rawValue),
           let prop = builder.placeProp(id) {
            builder.place(prop.node, layout.world, SIMD3(spot.x, layout.ground(spot.x, spot.z), spot.z), yaw: spot.yaw)
            let visit = PiyakOutdoorSpot(label: prop.label, x: spot.visit.x, z: spot.visit.z, facing: spot.visit.facing,
                                         pose: prop.pose, duration: 6)
            let back = spot.detour.map { PiyakOutdoorSpot(label: "", x: $0.x, z: $0.z, facing: 0, pose: .pass, duration: 0) }
            layout.spots.insert(contentsOf: [visit] + back, at: min(spot.after + 1, layout.spots.count))
        }
        let scene = SCNScene()
        let root = scene.rootNode
        builder.sky(scene, layout.sky, fog: layout.fog, start: layout.fogStart, end: layout.fogEnd)
        builder.lights(root, layout.light, around: SIMD3(layout.home.x, 0, layout.home.y - 4))
        root.addChildNode(builder.bake(layout.world))
        for light in layout.extraLights { root.addChildNode(light) }

        // The chick is the shared 3D model; only what it wears comes along.
        let source = PiyakScene.make(equipped: equipped, animated: false, icon: true)
        guard let chick = source.rootNode.childNode(withName: "piyak", recursively: false) else { return nil }
        chick.removeFromParentNode()
        chick.simdPosition = SIMD3(layout.home.x, layout.ground(layout.home.x, layout.home.y) + 0.02, layout.home.y)
        chick.simdEulerAngles = SIMD3(0, layout.homeYaw, 0)
        let anchor = SIMD3<Float>(layout.home.x, 0, layout.home.y)
        let camera = PiyakOutdoorCamera(chick: chick, anchor: anchor, follow: layout.follow)
        // CharacterComposite takes the first root child with a camera as the point of view.
        root.insertChildNode(camera.node, at: 0)
        root.addChildNode(chick)
        return PiyakOutdoorStage(scene: scene, chick: chick, camera: camera, spots: layout.spots,
                                 walkLabel: layout.walkLabel, home: layout.home, homeYaw: layout.homeYaw,
                                 ground: layout.ground)
    }
}

// MARK: - Building blocks

final class OutdoorBuilder {
    typealias F3 = SIMD3<Float>

    struct Light {
        var sun: CGFloat = 950
        var sunColor: UInt = 0xFFF6E6
        var ambient: CGFloat = 420
        var ambientColor: UInt = 0xFFF4E2
        var angles: F3 = F3(-0.95, -0.55, 0)
        var fill: UInt = 0xCFE8FF
        var fillPower: CGFloat = 230
        var shadow: UInt = 0x3E4F7A
        /// Forward shadows only hold back the sun, so this is close to 1 for a soft, visible shadow.
        var shadowStrength: CGFloat = 0.8
    }

    struct Layout {
        var world: SCNNode
        var sky: [UInt]
        var fog: UInt
        var fogStart: CGFloat
        var fogEnd: CGFloat
        var light: Light
        var home: SIMD2<Float>
        var homeYaw: Float
        var follow: Float
        var walkLabel: String
        var spots: [PiyakOutdoorSpot]
        var ground: (Float, Float) -> Float
        var extraLights: [SCNNode] = []
    }

    private var seed: UInt64 = 20261204
    var materials: [String: SCNMaterial] = [:]
    var ground: (Float, Float) -> Float = { _, _ in 0 }

    // MARK: random, colors and materials

    func reseed(_ value: UInt64) { seed = value }
    func next() -> Float {
        seed = seed &* 6364136223846793005 &+ 1442695040888963407
        return Float((seed >> 33) & 0xFFFFFF) / Float(0xFFFFFF)
    }
    func rand(_ a: Float, _ b: Float) -> Float { a + (b - a) * next() }
    func height(_ x: Float, _ z: Float) -> Float { ground(x, z) }

    static func color(_ hex: UInt, _ alpha: CGFloat = 1) -> OutdoorColor { OutdoorPaint.color(hex, alpha) }

    /// Every place is built from the same pastel clay: colours are drawn slightly towards
    /// warm cream so the four places and the room read as one set.
    static func soften(_ tint: UInt) -> UInt {
        let r = Float((tint >> 16) & 255), g = Float((tint >> 8) & 255), b = Float(tint & 255)
        let luma = 0.30 * r + 0.59 * g + 0.11 * b
        func mix(_ value: Float, _ cream: Float) -> UInt {
            let calm = luma + (value - luma) * 0.86
            return UInt(max(0, min(255, calm * 0.93 + cream * 0.07)))
        }
        return (mix(r, 255) << 16) | (mix(g, 247) << 8) | mix(b, 232)
    }

    /// Shared per look, so the baked scene needs one draw per material.
    func material(_ tint: UInt, rough: CGFloat = 0.86, doubleSided: Bool = false,
                  glow: UInt? = nil, power: CGFloat = 1) -> SCNMaterial {
        let key = "\(tint)/\(rough)/\(doubleSided)/\(glow ?? 0)/\(power)"
        if let cached = materials[key] { return cached }
        let material = SCNMaterial()
        material.diffuse.contents = Self.color(Self.soften(tint))
        material.lightingModel = .physicallyBased
        material.roughness.contents = rough
        material.metalness.contents = 0
        material.isDoubleSided = doubleSided
        if let glow { material.emission.contents = Self.color(glow); material.emission.intensity = power }
        materials[key] = material
        return material
    }

    // MARK: primitives

    func box(_ x: CGFloat, _ y: CGFloat, _ z: CGFloat, _ bevel: CGFloat, _ tint: UInt,
             glow: UInt? = nil, power: CGFloat = 1) -> SCNNode {
        // Edges are pressed rounder than asked: nothing in these places is machine-cut.
        let safe = bevel <= 0 ? 0 : min(bevel * 1.7 + 0.02, min(x, min(y, z)) * 0.45)
        let geometry = SCNBox(width: x, height: y, length: z, chamferRadius: safe)
        geometry.chamferSegmentCount = safe > 0.12 ? 3 : (safe > 0 ? 2 : 1)
        geometry.materials = [material(tint, rough: 0.8, glow: glow, power: power)]
        return SCNNode(geometry: geometry)
    }
    func cyl(_ r: CGFloat, _ h: CGFloat, _ tint: UInt) -> SCNNode {
        let geometry = SCNCylinder(radius: r, height: h); geometry.radialSegmentCount = 20
        geometry.materials = [material(tint, rough: 0.8)]
        return SCNNode(geometry: geometry)
    }
    func ball(_ r: CGFloat, _ tint: UInt, glow: UInt? = nil, power: CGFloat = 1) -> SCNNode {
        let geometry = SCNSphere(radius: r); geometry.segmentCount = r > 0.25 ? 16 : 10
        geometry.materials = [material(tint, rough: 0.8, glow: glow, power: power)]
        return SCNNode(geometry: geometry)
    }
    func ellipsoid(_ x: Float, _ y: Float, _ z: Float, _ tint: UInt) -> SCNNode {
        let node = ball(1, tint); node.simdScale = F3(x, y, z); return node
    }
    func funnel(_ top: CGFloat, _ bottom: CGFloat, _ h: CGFloat, _ tint: UInt) -> SCNNode {
        let geometry = SCNCone(topRadius: top, bottomRadius: bottom, height: h); geometry.radialSegmentCount = 20
        geometry.materials = [material(tint, rough: 0.8)]
        return SCNNode(geometry: geometry)
    }
    func ring(_ radius: CGFloat, _ pipe: CGFloat, _ tint: UInt) -> SCNNode {
        let geometry = SCNTorus(ringRadius: radius, pipeRadius: pipe)
        geometry.ringSegmentCount = 24; geometry.pipeSegmentCount = 8
        geometry.materials = [material(tint, rough: 0.8)]
        return SCNNode(geometry: geometry)
    }
    /// A thin rope or cable through the points.
    func tube(_ points: [F3], radius: CGFloat, tint: UInt) -> SCNNode {
        let node = SCNNode()
        for (a, b) in zip(points, points.dropFirst()) {
            let length = simd_distance(a, b)
            guard length > 0.001 else { continue }
            let piece = cyl(radius, CGFloat(length), tint)
            piece.simdPosition = (a + b) / 2
            let direction = simd_normalize(b - a), up = F3(0, 1, 0)
            let axis = simd_cross(up, direction)
            let angle = acos(max(-1, min(1, simd_dot(up, direction))))
            if simd_length(axis) > 1e-5 { piece.simdOrientation = simd_quatf(angle: angle, axis: simd_normalize(axis)) }
            node.addChildNode(piece)
        }
        return node
    }

    func put(_ n: SCNNode, _ parent: SCNNode, _ x: Float, _ y: Float, _ z: Float,
             yaw: Float = 0, pitch: Float = 0, roll: Float = 0) {
        n.simdPosition = F3(x, y, z); n.simdEulerAngles = F3(pitch, yaw, roll); parent.addChildNode(n)
    }
    func place(_ n: SCNNode, _ parent: SCNNode, _ p: F3, yaw: Float = 0, scale: Float = 1) {
        n.simdPosition = p; n.simdEulerAngles.y = yaw; n.simdScale = F3(repeating: scale); parent.addChildNode(n)
    }

    // MARK: clay meshes

    /// Hand-built mesh. Corners that meet share one normal, so the surface shades like
    /// pressed clay; `faceted` keeps a normal per triangle for flat cut shapes.
    func mesh(_ triangles: [(F3, F3, F3)], _ tint: UInt, outward: ((F3) -> F3)? = nil,
              rough: CGFloat = 0.86, doubleSided: Bool = false, glow: UInt? = nil, power: CGFloat = 1,
              faceted: Bool = false) -> SCNNode {
        var points: [F3] = [], sums: [F3] = [], indices: [Int32] = []
        var shared: [SIMD3<Int32>: Int32] = [:]
        for (a, b0, c0) in triangles {
            var b = b0, c = c0
            var n = simd_cross(b - a, c - a)
            if simd_length(n) < 1e-9 { continue }
            if let outward, simd_dot(n, outward((a + b + c) / 3)) < 0 { swap(&b, &c); n = -n }
            for p in [a, b, c] {
                let key = SIMD3<Int32>(Int32((p.x * 2000).rounded()), Int32((p.y * 2000).rounded()), Int32((p.z * 2000).rounded()))
                if !faceted, let index = shared[key] {
                    sums[Int(index)] += n; indices.append(index)
                } else {
                    let index = Int32(points.count)
                    points.append(p); sums.append(n); indices.append(index)
                    if !faceted { shared[key] = index }
                }
            }
        }
        let positions = points.map { SCNVector3($0.x, $0.y, $0.z) }
        let normals = sums.map { n -> SCNVector3 in let u = simd_normalize(n); return SCNVector3(u.x, u.y, u.z) }
        let geometry = SCNGeometry(sources: [SCNGeometrySource(vertices: positions), SCNGeometrySource(normals: normals)],
                                   elements: [SCNGeometryElement(indices: indices, primitiveType: .triangles)])
        geometry.materials = [material(tint, rough: rough, doubleSided: doubleSided, glow: glow, power: power)]
        return SCNNode(geometry: geometry)
    }

    /// A shape turned on a wheel: `profile` lists (radius, height) from the bottom up.
    func lathe(_ profile: [(Float, Float)], _ tint: UInt, segments: Int = 16, rough: CGFloat = 0.86,
               glow: UInt? = nil, power: CGFloat = 1) -> SCNNode {
        var triangles: [(F3, F3, F3)] = []
        for (p, q) in zip(profile, profile.dropFirst()) {
            for i in 0..<segments {
                let a0 = Float(i) / Float(segments) * 2 * .pi, a1 = Float(i + 1) / Float(segments) * 2 * .pi
                let p0 = F3(cos(a0) * p.0, p.1, sin(a0) * p.0), p1 = F3(cos(a1) * p.0, p.1, sin(a1) * p.0)
                let q0 = F3(cos(a0) * q.0, q.1, sin(a0) * q.0), q1 = F3(cos(a1) * q.0, q.1, sin(a1) * q.0)
                triangles += [(p0, q0, q1), (p0, q1, p1)]
            }
        }
        return mesh(triangles, tint, rough: rough, glow: glow, power: power)
    }

    private func icosphere(_ subdivisions: Int) -> ([F3], [(Int, Int, Int)]) {
        let t: Float = (1 + sqrt(5)) / 2
        var v: [F3] = [F3(-1, t, 0), F3(1, t, 0), F3(-1, -t, 0), F3(1, -t, 0), F3(0, -1, t), F3(0, 1, t),
                       F3(0, -1, -t), F3(0, 1, -t), F3(t, 0, -1), F3(t, 0, 1), F3(-t, 0, -1), F3(-t, 0, 1)].map(simd_normalize)
        var f: [(Int, Int, Int)] = [(0, 11, 5), (0, 5, 1), (0, 1, 7), (0, 7, 10), (0, 10, 11), (1, 5, 9), (5, 11, 4),
                                    (11, 10, 2), (10, 7, 6), (7, 1, 8), (3, 9, 4), (3, 4, 2), (3, 2, 6), (3, 6, 8),
                                    (3, 8, 9), (4, 9, 5), (2, 4, 11), (6, 2, 10), (8, 6, 7), (9, 8, 1)]
        for _ in 0..<subdivisions {
            var cache: [Int: Int] = [:]
            func middle(_ a: Int, _ b: Int) -> Int {
                let key = min(a, b) * 100_000 + max(a, b)
                if let index = cache[key] { return index }
                v.append(simd_normalize((v[a] + v[b]) / 2)); cache[key] = v.count - 1
                return v.count - 1
            }
            var faces: [(Int, Int, Int)] = []
            for (a, b, c) in f {
                let ab = middle(a, b), bc = middle(b, c), ca = middle(c, a)
                faces += [(a, ab, ca), (b, bc, ab), (c, ca, bc), (ab, bc, ca)]
            }
            f = faces
        }
        return (v, f)
    }

    /// A soft lump. `jitter` is how far broad, gentle bulges push it from a plain ball.
    func blob(_ size: F3, _ tint: UInt, jitter: Float = 0.12, subdiv: Int = 1, flatBottom: Bool = false,
              glow: UInt? = nil, power: CGFloat = 1) -> SCNNode {
        var (v, f) = icosphere(subdiv + 1)
        let phase = F3(rand(0, 6.28), rand(0, 6.28), rand(0, 6.28))
        v = v.map { p in
            let wave = sin(p.x * 2.3 + phase.x) * sin(p.y * 2.1 + phase.y) + sin(p.z * 2.6 + phase.z) * 0.5
            var q = p * (1 + jitter * 0.7 * wave) * size
            if flatBottom { q.y = max(q.y, -size.y * 0.25) }
            return q
        }
        return mesh(f.map { (v[$0.0], v[$0.1], v[$0.2]) }, tint, outward: { $0 }, glow: glow, power: power)
    }

    /// A post or trunk standing on its base, with the top edge rounded over.
    func prism(_ r0: Float, _ r1: Float, _ h: Float, _ n: Int, _ tint: UInt) -> SCNNode {
        let round = min(0.08, r1 * 0.35, h * 0.3)
        return lathe([(r0, 0), (r1, h - round), (r1 - round * 0.4, h - round * 0.3), (r1 - round, h), (0, h)], tint, segments: max(12, n * 2))
    }

    /// A rounded cone on its base: tree tiers, flames and far peaks.
    func spike(_ r: Float, _ h: Float, _ n: Int, _ tint: UInt, glow: UInt? = nil, power: CGFloat = 1) -> SCNNode {
        let profile: [(Float, Float)] = [(0, 0), (r * 0.86, 0), (r, h * 0.07), (r * 0.9, h * 0.2), (r * 0.66, h * 0.46),
                                         (r * 0.38, h * 0.72), (r * 0.15, h * 0.92), (0, h)]
        let node = lathe(profile, tint, segments: max(14, n * 2), glow: glow, power: power)
        node.simdEulerAngles.y = rand(0, 6.28)
        return node
    }

    // MARK: sky, light and baking

    func sky(_ scene: SCNScene, _ bottomToTop: [UInt], fog: UInt, start: CGFloat, end: CGFloat) {
        scene.background.contents = OutdoorPaint.image(width: 4, height: 256) { context in
            OutdoorPaint.vertical(context, height: 256, topToBottom: bottomToTop.reversed())
        }
        scene.fogColor = Self.color(fog); scene.fogStartDistance = start; scene.fogEndDistance = end
        scene.fogDensityExponent = 1.4
    }

    /// `around` is the middle of the walked area; shadows are drawn for the ground about it.
    func lights(_ root: SCNNode, _ light: Light, around: F3) {
        let ambient = SCNNode(); ambient.light = SCNLight(); ambient.light?.type = .ambient
        ambient.light?.intensity = light.ambient; ambient.light?.color = Self.color(light.ambientColor)
        root.addChildNode(ambient)
        let sun = SCNNode(); sun.light = SCNLight()
        if let l = sun.light {
            l.type = .directional; l.intensity = light.sun; l.color = Self.color(light.sunColor)
            // The automatic shadow projection drew nothing on iOS, so the covered area is fixed:
            // a square about the walked ground, seen from back along the sun's own direction.
            l.castsShadow = true; l.shadowMode = .forward; l.shadowColor = Self.color(light.shadow, light.shadowStrength)
            l.shadowRadius = 3; l.shadowSampleCount = 8; l.shadowMapSize = CGSize(width: 2048, height: 2048)
            l.automaticallyAdjustsShadowProjection = false
            l.orthographicScale = 24; l.zNear = 1; l.zFar = 150
        }
        sun.simdEulerAngles = light.angles
        sun.simdPosition = around - sun.simdWorldFront * 70
        root.addChildNode(sun)
        let fill = SCNNode(); fill.light = SCNLight(); fill.light?.type = .directional
        fill.light?.intensity = light.fillPower; fill.light?.color = Self.color(light.fill)
        fill.simdEulerAngles = F3(-0.5, 2.4, 0); root.addChildNode(fill)
    }

    /// Merges everything static into one mesh per material. A place has a few
    /// hundred parts; drawn one by one they would cost far more battery.
    func bake(_ world: SCNNode) -> SCNNode {
        final class Bucket {
            let material: SCNMaterial
            var positions: [Float] = [], normals: [Float] = [], uvs: [Float] = [], indices: [UInt32] = []
            init(_ material: SCNMaterial) { self.material = material }
        }
        var order: [ObjectIdentifier] = []
        var buckets: [ObjectIdentifier: Bucket] = [:]
        let baked = SCNNode(); baked.name = "outdoor.static"
        world.enumerateHierarchy { node, _ in
            guard let geometry = node.geometry, !node.isHidden else { return }
            guard let data = OutdoorMesh.primitive(geometry) ?? Self.custom(geometry) else { return }
            let transform = node.simdWorldTransform
            let linear = simd_float3x3(SIMD3(transform.columns.0.x, transform.columns.0.y, transform.columns.0.z),
                                       SIMD3(transform.columns.1.x, transform.columns.1.y, transform.columns.1.z),
                                       SIMD3(transform.columns.2.x, transform.columns.2.y, transform.columns.2.z))
            let normalMatrix = simd_transpose(simd_inverse(linear))
            let count = data.positions.count
            let worldScale: Float? = geometry.materials.first?.name.flatMap { $0.hasPrefix("uv.world") ? 1 / 2.6 : nil }
            for (index, triangles) in data.elements.enumerated() {
                guard !triangles.isEmpty else { continue }
                let material = geometry.materials.isEmpty ? self.material(0xFFFFFF) : geometry.materials[index % geometry.materials.count]
                let key = ObjectIdentifier(material)
                let bucket: Bucket
                if let existing = buckets[key] { bucket = existing } else {
                    bucket = Bucket(material); buckets[key] = bucket; order.append(key)
                }
                var remap: [Int: UInt32] = [:]
                for vertex in triangles where vertex < count {
                    if let mapped = remap[vertex] { bucket.indices.append(mapped); continue }
                    let mapped = UInt32(bucket.positions.count / 3)
                    remap[vertex] = mapped
                    let p = transform * SIMD4(data.positions[vertex], 1)
                    bucket.positions += [p.x, p.y, p.z]
                    var n = vertex < data.normals.count ? data.normals[vertex] : SIMD3<Float>(0, 1, 0)
                    n = normalMatrix * n
                    if simd_length(n) > 1e-6 { n = simd_normalize(n) }
                    bucket.normals += [n.x, n.y, n.z]
                    if let worldScale {
                        // Facades share one window picture; repeat it by size in the world.
                        let side = abs(n.x) > abs(n.z) ? p.z : p.x
                        bucket.uvs += abs(n.y) > 0.7 ? [p.x * worldScale, p.z * worldScale] : [side * worldScale, -p.y * worldScale]
                    } else if vertex < data.uvs.count { bucket.uvs += [data.uvs[vertex].x, data.uvs[vertex].y] } else { bucket.uvs += [0, 0] }
                    bucket.indices.append(mapped)
                }
            }
        }
        for key in order {
            guard let bucket = buckets[key], !bucket.indices.isEmpty else { continue }
            let vertexCount = bucket.positions.count / 3
            func source(_ values: [Float], _ semantic: SCNGeometrySource.Semantic, _ components: Int) -> SCNGeometrySource {
                SCNGeometrySource(data: values.withUnsafeBufferPointer { Data(buffer: $0) }, semantic: semantic,
                                  vectorCount: vertexCount, usesFloatComponents: true, componentsPerVector: components,
                                  bytesPerComponent: MemoryLayout<Float>.size, dataOffset: 0,
                                  dataStride: MemoryLayout<Float>.size * components)
            }
            let element = SCNGeometryElement(data: bucket.indices.withUnsafeBufferPointer { Data(buffer: $0) },
                                             primitiveType: .triangles, primitiveCount: bucket.indices.count / 3,
                                             bytesPerIndex: MemoryLayout<UInt32>.size)
            let geometry = SCNGeometry(sources: [source(bucket.positions, .vertex, 3), source(bucket.normals, .normal, 3),
                                                 source(bucket.uvs, .texcoord, 2)], elements: [element])
            geometry.materials = [bucket.material]
            baked.addChildNode(SCNNode(geometry: geometry))
        }
        return baked
    }

    /// Hand-built meshes (`mesh`, `blob`…) carry real data in their sources.
    private static func custom(_ geometry: SCNGeometry) -> OutdoorMeshData? {
        guard let vertexSource = geometry.sources(for: .vertex).first else { return nil }
        var data = OutdoorMeshData()
        let positions = floats(vertexSource, 3)
        data.positions = (0..<vertexSource.vectorCount).map { SIMD3(positions[$0 * 3], positions[$0 * 3 + 1], positions[$0 * 3 + 2]) }
        if let source = geometry.sources(for: .normal).first, source.vectorCount == vertexSource.vectorCount {
            let normals = floats(source, 3)
            data.normals = (0..<source.vectorCount).map { SIMD3(normals[$0 * 3], normals[$0 * 3 + 1], normals[$0 * 3 + 2]) }
        }
        if let source = geometry.sources(for: .texcoord).first, source.vectorCount == vertexSource.vectorCount {
            let uvs = floats(source, 2)
            data.uvs = (0..<source.vectorCount).map { SIMD2(uvs[$0 * 2], uvs[$0 * 2 + 1]) }
        }
        data.elements = geometry.elements.map(triangles)
        return data
    }

    private static func floats(_ source: SCNGeometrySource, _ components: Int) -> [Float] {
        var result = [Float](repeating: 0, count: source.vectorCount * components)
        let available = min(components, source.componentsPerVector)
        source.data.withUnsafeBytes { raw in
            for i in 0..<source.vectorCount {
                let base = source.dataOffset + i * source.dataStride
                for c in 0..<available {
                    let offset = base + c * source.bytesPerComponent
                    guard offset + source.bytesPerComponent <= raw.count else { continue }
                    if source.usesFloatComponents {
                        result[i * components + c] = source.bytesPerComponent == 8
                            ? Float(raw.loadUnaligned(fromByteOffset: offset, as: Double.self))
                            : raw.loadUnaligned(fromByteOffset: offset, as: Float.self)
                    }
                }
            }
        }
        return result
    }

    private static func triangles(_ element: SCNGeometryElement) -> [Int] {
        let size = element.bytesPerIndex
        return element.data.withUnsafeBytes { raw -> [Int] in
            let total = raw.count / max(1, size)
            func index(_ k: Int) -> Int {
                guard k < total else { return 0 }
                switch size {
                case 1: return Int(raw.load(fromByteOffset: k, as: UInt8.self))
                case 2: return Int(raw.loadUnaligned(fromByteOffset: k * 2, as: UInt16.self))
                default: return Int(raw.loadUnaligned(fromByteOffset: k * 4, as: UInt32.self))
                }
            }
            switch element.primitiveType {
            case .triangles:
                return (0..<min(element.primitiveCount * 3, total)).map(index)
            case .triangleStrip:
                var result: [Int] = []
                for i in 0..<element.primitiveCount where i + 2 < total {
                    let a = index(i), b = index(i + 1), c = index(i + 2)
                    if a == b || b == c || a == c { continue }
                    result += i.isMultiple(of: 2) ? [a, b, c] : [b, a, c]
                }
                return result
            default:
                return []
            }
        }
    }

    // MARK: shared props

    /// Puffy clouds far off. They glow a little so the low sun never turns them grey.
    func clouds(_ root: SCNNode, _ places: [(Float, Float, Float, Float)], tint: UInt = 0xFFFFFF, glow: UInt = 0xFFFFFF) {
        for (x, y, z, size) in places {
            let cloud = SCNNode()
            for (dx, dy, r): (Float, Float, Float) in [(-1.5, -0.1, 1.0), (-0.4, 0.35, 1.35), (0.9, 0.15, 1.15), (2.0, -0.15, 0.8)] {
                let puff = ball(1, tint, glow: glow, power: 0.3)
                puff.simdScale = F3(r * 1.25, r * 0.8, r * 0.9)
                put(puff, cloud, dx, dy, 0)
            }
            place(cloud, root, F3(x, y, z), scale: size)
        }
    }


    func roundTree(_ root: SCNNode, _ p: F3, scale: Float = 1, tint: UInt = 0x5DBB63) {
        let t = SCNNode()
        t.addChildNode(prism(0.5, 0.36, 3.4, 6, 0xA9744F))
        place(blob(F3(2.5, 2.2, 2.5), tint), t, F3(0, 4.6, 0))
        place(blob(F3(1.6, 1.4, 1.6), 0x72C866), t, F3(1.5, 3.9, 0.8))
        place(blob(F3(1.4, 1.3, 1.4), 0x4FAE5A), t, F3(-1.4, 4.0, -0.5))
        place(t, root, F3(p.x, height(p.x, p.z) - 0.1, p.z), yaw: rand(0, 6), scale: scale)
    }

    func bench(_ root: SCNNode, _ p: F3, yaw: Float) {
        let b = SCNNode()
        for z: Float in [-0.22, 0.22] { place(box(3.2, 0.16, 0.4, 0.05, 0xDE9660), b, F3(0, 1.05, z)) }
        place(box(3.2, 0.3, 0.12, 0.04, 0xDE9660), b, F3(0, 1.75, -0.55))
        place(box(3.2, 0.3, 0.12, 0.04, 0xE6A272), b, F3(0, 2.2, -0.6))
        for x: Float in [-1.35, 1.35] {
            place(box(0.16, 1.0, 0.16, 0.03, 0x8E5F3E), b, F3(x, 0.5, 0.3))
            place(box(0.16, 2.2, 0.16, 0.03, 0x8E5F3E), b, F3(x, 1.1, -0.5))
        }
        place(b, root, F3(p.x, height(p.x, p.z), p.z), yaw: yaw)
    }

    func flower(_ parent: SCNNode, _ p: F3, _ tint: UInt, height stem: Float = 0.75) {
        let f = SCNNode()
        f.addChildNode(prism(0.05, 0.04, stem, 4, 0x4FA85A))
        for k in 0..<5 {
            let a = Float(k) / 5 * 2 * .pi
            place(blob(F3(0.17, 0.07, 0.17), tint, jitter: 0.04, subdiv: 0), f, F3(cos(a) * 0.17, stem, sin(a) * 0.17))
        }
        place(blob(F3(0.1, 0.08, 0.1), 0xFFD447, jitter: 0, subdiv: 0), f, F3(0, stem + 0.05, 0))
        place(f, parent, p, yaw: rand(0, 6))
    }

    func stringLights(_ root: SCNNode, from a: F3, to b: F3, sag: Float, every: Float = 0.8,
                      colors: [UInt] = [0xFFE08A, 0xFFB5A0, 0xBFF0D8, 0xFFF4C2]) {
        let n = max(2, Int(simd_distance(a, b) / every))
        var points: [F3] = []
        for i in 0...n {
            let t = Float(i) / Float(n)
            var q = a + (b - a) * t; q.y -= sag * 4 * t * (1 - t)
            points.append(q)
        }
        root.addChildNode(tube(points, radius: 0.025, tint: 0x8D8799))
        for (i, q) in points.enumerated() where i > 0 && i < n {
            let tint = colors[i % colors.count]
            put(ball(0.12, tint, glow: tint, power: 0.75), root, q.x, q.y - 0.15, q.z)
        }
    }

    /// Paving stones as one repeating picture instead of hundreds of boxes.
    func pavingMaterial(stone: [UInt], grout: UInt, repeats: (Float, Float)) -> SCNMaterial {
        let key = "paving/\(stone)/\(grout)/\(repeats.0)/\(repeats.1)"
        if let cached = materials[key] { return cached }
        let size = CGSize(width: 256, height: 256)
        let local = OutdoorBuilder(); local.reseed(7)
        let image = OutdoorPaint.image(width: 256, height: 256) { context in
            context.setFillColor(Self.color(grout).cgColor); context.fill(CGRect(origin: .zero, size: size))
            let rows = 4, columns = 2
            let rowHeight = size.height / CGFloat(rows), width = size.width / CGFloat(columns)
            for row in 0..<rows {
                let offset = row.isMultiple(of: 2) ? 0 : width / 2
                for column in -1...columns {
                    let rect = CGRect(x: CGFloat(column) * width + offset + 5, y: CGFloat(row) * rowHeight + 5,
                                      width: width - 10, height: rowHeight - 10)
                    OutdoorPaint.fillRounded(context, rect, radius: 9, stone[Int(local.next() * Float(stone.count - 1) + 0.5)])
                }
            }
        }
        let material = SCNMaterial()
        material.diffuse.contents = image
        material.diffuse.wrapS = .repeat; material.diffuse.wrapT = .repeat
        material.diffuse.contentsTransform = SCNMatrix4MakeScale(SCNFloat(repeats.0), SCNFloat(repeats.1), 1)
        material.lightingModel = .physicallyBased; material.roughness.contents = 0.9; material.metalness.contents = 0
        materials[key] = material
        return material
    }

    /// Square tiles in two tones as one repeating picture.
    func tileMaterial(_ a: UInt, _ b: UInt, grout: UInt, repeats: (Float, Float)) -> SCNMaterial {
        let key = "tiles/\(a)/\(b)/\(grout)/\(repeats.0)/\(repeats.1)"
        if let cached = materials[key] { return cached }
        let image = OutdoorPaint.image(width: 128, height: 128) { context in
            context.setFillColor(Self.color(Self.soften(grout)).cgColor); context.fill(CGRect(x: 0, y: 0, width: 128, height: 128))
            for row in 0..<2 { for column in 0..<2 {
                OutdoorPaint.fillRounded(context, CGRect(x: column * 64 + 2, y: row * 64 + 2, width: 60, height: 60), radius: 6,
                                         Self.soften((row + column).isMultiple(of: 2) ? a : b))
            } }
        }
        let material = SCNMaterial()
        material.diffuse.contents = image
        material.diffuse.wrapS = .repeat; material.diffuse.wrapT = .repeat
        material.diffuse.contentsTransform = SCNMatrix4MakeScale(SCNFloat(repeats.0), SCNFloat(repeats.1), 1)
        material.lightingModel = .physicallyBased; material.roughness.contents = 0.9; material.metalness.contents = 0
        materials[key] = material
        return material
    }

    static func darker(_ value: UInt, _ factor: Float) -> UInt {
        let r = UInt(Float((value >> 16) & 255) * factor)
        let g = UInt(Float((value >> 8) & 255) * factor)
        let b = UInt(Float(value & 255) * factor)
        return (r << 16) | (g << 8) | b
    }
}

// MARK: - 1. Shopping street

private extension OutdoorBuilder {
    func street() -> Layout {
        reseed(101)
        ground = { x, _ in abs(x) > 3.6 ? 0.22 : 0.04 }
        let root = SCNNode()
        let floor = SCNNode(geometry: SCNPlane(width: 220, height: 220))
        floor.geometry?.materials = [material(0xE7DCC8, rough: 0.95)]
        floor.simdEulerAngles.x = -.pi / 2; root.addChildNode(floor)
        // The road: paving drawn as one surface (each picture tile is 2.4 × 3.6 stones).
        let road = SCNBox(width: 7.2, height: 0.08, length: 70, chamferRadius: 0)
        let paving = pavingMaterial(stone: [0xEADDC8, 0xE3D4BB, 0xE7D9C1, 0xEDE1CE], grout: 0xD8C8AE, repeats: (3, 29))
        road.materials = [paving]
        let roadNode = SCNNode(geometry: road); roadNode.simdPosition = F3(0, 0.0, -12); root.addChildNode(roadNode)
        for side: Float in [-1, 1] {
            put(box(3.0, 0.22, 70, 0.05, 0xF3EADB), root, side * 5.0, 0.11, -12)
            put(box(0.26, 0.28, 70, 0.06, 0xE1D5C2), root, side * 3.6, 0.14, -12)
        }

        shop(root, at: F3(-9.5, 0, -1), yaw: .pi / 2, w: 8, wall: 0xFFF3E2, stripes: (0x8FDCC2, 0xFFFFFF), roof: 0x7A9E8E, icon: cupIcon())
        shop(root, at: F3(-9.5, 0, -10.6), yaw: .pi / 2, w: 8, wall: 0xE9F1FF, stripes: (0x7FB2EC, 0xFFFFFF), roof: 0x5F7FA8, icon: bagIcon())
        shop(root, at: F3(9.5, 0, 0), yaw: -.pi / 2, w: 8, wall: 0xFFE4D4, stripes: (0xFF9FB5, 0xFFFFFF), roof: 0xB76E5B, icon: breadIcon())
        shop(root, at: F3(9.5, 0, -9.6), yaw: -.pi / 2, w: 8, wall: 0xEAF6E9, stripes: (0x6CC08A, 0xFFF6DA), roof: 0x5E8F6A, icon: bookIcon())
        let flowerIcon = SCNNode(); flower(flowerIcon, F3(0, -0.55, 0), 0xFF8FB1, height: 0.5); flowerIcon.simdScale = F3(repeating: 1.5)
        shop(root, at: F3(0, 0, -23), yaw: 0, w: 13, wall: 0xF1E6FF, stripes: (0xC9B6FF, 0xFFFFFF), roof: 0x8A79B8, icon: flowerIcon)
        for (x, z, h, tint) in [(Float(-9.5), Float(7.6), Float(7.4), UInt(0xF7E0C8)), (9.5, 8.2, 8.2, 0xDCEBFA), (-9.5, -19.5, 9, 0xF5E6B8),
                                (9.5, -18.6, 8, 0xF7D9DF), (-14, -5, 11, 0xE3E0F2), (14, -4, 10, 0xF3E3D3)] {
            put(box(6, CGFloat(h), 7, 0.15, tint), root, x, h / 2, z)
            put(box(6.4, 0.4, 7.4, 0.12, Self.darker(tint, 0.8)), root, x, h + 0.2, z)
        }
        // lamps stand back on the pavement so they never fill the view in front of the walker
        for z: Float in [3.5, -5.5, -14.5] {
            for side: Float in [-1, 1] {
                put(prism(0.16, 0.09, 5.4, 8, 0x6F9C8E), root, side * 4.5, 0.22, z)
                put(ball(0.32, 0xFFF4D2, glow: 0xFFE9A8, power: 0.8), root, side * 4.5, 5.78, z)
                put(funnel(0.05, 0.36, 0.22, 0x6F9C8E), root, side * 4.5, 6.12, z)
            }
            stringLights(root, from: F3(-4.5, 5.5, z), to: F3(4.5, 5.5, z), sag: 0.9)
        }
        // vending machine on the left sidewalk, facing the street
        let machine = SCNNode()
        put(box(1.3, 2.3, 0.9, 0.08, 0xF06A6A), machine, 0, 1.15, 0)
        put(box(1.0, 1.1, 0.06, 0.02, 0xE8F7FF, glow: 0xDDF2FF, power: 0.6), machine, 0, 1.55, 0.46)
        for r in 0..<2 { for k in 0..<4 {
            put(box(0.14, 0.26, 0.06, 0.02, [0xFF9E7A, 0x8FDCC2, 0xFFE066, 0x7FB2EC][k]), machine, -0.33 + Float(k) * 0.22, 1.35 + Float(r) * 0.42, 0.5)
        } }
        place(machine, root, F3(-5.9, 0.22, 4.6), yaw: .pi / 2)
        // café table with parasol
        let table = SCNNode()
        put(cyl(0.55, 0.08, 0xFFFFFF), table, 0, 1.1, 0); put(cyl(0.05, 1.1, 0x4A4A55), table, 0, 0.55, 0)
        put(cyl(0.04, 2.6, 0x4A4A55), table, 0, 1.3, 0)
        put(funnel(0.02, 1.4, 0.5, 0x8FDCC2), table, 0, 2.55, 0)
        for a: Float in [0.6, 3.6] { put(cyl(0.3, 0.7, 0xFFB59A), table, cos(a) * 0.85, 0.35, sin(a) * 0.85) }
        place(table, root, F3(-4.9, 0.22, 1.2))
        bench(root, F3(5.3, 0, 6.2), yaw: -.pi / 2)
        for (x, z) in [(Float(-5.9), Float(-5.4)), (5.9, -4.6), (-5.9, -15.6), (5.9, 4.6)] {
            put(box(1.7, 0.6, 0.6, 0.08, 0xB9825A), root, x, 0.52, z, yaw: .pi / 2)
            for k in 0..<4 { put(ball(0.2, [0x6CC45C, 0x82D066][k % 2]), root, x + rand(-0.15, 0.15), 0.95, z - 0.6 + Float(k) * 0.4) }
            for k in 0..<3 { put(ball(0.11, [0xFF8FB1, 0xFFE066, 0xFFFFFF][k]), root, x + 0.1, 1.15, z - 0.4 + Float(k) * 0.4) }
        }

        // street trees in round planters, and clouds over the roofs
        for (x, z, size): (Float, Float, Float) in [(-5.7, -9.6, 0.62), (5.7, -13.4, 0.66), (-5.6, 9.4, 0.6)] {
            put(prism(0.75, 0.85, 0.5, 10, 0xD9A27C), root, x, 0.22, z)
            roundTree(root, F3(x, 0.5, z), scale: size, tint: 0x7CC98A)
        }
        clouds(root, [(-38, 30, -95, 5), (20, 36, -110, 6), (55, 26, -80, 4.5), (-12, 42, -130, 5)])

        let spots = [
            PiyakOutdoorSpot(label: "반가워! 오늘도 함께해", x: 0.3, z: 1.0, facing: 0.35, pose: .greet, duration: 3.5),
            PiyakOutdoorSpot(label: "카페 앞에서 커피 향을 맡는 중", x: -2.9, z: 1.5, facing: -1.75, pose: .inspect, duration: 6),
            PiyakOutdoorSpot(label: "자판기 음료를 고르는 중", x: -3.0, z: 4.4, facing: -.pi / 2, pose: .lookAround, duration: 5),
            PiyakOutdoorSpot(label: "벤치 옆에서 잠깐 쉬는 중", x: 2.9, z: 6.0, facing: 0.5, pose: .rest, duration: 8),
            PiyakOutdoorSpot(label: "빵집 진열대를 구경하는 중", x: 2.9, z: -0.4, facing: .pi / 2, pose: .inspect, duration: 6),
            PiyakOutdoorSpot(label: "쭉쭉, 기지개 켜는 중", x: 0.4, z: -3.4, facing: 0.3, pose: .stretch, duration: 4.5),
            PiyakOutdoorSpot(label: "책방 앞에서 책을 읽는 중", x: 2.8, z: -8.2, facing: 1.2, pose: .read, duration: 8),
        ]
        return Layout(world: root, sky: [0xEAF6FF, 0xC4E4FF, 0x9AD0FA], fog: 0xE6F2FF, fogStart: 45, fogEnd: 150,
                      light: Light(), home: SIMD2(0.3, 1.0), homeYaw: 0.35, follow: 0.75,
                      walkLabel: "골목을 산책하는 중", spots: spots, ground: ground)
    }

    func shop(_ root: SCNNode, at c: F3, yaw: Float, w: Float, h: Float = 6.2, d: Float = 6,
              wall: UInt, stripes: (UInt, UInt), roof: UInt, icon: SCNNode) {
        let s = SCNNode()
        let front = d / 2
        put(box(CGFloat(w), CGFloat(h), CGFloat(d), 0.12, wall), s, 0, h / 2, 0)
        put(box(CGFloat(w + 0.5), 0.45, CGFloat(d + 0.5), 0.12, roof), s, 0, h + 0.2, 0)
        put(box(CGFloat(w + 0.1), 0.5, 0.12, 0.04, Self.darker(wall, 0.9)), s, 0, 0.25, front + 0.04)
        // shop window: soft blue glass in a pale frame, with goods on a shelf behind the bars
        put(box(CGFloat(w * 0.5 + 0.36), 2.2, 0.12, 0.05, 0xFFFBF2), s, -w * 0.17, 1.65, front + 0.03)
        put(box(CGFloat(w * 0.5), 1.85, 0.1, 0.03, 0xB5DCE8), s, -w * 0.17, 1.65, front + 0.07)
        put(box(CGFloat(w * 0.5), 0.07, 0.08, 0.02, 0xFFFBF2), s, -w * 0.17, 1.9, front + 0.12)
        for k in [-1, 1] { put(box(0.07, 1.85, 0.08, 0.02, 0xFFFBF2), s, -w * 0.17 + Float(k) * w * 0.085, 1.65, front + 0.12) }
        put(box(CGFloat(w * 0.5 - 0.2), 0.08, 0.16, 0.03, 0xE2B98F), s, -w * 0.17, 1.02, front + 0.13)
        for k in 0..<5 {
            let x = -w * 0.17 - w * 0.2 + Float(k) * w * 0.1
            if k.isMultiple(of: 2) { put(ball(0.17, k == 2 ? stripes.0 : 0xFFE9A8), s, x, 1.23, front + 0.14) }
            else { put(box(0.26, 0.34, 0.1, 0.05, Self.darker(stripes.0, 0.85)), s, x, 1.23, front + 0.14) }
        }
        put(box(1.3, 2.5, 0.12, 0.05, Self.darker(stripes.0, 0.72)), s, w * 0.3, 1.25, front + 0.06)
        put(ball(0.07, 0xF5D36B), s, w * 0.3 - 0.4, 1.25, front + 0.16)
        let n = 8
        for i in 0..<n {
            let x = -w / 2 + (Float(i) + 0.5) * w / Float(n)
            put(box(CGFloat(w / Float(n)), 0.08, 1.4, 0.02, i.isMultiple(of: 2) ? stripes.0 : stripes.1), s, x, 3.25, front + 0.62, pitch: 0.38)
        }
        // scalloped edge under the awning
        for i in 0..<n {
            let x = -w / 2 + (Float(i) + 0.5) * w / Float(n)
            let scallop = cyl(CGFloat(w / Float(n) / 2), 0.07, i.isMultiple(of: 2) ? stripes.0 : stripes.1)
            put(scallop, s, x, 2.99, front + 1.27, pitch: .pi / 2)
            scallop.simdScale = F3(1, 1, 0.42)
        }
        put(cyl(0.78, 0.14, 0xFFFDF5), s, 0, 4.45, front + 0.12, pitch: .pi / 2)
        put(ring(0.78, 0.06, stripes.0), s, 0, 4.45, front + 0.12, pitch: .pi / 2)
        put(icon, s, 0, 4.45, front + 0.32)
        for x: Float in [-w * 0.3, w * 0.3] {
            put(box(1.2, 1.1, 0.1, 0.04, 0xFFFFFF), s, x, 5.35, front + 0.03)
            put(box(1.0, 0.9, 0.12, 0.03, 0xCFEFF7), s, x, 5.35, front + 0.06)
            put(box(1.3, 0.25, 0.35, 0.05, 0xB9825A), s, x, 4.7, front + 0.2)
            for k in 0..<4 { put(ball(0.11, [0xFF8FB1, 0xFFE066, 0xFFFFFF, 0xC9B6FF][k]), s, x - 0.45 + Float(k) * 0.3, 4.98, front + 0.22) }
        }
        place(s, root, c, yaw: yaw)
    }

    func cupIcon() -> SCNNode {
        let n = SCNNode()
        put(cyl(0.24, 0.36, 0xFFFFFF), n, 0, 0, 0)
        put(cyl(0.2, 0.02, 0x8B5A3C), n, 0, 0.18, 0)
        put(ring(0.11, 0.035, 0xFFFFFF), n, 0.27, 0, 0, roll: .pi / 2)
        n.simdEulerAngles.x = 0.25
        return n
    }
    func breadIcon() -> SCNNode {
        let n = SCNNode()
        put(ellipsoid(0.46, 0.26, 0.24, 0xE3A55E), n, 0, 0, 0)
        for x: Float in [-0.18, 0, 0.18] { put(ellipsoid(0.04, 0.16, 0.05, 0xF7D7A0), n, x, 0.02, 0.2, roll: 0.5) }
        return n
    }
    func bagIcon() -> SCNNode {
        let n = SCNNode()
        put(box(0.52, 0.5, 0.18, 0.05, 0x7FB2EC), n, 0, -0.06, 0)
        put(ring(0.14, 0.03, 0x4F7FC0), n, 0, 0.2, 0, pitch: .pi / 2)
        return n
    }
    func bookIcon() -> SCNNode {
        let n = SCNNode()
        put(box(0.6, 0.46, 0.1, 0.03, 0x6CC08A), n, 0, 0, 0)
        put(box(0.54, 0.4, 0.12, 0.01, 0xFFFFFF), n, 0.03, 0, 0.01)
        return n
    }

}
