import SceneKit
import UIKit

/// Small things the chick plays with outdoors: the roof's bubble wand and its bubbles, and
/// the z's over a nap in the camp's hammock. Built from SceneKit shapes, apart from the
/// fingerprinted scene sources.
enum PiyakPlayProps {
    /// Where the wand's ring sits, in the chick's space: just in front of the beak.
    static let wandRing = SIMD3<Float>(0.04, 1.44, 1.12)

    /// A ring with a soap film on a thin stick that runs back down to the right wing.
    /// Its origin is the ring's centre, facing +z.
    static func wand() -> SCNNode {
        let root = SCNNode()
        root.simdPosition = wandRing
        let ring = SCNNode(geometry: shaded(SCNTorus(ringRadius: 0.11, pipeRadius: 0.016), 0xFF8FB1))
        ring.simdEulerAngles.x = .pi / 2
        root.addChildNode(ring)
        let disc = SCNCylinder(radius: 0.1, height: 0.002)
        film(disc)
        let soap = SCNNode(geometry: disc)
        soap.simdEulerAngles.x = .pi / 2
        root.addChildNode(soap)
        let from = SIMD3<Float>(0, -0.11, 0), to = SIMD3<Float>(0.26, -0.5, -0.3)
        let stick = SCNNode(geometry: shaded(SCNCylinder(radius: 0.013, height: CGFloat(simd_distance(from, to))), 0xFFE066))
        stick.simdPosition = (from + to) / 2
        stick.simdOrientation = simd_quatf(from: SIMD3(0, 1, 0), to: simd_normalize(to - from))
        root.addChildNode(stick)
        return root
    }

    /// A soap bubble: clear in the middle, with a rainbow rim that slowly swirls (so it shows
    /// against a pale floor or sky) and a bright glint.
    static func bubble(radius: CGFloat) -> SCNNode {
        let shell = SCNSphere(radius: radius)
        shell.segmentCount = 28
        let skin = SCNMaterial()
        skin.lightingModel = .constant
        skin.diffuse.contents = UIColor.white
        skin.blendMode = .alpha
        skin.writesToDepthBuffer = false
        skin.shaderModifiers = [.fragment: rim]
        shell.materials = [skin]
        let node = SCNNode(geometry: shell)
        node.renderingOrder = 20
        let glint = SCNSphere(radius: radius * 0.2)
        let shine = SCNMaterial()
        shine.lightingModel = .constant
        shine.diffuse.contents = UIColor(white: 1, alpha: 0.9)
        shine.writesToDepthBuffer = false
        glint.materials = [shine]
        let dot = SCNNode(geometry: glint)
        dot.simdPosition = SIMD3(Float(-radius) * 0.45, Float(radius) * 0.5, Float(radius) * 0.72)
        dot.simdScale = SIMD3(1, 0.7, 0.5)
        dot.renderingOrder = 21
        node.addChildNode(dot)
        return node
    }

    /// One of the z's that float up over a sleeping chick, always facing the camera.
    static func snore(_ index: Int) -> SCNNode {
        let text = SCNText(string: index == 1 ? "z" : "Z", extrusionDepth: 0.02)
        text.font = .systemFont(ofSize: 1, weight: .heavy)
        text.flatness = 0.15
        let material = SCNMaterial()
        material.lightingModel = .constant
        material.diffuse.contents = UIColor(red: 1, green: 0.96, blue: 0.78, alpha: 1)
        // Over everything, like a cartoon's z's: the hammock hangs among low leaves.
        material.readsFromDepthBuffer = false
        material.writesToDepthBuffer = false
        text.materials = [material]
        let glyph = SCNNode(geometry: text)
        glyph.renderingOrder = 40
        let (low, high) = glyph.boundingBox
        glyph.pivot = SCNMatrix4MakeTranslation((low.x + high.x) / 2, (low.y + high.y) / 2, 0)
        let node = SCNNode()
        node.addChildNode(glyph)
        node.constraints = [SCNBillboardConstraint()]
        return node
    }

    /// Clear where the bubble faces the camera, coloured towards its edge: pale blue, pink
    /// and a touch of gold, drifting with time.
    private static let rim = """
    #pragma transparent
    #pragma body
    float facing = saturate(dot(normalize(_surface.view), normalize(_surface.normal)));
    float edge = pow(1.0 - facing, 1.5);
    float swirl = 0.5 + 0.5 * sin(edge * 8.0 + _surface.normal.y * 3.0 + scn_frame.time * 1.3);
    float3 tint = mix(float3(0.5, 0.82, 1.0), float3(1.0, 0.58, 0.9), swirl);
    tint = mix(tint, float3(1.0, 0.92, 0.5), 0.4 * (1.0 - swirl) * edge);
    float alpha = 0.07 + 0.83 * edge;
    _output.color = float4(tint * alpha, alpha);
    """

    /// The see-through soap of the wand's film; set on `geometry` when given.
    @discardableResult
    private static func film(_ geometry: SCNGeometry?) -> SCNMaterial {
        let material = SCNMaterial()
        material.lightingModel = .blinn
        material.diffuse.contents = UIColor(red: 0.86, green: 0.95, blue: 1, alpha: 1)
        material.specular.contents = UIColor.white
        material.shininess = 0.85
        material.emission.contents = UIColor(red: 0.16, green: 0.12, blue: 0.2, alpha: 1)
        material.transparency = 0.32
        material.writesToDepthBuffer = false
        material.isDoubleSided = false
        geometry?.materials = [material]
        return material
    }

    private static func shaded(_ geometry: SCNGeometry, _ tint: UInt) -> SCNGeometry {
        let material = SCNMaterial()
        material.diffuse.contents = UIColor(red: CGFloat((tint >> 16) & 255) / 255, green: CGFloat((tint >> 8) & 255) / 255,
                                            blue: CGFloat(tint & 255) / 255, alpha: 1)
        material.lightingModel = .physicallyBased
        material.roughness.contents = 0.6
        geometry.materials = [material]
        return geometry
    }
}
