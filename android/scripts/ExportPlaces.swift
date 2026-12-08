import AppKit
import Foundation
import ImageIO
import SceneKit
import simd
import UniformTypeIdentifiers
@testable import PiyakSmallModels

// The parts of iOS 1.2 that are not the classic room: the bedroom and attic shells, the
// four outdoor places and each place's own props. Compiled with the same original
// sources as `ExportScene.swift`; nothing is redrawn or simplified by hand.
extension ExportScene {
    /// Everything of one look in a model: iOS merges a place's static parts by material
    /// (`OutdoorBuilder.bake`), and parts that look the same are joined here once more.
    struct Bucket: Codable {
        var mesh: Int
        /// Diffuse colour, sRGB "RRGGBB"; white under a picture.
        var c: String
        /// Emission colour scaled by its intensity, when the material glows.
        var e: String?
        /// A repeating picture instead of the plain colour. The mesh then carries texture
        /// coordinates, already multiplied by the material's repeat counts.
        var t: String?
        var twoSided: Bool?
        /// Drawn at its own colour, whatever the light (SceneKit's constant lighting).
        var flat: Bool?
    }
    /// A place, a prop or a small model: its buckets and their records' bytes in `places.bin`.
    struct Model: Codable { var buckets: [Bucket]; var offset: Int; var length: Int }
    struct Shell: Codable { var instances: [String: [Instance]]; var seats: [String: [Float]] }
    struct Grid: Codable { var minX: Float; var minZ: Float; var step: Float; var columns: Int; var rows: Int; var heights: [Float] }
    struct Stop: Codable { var label: String; var x: Float; var y: Float; var z: Float; var facing: Float; var pose: String; var duration: Double }
    struct PropStand: Codable { var x: Float; var y: Float; var z: Float; var yaw: Float; var visit: [Float]; var detour: [[Float]]; var after: Int }
    struct Sun: Codable {
        var sun: Float; var sunColor: String; var ambient: Float; var ambientColor: String
        var direction: [Float]; var fill: String; var fillPower: Float; var fillDirection: [Float]
        var shadow: String; var shadowStrength: Float
    }
    struct Lamp: Codable { var position: [Float]; var color: String; var intensity: Float }
    struct Place: Codable {
        /// The static world, with what the walk adds to it (the street's snack cart, the farm's plot).
        var model: Model
        /// Bottom to top, evenly spaced samples of the original sky picture.
        var sky: [String]
        var fog: String; var fogStart: Float; var fogEnd: Float; var fogExponent: Float
        var light: Sun
        var lamps: [Lamp]
        /// x, ground height, z.
        var home: [Float]; var homeYaw: Float; var follow: Float
        var chickScale: Float
        var walkLabel: String
        var stops: [Stop]
        var prop: PropStand
        var ground: Grid
    }
    struct PlaceProp: Codable {
        var model: Model; var label: String; var pose: String
        var camera: [Float]; var target: [Float]; var scale: Float
    }
    /// The street's snack cart: where it is parked and where the chick buys.
    struct Cart: Codable { var x: Float; var y: Float; var z: Float; var yaw: Float; var stand: [Float]; var facing: Float }
    /// The farm's plot. `plant` and `picture` are where the crop and the sign's little
    /// picture go, in the plot's own space; the sparkle floats over a crop ready to pick.
    struct Plot: Codable {
        var x: Float; var y: Float; var z: Float; var yaw: Float
        var plant: [Float]; var picture: [Float]; var pictureScale: Float; var sparkle: Model
    }
    /// A crop in the plot at its four stages, and picked. `height` is the grown plant's.
    struct CropModel: Codable { var stages: [Model]; var produce: Model; var height: Float }
    struct SnackModel: Codable { var model: Model; var crumb: String; var steams: Bool; var drink: String? }
    struct Framing: Codable { var eye: [Float]; var look: [Float]; var fov: Float }
    struct Picture: Codable { var file: String; var width: Int; var height: Int; var sha256: String }
    struct PlacesManifest: Codable {
        var version = 1
        var sources: [String: String]
        var places: [String: Place]
        var props: [String: PlaceProp]
        var close: Framing
        var wide: Framing
        var cart: Cart
        var plot: Plot
        var crops: [String: CropModel]
        var snacks: [String: SnackModel]
        /// The campfire's roasting stick with its marshmallow, along +z from the wing.
        var stick: Model
        var pictures: [String: Picture]
        var meshCount: Int
        var triangleCount: Int
        var meshBounds: [MeshBounds]
    }

