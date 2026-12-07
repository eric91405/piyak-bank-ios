import Foundation
import SceneKit
import UIKit

/// What the home scene needs from whichever choreography runs the chick.
protocol PiyakLife: AnyObject {
    var currentActivity: String { get }
    func configure(working: Bool)
    @discardableResult func react() -> Bool
    /// A spoken request (말 걸기). `false` while another reaction is still playing
    /// or the scene is paused; the caller then only shows the line.
    @discardableResult func respond(to action: PiyakTalkAction, saying line: String) -> Bool
    /// A snack bought at the street stall, eaten where the chick stands. `false` while
    /// the scene is paused; the caller then only shows the snack's line.
    @discardableResult func eat(_ snack: Snack) -> Bool
    func stop()
    #if DEBUG
    func debugSnapshot() -> PiyakBehavior.DebugSnapshot
    #endif
}

extension PiyakLife {
    /// The stall is on the street only; the room has nothing to eat.
    @discardableResult func eat(_ snack: Snack) -> Bool { false }
}

extension PiyakBehavior: PiyakLife {
    @discardableResult
    func respond(to action: PiyakTalkAction, saying line: String) -> Bool {
        let activity: PiyakActivity = switch action {
        case .greet: .greet
        case .cheer: .celebrate
        case .dance: .dance
        case .read: .read
        case .water: .water
        case .stretch: .stretch
        case .lookAround: .lookAround
        case .nap: .nap
        case .comfort: .comfort
        }
        return respond(activity, saying: line)
    }
}

/// The outdoor walk: the chick strolls between the place's spots and does a small
/// pose at each. Same rules as the room: SceneKit owns the clock and every action
/// checks a generation token, so a mode change never lets an old walk continue.
final class PiyakOutdoorBehavior: PiyakLife {
    private struct RestPose {
        let node: SCNNode
        let position: SCNVector3
        let rotation: SCNVector3
        let scale: SCNVector3
        init(_ node: SCNNode) { self.node = node; position = node.position; rotation = node.eulerAngles; scale = node.scale }
        func restore() { node.position = position; node.eulerAngles = rotation; node.scale = scale }
    }

    private let scene: SCNScene
    private let stage: PiyakOutdoorStage
    private let chick: SCNNode
    private let rig: [String: SCNNode]
    private let rest: [RestPose]
    private let book: SCNNode
    private let wateringCan: SCNNode
    private let drops: [SCNNode]
    private let hearts: [SCNNode]
    /// Holds the snack being eaten; its model is swapped for each purchase.
    private let snackHolder = SCNNode()
    private let crumbs: [SCNNode]
    private let steam: [SCNNode]
    private var snackSteams = false
    private let stateLock = NSRecursiveLock()
    private var working: Bool?
    private var generation: UInt64 = 0
    private var reactionSequence: UInt64 = 0
    private var isReacting = false
    private var activeSpot: PiyakOutdoorSpot?
    private var activity = ""
    private let announce: (String) -> Void

    init(stage: PiyakOutdoorStage, announce: @escaping (String) -> Void) {
        self.stage = stage; scene = stage.scene; chick = stage.chick; self.announce = announce
        let names = ["bodyRig", "headRig", "eyes", "wing.left", "wing.right", "foot.left", "foot.right"]
        rig = Dictionary(uniqueKeysWithValues: names.compactMap { name in
            stage.chick.childNode(withName: name, recursively: true).map { (name, $0) }
        })
        rest = rig.values.map(RestPose.init)
        book = Self.makeBook(); book.isHidden = true; chick.addChildNode(book)
        wateringCan = Self.makeWateringCan(); wateringCan.isHidden = true; chick.addChildNode(wateringCan)
        drops = (0..<6).map { _ in
            let drop = Self.sphere(0.025, 0x8CD7EB)
            drop.scale = SCNVector3(0.8, 1.4, 0.8); drop.isHidden = true
            return drop
        }
        drops.forEach(chick.addChildNode)
        hearts = (0..<2).map { _ in PiyakBehavior.makeHeart() }
        crumbs = (0..<9).map { _ in Self.sphere(0.03, 0xE0A04E) }
        steam = (0..<3).map { _ in
            let puff = Self.sphere(0.06, 0xFFFFFF)
            puff.geometry?.firstMaterial?.lightingModel = .constant
            return puff
        }
        for prop in hearts + crumbs + steam + [snackHolder] {
            prop.isHidden = true
            stage.chick.addChildNode(prop)
        }
    }

