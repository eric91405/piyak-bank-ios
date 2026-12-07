import SceneKit
import simd

/// Triangles ready for baking: positions and normals in the geometry's own space,
/// one index list per element (material slot).
struct OutdoorMeshData {
    var positions: [SIMD3<Float>] = []
    var normals: [SIMD3<Float>] = []
    var uvs: [SIMD2<Float>] = []
    var elements: [[Int]] = []
}

/// SceneKit hands out its primitive shapes (box, cylinder, sphere…) as unit-size
/// placeholder data; the real size and rounded edges only exist inside the renderer.
/// Baking needs real triangles, so each primitive is rebuilt from its parameters.
enum OutdoorMesh {
    typealias F3 = SIMD3<Float>

    static func primitive(_ geometry: SCNGeometry) -> OutdoorMeshData? {
        switch geometry {
        case let g as SCNBox:
            return box(F3(Float(g.width), Float(g.height), Float(g.length)) / 2, radius: Float(g.chamferRadius),
                       segments: max(1, g.chamferSegmentCount))
        case let g as SCNCylinder:
            return cone(top: Float(g.radius), bottom: Float(g.radius), height: Float(g.height), segments: max(3, g.radialSegmentCount))
        case let g as SCNCone:
            return cone(top: Float(g.topRadius), bottom: Float(g.bottomRadius), height: Float(g.height), segments: max(3, g.radialSegmentCount))
        case let g as SCNSphere:
            return sphere(radius: Float(g.radius), segments: max(4, g.segmentCount))
        case let g as SCNTorus:
            return torus(ring: Float(g.ringRadius), pipe: Float(g.pipeRadius),
                         ringSegments: max(3, g.ringSegmentCount), pipeSegments: max(3, g.pipeSegmentCount))
        case let g as SCNCapsule:
            return capsule(radius: Float(g.capRadius), height: Float(g.height),
                           segments: max(3, g.radialSegmentCount), capSegments: min(8, max(2, g.capSegmentCount)))
        case let g as SCNPlane:
            return plane(width: Float(g.width), height: Float(g.height))
        default:
            return nil
        }
    }

    // MARK: shapes

    /// Rounded box: faces in SceneKit's material order (front, right, back, left, top, bottom).
    static func box(_ half: F3, radius: Float, segments: Int) -> OutdoorMeshData {
        let half = simd_max(half, F3(repeating: 1e-5))
        let r = max(0, min(radius, half.min()))
        let core = half - F3(repeating: r)
        func coords(_ h: Float) -> [Float] {
            guard r > 1e-5 else { return [-h, h] }
            // Grid lines spaced so the rounded edge gets even angle steps.
            let side = (0...segments).map { k in -h + r - r * tan(.pi / 4 * Float(segments - k) / Float(segments)) }
            var result: [Float] = []
            for value in side + side.reversed().map({ -$0 }) where result.last.map({ abs($0 - value) > 1e-5 }) ?? true {
                result.append(value)
            }
            return result
        }
        var mesh = OutdoorMeshData()
        let faces: [(axis: Int, sign: Float, u: Int, v: Int)] = [(2, 1, 0, 1), (0, 1, 2, 1), (2, -1, 0, 1), (0, -1, 2, 1), (1, 1, 0, 2), (1, -1, 0, 2)]
        for face in faces {
            var element: [Int] = []
            let us = coords(half[face.u]), vs = coords(half[face.v])
            let start = mesh.positions.count
            for v in vs {
                for u in us {
                    var p = F3.zero; p[face.axis] = face.sign * half[face.axis]; p[face.u] = u; p[face.v] = v
                    var n = F3.zero; n[face.axis] = face.sign
                    if r > 1e-5 {
                        let inside = simd_clamp(p, -core, core), d = p - inside
                        if simd_length(d) > 1e-7 { n = simd_normalize(d); p = inside + n * r }
                    }
                    mesh.positions.append(p); mesh.normals.append(n)
                    let tu = (u + half[face.u]) / (2 * half[face.u]), tv = (v + half[face.v]) / (2 * half[face.v])
                    mesh.uvs.append(SIMD2(tu, face.v == 1 ? 1 - tv : tv))
                }
            }
            grid(&mesh, &element, start: start, rows: vs.count, columns: us.count)
            mesh.elements.append(element)
        }
        return mesh
    }

    /// Cylinder when both radii match: side, then top and bottom caps.
    static func cone(top: Float, bottom: Float, height: Float, segments n: Int) -> OutdoorMeshData {
        var mesh = OutdoorMeshData()
        let h = height / 2
        var side: [Int] = []
        for row in 0..<2 {
            let y = row == 0 ? -h : h, r = row == 0 ? bottom : top
            for i in 0...n {
                let a = Float(i) / Float(n) * 2 * .pi
                mesh.positions.append(F3(sin(a) * r, y, cos(a) * r))
                mesh.normals.append(simd_normalize(F3(sin(a) * height, bottom - top, cos(a) * height)))
                mesh.uvs.append(SIMD2(Float(i) / Float(n), row == 0 ? 1 : 0))
            }
        }
        grid(&mesh, &side, start: 0, rows: 2, columns: n + 1)
        mesh.elements.append(side)
        for (y, r, up) in [(h, top, Float(1)), (-h, bottom, Float(-1))] where r > 1e-5 {
            var cap: [Int] = []
            let center = mesh.positions.count
            mesh.positions.append(F3(0, y, 0)); mesh.normals.append(F3(0, up, 0)); mesh.uvs.append(SIMD2(0.5, 0.5))
            for i in 0...n {
                let a = Float(i) / Float(n) * 2 * .pi
                mesh.positions.append(F3(sin(a) * r, y, cos(a) * r)); mesh.normals.append(F3(0, up, 0))
                mesh.uvs.append(SIMD2(0.5 + sin(a) * 0.5, 0.5 + cos(a) * 0.5))
            }
            for i in 0..<n { triangle(&mesh, &cap, center, center + 1 + i, center + 2 + i) }
            mesh.elements.append(cap)
        }
        return mesh
    }