    /// Every original file whose change must regenerate `places.json` or the room shells.
    static let placeSources = [
        "PiyakBank/Views/PiyakOutdoorPaint.swift", "PiyakBank/Views/PiyakOutdoorMeshes.swift",
        "PiyakBank/Views/PiyakOutdoorScene.swift", "PiyakBank/Views/PiyakOutdoorPlaces.swift",
        "PiyakBank/Views/PiyakOutdoorDecor.swift",
        "PiyakBank/Views/PiyakSnackCart.swift", "PiyakBank/Views/PiyakSnackModels.swift", "PiyakBank/Views/PiyakPlaceModels.swift",
        "PiyakBank/Shared/Garden.swift", "PiyakBank/Shared/Snacks.swift",
    ]
    static let shellSources = ["PiyakBank/Views/PiyakRoomShell.swift", "PiyakBank/Shared/PiyakRoomLayout.swift"]
    static var pictures: [String: Picture] = [:]
    static var pictureData: [String: Data] = [:]

    static func fingerprints(_ paths: [String], root: URL) throws -> [String: String] {
        var result: [String: String] = [:]
        for path in paths { result[path] = hash(try Data(contentsOf: root.appendingPathComponent(path))) }
        return result
    }

    static func hex(_ color: NSColor, scale: CGFloat = 1) -> String {
        let c = color.usingColorSpace(.sRGB) ?? color
        func byte(_ value: CGFloat) -> Int { Int((max(0, min(1, value * scale)) * 255).rounded()) }
        return String(format: "%02X%02X%02X", byte(c.redComponent), byte(c.greenComponent), byte(c.blueComponent))
    }
    static func hex(_ value: UInt) -> String { String(format: "%06X", value & 0xFFFFFF) }

    // MARK: - Rooms

    /// The bedroom and the attic for every wallpaper, and where the chick sits in them.
    /// The furniture, prop and wall decoration are the classic room's models; a layout only
    /// moves them from the classic anchors, which are verified here.
    static func exportShells(backgrounds: [String]) throws -> (shells: [String: Shell], anchors: [String: [Float]]) {
        var shells: [String: Shell] = [:]
        for room in PiyakRooms.rooms where room != "room" {
            let layout = PiyakRooms.layouts(for: room)[0]
            var instances: [String: [Instance]] = [:]
            var seats: [String: [Float]] = [:]
            for id in backgrounds {
                let scene = PiyakScene.make(equipped: ["bg": id], animated: false)
                PiyakRoomShell.apply(to: scene, layout: layout, theme: id)
                var shell: [Instance] = []
                for child in scene.rootNode.childNodes where child.name != "piyak" && child.camera == nil && child.light == nil {
                    shell += try export(child, relativeTo: scene.rootNode, useRigs: false)
                }
                guard !shell.isEmpty else { throw Failure(message: "Empty \(room) shell for \(id)") }
                instances[id] = shell
                scene.rootNode.enumerateHierarchy { node, _ in
                    guard let name = node.name, name.hasPrefix("interaction."), node.geometry == nil else { return }
                    let p = node.simdWorldPosition
                    seats[name] = [p.x, p.y, p.z]
                }
            }
            shells[room] = Shell(instances: instances, seats: seats)
        }
        // The classic room's objects stand at the standard layout's anchors, unrotated, so
        // moving one is a plain translation (and a turn about the wall decoration's centre).
        let standard = PiyakRoomLayout.standard
        let scene = PiyakScene.make(equipped: ["bigFurniture": "bigFurniture.sofa", "floorProp": "floorProp.plant",
                                               "wallDeco": "wallDeco.clock"], animated: false)
        func anchor(_ name: String, _ expected: SIMD3<Float>) throws -> [Float] {
            guard let node = scene.rootNode.childNode(withName: name, recursively: false) else { throw Failure(message: "Missing \(name)") }
            guard simd_distance(node.simdPosition, expected) < 0.0001, simd_length(node.simdEulerAngles) < 0.0001,
                  simd_distance(node.simdScale, SIMD3(repeating: 1)) < 0.0001 else {
                throw Failure(message: "\(name) no longer stands at the standard layout's anchor: \(node.simdPosition)")
            }
            return [expected.x, expected.y, expected.z]
        }
        let anchors = [
            "furniture": try anchor("room.furniture", SIMD3(Float(standard.furniture.x), 0, Float(standard.furniture.z))),
            "prop": try anchor("room.prop", SIMD3(Float(standard.prop.x), 0, Float(standard.prop.z))),
            "wall": try anchor("room.wall", SIMD3(Float(standard.wall.x), Float(standard.wall.y), Float(standard.wall.z))),
        ]
        return (shells, anchors)
    }