    var currentActivity: String {
        stateLock.lock(); defer { stateLock.unlock() }
        return activity
    }

    func configure(working: Bool) {
        stateLock.lock(); defer { stateLock.unlock() }
        guard self.working != working else { return }
        self.working = working
        isReacting = false
        generation &+= 1
        let token = generation
        scene.rootNode.removeAction(forKey: "piyak.life")
        neutral()
        activeSpot = nil
        scene.rootNode.runAction(.sequence(routine(from: point, working: working, token: token)), forKey: "piyak.life")
    }

    @discardableResult
    func react() -> Bool {
        stateLock.lock(); defer { stateLock.unlock() }
        let pose: PiyakOutdoorSpot.Pose = reactionSequence.isMultiple(of: 2) ? .greet : .cheer
        guard play(pose, saying: pose == .greet ? "반가워! 같이 산책하자" : "같이 놀아 주니 신나!",
                   duration: pose == .greet ? 2.4 : 2.8) else { return false }
        reactionSequence &+= 1
        return true
    }

    /// Spoken requests play right where the chick stands, facing the viewer.
    @discardableResult
    func respond(to action: PiyakTalkAction, saying line: String) -> Bool {
        stateLock.lock(); defer { stateLock.unlock() }
        let (pose, duration): (PiyakOutdoorSpot.Pose, TimeInterval) = switch action {
        case .greet: (.greet, 2.4)
        case .cheer: (.cheer, 2.8)
        case .dance: (.dance, 4.2)
        case .read: (.read, 5)
        case .water: (.water, 4.5)
        case .stretch: (.stretch, 3.5)
        case .lookAround: (.lookAround, 3.5)
        case .nap: (.rest, 6)
        case .comfort: (.comfort, 4.2)
        }
        return play(pose, saying: line, duration: duration)
    }

    /// Bites at these moments of the eating pose; the snack loses a piece at each.
    private static let bites: [Double] = [1.0, 1.85, 2.7]
    private static let eatDuration: TimeInterval = 5.2

    /// A bought snack is eaten at once, even over a greeting still playing: it was paid
    /// for, and the walk resumes from where it ends, as after any reaction.
    @discardableResult
    func eat(_ snack: Snack) -> Bool {
        stateLock.lock(); defer { stateLock.unlock() }
        guard let working, !scene.isPaused, !scene.rootNode.isPaused,
              scene.rootNode.action(forKey: "piyak.life") != nil else { return false }
        generation &+= 1
        let token = generation
        scene.rootNode.removeAction(forKey: "piyak.life")
        neutral()
        activeSpot = nil
        isReacting = true
        snackHolder.childNodes.forEach { $0.removeFromParentNode() }
        snackHolder.addChildNode(PiyakSnackModel.make(snack.id))
        let look = PiyakSnackModel.look(snack.id)
        crumbs.forEach { $0.geometry?.firstMaterial?.diffuse.contents = Self.uiColor(look.crumb) }
        snackSteams = look.steams
        let here = point
        let towardCamera = Float(atan2(Double(stage.camera.node.simdWorldPosition.x - here.x),
                                       Double(stage.camera.node.simdWorldPosition.z - here.y)))
        let duration = Self.eatDuration
        var actions: [SCNAction] = [
            turn(toward: towardCamera, token: token),
            announcement(snack.line, token: token),
            pose(duration: duration, token: token) { behavior, t in behavior.performEat(t, duration: duration) },
            event(token: token) { behavior in
                behavior.neutral()
                behavior.moveChick(to: here)
            },
            .wait(duration: 0.6),
            event(token: token) { $0.isReacting = false },
        ]
        actions += routine(from: here, working: working, token: token)
        scene.rootNode.runAction(.sequence(actions), forKey: "piyak.life")
        return true
    }