    static func sphere(radius: Float, segments: Int) -> OutdoorMeshData {
        let rows = (0...max(3, segments * 2 / 3)).map { k in (phi: Float(k) / Float(max(3, segments * 2 / 3)) * .pi, y: Float(0)) }
        return lathe(rows, radius: radius, segments: segments)
    }

    static func capsule(radius: Float, height: Float, segments: Int, capSegments: Int) -> OutdoorMeshData {
        let c = max(0, height / 2 - radius)
        let upper = (0...capSegments).map { k in (phi: Float(k) / Float(capSegments) * .pi / 2, y: c) }
        let lower = (0...capSegments).map { k in (phi: .pi / 2 + Float(k) / Float(capSegments) * .pi / 2, y: -c) }
        return lathe(upper + lower, radius: radius, segments: segments)
    }

    static func torus(ring: Float, pipe: Float, ringSegments: Int, pipeSegments: Int) -> OutdoorMeshData {
        var mesh = OutdoorMeshData(), element: [Int] = []
        for i in 0...ringSegments {
            let a = Float(i) / Float(ringSegments) * 2 * .pi
            let out = F3(cos(a), 0, sin(a))
            for j in 0...pipeSegments {
                let b = Float(j) / Float(pipeSegments) * 2 * .pi
                let n = out * cos(b) + F3(0, sin(b), 0)
                mesh.positions.append(out * ring + n * pipe); mesh.normals.append(n)
                mesh.uvs.append(SIMD2(Float(i) / Float(ringSegments), Float(j) / Float(pipeSegments)))
            }
        }
        grid(&mesh, &element, start: 0, rows: ringSegments + 1, columns: pipeSegments + 1)
        mesh.elements.append(element)
        return mesh
    }

    /// SceneKit's plane stands in the XY plane facing +z.
    static func plane(width: Float, height: Float) -> OutdoorMeshData {
        var mesh = OutdoorMeshData(), element: [Int] = []
        for (x, y) in [(Float(-1), Float(-1)), (1, -1), (-1, 1), (1, 1)] {
            mesh.positions.append(F3(x * width / 2, y * height / 2, 0)); mesh.normals.append(F3(0, 0, 1))
            mesh.uvs.append(SIMD2((x + 1) / 2, (1 - y) / 2))
        }
        grid(&mesh, &element, start: 0, rows: 2, columns: 2)
        mesh.elements.append(element)
        return mesh
    }

    // MARK: building blocks

    /// Rings swept around the y axis; each row is a polar angle from the top and a height offset.
    private static func lathe(_ rows: [(phi: Float, y: Float)], radius: Float, segments: Int) -> OutdoorMeshData {
        var mesh = OutdoorMeshData(), element: [Int] = []
        for (k, row) in rows.enumerated() {
            for j in 0...segments {
                let theta = Float(j) / Float(segments) * 2 * .pi
                let n = F3(sin(row.phi) * sin(theta), cos(row.phi), sin(row.phi) * cos(theta))
                mesh.positions.append(n * radius + F3(0, row.y, 0)); mesh.normals.append(n)
                mesh.uvs.append(SIMD2(Float(j) / Float(segments), Float(k) / Float(max(1, rows.count - 1))))
            }
        }
        grid(&mesh, &element, start: 0, rows: rows.count, columns: segments + 1)
        mesh.elements.append(element)
        return mesh
    }

    private static func grid(_ mesh: inout OutdoorMeshData, _ element: inout [Int], start: Int, rows: Int, columns: Int) {
        guard rows > 1, columns > 1 else { return }
        for i in 0..<(rows - 1) {
            for j in 0..<(columns - 1) {
                let a = start + i * columns + j, b = a + 1, c = a + columns, d = c + 1
                triangle(&mesh, &element, a, b, d)
                triangle(&mesh, &element, a, d, c)
            }
        }
    }

    /// Adds a triangle wound to face the same way as its vertex normals; slivers are dropped.
    private static func triangle(_ mesh: inout OutdoorMeshData, _ element: inout [Int], _ a: Int, _ b: Int, _ c: Int) {
        let pa = mesh.positions[a], pb = mesh.positions[b], pc = mesh.positions[c]
        let face = simd_cross(pb - pa, pc - pa)
        guard simd_length_squared(face) > 1e-14 else { return }
        let outward = mesh.normals[a] + mesh.normals[b] + mesh.normals[c]
        element += simd_dot(face, outward) >= 0 ? [a, b, c] : [a, c, b]
    }
}