    // MARK: - Places

    static func picture(_ image: CGImage) throws -> String {
        let data = NSMutableData()
        guard let destination = CGImageDestinationCreateWithData(data, UTType.png.identifier as CFString, 1, nil) else {
            throw Failure(message: "No PNG writer")
        }
        CGImageDestinationAddImage(destination, image, nil)
        guard CGImageDestinationFinalize(destination) else { throw Failure(message: "PNG encoding failed") }
        // Named by the pixels, so the same drawing is one file however often it is used.
        guard let pixels = image.dataProvider?.data as Data? else { throw Failure(message: "No picture pixels") }
        let name = "picture-" + String(hash(pixels).prefix(12))
        if pictures[name] == nil {
            guard image.width == image.height, image.width & (image.width - 1) == 0 else {
                throw Failure(message: "A repeating picture must be a power-of-two square for OpenGL ES 2")
            }
            pictures[name] = Picture(file: name + ".png", width: image.width, height: image.height, sha256: hash(data as Data))
            pictureData[name] = data as Data
        }
        return name
    }

    static func floats(_ source: SCNGeometrySource, _ components: Int) throws -> [Float] {
        guard source.usesFloatComponents, source.bytesPerComponent == 4, source.componentsPerVector == components else {
            throw Failure(message: "Unexpected baked vertex format")
        }
        let stride = source.dataStride > 0 ? source.dataStride : components * 4
        return try source.data.withUnsafeBytes { bytes in
            try (0..<source.vectorCount * components).map { i in
                let offset = source.dataOffset + (i / components) * stride + (i % components) * 4
                guard offset + 4 <= bytes.count else { throw Failure(message: "Vertex buffer bounds") }
                let value = bytes.loadUnaligned(fromByteOffset: offset, as: Float.self)
                guard value.isFinite else { throw Failure(message: "Nonfinite baked value") }
                return value
            }
        }
    }

    /// One baked mesh as read back from SceneKit.
    private struct Raw {
        var look: Bucket
        var vertices: [Float] = []; var indices: [UInt32] = []
        var low = SIMD3<Float>(repeating: .infinity), high = SIMD3<Float>(repeating: -.infinity)
        var count: Int { vertices.count / (look.t == nil ? 6 : 8) }
    }

    /// Reads the meshes `OutdoorBuilder.bake` made of a node tree: one per material.
    private static func read(_ baked: SCNNode) throws -> [Raw] {
        try baked.childNodes.map { node in
            guard let geometry = node.geometry, let material = geometry.firstMaterial, geometry.materials.count == 1,
                  geometry.elements.count == 1, let positionSource = geometry.sources(for: .vertex).first,
                  let normalSource = geometry.sources(for: .normal).first, let uvSource = geometry.sources(for: .texcoord).first else {
                throw Failure(message: "Unexpected baked geometry")
            }
            guard simd_distance(simd_float4(node.simdWorldTransform.columns.3), simd_float4(0, 0, 0, 1)) < 1e-6 else {
                throw Failure(message: "A baked mesh is expected in its model's own space")
            }
            let positions = try floats(positionSource, 3), normals = try floats(normalSource, 3), uvs = try floats(uvSource, 2)
            let count = positions.count / 3
            guard count > 0, count < 65_536, normals.count == positions.count, uvs.count == count * 2 else {
                throw Failure(message: "A baked mesh of \(count) vertices does not fit 16-bit indices")
            }
            let element = geometry.elements[0]
            guard element.primitiveType == .triangles, element.bytesPerIndex == 4 else { throw Failure(message: "Unexpected baked indices") }
            let indices: [UInt32] = element.data.withUnsafeBytes { bytes in
                (0..<element.primitiveCount * 3).map { bytes.loadUnaligned(fromByteOffset: $0 * 4, as: UInt32.self) }
            }
            guard !indices.isEmpty, indices.allSatisfy({ Int($0) < count }) else { throw Failure(message: "Baked index out of bounds") }

            var look = Bucket(mesh: 0, c: "FFFFFF")
            var repeats = SIMD2<Float>(1, 1)
            if let color = material.diffuse.contents as? NSColor {
                guard color.alphaComponent > 0.999 else { throw Failure(message: "A translucent material needs a blended pass") }
                look.c = hex(color)
            } else if let contents = material.diffuse.contents, CFGetTypeID(contents as CFTypeRef) == CGImage.typeID {
                look.t = try picture(contents as! CGImage)
                let transform = material.diffuse.contentsTransform
                repeats = SIMD2(Float(transform.m11), Float(transform.m22))
                guard material.diffuse.wrapS == .repeat, material.diffuse.wrapT == .repeat, transform.m41 == 0, transform.m42 == 0,
                      transform.m12 == 0, transform.m21 == 0 else { throw Failure(message: "Unexpected picture mapping") }
            } else { throw Failure(message: "Unsupported material contents") }
            if let glow = material.emission.contents as? NSColor, material.emission.intensity > 0 {
                let value = hex(glow, scale: material.emission.intensity)
                if value != "000000" { look.e = value }
            }
            if material.isDoubleSided { look.twoSided = true }
            if material.lightingModel == .constant { look.flat = true }

            var raw = Raw(look: look, indices: indices)
            for i in 0..<count {
                let p = SIMD3(positions[i * 3], positions[i * 3 + 1], positions[i * 3 + 2])
                var n = SIMD3(normals[i * 3], normals[i * 3 + 1], normals[i * 3 + 2])
                n = simd_length_squared(n) > 1e-8 ? simd_normalize(n) : SIMD3(0, 1, 0)
                raw.vertices += [p.x, p.y, p.z, n.x, n.y, n.z]
                if look.t != nil { raw.vertices += [uvs[i * 2] * repeats.x, uvs[i * 2 + 1] * repeats.y] }
            }
            // SceneKit's own measure of the mesh, to hold the written vertices against.
            let box = geometry.boundingBox
            raw.low = SIMD3(Float(box.min.x), Float(box.min.y), Float(box.min.z))
            raw.high = SIMD3(Float(box.max.x), Float(box.max.y), Float(box.max.z))
            return raw
        }
    }