    /// Holds the snack up in both wings, takes three bites with crumbs flying, then a
    /// happy wiggle with squinting eyes and hearts. Call with the state lock held.
    private func performEat(_ t: Double, duration: Double) {
        neutral()
        blink(t)
        let lastBite = Self.bites[Self.bites.count - 1]
        let envelope = min(Self.smooth(t / 0.5), Self.smooth((duration - t) / 0.5))
        // Wings come up to hold the snack and go down once it is gone.
        let holding = min(Self.smooth(t / 0.4), Self.smooth((lastBite + 0.5 - t) / 0.4))
        rig["wing.left"]?.eulerAngles.x = SCNFloat(-1.05 * holding)
        rig["wing.right"]?.eulerAngles.x = SCNFloat(-1.05 * holding)
        // A quick nod down to the snack for each bite, then back up to chew.
        var nod = 0.0
        var eaten = 0
        for bite in Self.bites {
            let d = t - bite
            if d >= 0 { eaten += 1 }
            if d > -0.16, d < 0.32 { nod = max(nod, d < 0 ? Self.smooth((d + 0.16) / 0.16) : 1 - Self.smooth(d / 0.32)) }
        }
        let chewing = t > Self.bites[0] && t < lastBite + 0.6 ? sin(t * 22) * 0.025 : 0
        rig["headRig"]?.eulerAngles.x = SCNFloat(0.07 * holding + 0.22 * nod + chewing)
        // The snack pops into the wings, then gets smaller at every bite.
        let appear = Self.smooth((t - 0.1) / 0.35)
        let pop = appear * (1 + 0.3 * sin(appear * .pi))
        let left = [1.0, 0.72, 0.45, 0][min(eaten, 3)]
        snackHolder.isHidden = appear < 0.02 || left == 0
        let size = SCNFloat(pop * left * 1.6)
        snackHolder.scale = SCNVector3(size, size, size)
        snackHolder.position = SCNVector3(0, SCNFloat(1.04 + 0.06 * nod), 1.02)
        // Crumbs: three from each bite, thrown out and falling.
        for (i, crumb) in crumbs.enumerated() {
            let d = t - Self.bites[i % Self.bites.count]
            guard d >= 0, d < 0.7 else { crumb.isHidden = true; continue }
            let spread = Double(i / Self.bites.count) - 1
            crumb.isHidden = false
            crumb.position = SCNVector3(SCNFloat(spread * 0.32 * d + 0.03 * spread), SCNFloat(1.18 + 0.5 * d - 2.6 * d * d),
                                        SCNFloat(1.05 + 0.25 * d))
            crumb.opacity = CGFloat(1 - d / 0.7)
        }
        // Hot snacks steam while they are held.
        for (i, puff) in steam.enumerated() {
            let phase = (t * 0.8 + Double(i) / Double(steam.count)).truncatingRemainder(dividingBy: 1)
            puff.isHidden = !snackSteams || t < 0.35 || t > lastBite
            puff.position = SCNVector3(SCNFloat(sin(phase * 5 + Double(i)) * 0.05), SCNFloat(1.25 + phase * 0.45), 1.0)
            let grow = SCNFloat(0.6 + phase * 0.9)
            puff.scale = SCNVector3(grow, grow, grow)
            puff.opacity = CGFloat(sin(phase * .pi) * 0.55 * holding)
        }
        // Afterwards: a happy wiggle with squinting eyes, wings flapping, and hearts.
        let happy = Self.smooth((t - lastBite - 0.45) / 0.4) * envelope
        guard happy > 0 else { return }
        rig["bodyRig"]?.eulerAngles.z = SCNFloat(sin(t * 9) * 0.06 * happy)
        rig["headRig"]?.eulerAngles.z = SCNFloat(sin(t * 9 + 0.6) * 0.1 * happy)
        rig["eyes"]?.scale.y *= SCNFloat(1 - 0.7 * happy)
        let flap = (0.55 + sin(t * 14) * 0.25) * happy
        rig["wing.right"]?.eulerAngles.z += SCNFloat(flap)
        rig["wing.left"]?.eulerAngles.z -= SCNFloat(flap)
        let start = lastBite + 0.45
        for (i, heart) in hearts.enumerated() {
            let p = min(1, max(0, (t - start - Double(i) * 0.3) / 1.4))
            heart.isHidden = p <= 0 || p >= 1
            heart.position = SCNVector3(SCNFloat(i == 0 ? -1.0 : 1.0), SCNFloat(1.9 + p * 0.7), 0.25)
            let grow = SCNFloat(0.9 + 0.35 * sin(p * .pi))
            heart.scale = SCNVector3(grow, grow, grow * 0.75)
            heart.opacity = CGFloat(sin(p * .pi) * envelope)
        }
    }

