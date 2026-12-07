import Foundation
import SceneKit
#if canImport(UIKit)
import UIKit
private typealias RoomColor = UIColor
#else
import AppKit
private typealias RoomColor = NSColor
#endif

/// A small, bounded choreography: grounded footsteps, a clear walking aisle and equipped-object visits.
/// SceneKit owns the clock; no per-frame SwiftUI state or background timer keeps an offscreen room alive.
final class PiyakBehavior {
    private struct RestPose {
        let node: SCNNode
        let position: SCNVector3
        let rotation: SCNVector3
        let scale: SCNVector3
        init(_ node: SCNNode) { self.node = node; position = node.position; rotation = node.eulerAngles; scale = node.scale }
        func restore() { node.position = position; node.eulerAngles = rotation; node.scale = scale }
    }

    private let scene: SCNScene
    private let chick: SCNNode
    private let equipped: [String: String]
    private let layout: PiyakRoomLayout
    private let rig: [String: SCNNode]
    private let rest: [RestPose]
    private let movingProps: [RestPose]
    private let book: SCNNode
    private let wateringCan: SCNNode
    private let drops: [SCNNode]
    private let notes: [SCNNode]
    private let hearts: [SCNNode]
    /// The z's over a napping chick.
    private let snores: [SCNNode]
    // SwiftUI configures from the main thread while SceneKit samples actions on
    // its render thread. Pose changes and action generations must be serialized.
    private let stateLock = NSRecursiveLock()
    private var working: Bool?
    /// A paused shift spent at the room's bed or telescope (`layout.breakVisit`).
    private var resting = false
    private var generation: UInt64 = 0
    private var activeVisit: PiyakRoomVisit?
    private var dismountDestination: PiyakRoomPoint?
    private var reactionSequence: UInt64 = 0
    private var reactionActivity: PiyakActivity?
    private var isReacting = false
    private var activity = ""
    private let announce: (String) -> Void

    init?(scene: SCNScene, equipped: [String: String], layout: PiyakRoomLayout = .standard,
          announce: @escaping (String) -> Void) {
        guard let chick = scene.rootNode.childNode(withName: "piyak", recursively: false) else { return nil }
        self.scene = scene; self.chick = chick; self.equipped = equipped; self.layout = layout; self.announce = announce
        let names = ["bodyRig", "headRig", "eyes", "wing.left", "wing.right", "foot.left", "foot.right"]
        rig = Dictionary(uniqueKeysWithValues: names.compactMap { name in
            chick.childNode(withName: name, recursively: true).map { (name, $0) }
        })
        rest = rig.values.map(RestPose.init)
        var props: [RestPose] = []
        scene.rootNode.enumerateChildNodes { node, _ in
            if let name = node.name,
               ["plant.leaf", "puppy.tail", "piano.key", "balloon."].contains(where: name.hasPrefix) {
                props.append(RestPose(node))
            }
        }
        movingProps = props
        book = Self.makeBook(); book.isHidden = true; chick.addChildNode(book)
        wateringCan = Self.makeWateringCan(); wateringCan.isHidden = true; chick.addChildNode(wateringCan)
        drops = (0..<6).map { _ in
            let drop = Self.sphere(0.025, 0x8CD7EB)
            drop.scale = SCNVector3(0.8, 1.4, 0.8); drop.isHidden = true; chick.addChildNode(drop)
            return drop
        }
        notes = (0..<3).map { i in
            let text = SCNText(string: i.isMultiple(of: 2) ? "♪" : "♫", extrusionDepth: 0.015)
            text.font = .systemFont(ofSize: 1, weight: .semibold); text.flatness = 0.15
            let node = Self.node(text, 0xB696DA); node.scale = SCNVector3(0.18, 0.18, 0.18)
            node.isHidden = true; scene.rootNode.addChildNode(node); return node
        }
        hearts = (0..<2).map { _ in
            let heart = Self.makeHeart(); heart.isHidden = true; chick.addChildNode(heart); return heart
        }
        snores = (0..<3).map { i in
            let text = SCNText(string: i == 1 ? "z" : "Z", extrusionDepth: 0.02)
            text.font = .systemFont(ofSize: 1, weight: .heavy); text.flatness = 0.15
            let node = Self.node(text, 0x7B6FC6)
            node.constraints = [SCNBillboardConstraint()]
            node.isHidden = true; scene.rootNode.addChildNode(node); return node
        }
    }

    var currentActivity: String {
        stateLock.lock(); defer { stateLock.unlock() }
        return activity
    }

    func configure(working: Bool) { configure(working: working, onBreak: false) }

