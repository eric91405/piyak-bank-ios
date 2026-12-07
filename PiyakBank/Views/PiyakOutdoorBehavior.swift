import Foundation
import SceneKit
import UIKit

/// What the home scene needs from whichever choreography runs the chick.
protocol PiyakLife: AnyObject {
    var currentActivity: String { get }
    func configure(working: Bool)
    /// `onBreak`: the shift is paused (잠깐 쉬기). The camp spends it by the fire.
    func configure(working: Bool, onBreak: Bool)
    @discardableResult func react() -> Bool
    /// A spoken request (말 걸기). `false` while another reaction is still playing
    /// or the scene is paused; the caller then only shows the line.
    @discardableResult func respond(to action: PiyakTalkAction, saying line: String) -> Bool
    /// Something done at this place: a snack, a seed, a harvest, a marshmallow. `false`
    /// while the scene is paused or the place has no such thing; the caller then only
    /// shows the action's line.
    @discardableResult func perform(_ action: PlaceAction) -> Bool
    /// Strikes a pose for a photo and calls `moment` (on SceneKit's thread) while it holds.
    @discardableResult func pose(forPhoto style: Int, moment: @escaping () -> Void) -> Bool
    /// Walks to a spot picked on the home screen (갈 곳) and calls `arrived` (on SceneKit's
    /// thread) as it gets there; the spot then opens over the scene. With `admire`, the chick
    /// instead goes to see what was just set out there and cheers. Overrides a reaction
    /// still playing. `false` while the scene is paused or the place has no such spot.
    @discardableResult func go(to spot: PiyakSpot, admire: Bool, arrived: @escaping () -> Void) -> Bool
    /// The farm plot's crop. While the chick plants or picks, it changes when the chick does.
    func showGarden(_ plot: GardenPlot?)
    func stop()
    #if DEBUG
    func debugSnapshot() -> PiyakBehavior.DebugSnapshot
    #endif
}

extension PiyakLife {
    func configure(working: Bool, onBreak: Bool) { configure(working: working) }
    /// The room has no stall, plot, camera spot or fire.
    @discardableResult func perform(_ action: PlaceAction) -> Bool { false }
    @discardableResult func pose(forPhoto style: Int, moment: @escaping () -> Void) -> Bool { false }
    @discardableResult func go(to spot: PiyakSpot, admire: Bool, arrived: @escaping () -> Void) -> Bool { false }
    func showGarden(_ plot: GardenPlot?) {}
}

extension PiyakBehavior: PiyakLife {
    /// Only the bedroom's bed and the attic's telescope are done in a room.
    @discardableResult
    func perform(_ action: PlaceAction) -> Bool {
        switch action {
        case .nap: spendBreakVisit(.rest, for: 16)
        case .stargaze: spendBreakVisit(.stargaze, for: 12)
        default: false
        }
    }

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
    /// A harvested crop, held up in the wings.
    private let produceHolder = SCNNode()
    /// The camp's roasting stick, held toward the fire.
    private let stick: (holder: SCNNode, marshmallow: SCNNode)
    private let puffs: [SCNNode]
    /// How the drink in the wings is had: through a straw, or tipped up from a can.
    private var drinkStyle: PiyakSnackModel.Drink = .straw
    /// The roof's bubble wand, held to the beak, and the bubbles, loose in the world once blown.
    private let wand: SCNNode
    private let bubbles: [SCNNode]
    /// The z's over the chick asleep in the camp's hammock, in the world.
    private let snores: [SCNNode]
    private let place: PiyakPlace
    private let plot: (root: SCNNode, plant: SCNNode, sign: SCNNode, sparkle: SCNNode)?
    /// What the plot shows, and what it will show once the chick has planted or picked.
    private var garden: GardenPlot?
    private var pendingGarden: GardenPlot?
    private var gardenHeld = false
    private var gardenApplied = false
    private var resting = false
    private let stateLock = NSRecursiveLock()
    private var working: Bool?
    private var generation: UInt64 = 0
    private var reactionSequence: UInt64 = 0
    private var isReacting = false
    private var activeSpot: PiyakOutdoorSpot?
    private var activity = ""
    private let announce: (String) -> Void
    /// The camp only: turns the camera to the hammock while the chick naps in it.
    private let swing: CameraSwing?

    init(stage: PiyakOutdoorStage, place: PiyakPlace, announce: @escaping (String) -> Void) {
        self.stage = stage; scene = stage.scene; chick = stage.chick; self.announce = announce; self.place = place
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
        stick = PiyakCampModel.stick()
        puffs = (0..<3).map { _ in
            let puff = Self.sphere(0.045, 0xFFFFFF)
            puff.geometry?.firstMaterial?.lightingModel = .constant
            return puff
        }
        wand = PiyakPlayProps.wand()
        bubbles = (0..<8).map { PiyakPlayProps.bubble(radius: [0.26, 0.34, 0.21, 0.3][$0 % 4]) }
        snores = (0..<3).map(PiyakPlayProps.snore)
        if place == .farm {
            let plot = PiyakCropModel.plot()
            plot.root.simdPosition = SIMD3(Self.plotAt.x, stage.ground(Self.plotAt.x, Self.plotAt.y) + 0.02, Self.plotAt.y)
            plot.root.simdEulerAngles.y = -0.1
            stage.scene.rootNode.addChildNode(plot.root)
            self.plot = plot
        } else {
            plot = nil
        }
        if place == .street {
            // Snacks are bought at the cart (갈 곳 → 간식 수레).
            let cart = PiyakSnackCart.make()
            cart.simdPosition = SIMD3(PiyakSnackCart.at.x, stage.ground(PiyakSnackCart.at.x, PiyakSnackCart.at.y), PiyakSnackCart.at.y)
            cart.simdEulerAngles.y = PiyakSnackCart.yaw
            stage.scene.rootNode.addChildNode(cart)
        }
        for prop in hearts + crumbs + steam + puffs + [snackHolder, produceHolder, stick.holder, wand] {
            prop.isHidden = true
            stage.chick.addChildNode(prop)
        }
        for loose in bubbles + snores {
            loose.isHidden = true
            stage.scene.rootNode.addChildNode(loose)
        }
        if place == .camp {
            let swing = CameraSwing(eye: Self.hammockEye, look: Self.hammockLook)
            stage.camera.node.constraints = (stage.camera.node.constraints ?? []) + [swing.constraint]
            self.swing = swing
        } else {
            swing = nil
        }
    }

    var currentActivity: String {
        stateLock.lock(); defer { stateLock.unlock() }
        return activity
    }

    func configure(working: Bool) { configure(working: working, onBreak: false) }