    /// One reaction at a time, then back to the walk from where it ended.
    /// Call with the state lock held.
    private func play(_ pose: PiyakOutdoorSpot.Pose, saying label: String, duration: TimeInterval) -> Bool {
        guard let working, !isReacting, !scene.isPaused, !scene.rootNode.isPaused,
              scene.rootNode.action(forKey: "piyak.life") != nil else { return false }
        generation &+= 1
        let token = generation
        scene.rootNode.removeAction(forKey: "piyak.life")
        neutral()
        activeSpot = nil
        isReacting = true
        let here = point
        let towardCamera = Float(atan2(Double(stage.camera.node.simdWorldPosition.x - here.x),
                                       Double(stage.camera.node.simdWorldPosition.z - here.y)))
        var actions = visit(PiyakOutdoorSpot(label: label, x: here.x, z: here.y, facing: towardCamera,
                                             pose: pose, duration: duration), token: token)
        actions.append(.wait(duration: 0.6))
        actions.append(event(token: token) { $0.isReacting = false })
        actions += routine(from: here, working: working, token: token)
        scene.rootNode.runAction(.sequence(actions), forKey: "piyak.life")
        return true
    }

    func stop() {
        stateLock.lock(); defer { stateLock.unlock() }
        generation &+= 1
        scene.rootNode.removeAction(forKey: "piyak.life")
        working = nil; isReacting = false; activeSpot = nil; activity = ""
        neutral()
        moveChick(to: stage.home)
        chick.eulerAngles.y = SCNFloat(stage.homeYaw)
    }

    #if DEBUG
    func debugSnapshot() -> PiyakBehavior.DebugSnapshot {
        stateLock.lock(); defer { stateLock.unlock() }
        return PiyakBehavior.DebugSnapshot(
            generation: generation, working: working, activity: activity, visit: activeSpot?.label,
            dismounting: false, position: [Double(chick.position.x), Double(chick.position.y), Double(chick.position.z)],
            heading: Double(chick.eulerAngles.y), leftFootHeight: Double(rig["foot.left"]?.position.y ?? 0),
            rightFootHeight: Double(rig["foot.right"]?.position.y ?? 0), bookVisible: !book.isHidden,
            wateringCanVisible: !wateringCan.isHidden, reacting: isReacting, reaction: nil)
    }
    #endif

    // MARK: - Routine

    private var point: SIMD2<Float> { SIMD2(Float(chick.position.x), Float(chick.position.z)) }

    private func routine(from start: SIMD2<Float>, working: Bool, token: UInt64) -> [SCNAction] {
        let spots = stage.spots
        guard !spots.isEmpty else { return [] }
        // Waypoints are never a resting place, so restart at a real stop.
        // Resume at the spot nearest to where the chick stands, then keep the loop order.
        let nearest = spots.indices.filter { spots[$0].pose != .pass }.min { simd_distance(SIMD2(spots[$0].x, spots[$0].z), start) <
                                          simd_distance(SIMD2(spots[$1].x, spots[$1].z), start) } ?? 0
        let ordered = Array(spots[nearest...] + spots[..<nearest])
        var actions = walk(from: start, to: SIMD2(ordered[0].x, ordered[0].z), working: working, token: token)
        var loop: [SCNAction] = []
        var cursor = SIMD2(ordered[0].x, ordered[0].z)
        for spot in ordered {
            let target = SIMD2(spot.x, spot.z)
            loop += walk(from: cursor, to: target, working: working, token: token)
            if spot.pose != .pass { loop += visit(spot, token: token) }
            cursor = target
        }
        loop += walk(from: cursor, to: SIMD2(ordered[0].x, ordered[0].z), working: working, token: token)
        actions.append(.repeatForever(.sequence(loop)))
        return actions
    }

    private func visit(_ spot: PiyakOutdoorSpot, token: UInt64) -> [SCNAction] {
        [turn(toward: spot.facing, token: token),
         event(token: token) { $0.activeSpot = spot },
         announcement(spot.label, token: token),
         pose(duration: spot.duration, token: token) { behavior, elapsed in behavior.perform(spot, elapsed: elapsed) },
         event(token: token) { behavior in
             behavior.neutral()
             behavior.moveChick(to: SIMD2(spot.x, spot.z))
             behavior.activeSpot = nil
         }]
    }