    /// A paused shift sends the chick to the room's bed or telescope, if it has one.
    func configure(working: Bool, onBreak: Bool) {
        stateLock.lock(); defer { stateLock.unlock() }
        let resting = onBreak && layout.breakVisit != nil
        guard self.working != working || self.resting != resting else { return }
        self.working = working
        self.resting = resting
        isReacting = false
        reactionActivity = nil
        generation &+= 1
        let token = generation
        scene.rootNode.removeAction(forKey: "piyak.life")
        neutral()
        // A mode switch may arrive midway through sitting, including a previous
        // interrupted dismount. Preserve its floor waypoint until fully off the
        // sofa; never project a seated position straight down through the cushion.
        let floorPoint = dismountDestination ?? (activeVisit?.activity == .rest ? activeVisit?.point : nil)
        activeVisit = nil
        var actions: [SCNAction] = []
        var routeStart = point
        if let floorPoint, abs(chick.position.y) > 0.001 || point.distance(to: floorPoint) > 0.025 {
            dismountDestination = floorPoint
            actions += dismount(to: floorPoint, token: token)
            routeStart = floorPoint
        } else {
            dismountDestination = nil
        }
        // First reach the standard starting point from the current pose, including after a mode change.
        actions += life(from: routeStart, working: working, token: token)
        scene.rootNode.runAction(.sequence(actions), forKey: "piyak.life")
    }

    /// Accept only one touch choreography at a time. The same SceneKit action
    /// owns its acknowledgement, safe travel, interaction, cooldown and return
    /// to the routine; no extra timer or independently running action is added.
    @discardableResult
    func react() -> Bool {
        stateLock.lock(); defer { stateLock.unlock() }
        guard var reaction = interrupt() else { return false }
        let selected = PiyakActivityPlan.reaction(equipped: equipped, working: reaction.working,
                                                  sequence: reactionSequence, at: reaction.start, layout: layout)
        reactionSequence &+= 1
        reactionActivity = selected.activity
        if selected.activity != .greet && selected.activity != .celebrate {
            // Acknowledge immediately where the chick is standing before the
            // longer walk to an object. Never teleport across room furniture.
            let hello = PiyakRoomVisit(activity: .greet, point: reaction.start,
                                       facing: .init(x: 2, z: 6), duration: 1.4)
            reaction.actions += visit(hello, token: reaction.token)
        }
        reaction.actions += travel(from: reaction.start, to: selected.point, working: reaction.working, token: reaction.token)
        reaction.actions += visit(selected, token: reaction.token)
        finish(reaction, at: selected.point)
        return true
    }

    /// A spoken request (말 걸기): the same one-at-a-time rules as a touch, but the
    /// activity and the chick's line come from the request. The line stays up
    /// while the chick walks to the plant, bookshelf or sofa and while it acts.
    @discardableResult
    func respond(_ activity: PiyakActivity, saying line: String) -> Bool {
        stateLock.lock(); defer { stateLock.unlock() }
        guard var reaction = interrupt() else { return false }
        let selected = PiyakActivityPlan.request(activity, equipped: equipped, working: reaction.working,
                                                 at: reaction.start, layout: layout)
        reactionActivity = selected.activity
        reaction.actions += travel(from: reaction.start, to: selected.point, working: reaction.working,
                                   label: line, token: reaction.token)
        reaction.actions += visit(selected, label: line, token: reaction.token)
        finish(reaction, at: selected.point)
        return true
    }

    /// 갈 곳: walks over a little faster than the stroll, turns to the spot, says what it is
    /// there for and looks it over while the spot opens; or, after a purchase, cheers at it.
    @discardableResult
    func go(to spot: PiyakSpot, admire: Bool, arrived: @escaping () -> Void) -> Bool {
        stateLock.lock(); defer { stateLock.unlock() }
        guard let stand = layout.stand(at: spot.kind), var reaction = interrupt(force: true) else { return false }
        reactionActivity = nil
        let token = reaction.token
        reaction.actions += travel(from: reaction.start, to: stand.point, working: reaction.working,
                                   label: spot.walkLabel, hurry: true, token: token)
        if admire {
            // Beside the new piece, turned to the viewer so the joy shows on its face.
            let viewer = PiyakRoomPoint(x: stand.point.x + 1.85, z: stand.point.z + 5.55)
            let cheer = PiyakRoomVisit(activity: .celebrate, point: stand.point, facing: viewer, duration: 3)
            reaction.actions += visit(cheer, label: "새로 들인 게 마음에 쏙 들어!", token: token)
        } else {
            let look = PiyakRoomVisit(activity: .inspect, point: stand.point, facing: stand.facing, duration: 3.2)
            var actions = visit(look, label: spot.arrival, token: token)
            // After the turn and the line: the spot opens while the chick looks it over.
            actions.insert(event(token: token) { _ in arrived() }, at: 3)
            reaction.actions += actions
        }
        finish(reaction, at: stand.point)
        return true
    }