    /// Writes baked node trees as one model. A record is a uint32 vertex count, a uint32
    /// index count, then per vertex the position and normal (and two texture coordinates
    /// under a picture), then uint16 indices. Meshes of one look share a record while they
    /// fit 16-bit indices: the small models give every part a material of its own.
    static func model(_ baked: [SCNNode]) throws -> Model {
        let start = meshData.count
        var order: [String] = [], groups: [String: [Raw]] = [:]
        for raw in try baked.flatMap(read) {
            let look = raw.look
            let key = [look.c, look.e ?? "", look.t ?? "", look.twoSided == true ? "2" : "1", look.flat == true ? "flat" : "lit"].joined(separator: "|")
            if groups[key] == nil { order.append(key) }
            groups[key, default: []].append(raw)
        }
        var result: [Bucket] = []
        for key in order {
            var pending = groups[key]!
            while !pending.isEmpty {
                var merged = pending.removeFirst()
                while let next = pending.first, merged.count + next.count < 65_536 {
                    let offset = UInt32(merged.count)
                    merged.vertices += next.vertices
                    merged.indices += next.indices.map { $0 + offset }
                    merged.low = simd_min(merged.low, next.low); merged.high = simd_max(merged.high, next.high)
                    pending.removeFirst()
                }
                let width = merged.look.t == nil ? 6 : 8
                var low = SIMD3<Float>(repeating: .infinity), high = SIMD3<Float>(repeating: -.infinity)
                var data = Data()
                append(UInt32(merged.count).littleEndian, to: &data)
                append(UInt32(merged.indices.count).littleEndian, to: &data)
                for i in 0..<merged.count {
                    let p = SIMD3(merged.vertices[i * width], merged.vertices[i * width + 1], merged.vertices[i * width + 2])
                    low = simd_min(low, p); high = simd_max(high, p)
                }
                for value in merged.vertices { append(value.bitPattern.littleEndian, to: &data) }
                for i in merged.indices { append(UInt16(i).littleEndian, to: &data) }
                for axis in 0..<3 {
                    let tolerance = max(0.00001, (merged.high[axis] - merged.low[axis]) * 0.0002)
                    guard abs(low[axis] - merged.low[axis]) <= tolerance, abs(high[axis] - merged.high[axis]) <= tolerance else {
                        throw Failure(message: "Baked bounds differ on axis \(axis)")
                    }
                }
                var bucket = merged.look
                bucket.mesh = meshBounds.count
                meshData.append(data); triangleCount += merged.indices.count / 3
                meshBounds.append(MeshBounds(kind: bucket.t == nil ? "baked" : "baked.uv",
                                             sourceMin: [merged.low.x, merged.low.y, merged.low.z], sourceMax: [merged.high.x, merged.high.y, merged.high.z],
                                             exportedMin: [low.x, low.y, low.z], exportedMax: [high.x, high.y, high.z]))
                result.append(bucket)
            }
        }
        guard !result.isEmpty else { throw Failure(message: "A model without parts") }
        return Model(buckets: result, offset: start, length: meshData.count - start)
    }
    /// A small model built by the app, baked the way a place is.
    static func model(of node: SCNNode) throws -> Model { try model([OutdoorBuilder().bake(coarsened(node))]) }