    private func walk(from start: SIMD2<Float>, to end: SIMD2<Float>, working: Bool, token: UInt64) -> [SCNAction] {
        let distance = Double(simd_distance(start, end))
        guard distance > 0.03 else { return [] }
        let duration = max(0.8, distance / (working ? 1.05 : 0.9))
        let heading = Float(atan2(Double(end.x - start.x), Double(end.y - start.y)))
        return [
            turn(toward: heading, token: token),
            announcement(stage.walkLabel, token: token),
            pose(duration: duration, token: token) { behavior, t in
                let progress = Float(min(1, t / duration))
                behavior.neutral()
                behavior.moveChick(to: start + (end - start) * progress)
                let envelope = min(Self.smooth(t / 0.2), Self.smooth((duration - t) / 0.2))
                let gait = sin(t * .pi * 2 / 0.56) * envelope
                behavior.rig["foot.left"]?.position.y += SCNFloat(max(0, gait) * 0.12)
                behavior.rig["foot.right"]?.position.y += SCNFloat(max(0, -gait) * 0.12)
                behavior.rig["foot.left"]?.eulerAngles.x = SCNFloat(max(0, gait) * 0.25)
                behavior.rig["foot.right"]?.eulerAngles.x = SCNFloat(max(0, -gait) * 0.25)
                behavior.rig["bodyRig"]?.eulerAngles.z = SCNFloat(gait * 0.065)
                behavior.rig["headRig"]?.eulerAngles.z = SCNFloat(-gait * 0.035)
                behavior.rig["wing.left"]?.eulerAngles.x = SCNFloat(gait * 0.32)
                behavior.rig["wing.right"]?.eulerAngles.x = SCNFloat(-gait * 0.32)
                behavior.blink(t)
            },
            event(token: token) { behavior in
                behavior.neutral()
                behavior.moveChick(to: end)
            }
        ]
    }

    private func turn(toward target: Float, token: UInt64) -> SCNAction {
        var start = 0.0
        return .sequence([
            event(token: token) { behavior in
                behavior.neutral()
                start = Double(behavior.chick.eulerAngles.y)
            },
            pose(duration: 0.42, token: token) { behavior, time in
                behavior.chick.eulerAngles.y = SCNFloat(start + Self.angleDifference(start, Double(target)) * Self.smooth(time / 0.42))
            },
            event(token: token) { $0.chick.eulerAngles.y = SCNFloat(target) }
        ])
    }

    private func moveChick(to p: SIMD2<Float>) {
        chick.position = SCNVector3(SCNFloat(p.x), SCNFloat(stage.ground(p.x, p.y) + 0.02), SCNFloat(p.y))
    }

    // MARK: - Poses

    private func neutral() {
        rest.forEach { $0.restore() }
        book.isHidden = true; wateringCan.isHidden = true
        drops.forEach { $0.isHidden = true }
        hearts.forEach { $0.isHidden = true }
        snackHolder.isHidden = true
        crumbs.forEach { $0.isHidden = true }
        steam.forEach { $0.isHidden = true }
    }