    /// The room's bed or telescope (`layout.breakVisit`, the nap or the stargazing), picked
    /// on the home screen (갈 곳): the chick spends `seconds` there, as on a break, and then
    /// goes back to its walk. `false` when the room has neither, or the scene is paused.
    @discardableResult
    func spendBreakVisit(_ activity: PiyakActivity, for seconds: TimeInterval) -> Bool {
        stateLock.lock(); defer { stateLock.unlock() }
        guard var visit = layout.breakVisit, visit.activity == activity,
              var reaction = interrupt(force: true) else { return false }
        reactionActivity = nil
        visit.duration = seconds
        reaction.actions += travel(from: reaction.start, to: visit.point, working: reaction.working,
                                   label: visit.title, token: reaction.token)
        reaction.actions += self.visit(visit, token: reaction.token)
        finish(reaction, at: visit.point)
        return true
    }

    private struct Reaction {
        let working: Bool
        let token: UInt64
        let start: PiyakRoomPoint
        var actions: [SCNAction]
    }

    /// Stops the routine for a reaction; first gets safely off the sofa if needed.
    /// Call with the state lock held.
    private func interrupt(force: Bool = false) -> Reaction? {
        guard let working, force || !isReacting, !scene.isPaused, !scene.rootNode.isPaused,
              scene.rootNode.action(forKey: "piyak.life") != nil else { return nil }
        let floorPoint = dismountDestination ?? (activeVisit?.activity == .rest ? activeVisit?.point : nil)
        generation &+= 1
        let token = generation
        scene.rootNode.removeAction(forKey: "piyak.life")
        neutral()
        activeVisit = nil
        isReacting = true
        var actions: [SCNAction] = []
        var routeStart = point
        if let floorPoint, abs(chick.position.y) > 0.001 || point.distance(to: floorPoint) > 0.025 {
            dismountDestination = floorPoint
            actions += dismount(to: floorPoint, token: token)
            routeStart = floorPoint
        } else {
            dismountDestination = nil
        }
        return Reaction(working: working, token: token, start: routeStart, actions: actions)
    }

    private func finish(_ reaction: Reaction, at end: PiyakRoomPoint) {
        var actions = reaction.actions
        let token = reaction.token
        // This scene-clock cooldown pauses with the view. Rapid taps cannot
        // queue another reaction while a pose or the final settling is active.
        actions.append(.wait(duration: 0.6))
        actions.append(event(token: token) { behavior in
            behavior.isReacting = false
            behavior.reactionActivity = nil
        })
        actions += life(from: end, working: reaction.working, token: token)
        scene.rootNode.runAction(.sequence(actions), forKey: "piyak.life")
    }

    func stop() {
        stateLock.lock(); defer { stateLock.unlock() }
        generation &+= 1
        scene.rootNode.removeAction(forKey: "piyak.life")
        working = nil; resting = false
        isReacting = false; reactionActivity = nil
        activeVisit = nil; dismountDestination = nil; activity = ""
        neutral()
        chick.position = SCNVector3(SCNFloat(PiyakActivityPlan.home.x), 0, SCNFloat(PiyakActivityPlan.home.z))
        chick.eulerAngles.y = 0.18
    }

    private var point: PiyakRoomPoint { .init(x: Double(chick.position.x), z: Double(chick.position.z)) }

    /// The walk, or a paused shift at the bed or telescope. Call with the state lock held.
    private func life(from start: PiyakRoomPoint, working: Bool, token: UInt64) -> [SCNAction] {
        guard resting, let rest = layout.breakVisit else { return routine(from: start, working: working, token: token) }
        var actions = travel(from: start, to: rest.point, working: false, label: rest.title, token: token)
        // Now and then the chick gets up for a stretch, then settles in again.
        let stretch = PiyakRoomVisit(activity: .stretch, point: rest.point, facing: .init(x: 2, z: 6), duration: 3.5)
        actions.append(.repeatForever(.sequence(visit(rest, token: token) + visit(stretch, token: token))))
        return actions
    }

    private func routine(from start: PiyakRoomPoint, working: Bool, token: UInt64) -> [SCNAction] {
        var actions = travel(from: start, to: PiyakActivityPlan.home, working: working, token: token)
        var cursor = PiyakActivityPlan.home
        var loop: [SCNAction] = []
        for destination in PiyakActivityPlan.itinerary(equipped: equipped, working: working, layout: layout) {
            loop += travel(from: cursor, to: destination.point, working: working, token: token)
            loop += visit(destination, token: token)
            cursor = destination.point
        }
        loop += travel(from: cursor, to: PiyakActivityPlan.home, working: working, token: token)
        actions.append(.repeatForever(.sequence(loop)))
        return actions
    }