    func configure(working: Bool, onBreak: Bool) {
        stateLock.lock(); defer { stateLock.unlock() }
        let resting = onBreak && place == .camp
        guard self.working != working || self.resting != resting else { return }
        self.working = working
        self.resting = resting
        isReacting = false
        releaseGarden()
        generation &+= 1
        let token = generation
        scene.rootNode.removeAction(forKey: "piyak.life")
        swing?.turn(false)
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

    /// Place actions play at once, even over a greeting still playing: they were paid for
    /// or asked for, and the walk resumes from where they end, as after any reaction.
    @discardableResult
    func perform(_ action: PlaceAction) -> Bool {
        stateLock.lock(); defer { stateLock.unlock() }
        switch action {
        case .eat(let snack): return eat(snack)
        case .plant(let crop): return tend(crop, harvesting: false)
        case .harvest(let crop): return tend(crop, harvesting: true)
        case .roast: return roast()
        case .sniff: return sniff()
        case .bubbles: return blowBubbles()
        case .hammock: return hammockNap()
        case .nap, .stargaze: return false
        }
    }

    /// Stops the walk for a place action. Call with the state lock held.
    private func takeOver() -> (token: UInt64, working: Bool)? {
        guard let working, !scene.isPaused, !scene.rootNode.isPaused,
              scene.rootNode.action(forKey: "piyak.life") != nil else { return nil }
        generation &+= 1
        scene.rootNode.removeAction(forKey: "piyak.life")
        swing?.turn(false)
        releaseGarden()
        neutral()
        activeSpot = nil
        isReacting = true
        return (generation, working)
    }

    /// After a place action: a beat, then the walk (or the fire, on a break) again.
    private func finish(at end: SIMD2<Float>, working: Bool, token: UInt64) -> [SCNAction] {
        [.wait(duration: 0.6), event(token: token) { $0.isReacting = false }] + routine(from: end, working: working, token: token)
    }

    private func facingCamera(from p: SIMD2<Float>) -> Float {
        // The camera follows the chick through a constraint, so only the presentation knows where it is now.
        let eye = stage.camera.node.presentation.simdWorldPosition
        return Float(atan2(Double(eye.x - p.x), Double(eye.z - p.y)))
    }

    private func eat(_ snack: Snack) -> Bool {
        guard let (token, working) = takeOver() else { return false }
        snackHolder.childNodes.forEach { $0.removeFromParentNode() }
        snackHolder.addChildNode(PiyakSnackModel.make(snack.id))
        snackHolder.eulerAngles = SCNVector3Zero
        let look = PiyakSnackModel.look(snack.id)
        crumbs.forEach { $0.geometry?.firstMaterial?.diffuse.contents = Self.uiColor(look.crumb) }
        snackSteams = look.steams
        let here = point
        if let style = look.drink { return drink(snack, style: style, at: here, working: working, token: token) }
        let duration = Self.eatDuration
        var actions: [SCNAction] = [
            turn(toward: facingCamera(from: here), token: token),
            announcement(snack.line, token: token),
            pose(duration: duration, token: token) { behavior, t in behavior.performEat(t, duration: duration) },
            event(token: token) { behavior in
                behavior.neutral()
                behavior.moveChick(to: here)
            },
        ]
        actions += finish(at: here, working: working, token: token)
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
        performDelight(t, from: lastBite + 0.45, envelope: envelope)
    }

    /// Afterwards: a happy wiggle with squinting eyes, wings flapping, and hearts, from `start`.
    private func performDelight(_ t: Double, from start: Double, envelope: Double) {
        let happy = Self.smooth((t - start) / 0.4) * envelope
        guard happy > 0 else { return }
        rig["bodyRig"]?.eulerAngles.z = SCNFloat(sin(t * 9) * 0.06 * happy)
        rig["headRig"]?.eulerAngles.z = SCNFloat(sin(t * 9 + 0.6) * 0.1 * happy)
        rig["eyes"]?.scale.y *= SCNFloat(1 - 0.7 * happy)
        let flap = (0.55 + sin(t * 14) * 0.25) * happy
        rig["wing.right"]?.eulerAngles.z += SCNFloat(flap)
        rig["wing.left"]?.eulerAngles.z -= SCNFloat(flap)
        for (i, heart) in hearts.enumerated() {
            let p = min(1, max(0, (t - start - Double(i) * 0.3) / 1.4))
            heart.isHidden = p <= 0 || p >= 1
            heart.position = SCNVector3(SCNFloat(i == 0 ? -1.0 : 1.0), SCNFloat(1.9 + p * 0.7), 0.25)
            let grow = SCNFloat(0.9 + 0.35 * sin(p * .pi))
            heart.scale = SCNVector3(grow, grow, grow * 0.75)
            heart.opacity = CGFloat(sin(p * .pi) * envelope)
        }
    }

    // MARK: - Drinks (street vending machine)

    /// Sips at these moments; each lasts `sipLength`.
    private static let sips: [Double] = [1.0, 2.05, 3.1]
    private static let sipLength = 0.75
    private static let drinkDuration: TimeInterval = 5.6

    /// At the machine, a poke at its button first, then a few steps out onto the road, where
    /// the street tree no longer hides the machine; there, turned to the viewer, three sips
    /// and a happy wiggle. Call with the state lock held.
    private func drink(_ snack: Snack, style: PiyakSnackModel.Drink, at here: SIMD2<Float>,
                       working: Bool, token: UInt64) -> Bool {
        drinkStyle = style
        var actions: [SCNAction] = []
        var end = here
        if place == .street, simd_distance(here, Self.vendingStand) < 0.6 {
            actions += [turn(toward: Self.vendingFacing, token: token),
                        announcement("자판기 버튼 꾹!", token: token),
                        pose(duration: 0.9, token: token) { $0.performPress($1) }]
            actions += walk(from: here, to: Self.vendingSip, working: working,
                            label: "\(snack.name) 들고 나오는 중", token: token)
            end = Self.vendingSip
        }
        let duration = Self.drinkDuration
        actions += [
            turn(toward: facingCamera(from: end), token: token),
            announcement(snack.line, token: token),
            pose(duration: duration, token: token) { $0.performDrink($1, duration: duration) },
            event(token: token) { behavior in
                behavior.neutral()
                behavior.moveChick(to: end)
            },
        ]
        actions += finish(at: end, working: working, token: token)
        scene.rootNode.runAction(.sequence(actions), forKey: "piyak.life")
        return true
    }

    /// A poke at the machine's button with the right wing, leaning in a little.
    private func performPress(_ t: Double) {
        neutral()
        let poke = sin(.pi * min(1, t / 0.9))
        rig["wing.right"]?.eulerAngles.x = SCNFloat(-1.4 * poke)
        rig["bodyRig"]?.eulerAngles.x = SCNFloat(0.06 * poke)
        rig["headRig"]?.eulerAngles.x = SCNFloat(0.08 * poke)
    }

    /// The beak, as the head tips: the straw's tip and the can's rim are brought to it.
    private static func beak(nod: Double) -> SIMD3<Double> {
        SIMD3(0, 1.42 * cos(nod) - 0.84 * sin(nod), 1.42 * sin(nod) + 0.84 * cos(nod))
    }

    /// Holds the drink up in both wings and has it in three sips: the head dips to the straw
    /// and the carton gives a little each time, or the can tips up to the beak, more as it
    /// empties, with fizz rising. Then the drink goes and the chick wiggles happily.
    private func performDrink(_ t: Double, duration: Double) {
        neutral()
        blink(t)
        let last = Self.sips[Self.sips.count - 1] + Self.sipLength
        let envelope = min(Self.smooth(t / 0.5), Self.smooth((duration - t) / 0.5))
        let holding = min(Self.smooth(t / 0.4), Self.smooth((last + 0.35 - t) / 0.35))
        rig["wing.left"]?.eulerAngles.x = SCNFloat(-1.05 * holding)
        rig["wing.right"]?.eulerAngles.x = SCNFloat(-1.05 * holding)
        var sip = 0.0, done = 0
        for start in Self.sips {
            let d = t - start
            if d >= Self.sipLength { done += 1 }
            guard d > -0.2, d < Self.sipLength else { continue }
            sip = max(sip, d < 0 ? Self.smooth((d + 0.2) / 0.2) : 1 - Self.smooth((d - Self.sipLength + 0.22) / 0.22))
        }
        let appear = Self.smooth((t - 0.1) / 0.35)
        let size = appear * (1 + 0.3 * sin(appear * .pi)) * 2.0 * holding
        snackHolder.isHidden = size < 0.02
        switch drinkStyle {
        case .straw:
            // Head down to the straw (its tip just in front of the beak); the carton gives a
            // little at every sip.
            rig["headRig"]?.eulerAngles.x = SCNFloat(0.04 * holding + 0.08 * sip)
            let squeeze = 1 - 0.05 * Double(done) - 0.04 * sip
            snackHolder.position = SCNVector3(0, 0.86, 1.09)
            snackHolder.eulerAngles = SCNVector3Zero
            snackHolder.scale = SCNVector3(SCNFloat(size * squeeze), SCNFloat(size), SCNFloat(size * squeeze))
        case .can:
            // Head back a little and the can up to the beak, tipped further as it empties.
            let nod = 0.04 * holding - 0.14 * sip
            rig["headRig"]?.eulerAngles.x = SCNFloat(nod)
            let tilt = -(0.95 + 0.22 * Double(min(done, 2))) * sip
            let lip = Self.beak(nod: nod) + SIMD3(0, -0.02, 0.06)
            let top = SIMD3(0, 0.23 * cos(tilt), 0.23 * sin(tilt))
            let rest = SIMD3<Double>(0, 1.0, 1.06)
            let at = rest + (lip - top - rest) * sip
            snackHolder.position = SCNVector3(SCNFloat(at.x), SCNFloat(at.y), SCNFloat(at.z))
            snackHolder.eulerAngles = SCNVector3(SCNFloat(tilt), 0, 0)
            snackHolder.scale = SCNVector3(SCNFloat(size), SCNFloat(size), SCNFloat(size))
            // Fizz: small bubbles rising from the rim while it is up.
            for (i, bead) in crumbs.enumerated() {
                let q = (t * 1.6 + Double(i) / Double(crumbs.count)).truncatingRemainder(dividingBy: 1)
                bead.isHidden = sip < 0.4
                bead.position = SCNVector3(SCNFloat(sin(Double(i) * 2.4) * 0.08), SCNFloat(lip.y + 0.04 + q * 0.4),
                                           SCNFloat(lip.z + 0.1 + cos(Double(i) * 1.7) * 0.05))
                let grow = SCNFloat(0.5 + q * 0.4)
                bead.scale = SCNVector3(grow, grow, grow)
                bead.opacity = CGFloat(sin(q * .pi) * 0.8)
            }
        }
        // A gulp at the end of each sip: the throat (body) swells and settles.
        rig["bodyRig"]?.scale.y *= SCNFloat(1 + 0.025 * sip)
        performDelight(t, from: last + 0.3, envelope: envelope)
    }

    // MARK: - Farm plot

    /// The plot sits right of the path, just in front of the carrot bed (which ends at
    /// z = 2.9, see `OutdoorBuilder.farm()`), where the close camera keeps it above the panel.
    /// The walk to the tomatoes along z = 3.8 would cross it, so `path` goes round its front.
    static let plotAt = SIMD2<Float>(3.0, 4.0)
    private static let plotStand = SIMD2<Float>(1.45, 4.0)
    private static let plotFacing = Float.pi / 2
    /// Half the plot's footprint plus room for the chick to pass.
    private static let plotClearance = SIMD2<Float>(1.35, 1.2)

    func showGarden(_ plot: GardenPlot?) {
        stateLock.lock(); defer { stateLock.unlock() }
        pendingGarden = plot
        if !gardenHeld { applyGarden(plot) }
    }

    /// Lets the plot catch up with the latest crop. Call with the state lock held.
    private func releaseGarden() {
        guard gardenHeld else { return }
        gardenHeld = false
        applyGarden(pendingGarden)
    }

    private func applyGarden(_ new: GardenPlot?) {
        guard let plot, new != garden || !gardenApplied else { return }
        gardenApplied = true
        do {
            plot.plant.childNodes.forEach { $0.removeFromParentNode() }
            if let new { plot.plant.addChildNode(PiyakCropModel.plant(new.crop, stage: new.stage)) }
            if let picture = plot.sign.childNode(withName: "sign.picture", recursively: true) {
                picture.childNodes.forEach { $0.removeFromParentNode() }
                if let new {
                    let mini = PiyakCropModel.produce(new.crop)
                    mini.simdScale = SIMD3(repeating: 0.62)
                    picture.addChildNode(mini)
                }
            }
        }
        garden = new
        let ready = (new?.stage ?? 0) >= 3
        plot.sparkle.isHidden = !ready
        plot.sparkle.removeAllActions()
        if let new, ready {
            let top = PiyakCropModel.height(new.crop, stage: 3) + 0.42
            plot.sparkle.simdPosition = SIMD3(0.3, top, 0.4)
            plot.sparkle.runAction(.repeatForever(.sequence([
                .group([.moveBy(x: 0, y: 0.12, z: 0, duration: 0.8), .rotateBy(x: 0, y: 0, z: .pi / 4, duration: 0.8),
                        .scale(to: 1.25, duration: 0.8)]),
                .group([.moveBy(x: 0, y: -0.12, z: 0, duration: 0.8), .rotateBy(x: 0, y: 0, z: .pi / 4, duration: 0.8),
                        .scale(to: 0.85, duration: 0.8)]),
            ])))
        }
    }

    /// The chick plants (sows, then waters) or picks the crop at the plot.
    private func tend(_ crop: Crop, harvesting: Bool) -> Bool {
        guard plot != nil, let (token, working) = takeOver() else { return false }
        // The plot keeps its old look until the chick's hands get there.
        gardenHeld = true
        pendingGarden = harvesting ? nil : GardenPlot(crop: crop.id, stage: 0)
        let here = point
        let produce = PiyakCropModel.produce(crop.id)
        var actions = path(from: here, to: Self.plotStand, working: working, token: token)
        actions.append(turn(toward: Self.plotFacing, token: token))
        if harvesting {
            produceHolder.childNodes.forEach { $0.removeFromParentNode() }
            produceHolder.addChildNode(produce)
            let towardCamera = facingCamera(from: Self.plotStand)
            actions += [
                announcement("\(crop.name) 수확하는 중", token: token),
                pose(duration: 1.15, token: token) { $0.performPull($1) },
                event(token: token) { $0.releaseGarden() },
                pose(duration: 0.55, token: token) { $0.performPull($1 + 1.15) },
                announcement(crop.line, token: token),
                pose(duration: Self.showDuration, token: token) { $0.performShow($1, from: Self.plotFacing, to: towardCamera) },
                event(token: token) { behavior in
                    behavior.neutral()
                    behavior.chick.eulerAngles.y = SCNFloat(towardCamera)
                },
            ]
        } else {
            crumbs.forEach { $0.geometry?.firstMaterial?.diffuse.contents = Self.uiColor(0xE9D8A6) }
            let water = PiyakOutdoorSpot(label: "", x: Self.plotStand.x, z: Self.plotStand.y, facing: Self.plotFacing,
                                         pose: .water, duration: 4.2)
            actions += [
                announcement("\(crop.name) 씨앗 심는 중", token: token),
                pose(duration: 1.4, token: token) { $0.performSow($1) },
                event(token: token) { $0.releaseGarden() },
                announcement("\(Self.josa(crop.name, "을", "를")) 심고 물 주는 중", token: token),
                pose(duration: water.duration, token: token) { $0.perform(water, elapsed: $1) },
                event(token: token) { $0.neutral() },
            ]
        }
        actions += finish(at: Self.plotStand, working: working, token: token)
        scene.rootNode.runAction(.sequence(actions), forKey: "piyak.life")
        return true
    }

    /// Bends to the soil and drops three seeds from the right wing.
    private func performSow(_ t: Double) {
        neutral()
        blink(t)
        let bend = min(Self.smooth(t / 0.35), Self.smooth((1.4 - t) / 0.3))
        rig["headRig"]?.eulerAngles.x = SCNFloat(0.3 * bend)
        rig["bodyRig"]?.eulerAngles.x = SCNFloat(0.12 * bend)
        rig["wing.right"]?.eulerAngles.x = SCNFloat(-0.8 * bend)
        for (i, seed) in crumbs.prefix(3).enumerated() {
            let d = t - 0.35 - Double(i) * 0.22
            guard d >= 0, d < 0.55 else { continue }
            seed.isHidden = false
            seed.opacity = 1
            seed.position = SCNVector3(SCNFloat(-0.32 + Double(i) * 0.05), SCNFloat(0.95 - 2.2 * d * d), SCNFloat(0.95 + 0.6 * d))
        }
    }

    /// Leans in, tugs twice, and the crop pops out of the soil into the wings at 1.15 s.
    private func performPull(_ t: Double) {
        neutral()
        let reach = Self.smooth(t / 0.4)
        let tug = t > 0.4 && t < 1.15 ? sin((t - 0.4) * 17) * 0.5 + 0.5 : 0
        rig["wing.left"]?.eulerAngles.x = SCNFloat(-0.75 * reach - 0.2 * tug)
        rig["wing.right"]?.eulerAngles.x = SCNFloat(-0.75 * reach - 0.2 * tug)
        rig["bodyRig"]?.eulerAngles.x = SCNFloat(t < 1.15 ? 0.14 * reach - 0.2 * tug : 0)
        rig["headRig"]?.eulerAngles.x = SCNFloat(t < 1.15 ? 0.22 * reach - 0.15 * tug : -0.1)
        rig["eyes"]?.scale.y *= SCNFloat(1 - 0.75 * tug)
        guard t >= 1.15 else { return }
        // Out it comes, in an arc from the plot to the wings.
        let f = Self.smooth((t - 1.15) / 0.4)
        produceHolder.isHidden = false
        let size = SCNFloat(1.4 * (0.6 + 0.4 * f))
        produceHolder.scale = SCNVector3(size, size, size)
        produceHolder.position = SCNVector3(0, SCNFloat(0.6 + 0.45 * f + sin(f * .pi) * 0.35), SCNFloat(1.55 - 0.53 * f))
        rig["wing.left"]?.eulerAngles.x = SCNFloat(-1.05 * f)
        rig["wing.right"]?.eulerAngles.x = SCNFloat(-1.05 * f)
    }

    private static let showDuration = 3.6

    /// Turns to the viewer and lifts the crop over its head, squinting happily, with hearts.
    private func performShow(_ t: Double, from: Float, to: Float) {
        neutral()
        let turn = Self.smooth(t / 0.45)
        chick.eulerAngles.y = SCNFloat(Double(from) + Self.angleDifference(Double(from), Double(to)) * turn)
        let lift = min(Self.smooth((t - 0.35) / 0.45), Self.smooth((Self.showDuration - 0.3 - t) / 0.4))
        produceHolder.isHidden = Self.showDuration - t < 0.3
        produceHolder.scale = SCNVector3(1.4, 1.4, 1.4)
        produceHolder.position = SCNVector3(0, SCNFloat(1.05 + 1.45 * lift), SCNFloat(1.0 - 0.75 * lift))
        rig["wing.left"]?.eulerAngles.x = SCNFloat(-1.05 * (1 - lift))
        rig["wing.right"]?.eulerAngles.x = SCNFloat(-1.05 * (1 - lift))
        rig["wing.right"]?.eulerAngles.z += SCNFloat(2.1 * lift)
        rig["wing.left"]?.eulerAngles.z -= SCNFloat(2.1 * lift)
        rig["headRig"]?.eulerAngles.x = SCNFloat(-0.12 * lift)
        rig["eyes"]?.scale.y *= SCNFloat(1 - 0.7 * lift)
        rig["bodyRig"]?.eulerAngles.z = SCNFloat(sin(t * 8) * 0.05 * lift)
        for (i, heart) in hearts.enumerated() {
            let p = min(1, max(0, (t - 0.9 - Double(i) * 0.35) / 1.5))
            heart.isHidden = p <= 0 || p >= 1
            heart.position = SCNVector3(SCNFloat(i == 0 ? -1.05 : 1.05), SCNFloat(1.7 + p * 0.8), 0.25)
            let grow = SCNFloat(0.9 + 0.35 * sin(p * .pi))
            heart.scale = SCNVector3(grow, grow, grow * 0.75)
            heart.opacity = CGFloat(sin(p * .pi))
        }
    }

    /// The plot on the farm walk: what it says and does depends on how far the crop is.
    private func plotVisit(token: UInt64) -> [SCNAction] {
        [turn(toward: Self.plotFacing, token: token),
         .run { [weak self] _ in
             guard let self else { return }
             self.stateLock.lock()
             let label = self.generation == token ? self.plotLabel : nil
             let shouldAnnounce = label.map { $0 != self.activity } ?? false
             if shouldAnnounce, let label { self.activity = label }
             self.stateLock.unlock()
             if shouldAnnounce, let label { self.announce(label) }
         },
         pose(duration: 5, token: token) { behavior, t in
             let spot = PiyakOutdoorSpot(label: "", x: Self.plotStand.x, z: Self.plotStand.y, facing: Self.plotFacing,
                                         pose: (behavior.garden?.stage ?? 0) >= 3 ? .cheer : (behavior.garden?.stage ?? 0) >= 2 ? .inspect : .water,
                                         duration: 5)
             behavior.perform(spot, elapsed: t)
         },
         event(token: token) { behavior in
             behavior.neutral()
             behavior.moveChick(to: Self.plotStand)
         }]
    }

    private var plotLabel: String {
        guard let garden, let crop = Garden.crop(garden.crop) else { return "빈 텃밭을 둘러보는 중" }
        switch garden.stage {
        case ..<1: return "\(crop.name) 씨앗이 싹 트길 기다리는 중"
        case 1: return "\(crop.name) 새싹에 물 주는 중"
        case 2: return "\(Self.josa(crop.name, "이", "가")) 얼마나 컸나 보는 중"
        default: return "\(Self.josa(crop.name, "이", "가")) 다 자랐어! 수확해 줘"
        }
    }

    /// The name with 이/가 or 을/를, by whether its last syllable ends in a consonant.
    static func josa(_ word: String, _ afterConsonant: String, _ afterVowel: String) -> String {
        guard let last = word.unicodeScalars.last, (0xAC00...0xD7A3).contains(last.value) else { return word + afterConsonant }
        return word + ((last.value - 0xAC00) % 28 == 0 ? afterVowel : afterConsonant)
    }

    // MARK: - Campfire

    /// The fire's centre and a seat beside it, from `OutdoorBuilder.camp()`: the seat is
    /// the walk's own "모닥불 옆에서 불 쬐는 중" spot, and paths around the fire go through
    /// the walk's waypoint in front of the tent.
    private static let fireAt = SIMD2<Float>(2.7, 2.3)
    private static let fireSeat = SIMD2<Float>(0.6, 3.2)
    private static let fireWaypoint = SIMD2<Float>(1.2, 0.4)
    private static var fireFacing: Float { Float(atan2(Double(fireAt.x - fireSeat.x), Double(fireAt.y - fireSeat.y))) }
    private static let roastCycle = 8.0

    /// One marshmallow by the fire, then back to the walk (or the fire, on a break).
    private func roast() -> Bool {
        guard place == .camp, let (token, working) = takeOver() else { return false }
        var actions = fireside(from: point, working: working, token: token, loop: false)
        actions += finish(at: Self.fireSeat, working: working, token: token)
        scene.rootNode.runAction(.sequence(actions), forKey: "piyak.life")
        return true
    }

    /// Walks to the seat, sits, and roasts: once, or for the whole break.
    private func fireside(from start: SIMD2<Float>, working: Bool, token: UInt64, loop: Bool) -> [SCNAction] {
        var actions = path(from: start, to: Self.fireSeat, working: working, token: token)
        actions.append(turn(toward: Self.fireFacing, token: token))
        actions.append(announcement(loop ? "쉬는 동안 모닥불에 마시멜로 굽는 중" : "모닥불에 마시멜로 굽는 중", token: token))
        actions.append(event(token: token) { $0.roastLook = $0.facingCamera(from: Self.fireSeat) })
        actions.append(pose(duration: 0.8, token: token) { $0.performRoast(-1, sit: Self.smooth($1 / 0.8)) })
        let cycle = pose(duration: Self.roastCycle, token: token) { $0.performRoast($1, sit: 1) }
        if loop {
            actions.append(.repeatForever(cycle))
        } else {
            actions += [
                cycle,
                pose(duration: 0.7, token: token) { $0.performRoast(-1, sit: 1 - Self.smooth($1 / 0.7)) },
                event(token: token) { behavior in
                    behavior.neutral()
                    behavior.moveChick(to: Self.fireSeat)
                },
            ]
        }
        return actions
    }

    /// Which way the camera is from the seat, for eating the marshmallow face on.
    private var roastLook: Float = 0

    /// Sitting by the fire: holds the stick out over the flames while the marshmallow turns
    /// golden, blows on it, and it hops into the beak; then the stick comes down and the chick
    /// turns to the camera to chew, and back to the fire for the next one. `t < 0` only sits
    /// (down or up).
    private func performRoast(_ t: Double, sit: Double) {
        neutral()
        blink(max(0, t))
        rig["foot.left"]?.eulerAngles.x = SCNFloat(-0.7 * sit)
        rig["foot.right"]?.eulerAngles.x = SCNFloat(-0.7 * sit)
        rig["foot.left"]?.position.z += SCNFloat(0.14 * sit)
        rig["foot.right"]?.position.z += SCNFloat(0.14 * sit)
        rig["bodyRig"]?.scale.y *= SCNFloat(1 - 0.15 * sit)
        rig["bodyRig"]?.position.y -= SCNFloat(0.06 * sit)
        rig["headRig"]?.position.y -= SCNFloat(0.15 * sit)
        guard t >= 0 else { return }
        let cycle = Self.roastCycle
        let hold = min(Self.smooth(t / 0.6), Self.smooth((5.65 - t) / 0.45))
        let face = min(Self.smooth((t - 5.3) / 0.5), Self.smooth((cycle - 0.1 - t) / 0.55))
        let fire = Double(Self.fireFacing)
        chick.eulerAngles.y = SCNFloat(fire + Self.angleDifference(fire, Double(roastLook)) * 0.9 * face)
        let marshmallow = stick.marshmallow
        stick.holder.isHidden = hold < 0.02
        rig["wing.right"]?.eulerAngles.x = SCNFloat(-0.95 * hold)
        stick.holder.position = SCNVector3(-0.36, 0.72, 0.42)
        stick.holder.eulerAngles = SCNVector3(SCNFloat(0.9 * (1 - hold) - 0.06 * hold + sin(t * 1.4) * 0.02 * hold),
                                              SCNFloat(0.2 * hold), SCNFloat(sin(t * 2.2) * 0.2))
        // Golden while it roasts, from white.
        let toast = Self.smooth((t - 0.6) / 3.6)
        marshmallow.geometry?.firstMaterial?.diffuse.contents = PiyakCampModel.toast(toast)
        rig["headRig"]?.eulerAngles.y = SCNFloat(sin(t * 0.9) * 0.08)
        let rest = SCNVector3(0, 0, PiyakCampModel.stickLength - 0.12)
        marshmallow.position = rest
        marshmallow.isHidden = false
        // Blow on it: three puffs from the beak toward the marshmallow.
        let tip = stick.holder.convertPosition(rest, to: chick)
        let beak = SCNVector3(0, 1.3, 0.72)
        if t > 4.2, t < 4.95 {
            rig["headRig"]?.eulerAngles.x = SCNFloat(0.12 * Self.smooth((t - 4.2) / 0.15))
            for (i, puff) in puffs.enumerated() {
                let f = (t - 4.2 - Double(i) * 0.15) / 0.45
                guard f > 0, f < 1 else { continue }
                puff.isHidden = false
                puff.position = Self.mix(beak, tip, f)
                let grow = SCNFloat(0.6 + f)
                puff.scale = SCNVector3(grow, grow, grow)
                puff.opacity = CGFloat(sin(f * .pi) * 0.7)
            }
        }
        // Hop! Off the stick in an arc and into the beak.
        if t >= 4.95 {
            let f = Self.smooth((t - 4.95) / 0.4)
            if f >= 1 {
                marshmallow.isHidden = true
            } else {
                var p = Self.mix(tip, beak, f)
                p.y += SCNFloat(sin(f * .pi) * 0.45)
                marshmallow.position = stick.holder.convertPosition(p, from: chick)
            }
        }
        // Chewing, then a happy squint and a heart.
        if t > 5.35 {
            let happy = min(Self.smooth((t - 5.35) / 0.3), Self.smooth((cycle - 0.4 - t) / 0.4))
            rig["headRig"]?.eulerAngles.x = SCNFloat(sin(t * 20) * 0.04 * happy)
            rig["headRig"]?.eulerAngles.z = SCNFloat(sin(t * 7) * 0.08 * happy)
            rig["eyes"]?.scale.y *= SCNFloat(1 - 0.7 * happy)
            rig["wing.left"]?.eulerAngles.z -= SCNFloat((0.5 + sin(t * 13) * 0.2) * happy)
            let p = min(1, max(0, (t - 5.5) / 1.3))
            hearts[0].isHidden = p <= 0 || p >= 1
            hearts[0].position = SCNVector3(0.75, SCNFloat(1.6 + p * 0.7), 0.3)
            hearts[0].opacity = CGFloat(sin(p * .pi))
        }
    }

    private static func mix(_ a: SCNVector3, _ b: SCNVector3, _ f: Double) -> SCNVector3 {
        let f = SCNFloat(f)
        return SCNVector3(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f, a.z + (b.z - a.z) * f)
    }

    /// A walk that does not cut through the campfire or the farm plot.
    private func path(from start: SIMD2<Float>, to end: SIMD2<Float>, working: Bool,
                      label: String? = nil, hurry: Bool = false, token: UInt64) -> [SCNAction] {
        var points = [start]
        if place == .camp, Self.distance(Self.fireAt, toSegment: start, end) < 1.7 {
            points.append(Self.fireWaypoint)
        } else if plot != nil, Self.crosses(start, end, center: Self.plotAt, half: Self.plotClearance) {
            // Round the plot's front corners, on the camera side.
            let left = Self.plotAt + SIMD2(-Self.plotClearance.x, Self.plotClearance.y)
            let right = Self.plotAt + Self.plotClearance
            points += start.x < Self.plotAt.x ? [left] + (end.x > Self.plotAt.x ? [right] : [])
                                              : [right] + (end.x < Self.plotAt.x ? [left] : [])
        }
        points.append(end)
        return zip(points, points.dropFirst()).flatMap {
            walk(from: $0, to: $1, working: working, label: label, hurry: hurry, token: token)
        }
    }

    /// Whether the segment from `a` to `b` touches the box `center ± half` (slab clipping).
    static func crosses(_ a: SIMD2<Float>, _ b: SIMD2<Float>, center: SIMD2<Float>, half: SIMD2<Float>) -> Bool {
        var enter: Float = 0, leave: Float = 1
        let d = b - a
        for axis in 0..<2 {
            let low = center[axis] - half[axis], high = center[axis] + half[axis]
            if abs(d[axis]) < 1e-5 {
                if a[axis] < low || a[axis] > high { return false }
                continue
            }
            var t0 = (low - a[axis]) / d[axis], t1 = (high - a[axis]) / d[axis]
            if t0 > t1 { swap(&t0, &t1) }
            enter = max(enter, t0); leave = min(leave, t1)
            if enter > leave { return false }
        }
        return true
    }

    private static func distance(_ p: SIMD2<Float>, toSegment a: SIMD2<Float>, _ b: SIMD2<Float>) -> Float {
        let ab = b - a
        let length = simd_length_squared(ab)
        guard length > 0 else { return simd_distance(p, a) }
        let f = min(1, max(0, simd_dot(p - a, ab) / length))
        return simd_distance(p, a + ab * f)
    }

    // MARK: - Spots (갈 곳)

    /// On the pavement before the clothes shop (left side, at z -6.6 to -14.6): its near
    /// end, in front of the street tree and left of the snack cart as the camera sees it,
    /// so neither the cart, the tree nor a lamp hides the chick.
    private static let outfitStand = SIMD2<Float>(-4.2, -8.6)
    /// The roof's photo spot: the city skyline behind the chick, the camera in front.
    private static let photoStand = SIMD2<Float>(0.0, -8.3)
    /// Before the vending machine on the left pavement (its face at x = -5.45, see the street
    /// in `OutdoorBuilder`), the lamp behind and the café table clear to the side.
    private static let vendingStand = SIMD2<Float>(-4.4, 4.7)
    private static let vendingFacing = -Float.pi / 2
    /// Where the drink is had: on the road's edge in front of the machine and the tree.
    private static let vendingSip = SIMD2<Float>(-2.4, 5.6)
    /// The middle of the white pair of wild flowers by the farm path; the chick stands behind
    /// them, so it faces the flowers and, three quarters on, the viewer too.
    private static let flowerAt = SIMD2<Float>(2.1, 6.55)
    private static let flowerStand = SIMD2<Float>(1.5, 5.7)
    private static var flowerFacing: Float { atan2(flowerAt.x - flowerStand.x, flowerAt.y - flowerStand.y) }
    /// The roof's mat; bubbles go off to the right, over the planter and into the sky.
    private static let bubbleStand = SIMD2<Float>(3.2, 5.4)
    private static let bubbleFacing: Float = 0.5
    /// The hammock's low middle between the two trees and its height there, and which way its
    /// open side faces on the ground (toward the camera); see the camp in `OutdoorBuilder`.
    private static let hammockMiddle = SIMD3<Float>(8.4, 1.5, -4.4)
    private static let hammockSide = simd_normalize(SIMD2<Float>(-2.1, 3.0))
    private static var hammockStand: SIMD2<Float> { SIMD2(hammockMiddle.x, hammockMiddle.z) + hammockSide * 1.05 }
    private static var hammockOut: Float { atan2(hammockSide.x, hammockSide.y) }
    /// Along the hammock (the way its foot end, by the second tree, lies) and the chick's lean
    /// that way as it lies down: rolled onto its side, head toward that end, so the face comes
    /// down below the trees' low leaves, which hide anything sitting up there.
    private static var hammockAlong: SIMD3<Float> { simd_normalize(SIMD3(hammockSide.y, 0, -hammockSide.x)) }
    private static let hammockRoll: Float = 1.15
    /// Where the feet rest: a little toward the first tree, so the head lies near the middle,
    /// sunk into the fabric and a little toward its open side.
    private static var hammockSeat: SIMD3<Float> {
        hammockMiddle + hammockAlong * -0.38 + SIMD3(hammockSide.x * 0.08, 0.04 - 0.16, hammockSide.y * 0.08)
    }
    /// Seen from the camp's camera the hammock hangs behind a pine; for the nap the camera
    /// moves to the front of the hammock, lower and nearer, over the fire's clearing.
    private static let hammockEye = SIMD3<Float>(4.12, 3.97, 6.9)
    private static var hammockLook: SIMD3<Float> { hammockSeat + hammockAlong * 0.6 + SIMD3(0, 0.9, 0) }

    /// Where the chick stands at a spot of this place, what it faces there, and any
    /// waypoints on the way (the farm's prop corner is reached past the plot).
    private func stand(at kind: PiyakSpot.Kind) -> (point: SIMD2<Float>, facing: Float, via: [SIMD2<Float>])? {
        switch (place, kind) {
        case (.street, .snackStall): return (PiyakSnackCart.stand, PiyakSnackCart.standFacing, [])
        case (.street, .outfitShop): return (Self.outfitStand, -1.25, [])
        case (.farm, .garden): return (Self.plotStand, Self.plotFacing, [])
        case (.roof, .photo): return (Self.photoStand, 0.3, [])
        case (.camp, .campfire): return (Self.fireSeat, Self.fireFacing, [])
        case (.street, .vending): return (Self.vendingStand, Self.vendingFacing, [])
        case (.farm, .flowers): return (Self.flowerStand, Self.flowerFacing, [])
        case (.roof, .bubbles): return (Self.bubbleStand, Self.bubbleFacing, [])
        case (.camp, .hammock): return (Self.hammockStand, Self.hammockOut + .pi, [])
        case (_, .placeProp):
            guard let spot = OutdoorBuilder.propSpot(place.rawValue) else { return nil }
            return (SIMD2(spot.visit.x, spot.visit.z), spot.visit.facing, spot.detour.reversed().map { SIMD2($0.x, $0.z) })
        default: return nil
        }
    }

    @discardableResult
    func go(to spot: PiyakSpot, admire: Bool, arrived: @escaping () -> Void) -> Bool {
        stateLock.lock(); defer { stateLock.unlock() }
        guard let stand = stand(at: spot.kind), let (token, working) = takeOver() else { return false }
        // New clothes are shown off right away, wherever the chick stands as the place comes back.
        let showsOff = admire && spot.kind == .outfitShop
        var cursor = point
        var actions: [SCNAction] = []
        for stop in showsOff ? [] : stand.via + [stand.point] {
            // The street's snack cart stands at the road's edge: walks go round it.
            let around = place == .street ? PiyakSnackCart.detour(from: cursor, to: stop) : []
            for point in around + [stop] {
                actions += path(from: cursor, to: point, working: working, label: spot.walkLabel, hurry: true, token: token)
                cursor = point
            }
        }
        let here = cursor
        if admire {
            // Turned to the viewer (the camera follows from the front), so the joy shows on its face.
            let facing: Float = 0.3
            actions += visit(PiyakOutdoorSpot(label: spot.kind == .outfitShop ? "새 옷 어때? 잘 어울려?" : "새로 놓은 게 마음에 쏙 들어!",
                                              x: here.x, z: here.y, facing: facing, pose: .cheer, duration: 3), token: token)
        } else {
            var look = visit(PiyakOutdoorSpot(label: spot.arrival, x: here.x, z: here.y, facing: stand.facing,
                                              pose: spot.kind == .photo ? .greet : .inspect, duration: 3.2), token: token)
            // After the turn and the line: the spot opens while the chick looks it over.
            look.insert(event(token: token) { _ in arrived() }, at: 3)
            actions += look
        }
        actions += finish(at: here, working: working, token: token)
        scene.rootNode.runAction(.sequence(actions), forKey: "piyak.life")
        return true
    }

    // MARK: - Wild flowers (farm)

    /// Leans in to the flowers for a long sniff, then: "에… 에취!" Petals fly, the head shakes.
    private func sniff() -> Bool {
        guard place == .farm, let (token, working) = takeOver() else { return false }
        for (i, petal) in crumbs.enumerated() {
            petal.geometry?.firstMaterial?.diffuse.contents = Self.uiColor(i % 3 == 2 ? 0xFFE28A : 0xFFFFFF)
        }
        let stand = Self.flowerStand
        var actions = path(from: point, to: stand, working: working, token: token)
        actions += [
            turn(toward: Self.flowerFacing, token: token),
            announcement("킁킁, 꽃향기 맡는 중", token: token),
            pose(duration: 2.8, token: token) { $0.performSniff($1) },
            announcement("에… 에취!", token: token),
            pose(duration: 1.0, token: token) { $0.performSniff(2.8 + $1) },
            announcement("헤헤, 꽃가루가 간지러웠어", token: token),
            pose(duration: 2.0, token: token) { $0.performSniff(3.8 + $1) },
            event(token: token) { behavior in
                behavior.neutral()
                behavior.moveChick(to: stand)
            },
        ]
        actions += finish(at: stand, working: working, token: token)
        scene.rootNode.runAction(.sequence(actions), forKey: "piyak.life")
        return true
    }

    /// 0–2.2 s leaning in and sniffing, eyes dreamy; 2.2–2.8 s the build-up, head back and
    /// eyes screwed shut; 2.8 s the sneeze, a jolt forward with a puff and petals; then a
    /// shake of the head and a rub of the beak.
    private func performSniff(_ t: Double) {
        neutral()
        let lean = Self.smooth(t / 0.6) * (1 - Self.smooth((t - 2.15) / 0.35))
        let windUp = Self.smooth((t - 2.2) / 0.5) * (1 - Self.smooth((t - 2.8) / 0.08))
        let sneeze = t > 2.8 && t < 3.4 ? sin(.pi * (t - 2.8) / 0.6) : 0
        let after = Self.smooth((t - 3.3) / 0.3) * (1 - Self.smooth((t - 5.5) / 0.3))
        let sniffs = t > 0.7 && t < 2.1 ? sin(t * 19) * 0.035 : 0
        rig["bodyRig"]?.eulerAngles.x = SCNFloat(0.3 * lean + 0.22 * sneeze - 0.06 * windUp)
        rig["headRig"]?.eulerAngles.x = SCNFloat(0.32 * lean + sniffs - 0.3 * windUp + 0.42 * sneeze)
        rig["bodyRig"]?.scale.y *= SCNFloat(1 + 0.04 * windUp)
        // Wings: back for balance as it leans, flung out by the sneeze.
        rig["wing.right"]?.eulerAngles.z += SCNFloat(0.25 * lean + 0.35 * windUp + 1.0 * sneeze)
        rig["wing.left"]?.eulerAngles.z -= SCNFloat(0.25 * lean + 0.35 * windUp + 1.0 * sneeze)
        // Eyes: half shut and dreamy at the scent, screwed shut for the sneeze, squinting after.
        let dreamy = Self.smooth((t - 0.8) / 0.3) * lean
        let shut = max(windUp, sneeze > 0 ? 1 : 0)
        rig["eyes"]?.scale.y *= SCNFloat(max(0.12, 1 - 0.5 * dreamy - 0.88 * shut - 0.45 * after))
        if t < 2.2 { blink(t) }
        // After: a quick shake of the head, then the right wing rubs the beak.
        let shake = t > 3.35 && t < 4.2 ? sin((t - 3.35) * 30) * 0.28 * (1 - (t - 3.35) / 0.85) : 0
        rig["headRig"]?.eulerAngles.y = SCNFloat(shake)
        let rub = Self.smooth((t - 4.1) / 0.3) * (1 - Self.smooth((t - 5.2) / 0.3))
        rig["wing.right"]?.eulerAngles.x = SCNFloat((-1.25 + sin(t * 16) * 0.12) * rub)
        rig["headRig"]?.eulerAngles.z = SCNFloat(-0.12 * rub + sin(t * 7) * 0.05 * after)
        // The sneeze's puff from the beak, and petals blown off the flower.
        let d = t - 2.85
        for (i, puff) in steam.enumerated() where d > 0 && d < 0.7 {
            puff.isHidden = false
            let spread = Double(i) - 1
            puff.position = SCNVector3(SCNFloat(spread * 0.12 * d * 2), SCNFloat(1.3 - 0.2 * d + spread * 0.04), SCNFloat(1.0 + d * 1.1))
            let grow = SCNFloat(0.9 + d * 2.2)
            puff.scale = SCNVector3(grow, grow, grow)
            puff.opacity = CGFloat((1 - d / 0.7) * 0.7)
        }
        let flower = SIMD3<Double>(0, 0.5, Double(simd_distance(Self.flowerAt, Self.flowerStand)))
        for (i, petal) in crumbs.enumerated() where d > 0 && d < 1.9 {
            let a = Double(i) / Double(crumbs.count) * 2 * .pi
            let fly = SIMD3(cos(a) * 0.55, 1.1 + sin(a * 2) * 0.3, 0.5 + sin(a) * 0.35)
            let p = flower + fly * d + SIMD3(sin(d * 6 + a) * 0.06, -0.55 * d * d, 0)
            petal.isHidden = false
            petal.position = SCNVector3(SCNFloat(p.x), SCNFloat(max(0.05, p.y)), SCNFloat(p.z))
            petal.eulerAngles = SCNVector3(SCNFloat(d * 5 + a), SCNFloat(a), SCNFloat(d * 3))
            petal.scale = SCNVector3(3.0, 0.8, 2.2)
            petal.opacity = CGFloat(1 - Self.smooth((d - 1.4) / 0.5))
        }
    }

    // MARK: - Bubbles (roof)

    /// When each bubble leaves the wand: four on the first blow, four on the second.
    private static let bubbleTimes: [Double] = [0.8, 1.05, 1.3, 1.55, 2.75, 3.0, 3.25, 3.5]
    private static let bubbleDuration: TimeInterval = 7.2

    /// On the mat: the wand comes up, two long blows send bubbles drifting off and up,
    /// and the chick watches them go, delighted.
    private func blowBubbles() -> Bool {
        guard place == .roof, let (token, working) = takeOver() else { return false }
        let stand = Self.bubbleStand
        var actions = path(from: point, to: stand, working: working, token: token)
        let duration = Self.bubbleDuration
        actions += [
            turn(toward: Self.bubbleFacing, token: token),
            announcement("후~ 비눗방울 부는 중", token: token),
            pose(duration: 4.0, token: token) { $0.performBubbles($1, duration: duration) },
            announcement("와, 비눗방울이 하늘로 날아가!", token: token),
            pose(duration: duration - 4.0, token: token) { $0.performBubbles(4.0 + $1, duration: duration) },
            event(token: token) { behavior in
                behavior.neutral()
                behavior.moveChick(to: stand)
            },
        ]
        actions += finish(at: stand, working: working, token: token)
        scene.rootNode.runAction(.sequence(actions), forKey: "piyak.life")
        return true
    }

    private func performBubbles(_ t: Double, duration: Double) {
        neutral()
        blink(t)
        let envelope = min(Self.smooth(t / 0.5), Self.smooth((duration - t) / 0.5))
        let holding = Self.smooth(t / 0.45) * (1 - Self.smooth((t - 3.7) / 0.4))
        wand.isHidden = holding < 0.05
        wand.scale = SCNVector3(SCNFloat(holding), SCNFloat(holding), SCNFloat(holding))
        rig["wing.right"]?.eulerAngles.x = SCNFloat(-1.15 * holding)
        rig["wing.right"]?.eulerAngles.z -= SCNFloat(0.25 * holding)
        // Blowing: the head leans to the ring and the chick puffs up, then lets it out.
        var blow = 0.0
        for (start, end) in [(0.65, 1.75), (2.6, 3.7)] where t > start && t < end {
            blow = sin(.pi * (t - start) / (end - start))
        }
        rig["headRig"]?.eulerAngles.x = SCNFloat(0.06 * holding + 0.05 * blow)
        rig["bodyRig"]?.scale.x *= SCNFloat(1 + 0.03 * blow)
        rig["bodyRig"]?.scale.z *= SCNFloat(1 + 0.03 * blow)
        // Between blows and after: the head follows the bubbles up and to the right.
        let watch = max(0, 1 - blow) * (t > 1.6 ? 1 : 0) * envelope
        rig["headRig"]?.eulerAngles.x -= SCNFloat(0.22 * watch * (0.6 + 0.4 * sin(t * 0.9)))
        rig["headRig"]?.eulerAngles.y = SCNFloat(-0.25 * watch * sin(t * 0.7 + 0.5))
        // Once the wand is down: delight, wings fluttering.
        let joy = Self.smooth((t - 4.0) / 0.4) * envelope
        let flutter = (0.9 + sin(t * 13) * 0.3) * joy
        rig["wing.right"]?.eulerAngles.z += SCNFloat(flutter)
        rig["wing.left"]?.eulerAngles.z -= SCNFloat(flutter)
        rig["eyes"]?.scale.y *= SCNFloat(1 - 0.6 * joy)
        // The bubbles, out in the world: off the wand, away from the chick and up, swaying.
        let yaw = Double(chick.eulerAngles.y)
        let ahead = SIMD3(sin(yaw), 0, cos(yaw)), right = SIMD3(cos(yaw), 0, -sin(yaw))
        let ring = chick.simdConvertPosition(PiyakPlayProps.wandRing, to: nil)
        let origin = SIMD3<Double>(Double(ring.x), Double(ring.y), Double(ring.z))
        for (i, bubble) in bubbles.enumerated() {
            let age = t - Self.bubbleTimes[i]
            let life = 2.9 + Double(i % 3) * 0.35
            guard age > 0, age < life else { continue }
            let spread = Double(i % 4) * 0.28 - 0.42
            let p = origin + (ahead * 0.7 + right * spread) * age + SIMD3(0, 0.45 * age, 0)
                + right * sin(age * 2.3 + Double(i)) * 0.12
            bubble.isHidden = false
            bubble.simdPosition = SIMD3(Float(p.x), Float(p.y), Float(p.z))
            // Grows off the ring, wobbles, and pops at the end of its life.
            let popping = Self.smooth((age - life + 0.18) / 0.18)
            let size = Self.smooth(age / 0.3) * (1 + 0.04 * sin(age * 9)) * (1 + 0.35 * popping)
            bubble.simdScale = SIMD3(Float(size), Float(size * (1 - 0.05 * sin(age * 7))), Float(size))
            bubble.opacity = CGFloat(1 - popping)
        }
    }

    // MARK: - Hammock (camp)

    private static let hammockNapLength: TimeInterval = 12

    /// A hop up into the hammock, a nap with z's floating up while it rocks a little,
    /// a hop down, and a big stretch.
    private func hammockNap() -> Bool {
        guard place == .camp, let (token, working) = takeOver() else { return false }
        let stand = Self.hammockStand
        let ground = SIMD3(stand.x, stage.ground(stand.x, stand.y) + 0.02, stand.y)
        let seat = Self.hammockSeat
        var actions = path(from: point, to: stand, working: working, token: token)
        let nap = Self.hammockNapLength
        actions += [
            turn(toward: Self.hammockOut, token: token),
            announcement("해먹으로 폴짝!", token: token),
            event(token: token) { $0.swing?.turn(true) },
            pose(duration: 0.85, token: token) { $0.performHop($1 / 0.85, from: ground, to: seat) },
            announcement("해먹에서 흔들흔들 낮잠 자는 중", token: token),
            pose(duration: nap, token: token) { $0.performHammock($1, duration: nap, seat: seat) },
            pose(duration: 0.7, token: token) { $0.performHop($1 / 0.7, from: seat, to: ground) },
            event(token: token) { behavior in
                behavior.neutral()
                behavior.moveChick(to: stand)
            },
        ]
        actions += visit(PiyakOutdoorSpot(label: "아함, 잘 잤다!", x: stand.x, z: stand.y, facing: Self.hammockOut,
                                          pose: .stretch, duration: 2.6), token: token)
        actions.append(event(token: token) { $0.swing?.turn(false) })
        actions += finish(at: stand, working: working, token: token)
        scene.rootNode.runAction(.sequence(actions), forKey: "piyak.life")
        return true
    }

    /// A hop from one point to another along an arc: crouch, spring, tuck, and land.
    private func performHop(_ p: Double, from a: SIMD3<Float>, to b: SIMD3<Float>) {
        neutral()
        let f = Float(Self.smooth(p))
        var at = a + (b - a) * f
        at.y += Float(sin(min(1, max(0, p)) * .pi)) * 0.55
        chick.simdPosition = at
        // Crouches to spring, and again as it lands.
        let crouch = (p < 0.18 ? sin(p / 0.18 * .pi) : 0) + (p > 0.82 ? sin(min(1, (p - 0.82) / 0.18) * .pi) : 0)
        rig["bodyRig"]?.scale.y *= SCNFloat(1 - 0.12 * crouch + 0.06 * sin(p * .pi))
        rig["wing.right"]?.eulerAngles.z += SCNFloat(1.2 * sin(p * .pi))
        rig["wing.left"]?.eulerAngles.z -= SCNFloat(1.2 * sin(p * .pi))
        rig["foot.left"]?.eulerAngles.x = SCNFloat(-0.4 * sin(p * .pi))
        rig["foot.right"]?.eulerAngles.x = SCNFloat(-0.4 * sin(p * .pi))
    }

    /// Settled in the hammock: feet out, eyes shut, the head nodding as it rocks; z's rise.
    private func performHammock(_ t: Double, duration: Double, seat: SIMD3<Float>) {
        neutral()
        chick.simdPosition = seat
        let p = min(Self.smooth(t / 1.0), Self.smooth((duration - t) / 0.8))
        let rock = sin(t * 1.7) * 0.045 * p
        // Lies down along the hammock (a roll about its own front), rocking a little.
        let roll = Self.hammockRoll * Float(p)
        chick.eulerAngles.z = SCNFloat(-roll) + SCNFloat(rock)
        rig["foot.left"]?.eulerAngles.x = SCNFloat(-0.9 * p)
        rig["foot.right"]?.eulerAngles.x = SCNFloat(-0.9 * p)
        rig["foot.left"]?.position.z += SCNFloat(0.18 * p)
        rig["foot.right"]?.position.z += SCNFloat(0.18 * p)
        rig["bodyRig"]?.eulerAngles.x = SCNFloat(-0.12 * p)
        rig["bodyRig"]?.scale.y *= SCNFloat(1 - 0.1 * p + sin(t * 1.3) * 0.012 * p)
        rig["headRig"]?.position.y -= SCNFloat(0.12 * p)
        rig["headRig"]?.eulerAngles.x = SCNFloat((0.08 + max(0, sin(t * 0.9)) * 0.08) * p)
        rig["headRig"]?.eulerAngles.z = SCNFloat(-rock * 0.6)
        rig["wing.right"]?.eulerAngles.z += SCNFloat(0.15 * p)
        rig["wing.left"]?.eulerAngles.z -= SCNFloat(0.15 * p)
        let asleep = Self.smooth((t - 1.4) / 0.5) * Self.smooth((duration - 1.0 - t) / 0.4)
        rig["eyes"]?.scale.y *= SCNFloat(1 - 0.88 * asleep)
        if asleep < 0.5 { blink(t) }
        // The z's rise from over the head, up and off along the hammock, in front of the
        // leaves (they are drawn over them anyway).
        let along = Self.hammockAlong, front = SIMD3(Self.hammockSide.x, 0, Self.hammockSide.y)
        let head = seat + along * (1.62 * sin(roll)) + SIMD3(0, 1.62 * cos(roll), 0)
        for (i, snore) in snores.enumerated() {
            let q = (t * 0.3 + Double(i) / 3).truncatingRemainder(dividingBy: 1)
            snore.isHidden = asleep < 0.05
            let size = Float(0.28 + q * 0.22)
            snore.simdScale = SIMD3(repeating: size)
            let sway = Float(sin(q * 6 + Double(i)) * 0.06)
            snore.simdPosition = head + along * (0.2 + Float(q) * 0.45 + sway) + front * 0.5
                + SIMD3(0, Float(0.75 + q * 0.8), 0)
            snore.opacity = CGFloat(sin(q * .pi) * asleep)
        }
    }

    // MARK: - Photo (roof)

    @discardableResult
    func pose(forPhoto style: Int, moment: @escaping () -> Void) -> Bool {
        stateLock.lock(); defer { stateLock.unlock() }
        guard let (token, working) = takeOver() else { return false }
        let here = point
        var actions: [SCNAction] = [
            turn(toward: facingCamera(from: here), token: token),
            announcement("찰칵! 사진 찍는 중", token: token),
            pose(duration: 0.9, token: token) { $0.performPhoto(style, $1) },
            event(token: token) { _ in moment() },
            pose(duration: 1.5, token: token) { $0.performPhoto(style, $1 + 0.9) },
            event(token: token) { behavior in
                behavior.neutral()
                behavior.moveChick(to: here)
            },
        ]
        actions += finish(at: here, working: working, token: token)
        scene.rootNode.runAction(.sequence(actions), forKey: "piyak.life")
        return true
    }

    /// Three photo poses: a wave, both wings up, a heart over the head. Held still from
    /// 0.35 s to 2 s; the picture is taken at 0.9 s.
    private func performPhoto(_ style: Int, _ t: Double) {
        neutral()
        let e = min(Self.smooth(t / 0.35), Self.smooth((2.4 - t) / 0.4))
        switch style % 3 {
        case 0:
            rig["wing.right"]?.eulerAngles.z += SCNFloat(1.75 * e)
            rig["headRig"]?.eulerAngles.z = SCNFloat(-0.15 * e)
            rig["bodyRig"]?.eulerAngles.z = SCNFloat(0.04 * e)
        case 1:
            rig["wing.right"]?.eulerAngles.z += SCNFloat(1.6 * e)
            rig["wing.left"]?.eulerAngles.z -= SCNFloat(1.6 * e)
            rig["headRig"]?.eulerAngles.x = SCNFloat(-0.08 * e)
            rig["bodyRig"]?.scale.y *= SCNFloat(1 + 0.03 * e)
        default:
            rig["wing.right"]?.eulerAngles.z += SCNFloat(2.35 * e)
            rig["wing.left"]?.eulerAngles.z -= SCNFloat(2.35 * e)
            rig["eyes"]?.scale.y *= SCNFloat(1 - 0.65 * e)
            for (i, heart) in hearts.enumerated() {
                heart.isHidden = e < 0.3
                heart.position = SCNVector3(SCNFloat(i == 0 ? -0.95 : 0.95), SCNFloat(1.95 + 0.1 * sin(t * 4 + Double(i))), 0.3)
                let grow = SCNFloat(0.8 * e)
                heart.scale = SCNVector3(grow, grow, grow * 0.75)
                heart.opacity = CGFloat(e)
            }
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
        swing?.turn(false)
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
        working = nil; isReacting = false; activeSpot = nil; activity = ""; resting = false
        swing?.turn(false)
        releaseGarden()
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
        // A break at the camp is spent by the fire with a marshmallow, until work resumes.
        if resting { return fireside(from: start, working: working, token: token, loop: true) }
        let spots = stage.spots
        guard !spots.isEmpty else { return [] }
        // Waypoints are never a resting place, so restart at a real stop.
        // Resume at the spot nearest to where the chick stands, then keep the loop order.
        let nearest = spots.indices.filter { spots[$0].pose != .pass }.min { simd_distance(SIMD2(spots[$0].x, spots[$0].z), start) <
                                          simd_distance(SIMD2(spots[$1].x, spots[$1].z), start) } ?? 0
        let ordered = Array(spots[nearest...] + spots[..<nearest])
        // With a crop in the farm plot, the walk looks in on it right after the greeting.
        var stops: [PiyakOutdoorSpot?] = ordered
        if plot != nil, (gardenHeld ? pendingGarden : garden) != nil,
           let greeting = ordered.firstIndex(where: { $0.x == spots[0].x && $0.z == spots[0].z }) {
            stops.insert(nil, at: greeting + 1)
        }
        // The farm's own walk knows nothing of the plot, so it goes round it; elsewhere the
        // place's walk is followed as it was laid out.
        let step: (SIMD2<Float>, SIMD2<Float>) -> [SCNAction] = { [self] from, to in
            plot != nil ? path(from: from, to: to, working: working, token: token)
                        : walk(from: from, to: to, working: working, token: token)
        }
        var actions = step(start, SIMD2(ordered[0].x, ordered[0].z))
        var loop: [SCNAction] = []
        var cursor = SIMD2(ordered[0].x, ordered[0].z)
        for stop in stops {
            let target = stop.map { SIMD2($0.x, $0.z) } ?? Self.plotStand
            loop += step(cursor, target)
            if let spot = stop {
                if spot.pose != .pass { loop += visit(spot, token: token) }
            } else {
                loop += plotVisit(token: token)
            }
            cursor = target
        }
        loop += step(cursor, SIMD2(ordered[0].x, ordered[0].z))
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

    /// `hurry`: a brisker trot, for a spot picked on the home screen.
    private func walk(from start: SIMD2<Float>, to end: SIMD2<Float>, working: Bool,
                      label: String? = nil, hurry: Bool = false, token: UInt64) -> [SCNAction] {
        let distance = Double(simd_distance(start, end))
        guard distance > 0.03 else { return [] }
        let duration = max(0.8, distance / (hurry ? 1.9 : working ? 1.05 : 0.9))
        let stride = hurry ? 0.4 : 0.56
        let heading = Float(atan2(Double(end.x - start.x), Double(end.y - start.y)))
        return [
            turn(toward: heading, token: token),
            announcement(label ?? stage.walkLabel, token: token),
            pose(duration: duration, token: token) { behavior, t in
                let progress = Float(min(1, t / duration))
                behavior.neutral()
                behavior.moveChick(to: start + (end - start) * progress)
                let envelope = min(Self.smooth(t / 0.2), Self.smooth((duration - t) / 0.2))
                let gait = sin(t * .pi * 2 / stride) * envelope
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
        produceHolder.isHidden = true
        stick.holder.isHidden = true
        puffs.forEach { $0.isHidden = true }
        wand.isHidden = true
        bubbles.forEach { $0.isHidden = true }
        snores.forEach { $0.isHidden = true }
        // Only the hammock rocks the whole chick; everything else turns it about y alone.
        chick.eulerAngles.x = 0; chick.eulerAngles.z = 0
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

/// Moves the outdoor camera to a set view (an eye and a point to look at) and back, easing in
/// and out. It runs after the camera's own follow constraint and blends from that result, so
/// the follow stays smooth underneath and nothing jumps when the camera returns.
private final class CameraSwing {
    private let eye: SIMD3<Float>
    private let orientation: simd_quatf
    private let lock = NSLock()
    private var wanted: Float = 0
    private var amount: Float = 0

    init(eye: SIMD3<Float>, look: SIMD3<Float>) {
        self.eye = eye
        let back = simd_normalize(eye - look)
        let right = simd_normalize(simd_cross(SIMD3<Float>(0, 1, 0), back))
        let up = simd_cross(back, right)
        orientation = simd_quatf(simd_float3x3(columns: (right, up, back)))
    }

    func turn(_ on: Bool) {
        lock.lock(); wanted = on ? 1 : 0; lock.unlock()
    }

    var constraint: SCNTransformConstraint {
        SCNTransformConstraint(inWorldSpace: true) { [weak self] _, transform in
            self?.apply(transform) ?? transform
        }
    }

    private func apply(_ transform: SCNMatrix4) -> SCNMatrix4 {
        lock.lock()
        amount += (wanted - amount) * 0.04
        if abs(wanted - amount) < 0.001 { amount = wanted }
        let a = amount
        lock.unlock()
        guard a > 0 else { return transform }
        let eased = a * a * (3 - 2 * a)
        let follow = simd_float4x4(transform)
        let from = SIMD3(follow.columns.3.x, follow.columns.3.y, follow.columns.3.z)
        let facing = simd_quatf(simd_float3x3(columns: (
            SIMD3(follow.columns.0.x, follow.columns.0.y, follow.columns.0.z),
            SIMD3(follow.columns.1.x, follow.columns.1.y, follow.columns.1.z),
            SIMD3(follow.columns.2.x, follow.columns.2.y, follow.columns.2.z))))
        var pose = simd_float4x4(simd_slerp(facing, orientation, eased))
        pose.columns.3 = SIMD4(from + (eye - from) * eased, 1)
        return SCNMatrix4(pose)
    }
}