    private func perform(_ spot: PiyakOutdoorSpot, elapsed t: Double) {
        neutral()
        let envelope = min(Self.smooth(t / 0.6), Self.smooth((spot.duration - t) / 0.6))
        let sway = sin(t * 2.2) * envelope
        rig["headRig"]?.eulerAngles.y = SCNFloat(sway * 0.045)
        blink(t)
        switch spot.pose {
        case .greet:
            rig["wing.right"]?.eulerAngles.z += SCNFloat((1.6 + sin(t * 7) * 0.25) * envelope)
            rig["headRig"]?.eulerAngles.z = SCNFloat(-0.12 * envelope)
        case .cheer:
            let flutter = sin(t * 13) * 0.28
            rig["wing.right"]?.eulerAngles.z += SCNFloat((1.4 + flutter) * envelope)
            rig["wing.left"]?.eulerAngles.z -= SCNFloat((1.4 + flutter) * envelope)
            rig["headRig"]?.eulerAngles.z = SCNFloat(sin(t * 5) * 0.13 * envelope)
            rig["headRig"]?.eulerAngles.x = SCNFloat(-0.07 * envelope)
            rig["bodyRig"]?.eulerAngles.z = SCNFloat(sin(t * 5) * 0.035 * envelope)
        case .lookAround:
            rig["headRig"]?.eulerAngles.y = SCNFloat(sin(t * 1.35) * 0.32 * envelope)
        case .stretch:
            rig["wing.right"]?.eulerAngles.z += SCNFloat(1.9 * envelope)
            rig["wing.left"]?.eulerAngles.z -= SCNFloat(1.9 * envelope)
            rig["headRig"]?.eulerAngles.x = SCNFloat(-0.14 * envelope)
            rig["bodyRig"]?.scale.y *= SCNFloat(1 + 0.025 * envelope)
        case .water:
            wateringCan.isHidden = envelope < 0.05
            wateringCan.eulerAngles.x = SCNFloat(0.18 + 0.12 * envelope)
            rig["wing.right"]?.eulerAngles.x = SCNFloat(-1.2 * envelope)
            rig["wing.right"]?.eulerAngles.z -= SCNFloat(0.4 * envelope)
            rig["headRig"]?.eulerAngles.x = SCNFloat(0.1 * envelope)
            for (i, drop) in drops.enumerated() {
                let phase = (t * 1.5 + Double(i) / Double(drops.count)).truncatingRemainder(dividingBy: 1)
                drop.isHidden = envelope < 0.5
                drop.position = SCNVector3(0.3, SCNFloat(0.92 - phase * 0.48), SCNFloat(1.04 + phase * 0.07))
                drop.opacity = CGFloat((1 - phase) * 0.85)
            }
        case .read:
            book.isHidden = envelope < 0.05
            book.eulerAngles.x = SCNFloat(-0.38 + sin(t * 0.85) * 0.025)
            rig["wing.left"]?.eulerAngles.x = SCNFloat(-1.1 * envelope)
            rig["wing.right"]?.eulerAngles.x = SCNFloat(-1.1 * envelope)
            rig["headRig"]?.eulerAngles.x = SCNFloat((0.15 + sin(t * 1.3) * 0.04) * envelope)
            if let page = book.childNode(withName: "book.page", recursively: false) {
                page.eulerAngles.z = SCNFloat(-0.12 + sin(max(0, t - 2) * 0.85) * 0.20)
            }
        case .inspect:
            rig["headRig"]?.eulerAngles.z = SCNFloat(sway * 0.16)
            rig["headRig"]?.eulerAngles.x = SCNFloat((0.08 + sin(t * 1.6) * 0.05) * envelope)
            rig["wing.right"]?.eulerAngles.z += SCNFloat(max(0, sway) * 0.3)
        case .pass:
            break
        case .dance:
            PiyakBehavior.perform(.dance, rig: rig, hearts: hearts, elapsed: t, duration: spot.duration, envelope: envelope)
        case .comfort:
            PiyakBehavior.perform(.comfort, rig: rig, hearts: hearts, elapsed: t, duration: spot.duration, envelope: envelope)
        case .rest:
            let p = min(Self.smooth(t / 1.0), Self.smooth((spot.duration - t) / 1.0))
            rig["foot.left"]?.eulerAngles.x = SCNFloat(-0.7 * p)
            rig["foot.right"]?.eulerAngles.x = SCNFloat(-0.7 * p)
            rig["foot.left"]?.position.z += SCNFloat(0.14 * p)
            rig["foot.right"]?.position.z += SCNFloat(0.14 * p)
            rig["bodyRig"]?.scale.y *= SCNFloat(1 - 0.15 * p)
            rig["bodyRig"]?.position.y -= SCNFloat(0.06 * p)
            rig["headRig"]?.position.y -= SCNFloat(0.15 * p)
            rig["headRig"]?.eulerAngles.z = SCNFloat(sin(t * 0.85) * 0.08 * envelope)
            if t > 2, t < spot.duration - 1.5 { rig["eyes"]?.scale.y *= 0.15 }
        }
    }