    private func visit(_ destination: PiyakRoomVisit, label: String? = nil, token: UInt64) -> [SCNAction] {
        [turn(toward: heading(from: destination.point, to: destination.facing), token: token),
         event(token: token) { $0.activeVisit = destination },
         announcement(label ?? destination.title, token: token),
         pose(duration: destination.duration, token: token) { behavior, elapsed in
             behavior.perform(destination, elapsed: elapsed)
         },
         event(token: token) { behavior in
             behavior.neutral()
             // Keep the endpoint exact even if the renderer skips the final
             // pose sample. A sofa visit already descends to this floor point.
             behavior.chick.position = SCNVector3(SCNFloat(destination.point.x), 0, SCNFloat(destination.point.z))
             behavior.activeVisit = nil
         }]
    }

    /// `hurry`: a brisker trot, for a spot picked on the home screen.
    private func travel(from: PiyakRoomPoint, to: PiyakRoomPoint, working: Bool,
                        label: String = "우리 방을 산책하는 중", hurry: Bool = false, token: UInt64) -> [SCNAction] {
        var current = from
        var actions: [SCNAction] = []
        let stride = hurry ? 0.42 : 0.56
        for destination in PiyakActivityPlan.route(from: from, to: to) {
            let start = current
            let duration = max(0.55, start.distance(to: destination) / (hurry ? 0.7 : working ? 0.42 : 0.36))
            actions.append(turn(toward: heading(from: start, to: destination), token: token))
            actions.append(announcement(label, token: token))
            actions.append(pose(duration: duration, token: token) { behavior, t in
                let progress = min(1, t / duration)
                behavior.neutral()
                behavior.chick.position = SCNVector3(SCNFloat(start.x + (destination.x - start.x) * progress), 0,
                                               SCNFloat(start.z + (destination.z - start.z) * progress))
                let envelope = min(Self.smooth(t / 0.18), Self.smooth((duration - t) / 0.18))
                let gait = sin(t * .pi * 2 / stride) * envelope
                // The root stays on the floor; alternate feet lift while the planted foot bears weight.
                behavior.rig["foot.left"]?.position.y += SCNFloat(max(0, gait) * 0.12)
                behavior.rig["foot.right"]?.position.y += SCNFloat(max(0, -gait) * 0.12)
                behavior.rig["foot.left"]?.eulerAngles.x = SCNFloat(max(0, gait) * 0.25)
                behavior.rig["foot.right"]?.eulerAngles.x = SCNFloat(max(0, -gait) * 0.25)
                behavior.rig["bodyRig"]?.eulerAngles.z = SCNFloat(gait * 0.065)
                behavior.rig["headRig"]?.eulerAngles.z = SCNFloat(-gait * 0.035)
                behavior.rig["wing.left"]?.eulerAngles.x = SCNFloat(gait * 0.32)
                behavior.rig["wing.right"]?.eulerAngles.x = SCNFloat(-gait * 0.32)
                behavior.blink(t)
            })
            actions.append(event(token: token) { behavior in
                behavior.neutral()
                behavior.chick.position = SCNVector3(SCNFloat(destination.x), 0, SCNFloat(destination.z))
            })
            current = destination
        }
        return actions
    }

    private func turn(toward target: Double, token: UInt64) -> SCNAction {
        // Read the starting heading at execution time, not while the itinerary is assembled.
        var start = 0.0
        return .sequence([
            event(token: token) { behavior in
                behavior.neutral()
                start = Double(behavior.chick.eulerAngles.y)
            },
            pose(duration: 0.42, token: token) { behavior, time in
                behavior.chick.eulerAngles.y = SCNFloat(start + Self.angleDifference(start, target) * Self.smooth(time / 0.42))
            },
            event(token: token) { $0.chick.eulerAngles.y = SCNFloat(target) }
        ])
    }

    private func dismount(to destination: PiyakRoomPoint, token: UInt64) -> [SCNAction] {
        let start = chick.position
        let startAngle = Double(chick.eulerAngles.y)
        let exitAngle = heading(from: point, to: destination)
        let duration = 0.9
        return [
            announcement("자리에서 사뿐히 내려오는 중", token: token),
            pose(duration: duration, token: token) { behavior, time in
                let p = Self.smooth(time / duration)
                behavior.neutral()
                behavior.chick.position = SCNVector3(
                    start.x + (SCNFloat(destination.x) - start.x) * SCNFloat(p),
                    start.y * SCNFloat(1 - p) + SCNFloat(sin(p * .pi) * 0.12),
                    start.z + (SCNFloat(destination.z) - start.z) * SCNFloat(p))
                behavior.chick.eulerAngles.y = SCNFloat(startAngle + Self.angleDifference(startAngle, exitAngle) * p)
            },
            event(token: token) { behavior in
                behavior.neutral()
                behavior.chick.position = SCNVector3(SCNFloat(destination.x), 0, SCNFloat(destination.z))
                behavior.dismountDestination = nil
            }
        ]
    }