    /// The snack cart, snacks and crops are drawn by SceneKit itself on iOS, at its default
    /// 48 segments a round and 10 an edge: half a million triangles for things a finger
    /// wide. Baked for OpenGL they get the segment counts the places' own builder gives its
    /// parts (`OutdoorBuilder.box`, `cylinder`, `sphere`, `cone`, `torus`); sizes are untouched.
    static func coarsened(_ root: SCNNode) -> SCNNode {
        root.enumerateHierarchy { node, _ in
            switch node.geometry {
            case let g as SCNBox:
                let radius = min(g.chamferRadius, g.width / 2, g.height / 2, g.length / 2)
                g.chamferSegmentCount = min(g.chamferSegmentCount, radius > 0.12 ? 3 : (radius > 0 ? 2 : 1))
            case let g as SCNCylinder: g.radialSegmentCount = min(g.radialSegmentCount, 20)
            case let g as SCNCone: g.radialSegmentCount = min(g.radialSegmentCount, 20)
            case let g as SCNCapsule: g.radialSegmentCount = min(g.radialSegmentCount, 20)
            case let g as SCNSphere: g.segmentCount = min(g.segmentCount, g.radius > 0.25 ? 16 : 10)
            case let g as SCNTorus: g.ringSegmentCount = min(g.ringSegmentCount, 24); g.pipeSegmentCount = min(g.pipeSegmentCount, 8)
            default: break
            }
        }
        return root
    }