    private func blink(_ time: Double) {
        let phase = (time + 2.4).truncatingRemainder(dividingBy: 4.8)
        let closed = max(0, 1 - abs(phase - 2.7) / 0.11)
        rig["eyes"]?.scale.y *= SCNFloat(1 - 0.94 * closed)
    }

    // MARK: - Action helpers

    private func withState(_ token: UInt64, _ body: (PiyakOutdoorBehavior) -> Void) {
        stateLock.lock(); defer { stateLock.unlock() }
        guard generation == token else { return }
        body(self)
    }
    private func event(token: UInt64, _ body: @escaping (PiyakOutdoorBehavior) -> Void) -> SCNAction {
        .run { [weak self] _ in self?.withState(token, body) }
    }
    private func pose(duration: TimeInterval, token: UInt64,
                      _ body: @escaping (PiyakOutdoorBehavior, Double) -> Void) -> SCNAction {
        .customAction(duration: duration) { [weak self] _, time in
            self?.withState(token) { body($0, Double(time)) }
        }
    }
    private func announcement(_ label: String, token: UInt64) -> SCNAction {
        .run { [weak self] _ in
            guard let self else { return }
            self.stateLock.lock()
            let shouldAnnounce = self.generation == token && self.activity != label
            if shouldAnnounce { self.activity = label }
            self.stateLock.unlock()
            if shouldAnnounce { self.announce(label) }
        }
    }

    private static func smooth(_ x: Double) -> Double { let v = min(1, max(0, x)); return v * v * (3 - 2 * v) }
    private static func angleDifference(_ from: Double, _ to: Double) -> Double { atan2(sin(to - from), cos(to - from)) }

    // MARK: - Hand props (same look as the room's)

    private static func makeBook() -> SCNNode {
        let root = SCNNode(); root.position = SCNVector3(0, 0.96, 0.68)
        for side: SCNFloat in [-1, 1] {
            let half = SCNNode(); half.position.x = side * 0.16; half.eulerAngles.z = side * 0.14
            half.addChildNode(box(0.34, 0.035, 0.4, 0x718BBB))
            let pages = box(0.30, 0.055, 0.35, 0xFFF6DD); pages.position.y = 0.038; half.addChildNode(pages)
            if side > 0 { half.name = "book.page" }
            root.addChildNode(half)
        }
        return root
    }
    private static func makeWateringCan() -> SCNNode {
        let root = SCNNode(); root.position = SCNVector3(0.3, 1.02, 0.66)
        root.addChildNode(node(SCNCylinder(radius: 0.17, height: 0.25), 0x8BBAC7))
        let rim = node(SCNTorus(ringRadius: 0.15, pipeRadius: 0.022), 0xD6ECED); rim.position.y = 0.125; root.addChildNode(rim)
        let handle = node(SCNTorus(ringRadius: 0.17, pipeRadius: 0.026), 0x8BBAC7)
        handle.eulerAngles.x = .pi / 2; handle.position.z = -0.18; root.addChildNode(handle)
        let spout = node(SCNCone(topRadius: 0.04, bottomRadius: 0.055, height: 0.32), 0x8BBAC7)
        spout.eulerAngles.x = .pi / 2; spout.position = SCNVector3(0, 0.025, 0.24); root.addChildNode(spout)
        return root
    }
    private static func box(_ x: CGFloat, _ y: CGFloat, _ z: CGFloat, _ tint: UInt) -> SCNNode {
        node(SCNBox(width: x, height: y, length: z, chamferRadius: min(x, y, z) * 0.3), tint)
    }
    private static func sphere(_ radius: CGFloat, _ tint: UInt) -> SCNNode {
        let geometry = SCNSphere(radius: radius); geometry.segmentCount = 16; return node(geometry, tint)
    }
    private static func uiColor(_ tint: UInt) -> UIColor {
        UIColor(red: CGFloat((tint >> 16) & 255) / 255, green: CGFloat((tint >> 8) & 255) / 255,
                blue: CGFloat(tint & 255) / 255, alpha: 1)
    }
    private static func node(_ geometry: SCNGeometry, _ tint: UInt) -> SCNNode {
        let material = SCNMaterial()
        material.diffuse.contents = uiColor(tint)
        material.lightingModel = .physicallyBased; material.roughness.contents = 0.75
        geometry.materials = [material]; return SCNNode(geometry: geometry)
    }
}