    private func withState(_ token: UInt64, _ body: (PiyakBehavior) -> Void) {
        stateLock.lock(); defer { stateLock.unlock() }
        guard generation == token else { return }
        body(self)
    }

    private func event(token: UInt64, _ body: @escaping (PiyakBehavior) -> Void) -> SCNAction {
        .run { [weak self] _ in self?.withState(token, body) }
    }

    private func pose(duration: TimeInterval, token: UInt64,
                      _ body: @escaping (PiyakBehavior, Double) -> Void) -> SCNAction {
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
            // The UI delivery closure must hop to main itself. Never wait for
            // the main actor while holding the render-thread state lock.
            if shouldAnnounce { self.announce(label) }
        }
    }

    #if DEBUG
    struct DebugSnapshot: Codable {
        let generation: UInt64
        let working: Bool?
        let activity: String
        let visit: String?
        let dismounting: Bool
        let position: [Double]
        let heading: Double
        let leftFootHeight: Double
        let rightFootHeight: Double
        let bookVisible: Bool
        let wateringCanVisible: Bool
        let reacting: Bool
        let reaction: String?
    }

    /// Compile a renderer probe with -DDEBUG, advance that renderer's scene
    /// time, then sample here. No timer or debug animation path affects the app.
    func debugSnapshot() -> DebugSnapshot {
        stateLock.lock(); defer { stateLock.unlock() }
        return DebugSnapshot(generation: generation, working: working, activity: activity,
            visit: activeVisit?.activity.rawValue, dismounting: dismountDestination != nil,
            position: [Double(chick.position.x), Double(chick.position.y), Double(chick.position.z)],
            heading: Double(chick.eulerAngles.y), leftFootHeight: Double(rig["foot.left"]?.position.y ?? 0),
            rightFootHeight: Double(rig["foot.right"]?.position.y ?? 0), bookVisible: !book.isHidden,
            wateringCanVisible: !wateringCan.isHidden, reacting: isReacting,
            reaction: reactionActivity?.rawValue)
    }
    #endif

    private func neutral() {
        rest.forEach { $0.restore() }; movingProps.forEach { $0.restore() }
        book.isHidden = true; wateringCan.isHidden = true
        drops.forEach { $0.isHidden = true }; notes.forEach { $0.isHidden = true }
        hearts.forEach { $0.isHidden = true }; snores.forEach { $0.isHidden = true }
    }

    private func perform(_ visit: PiyakRoomVisit, elapsed t: Double) {
        neutral()
        let envelope = min(Self.smooth(t / 0.6), Self.smooth((visit.duration - t) / 0.6))
        let sway = sin(t * 2.2) * envelope
        rig["headRig"]?.eulerAngles.y = SCNFloat(sway * 0.045)
        blink(t)
        switch visit.activity {
        case .greet:
            rig["wing.right"]?.eulerAngles.z += SCNFloat((1.6 + sin(t * 7) * 0.25) * envelope)
            rig["headRig"]?.eulerAngles.z = SCNFloat(-0.12 * envelope)
        case .celebrate:
            // The root and feet remain planted; express joy through the rig
            // rather than bringing back the old floating/bobbing animation.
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
            animateProps(prefix: "plant.leaf", angle: sway * 0.06)
        case .read:
            book.isHidden = envelope < 0.05
            book.eulerAngles.x = SCNFloat(-0.38 + sin(t * 0.85) * 0.025)
            rig["wing.left"]?.eulerAngles.x = SCNFloat(-1.1 * envelope)
            rig["wing.right"]?.eulerAngles.x = SCNFloat(-1.1 * envelope)
            rig["headRig"]?.eulerAngles.x = SCNFloat((0.15 + sin(t * 1.3) * 0.04) * envelope)
            if let page = book.childNode(withName: "book.page", recursively: false) {
                page.eulerAngles.z = SCNFloat(-0.12 + sin(max(0, t - 2) * 0.85) * 0.20)
            }
        case .work, .piano:
            rig["wing.left"]?.eulerAngles.x = SCNFloat((-1.2 + sin(t * 7) * 0.17) * envelope)
            rig["wing.right"]?.eulerAngles.x = SCNFloat((-1.2 + cos(t * 7) * 0.17) * envelope)
            rig["headRig"]?.eulerAngles.x = SCNFloat((0.12 + sin(t * 3) * 0.035) * envelope)
            if visit.activity == .piano {
                for (i, pose) in movingProps.enumerated() where pose.node.name?.hasPrefix("piano.key") == true {
                    pose.node.position.y -= SCNFloat(max(0, sin(t * 7 + Double(i))) * 0.018 * envelope)
                }
                for (i, note) in notes.enumerated() {
                    let p = (t * 0.4 + Double(i) / 3).truncatingRemainder(dividingBy: 1)
                    note.isHidden = envelope < 0.2
                    note.position = SCNVector3(SCNFloat(layout.furniture.x - 0.35 + Double(i) * 0.32), SCNFloat(1.4 + p * 0.55),
                                               SCNFloat(layout.furniture.z + 0.2))
                    note.opacity = CGFloat(sin(p * .pi) * envelope)
                }
            }
        case .rest:
            if let seat = scene.rootNode.childNode(withName: visit.seat ?? "interaction.seat", recursively: true) {
                let destination = seat.convertPosition(SCNVector3Zero, to: scene.rootNode)
                let enter = Self.smooth(t / 1.25), leave = Self.smooth((visit.duration - t) / 1.25)
                let p = min(enter, leave)
                chick.position = SCNVector3(SCNFloat(visit.point.x) + (destination.x - SCNFloat(visit.point.x)) * SCNFloat(p),
                                           destination.y * SCNFloat(p) + SCNFloat(sin(p * .pi) * 0.1),
                                           SCNFloat(visit.point.z) + (destination.z - SCNFloat(visit.point.z)) * SCNFloat(p))
                let startAngle = heading(from: visit.point, to: visit.facing)
                chick.eulerAngles.y = SCNFloat(startAngle + Self.angleDifference(startAngle, 0.18) * p)
                rig["foot.left"]?.eulerAngles.x = SCNFloat(-0.7 * p)
                rig["foot.right"]?.eulerAngles.x = SCNFloat(-0.7 * p)
                rig["foot.left"]?.position.z += SCNFloat(0.14 * p)
                rig["foot.right"]?.position.z += SCNFloat(0.14 * p)
                rig["bodyRig"]?.scale.y *= SCNFloat(1 - 0.15 * p)
                rig["bodyRig"]?.position.y -= SCNFloat(0.06 * p)
                rig["headRig"]?.position.y -= SCNFloat(0.15 * p)
                rig["headRig"]?.eulerAngles.z = SCNFloat(sin(t * 0.85) * 0.08 * envelope)
                if t > 2, t < visit.duration - 1.5 { rig["eyes"]?.scale.y *= 0.15 }
                if visit.dozes {
                    // Rising from above the hat brim, up and to the side, growing as they go.
                    let asleep = Self.smooth((t - 2.4) / 0.8) * Self.smooth((visit.duration - 1.6 - t) / 0.4)
                    for (i, snore) in snores.enumerated() {
                        let q = (t * 0.32 + Double(i) / 3).truncatingRemainder(dividingBy: 1)
                        let size = SCNFloat(0.2 + q * 0.16)
                        snore.isHidden = asleep < 0.02
                        snore.scale = SCNVector3(size, size, size)
                        snore.position = SCNVector3(destination.x + SCNFloat(0.34 + q * 0.34 + sin(q * 6 + Double(i)) * 0.05),
                                                    destination.y + SCNFloat(1.3 + q * 0.62), destination.z + 0.1)
                        snore.opacity = CGFloat(sin(q * .pi) * asleep)
                    }
                }
            }
        case .pet:
            rig["wing.right"]?.eulerAngles.x = SCNFloat((-0.85 + sin(t * 4) * 0.14) * envelope)
            rig["headRig"]?.eulerAngles.x = SCNFloat(0.16 * envelope)
            animateProps(prefix: "puppy.tail", angle: sin(t * 10) * 0.5 * envelope)
        case .play:
            rig["wing.right"]?.eulerAngles.x = SCNFloat((-0.75 + sin(t * 3) * 0.28) * envelope)
            rig["headRig"]?.eulerAngles.z = SCNFloat(sway * 0.1)
            animateProps(prefix: "balloon.", angle: sin(t * 2) * 0.08 * envelope)
        case .tidy:
            rig["wing.left"]?.eulerAngles.x = SCNFloat((-0.9 + sin(t * 3.5) * 0.16) * envelope)
            rig["wing.right"]?.eulerAngles.x = SCNFloat((-0.9 - sin(t * 3.5) * 0.16) * envelope)
            rig["headRig"]?.eulerAngles.x = SCNFloat(0.16 * envelope)
        case .stargaze:
            // Leans in to the eyepiece with a wing on the tube; now and then looks up
            // from it, then back.
            let look = max(0, sin(t * 0.7 - 1.2))
            rig["bodyRig"]?.eulerAngles.x = SCNFloat(0.08 * envelope)
            rig["headRig"]?.eulerAngles.x = SCNFloat((0.12 - look * 0.32) * envelope)
            rig["headRig"]?.eulerAngles.y = SCNFloat(look * 0.18 * envelope)
            rig["wing.right"]?.eulerAngles.x = SCNFloat((-1.05 + look * 0.25) * envelope)
            rig["wing.left"]?.eulerAngles.x = SCNFloat(-0.55 * envelope)
        case .watch, .inspect:
            rig["headRig"]?.eulerAngles.z = SCNFloat(sway * 0.16)
            rig["headRig"]?.eulerAngles.x = SCNFloat(-0.05 * envelope)
            rig["wing.right"]?.eulerAngles.z += SCNFloat(max(0, sway) * 0.3)
        case .dance, .comfort, .nap:
            Self.perform(visit.activity, rig: rig, hearts: hearts, elapsed: t, duration: visit.duration, envelope: envelope)
        }
    }

    /// Poses only played on request. Shared with the outdoor walk so both places move
    /// the same way; the root stays planted (no floating), like every other pose.
    static func perform(_ activity: PiyakActivity, rig: [String: SCNNode], hearts: [SCNNode],
                        elapsed t: Double, duration: Double, envelope: Double) {
        switch activity {
        case .dance:
            // Side-to-side bounce on a steady beat, wings taking turns.
            let beat = sin(t * .pi * 2 / 0.8)
            rig["bodyRig"]?.eulerAngles.z = SCNFloat(beat * 0.11 * envelope)
            rig["bodyRig"]?.eulerAngles.y = SCNFloat(sin(t * .pi / 0.8) * 0.22 * envelope)
            rig["headRig"]?.eulerAngles.z = SCNFloat(-beat * 0.15 * envelope)
            rig["headRig"]?.eulerAngles.x = SCNFloat(-abs(beat) * 0.07 * envelope)
            rig["wing.right"]?.eulerAngles.z += SCNFloat((0.8 + max(0, beat) * 0.9) * envelope)
            rig["wing.left"]?.eulerAngles.z -= SCNFloat((0.8 + max(0, -beat) * 0.9) * envelope)
            rig["foot.left"]?.position.y += SCNFloat(max(0, beat) * 0.08 * envelope)
            rig["foot.right"]?.position.y += SCNFloat(max(0, -beat) * 0.08 * envelope)
        case .comfort:
            // Wings forward in a hug, one patting, head tilted kindly; two hearts rise.
            rig["wing.left"]?.eulerAngles.x = SCNFloat(-0.95 * envelope)
            rig["wing.right"]?.eulerAngles.x = SCNFloat((-0.95 + sin(t * 6.5) * 0.18) * envelope)
            rig["headRig"]?.eulerAngles.z = SCNFloat(0.16 * envelope)
            rig["headRig"]?.eulerAngles.x = SCNFloat((0.08 + sin(t * 2.2) * 0.05) * envelope)
            for (i, heart) in hearts.enumerated() {
                let p = (t / 1.6 + Double(i) * 0.5).truncatingRemainder(dividingBy: 1)
                heart.isHidden = envelope < 0.3
                // Clear of the head (radius ~0.76) so they read as hearts, not a hair clip.
                heart.position = SCNVector3(SCNFloat(i == 0 ? -1.05 : 1.05), SCNFloat(2.0 + p * 0.7), 0.2)
                let size = SCNFloat(1.0 + 0.35 * sin(p * .pi))
                heart.scale = SCNVector3(size, size, size * 0.75)
                heart.opacity = CGFloat(sin(p * .pi) * envelope)
            }
        case .nap:
            // Settles down on the floor, eyes closed, head slowly nodding.
            let p = min(smooth(t / 1.0), smooth((duration - t) / 1.0))
            rig["foot.left"]?.eulerAngles.x = SCNFloat(-0.7 * p)
            rig["foot.right"]?.eulerAngles.x = SCNFloat(-0.7 * p)
            rig["foot.left"]?.position.z += SCNFloat(0.14 * p)
            rig["foot.right"]?.position.z += SCNFloat(0.14 * p)
            rig["bodyRig"]?.scale.y *= SCNFloat(1 - 0.15 * p)
            rig["bodyRig"]?.position.y -= SCNFloat(0.06 * p)
            rig["headRig"]?.position.y -= SCNFloat(0.15 * p)
            rig["headRig"]?.eulerAngles.x = SCNFloat((0.1 + max(0, sin(t * 1.1)) * 0.12) * p)
            if t > 1.5, t < duration - 1.2 { rig["eyes"]?.scale.y *= 0.15 }
        default:
            break
        }
    }

    private func animateProps(prefix: String, angle: Double) {
        for (i, pose) in movingProps.enumerated() where pose.node.name?.hasPrefix(prefix) == true {
            pose.node.eulerAngles.z += SCNFloat(angle * (i.isMultiple(of: 2) ? 1 : -0.8))
        }
    }
    private func blink(_ time: Double) {
        let phase = (time + 2.4).truncatingRemainder(dividingBy: 4.8)
        let closed = max(0, 1 - abs(phase - 2.7) / 0.11)
        rig["eyes"]?.scale.y *= SCNFloat(1 - 0.94 * closed)
    }
    private func heading(from: PiyakRoomPoint, to: PiyakRoomPoint) -> Double { atan2(to.x - from.x, to.z - from.z) }
    static func smooth(_ x: Double) -> Double { let v = min(1, max(0, x)); return v * v * (3 - 2 * v) }
    private static func angleDifference(_ from: Double, _ to: Double) -> Double { atan2(sin(to - from), cos(to - from)) }

    private static func makeBook() -> SCNNode {
        let root = SCNNode(); root.position = SCNVector3(0, 0.96, 0.68)
        for side: SCNFloat in [-1, 1] {
            let half = SCNNode(); half.position.x = side * 0.16; half.eulerAngles.z = side * 0.14
            let cover = box(0.34, 0.035, 0.4, 0x718BBB); half.addChildNode(cover)
            let pages = box(0.30, 0.055, 0.35, 0xFFF6DD); pages.position.y = 0.038; half.addChildNode(pages)
            for line in 0..<4 {
                let ink = box(0.22, 0.002, 0.008, 0xB0A699)
                ink.position = SCNVector3(0, 0.067, SCNFloat(line) * 0.052 - 0.075); half.addChildNode(ink)
            }
            if side > 0 { half.name = "book.page" }
            root.addChildNode(half)
        }
        return root
    }
    /// A small rounded heart from two spheres and a cone, facing +z.
    static func makeHeart() -> SCNNode {
        let root = SCNNode()
        for side: SCNFloat in [-1, 1] {
            let lobe = sphere(0.085, 0xF27C9B); lobe.position = SCNVector3(side * 0.062, 0.035, 0); root.addChildNode(lobe)
        }
        let tip = node(SCNCone(topRadius: 0, bottomRadius: 0.128, height: 0.17), 0xF27C9B)
        tip.eulerAngles.x = .pi; tip.position.y = -0.07; tip.scale.z = 0.62; root.addChildNode(tip)
        root.scale = SCNVector3(1, 1, 0.75)
        return root
    }
    private static func makeWateringCan() -> SCNNode {
        let root = SCNNode(); root.position = SCNVector3(0.3, 1.02, 0.66)
        let body = node(SCNCylinder(radius: 0.17, height: 0.25), 0x8BBAC7); root.addChildNode(body)
        let rim = node(SCNTorus(ringRadius: 0.15, pipeRadius: 0.022), 0xD6ECED); rim.position.y = 0.125; root.addChildNode(rim)
        let handle = node(SCNTorus(ringRadius: 0.17, pipeRadius: 0.026), 0x8BBAC7)
        handle.eulerAngles.x = .pi / 2; handle.position.z = -0.18; root.addChildNode(handle)
        let spout = node(SCNCone(topRadius: 0.04, bottomRadius: 0.055, height: 0.32), 0x8BBAC7)
        spout.eulerAngles.x = .pi / 2; spout.position = SCNVector3(0, 0.025, 0.24); root.addChildNode(spout)
        let tip = sphere(0.065, 0xD6ECED); tip.scale.z = 0.45; tip.position = SCNVector3(0, 0.025, 0.4); root.addChildNode(tip)
        return root
    }
    private static func box(_ x: CGFloat, _ y: CGFloat, _ z: CGFloat, _ tint: UInt) -> SCNNode {
        node(SCNBox(width: x, height: y, length: z, chamferRadius: min(x, y, z) * 0.3), tint)
    }
    private static func sphere(_ radius: CGFloat, _ tint: UInt) -> SCNNode {
        let geometry = SCNSphere(radius: radius); geometry.segmentCount = 16; return node(geometry, tint)
    }
    private static func node(_ geometry: SCNGeometry, _ tint: UInt) -> SCNNode {
        let material = SCNMaterial()
        material.diffuse.contents = RoomColor(red: CGFloat((tint >> 16) & 255) / 255,
            green: CGFloat((tint >> 8) & 255) / 255, blue: CGFloat(tint & 255) / 255, alpha: 1)
        material.lightingModel = .physicallyBased; material.roughness.contents = 0.75
        geometry.materials = [material]; return SCNNode(geometry: geometry)
    }
}