    /// Evenly spaced colours up the original sky picture, bottom first.
    static func skyColors(_ image: CGImage, samples: Int = 16) throws -> [String] {
        let height = image.height
        var pixels = [UInt8](repeating: 0, count: height * 4)
        guard let space = CGColorSpace(name: CGColorSpace.sRGB),
              let context = CGContext(data: &pixels, width: 1, height: height, bitsPerComponent: 8, bytesPerRow: 4, space: space,
                                      bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { throw Failure(message: "No bitmap for the sky") }
        context.draw(image, in: CGRect(x: 0, y: 0, width: 1, height: height))
        // Bitmap rows run from the top of the picture down.
        return (0..<samples).map { k in
            let row = (height - 1) - Int((Float(k) / Float(samples - 1) * Float(height - 1)).rounded())
            return String(format: "%02X%02X%02X", pixels[row * 4], pixels[row * 4 + 1], pixels[row * 4 + 2])
        }
    }

    static func exportPlaces(root: URL, output: URL) throws {
        var places: [String: Place] = [:], props: [String: PlaceProp] = [:]
        var cart: Cart?, plot: Plot?
        // The plot's place is the walk's own (`PiyakOutdoorBehavior`), which needs the whole
        // app to compile; read from its source so a move there is a move here.
        let walk = try String(contentsOf: root.appendingPathComponent("PiyakBank/Views/PiyakOutdoorBehavior.swift"), encoding: .utf8)
        func numbers(_ pattern: String) throws -> [Float] {
            let regex = try NSRegularExpression(pattern: pattern)
            guard let match = regex.firstMatch(in: walk, range: NSRange(walk.startIndex..., in: walk)) else {
                throw Failure(message: "PiyakOutdoorBehavior.swift no longer says \(pattern)")
            }
            return try (1..<match.numberOfRanges).map {
                guard let value = Float(walk[Range(match.range(at: $0), in: walk)!]) else { throw Failure(message: "Not a number in \(pattern)") }
                return value
            }
        }
        let plotPoint = try numbers(#"static let plotAt = SIMD2<Float>\((-?[0-9.]+), (-?[0-9.]+)\)"#)
        let plotAt = SIMD2(plotPoint[0], plotPoint[1])
        let plotYaw = try numbers(#"plot\.root\.simdEulerAngles\.y = (-?[0-9.]+)"#)[0]
        guard try numbers(#"stage\.ground\(Self\.plotAt\.x, Self\.plotAt\.y\) \+ (-?[0-9.]+)"#)[0] == 0.02 else {
            throw Failure(message: "The plot's height over the ground changed")
        }
        for place in [PiyakPlace.street, .farm, .roof, .camp] {
            let name = place.rawValue
            guard let stage = PiyakOutdoorScene.make(place: place, equipped: [:]),
                  let baked = stage.scene.rootNode.childNode(withName: "outdoor.static", recursively: false),
                  let stand = OutdoorBuilder.propSpot(name) else { throw Failure(message: "Missing place \(name)") }
            // What the walk adds to the world on iOS (`PiyakOutdoorBehavior.init`) stands here too.
            var world = [baked]
            if place == .street {
                let at = PiyakSnackCart.at, y = stage.ground(at.x, at.y)
                let parked = PiyakSnackCart.make()
                parked.simdPosition = SIMD3(at.x, y, at.y); parked.simdEulerAngles.y = PiyakSnackCart.yaw
                let holder = SCNNode(); holder.addChildNode(parked)
                world.append(OutdoorBuilder().bake(coarsened(holder)))
                cart = Cart(x: at.x, y: y, z: at.y, yaw: PiyakSnackCart.yaw, stand: [PiyakSnackCart.stand.x, PiyakSnackCart.stand.y],
                            facing: PiyakSnackCart.standFacing)
            }
            if place == .farm {
                let parts = PiyakCropModel.plot()
                guard let badge = parts.sign.childNode(withName: "sign.picture", recursively: true) else { throw Failure(message: "The plot's sign lost its picture") }
                let plant = parts.plant.simdWorldPosition, picture = badge.simdWorldPosition
                parts.sparkle.isHidden = false
                parts.sparkle.removeFromParentNode()
                let twinkle = try model(of: parts.sparkle)
                let y = stage.ground(plotAt.x, plotAt.y) + 0.02
                parts.root.simdPosition = SIMD3(plotAt.x, y, plotAt.y); parts.root.simdEulerAngles.y = plotYaw
                let holder = SCNNode(); holder.addChildNode(parts.root)
                world.append(OutdoorBuilder().bake(coarsened(holder)))
                plot = Plot(x: plotAt.x, y: y, z: plotAt.y, yaw: plotYaw, plant: [plant.x, plant.y, plant.z],
                            picture: [picture.x, picture.y, picture.z], pictureScale: 0.62, sparkle: twinkle)
            }
            guard let follow = Mirror(reflecting: stage.camera).children.first(where: { $0.label == "follow" })?.value as? Float else {
                throw Failure(message: "The camera's follow share moved")
            }
            let stops = stage.spots.map {
                Stop(label: $0.label, x: $0.x, y: stage.ground($0.x, $0.z), z: $0.z, facing: $0.facing,
                     pose: String(describing: $0.pose), duration: $0.duration)
            }
            // Heights under everything the chick can walk on: the stops, the prop visit and
            // the spots the home screen sends it to, with room to spare.
            var xs = stops.map(\.x) + [stand.x, stand.visit.x, stage.home.x] + stand.detour.map(\.x)
            var zs = stops.map(\.z) + [stand.z, stand.visit.z, stage.home.y] + stand.detour.map(\.z)
            xs += [xs.min()! - 6, xs.max()! + 6]; zs += [zs.min()! - 6, zs.max()! + 6]
            let step: Float = 0.5
            let minX = (xs.min()! / step).rounded(.down) * step, minZ = (zs.min()! / step).rounded(.down) * step
            let columns = Int(((xs.max()! - minX) / step).rounded(.up)) + 1, rows = Int(((zs.max()! - minZ) / step).rounded(.up)) + 1
            var heights: [Float] = []
            for row in 0..<rows { for column in 0..<columns {
                heights.append(stage.ground(minX + Float(column) * step, minZ + Float(row) * step))
            } }
            var ambient: SCNLight?, sun: SCNNode?, fill: SCNNode?, lamps: [Lamp] = []
            for node in stage.scene.rootNode.childNodes {
                guard let light = node.light else { continue }
                switch light.type {
                case .ambient: ambient = light
                case .directional: if light.castsShadow { sun = node } else { fill = node }
                default:
                    let p = node.simdWorldPosition
                    lamps.append(Lamp(position: [p.x, p.y, p.z], color: hex(light.color as? NSColor ?? .white), intensity: Float(light.intensity)))
                }
            }
            guard let ambient, let sun, let fill, let sunLight = sun.light, let fillLight = fill.light,
                  let shadow = sunLight.shadowColor as? NSColor, let fog = stage.scene.fogColor as? NSColor,
                  let background = stage.scene.background.contents, CFGetTypeID(background as CFTypeRef) == CGImage.typeID else {
                throw Failure(message: "The lights or the sky of \(name) changed shape")
            }
            let front = sun.simdWorldFront, side = fill.simdWorldFront
            places[name] = Place(
                model: try model(world), sky: try skyColors(background as! CGImage),
                fog: hex(fog), fogStart: Float(stage.scene.fogStartDistance), fogEnd: Float(stage.scene.fogEndDistance),
                fogExponent: Float(stage.scene.fogDensityExponent),
                light: Sun(sun: Float(sunLight.intensity), sunColor: hex(sunLight.color as? NSColor ?? .white), ambient: Float(ambient.intensity),
                           ambientColor: hex(ambient.color as? NSColor ?? .white), direction: [front.x, front.y, front.z],
                           fill: hex(fillLight.color as? NSColor ?? .white), fillPower: Float(fillLight.intensity),
                           fillDirection: [side.x, side.y, side.z], shadow: hex(shadow), shadowStrength: Float(shadow.alphaComponent)),
                lamps: lamps, home: [stage.home.x, stage.ground(stage.home.x, stage.home.y), stage.home.y], homeYaw: stage.homeYaw,
                follow: follow, chickScale: stage.chick.simdScale.x, walkLabel: stage.walkLabel, stops: stops,
                prop: PropStand(x: stand.x, y: stage.ground(stand.x, stand.z), z: stand.z, yaw: stand.yaw,
                                visit: [stand.visit.x, stand.visit.z, stand.visit.facing], detour: stand.detour.map { [$0.x, $0.z] }, after: stand.after),
                ground: Grid(minX: minX, minZ: minZ, step: step, columns: columns, rows: rows, heights: heights))
        }
        let economy = try String(contentsOf: root.appendingPathComponent("PiyakBank/Shared/Economy.swift"), encoding: .utf8)
        let regex = try NSRegularExpression(pattern: #"\.init\(id: "([A-Za-z]+\.[a-z_]+)""#)
        let catalog = regex.matches(in: economy, range: NSRange(economy.startIndex..., in: economy)).map { String(economy[Range($0.range(at: 1), in: economy)!]) }
        for id in catalog where DecorSlot(rawValue: String(id.split(separator: ".")[0]))?.outdoorPlace != nil {
            // Baked on its own, standing on y = 0 with its front towards +z; the place turns
            // and sets it on its prop spot.
            let builder = OutdoorBuilder()
            guard let prop = builder.placeProp(id), let scene = PiyakScene.propScene(id),
                  let camera = scene.rootNode.childNodes.first(where: { $0.camera != nil }) else { throw Failure(message: "Missing prop \(id)") }
            let eye = camera.simdWorldPosition, target = eye + camera.simdWorldFront * 7
            props[id] = PlaceProp(model: try model([builder.bake(prop.node)]), label: prop.label, pose: String(describing: prop.pose),
                                  camera: [eye.x, eye.y, eye.z], target: [target.x, target.y, target.z],
                                  scale: Float(camera.camera!.orthographicScale))
        }
        guard props.count == 16 else { throw Failure(message: "Expected the 16 props of the four places, found \(props.count)") }
        guard let cart, let plot else { throw Failure(message: "The cart or the plot was not built") }
        func ids(_ file: String, _ type: String) throws -> [String] {
            let source = try String(contentsOf: root.appendingPathComponent(file), encoding: .utf8)
            let regex = try NSRegularExpression(pattern: type + #"\(id: "([a-z_]+)""#)
            return regex.matches(in: source, range: NSRange(source.startIndex..., in: source)).map { String(source[Range($0.range(at: 1), in: source)!]) }
        }
        var crops: [String: CropModel] = [:], snacks: [String: SnackModel] = [:]
        let thumbs = output.deletingLastPathComponent().appendingPathComponent("thumbs")
        for id in try ids("PiyakBank/Shared/Garden.swift", "Crop") {
            crops[id] = CropModel(stages: try (0...3).map { try model(of: PiyakCropModel.plant(id, stage: $0)) },
                                  produce: try model(of: PiyakCropModel.produce(id)), height: PiyakCropModel.height(id, stage: 3))
            try thumbnail(MainActor.assumeIsolated { PiyakCropModel.thumbnail(id) }, to: thumbs.appendingPathComponent("crop_\(id).png"))
        }
        for id in try ids("PiyakBank/Shared/Snacks.swift", "Snack") {
            let look = PiyakSnackModel.look(id)
            snacks[id] = SnackModel(model: try model(of: PiyakSnackModel.make(id)), crumb: hex(look.crumb), steams: look.steams,
                                    drink: look.drink.map { String(describing: $0) })
            try thumbnail(MainActor.assumeIsolated { PiyakSnackModel.thumbnail(id) }, to: thumbs.appendingPathComponent("snack_\(id).png"))
        }
        guard crops.count == 6, snacks.count == 10 else { throw Failure(message: "Expected 6 crops and 10 snacks, found \(crops.count) and \(snacks.count)") }
        let stick = try model(of: PiyakCampModel.stick().holder)
        func framing(_ f: PiyakOutdoorCamera.Framing) -> Framing {
            Framing(eye: [f.eye.x, f.eye.y, f.eye.z], look: [f.look.x, f.look.y, f.look.z], fov: Float(f.fov))
        }
        let manifest = PlacesManifest(sources: try fingerprints(placeSources + ["PiyakBank/Views/PiyakScene.swift"], root: root),
                                      places: places, props: props, close: framing(PiyakOutdoorCamera.close), wide: framing(PiyakOutdoorCamera.wide),
                                      cart: cart, plot: plot, crops: crops, snacks: snacks, stick: stick,
                                      pictures: pictures, meshCount: meshBounds.count, triangleCount: triangleCount, meshBounds: meshBounds)
        let encoder = JSONEncoder(); encoder.outputFormatting = [.sortedKeys]
        try encoder.encode(manifest).write(to: output.appendingPathComponent("places.json"), options: .atomic)
        try meshData.write(to: output.appendingPathComponent("places.bin"), options: .atomic)
        // Pictures are named by their pixels: drop the ones a changed drawing left behind.
        for file in try FileManager.default.contentsOfDirectory(atPath: output.path)
        where file.hasPrefix("picture-") && pictures[String(file.dropLast(4))] == nil {
            try FileManager.default.removeItem(at: output.appendingPathComponent(file))
        }
        for (name, data) in pictureData { try data.write(to: output.appendingPathComponent(name + ".png"), options: .atomic) }
        let bucketCount = places.values.reduce(0) { $0 + $1.model.buckets.count }
        print("Exported 4 places in \(bucketCount) meshes, 16 props, 6 crops, 10 snacks; \(meshBounds.count) meshes, \(triangleCount) triangles; \(meshData.count) mesh bytes, \(pictures.count) pictures")
    }

    /// The small picture iOS draws of a snack or a crop when a menu opens, drawn here once.
    /// The GPU does not paint the same pixels twice, so a picture that only differs by
    /// that noise keeps the file it has.
    static func thumbnail(_ image: NSImage?, to url: URL) throws {
        guard let drawn = image?.cgImage(forProposedRect: nil, context: nil, hints: nil) else { throw Failure(message: "No picture for \(url.lastPathComponent)") }
        func pixels(_ image: CGImage) -> [UInt8]? {
            var bytes = [UInt8](repeating: 0, count: image.width * image.height * 4)
            guard let space = CGColorSpace(name: CGColorSpace.sRGB),
                  let context = CGContext(data: &bytes, width: image.width, height: image.height, bitsPerComponent: 8, bytesPerRow: image.width * 4,
                                          space: space, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return nil }
            context.draw(image, in: CGRect(x: 0, y: 0, width: image.width, height: image.height))
            return bytes
        }
        guard let fresh = pixels(drawn), fresh.contains(where: { $0 != 0 }) else { throw Failure(message: "An empty picture for \(url.lastPathComponent)") }
        if let source = CGImageSourceCreateWithURL(url as CFURL, nil), let kept = CGImageSourceCreateImageAtIndex(source, 0, nil),
           kept.width == drawn.width, kept.height == drawn.height, let old = pixels(kept) {
            var differing = 0
            for i in fresh.indices where abs(Int(fresh[i]) - Int(old[i])) > 24 { differing += 1 }
            if differing * 500 < fresh.count { return }
        }
        let data = NSMutableData()
        guard let destination = CGImageDestinationCreateWithData(data, UTType.png.identifier as CFString, 1, nil) else { throw Failure(message: "No PNG writer") }
        CGImageDestinationAddImage(destination, drawn, nil)
        guard CGImageDestinationFinalize(destination) else { throw Failure(message: "PNG encoding failed") }
        try (data as Data).write(to: url, options: .atomic)
    }
}

/// Stand-in for the app's `PiyakPlace` (that file needs SwiftUI and the design tokens).
enum PiyakPlace: String { case room, bedroom, attic, street, farm, roof, camp }
