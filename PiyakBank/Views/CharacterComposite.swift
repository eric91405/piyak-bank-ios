import SwiftUI
import SwiftData
import SceneKit
import simd

struct CharacterComposite: View {
    @Query private var owned: [OwnedItem]
    @Query private var catalog: [CatalogItem]
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.scenePhase) private var phase
    var showRoom = true
    var fillRoom = false
    var isWorking = false
    var workedHours: Double = 0
    var preview: [String: String]?
    var animateLife = false
    var allowsInspection = false
    var inspectionYaw: Double = 0
    var inspectionZoom: Double = 1
    var inspectionResetID = 0
    var interactionID = 0
    var onInteract: (() -> Void)?
    /// A spoken request from the home screen (말 걸기).
    var talk: PiyakTalkRequest?
    /// Something just done at the place: a snack, a seed, a harvest, a marshmallow.
    var placeAction: PlaceActionRequest?
    /// The farm plot's crop, if any.
    var garden: GardenPlot?
    /// The shift is paused (잠깐 쉬기).
    var onBreak = false
    /// A new value asks for a photo (roof). `onPhoto` gets the picture, or nil if none could be taken.
    var photoID = 0
    var onPhoto: (UIImage?) -> Void = { _ in }
    /// A spot picked on the home screen (갈 곳): the chick walks there, then `onArrive` opens it.
    var spotRequest: SpotRequest?
    var onArrive: (SpotRequest) -> Void = { _ in }
    var onActivity: (String) -> Void = { _ in }
    /// Set by the home screen. `nil` keeps the classic room framing used elsewhere.
    var place: PiyakPlace?
    var expanded = false
    @AppStorage(PiyakRooms.storageKey) private var roomLayouts = ""
    @State private var visible = false
    @State private var intersectsScreen = true
    @State private var powerLimited = ProcessInfo.processInfo.isLowPowerModeEnabled
    @State private var thermalState = ProcessInfo.processInfo.thermalState

    private var equipped: [String: String] {
        if let preview { return preview }
        var result: [String: String] = [:]
        for item in owned { if let slot = item.equippedSlotRaw { result[slot] = item.catalogId } }
        return result
    }
    private var accessibilityDescription: String {
        // A place's own prop is only there; other places' props are not in this scene.
        let shown = DecorSlot.allCases.filter { $0.outdoorPlace == nil || (showRoom && $0.outdoorPlace == place?.rawValue) }
        let names = shown.compactMap { slot in
            equipped[slot.rawValue].flatMap { id in catalog.first { $0.id == id }?.displayName }
        }
        let wearing = names.isEmpty ? "기본 차림이에요" : "\(names.joined(separator: ", "))을 착용했어요"
        if let place, place.isOutdoor { return "\(place.title)의 삐약이. \(wearing)" }
        if showRoom, let place, place != .room { return "삐약이의 \(place.title). \(wearing)" }
        return showRoom ? "삐약이의 방. \(wearing)" : "삐약이. \(wearing)"
    }
    private var shouldAnimate: Bool {
        animateLife && renderingEnabled && !motionReduced && !powerLimited
            && thermalState != .serious && thermalState != .critical
    }
    private var motionReduced: Bool {
        #if DEBUG
        if CommandLine.arguments.contains("--piyak-reduce-motion") { return true }
        #endif
        return reduceMotion
    }
    private var renderingEnabled: Bool { visible && intersectsScreen && phase == .active }
    private var preferredFramesPerSecond: Int {
        #if DEBUG
        // A/B the previous cadence on the same simulator without a second build.
        if CommandLine.arguments.contains("--debug-room-24fps") { return 24 }
        #endif
        return powerLimited || thermalState != .nominal ? 30 : 60
    }
    private var playbackPauseReason: PiyakPause? {
        guard animateLife, visible, intersectsScreen, phase == .active else { return nil }
        if thermalState == .serious || thermalState == .critical { return .hot }
        if powerLimited { return .lowPower }
        if motionReduced { return .reduceMotion }
        return nil
    }
    private var debugPlaybackGate: String? {
        #if DEBUG
        guard CommandLine.arguments.contains("--debug-room-status") else { return nil }
        return "life=\(animateLife) visible=\(visible) viewport=\(intersectsScreen) phase=\(phase) reduceMotion=\(reduceMotion) lowPower=\(powerLimited) thermal=\(thermalState.rawValue)"
        #else
        return nil
        #endif
    }
    var body: some View {
        PiyakSceneView(equipped: equipped, working: isWorking,
                       animated: shouldAnimate, icon: !showRoom,
                       renderingEnabled: renderingEnabled,
                       preferredFramesPerSecond: preferredFramesPerSecond,
                       animateInspection: !motionReduced,
                       allowsInspection: allowsInspection, inspectionYaw: inspectionYaw,
                       inspectionZoom: inspectionZoom, inspectionResetID: inspectionResetID,
                       interactionID: interactionID, onInteract: onInteract, talk: talk, placeAction: placeAction,
                       garden: garden, onBreak: onBreak, photoID: photoID, onPhoto: onPhoto,
                       spotRequest: spotRequest, onArrive: onArrive,
                       onActivity: onActivity, place: showRoom ? place : nil,
                       layout: PiyakRooms.layout(for: place?.isIndoor == true ? place?.rawValue ?? "room" : "room", stored: roomLayouts),
                       expanded: expanded,
                       debugPlaybackGate: debugPlaybackGate, playbackPauseReason: playbackPauseReason)
            // A SceneKit view exposes nothing useful to VoiceOver on its own, so the
            // room is described as a single element instead of being skipped entirely.
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(accessibilityDescription)
            .accessibilityAddTraits(onInteract == nil ? [] : .isButton)
            .accessibilityHint(onInteract == nil ? "" : "두 번 탭하면 삐약이와 놀아요")
            .accessibilityAction { onInteract?() }
            .onGeometryChange(for: CGRect.self) { geometry in
                geometry.frame(in: .global)
            } action: { frame in
                // Keep the last known visibility until direct observation has
                // a usable frame; an initial empty measurement is not evidence
                // that the room is outside the viewport.
                guard !frame.isNull, !frame.isInfinite, frame.width > 0, frame.height > 0,
                      [frame.minX, frame.minY, frame.width, frame.height].allSatisfy(\.isFinite) else {
                    #if DEBUG
                    if CommandLine.arguments.contains("--debug-room-status") {
                        print("[PiyakRoom] viewport measurement deferred: frame=\(frame)")
                    }
                    #endif
                    return
                }
                let screen = UIScreen.main.bounds
                guard !screen.isNull, !screen.isInfinite, screen.width > 0, screen.height > 0 else { return }
                let intersection = frame.intersection(screen)
                let visible = !intersection.isNull && intersection.height > 24 && intersection.width > 0
                #if DEBUG
                if CommandLine.arguments.contains("--debug-room-status") {
                    print("[PiyakRoom] viewport frame=\(frame) screen=\(screen) intersection=\(intersection) visible=\(visible)")
                }
                #endif
                if intersectsScreen != visible { intersectsScreen = visible }
            }
            .onAppear { visible = true }
            .onDisappear { visible = false }
            .onReceive(NotificationCenter.default.publisher(for: .NSProcessInfoPowerStateDidChange)) { _ in
                powerLimited = ProcessInfo.processInfo.isLowPowerModeEnabled
            }
            .onReceive(NotificationCenter.default.publisher(for: ProcessInfo.thermalStateDidChangeNotification)) { _ in
                thermalState = ProcessInfo.processInfo.thermalState
            }
    }
}

struct PiyakSceneView: UIViewRepresentable {
    var equipped: [String: String]
    var working = false
    var animated = true
    var icon = false
    var renderingEnabled = true
    var preferredFramesPerSecond = 60
    var animateInspection = true
    var allowsInspection = false
    var inspectionYaw: Double = 0
    var inspectionZoom: Double = 1
    var inspectionResetID = 0
    var interactionID = 0
    var onInteract: (() -> Void)?
    var talk: PiyakTalkRequest?
    var placeAction: PlaceActionRequest?
    var garden: GardenPlot?
    var onBreak = false
    var photoID = 0
    var onPhoto: (UIImage?) -> Void = { _ in }
    var spotRequest: SpotRequest?
    var onArrive: (SpotRequest) -> Void = { _ in }
    var onActivity: (String) -> Void = { _ in }
    var place: PiyakPlace?
    /// Which room and where its furniture stands; the classic room unless the place is another room.
    var layout: PiyakRoomLayout = .standard
    var expanded = false
    var debugPlaybackGate: String?
    var playbackPauseReason: PiyakPause?

    final class Coordinator: NSObject {
        var key = ""
        var behavior: PiyakLife?
        var outdoorCamera: PiyakOutdoorCamera?
        var roomFraming: Bool?
        var onActivity: (String) -> Void = { _ in }
        var invalidated = false
        var sceneGeneration = 0
        var lastActivity = ""
        var wasAnimating = false
        var renderingEnabled = false
        var lifeAnimating = false
        var playbackPauseReason: PiyakPause?
        var onInteract: (() -> Void)?
        var lastInteractionID: Int?
        /// A request already present at the first update is not replayed.
        var talkSynced = false
        var lastTalkID: Int?
        var placeActionSynced = false
        var lastPlaceActionID: Int?
        var lastPhotoID: Int?
        var onPhoto: (UIImage?) -> Void = { _ in }
        var spotSynced = false
        var lastSpotID: Int?
        var onArrive: (SpotRequest) -> Void = { _ in }
        private var characterTap: UITapGestureRecognizer?
        private(set) var inspectionEnabled = false
        private weak var inspectionView: SCNView?
        private let observedGestures = NSHashTable<UIGestureRecognizer>.weakObjects()
        private var activeGestures: Set<ObjectIdentifier> = []
        private var inspectionOrigin = SIMD3<Float>.zero
        private(set) var inspectionTarget = SCNVector3Zero
        private var inspectionScale: Double = 1
        private var inspectionInput: (yaw: Double, zoom: Double, resetID: Int)?
        private var inspectionTransition = 0
        private var isTransitioning = false
        var isInspecting: Bool { inspectionEnabled && !activeGestures.isEmpty }
        #if DEBUG
        var lastDiagnostic = ""
        let frameProbe = PiyakFrameProbe()
        #endif

        func enableCharacterTap(in view: SCNView, enabled: Bool) {
            guard enabled else {
                if let characterTap { view.removeGestureRecognizer(characterTap) }
                characterTap = nil
                return
            }
            guard characterTap == nil else { return }
            let tap = UITapGestureRecognizer(target: self, action: #selector(tappedCharacter(_:)))
            tap.cancelsTouchesInView = false
            view.addGestureRecognizer(tap)
            characterTap = tap
        }

        @objc private func tappedCharacter(_ gesture: UITapGestureRecognizer) {
            guard !invalidated, gesture.state == .ended, let view = gesture.view as? SCNView,
                  Self.touchesCharacter(at: gesture.location(in: view), in: view) else { return }
            onInteract?()
        }

        /// The chick itself is the play button, so a prop in front of it or a tap just
        /// beside its outline still counts.
        private static func touchesCharacter(at point: CGPoint, in view: SCNView) -> Bool {
            let hits = view.hitTest(point, options: [.searchMode: SCNHitTestSearchMode.all.rawValue])
            if hits.contains(where: { isCharacter($0.node) }) { return true }
            guard let chick = view.scene?.rootNode.childNode(withName: "piyak", recursively: true),
                  let camera = view.pointOfView else { return false }
            let (localCenter, localRadius) = chick.boundingSphere
            let center = chick.convertPosition(localCenter, to: nil)
            let radius = simd_length(chick.simdConvertVector(simd_float3(localRadius, 0, 0), to: nil))
            let edge = SCNVector3(simd_float3(center) + camera.simdWorldRight * radius)
            let projectedCenter = view.projectPoint(center), projectedEdge = view.projectPoint(edge)
            guard projectedCenter.z > 0, projectedCenter.z < 1 else { return false }
            let reach = hypot(CGFloat(projectedEdge.x - projectedCenter.x), CGFloat(projectedEdge.y - projectedCenter.y))
            return hypot(point.x - CGFloat(projectedCenter.x), point.y - CGFloat(projectedCenter.y)) <= reach
        }

        private static func isCharacter(_ node: SCNNode) -> Bool {
            var node: SCNNode? = node
            while let current = node {
                if current.name == "piyak" { return true }
                node = current.parent
            }
            return false
        }

        func captureInspectionCamera(in view: SCNView) {
            cancelInspectionTransition(in: view)
            guard let camera = view.pointOfView else { return }
            inspectionOrigin = camera.simdWorldPosition
            let forward = camera.simdWorldFront
            // PiyakScene frames the model by looking at its center on z = 0.
            // Recover that actual center so tall hats keep their fitted crop.
            let distance = abs(forward.z) > 0.001 ? -inspectionOrigin.z / forward.z : 0
            let target = inspectionOrigin + forward * distance
            inspectionTarget = SCNVector3(target.x, target.y, target.z)
            inspectionScale = camera.camera?.orthographicScale ?? 1
            inspectionInput = nil
        }

        func applyInspection(in view: SCNView, yaw: Double, zoom: Double, resetID: Int, animated: Bool) {
            guard inspectionEnabled, let camera = view.pointOfView else { return }
            let zoom = min(1.6, max(0.7, zoom))
            if let previous = inspectionInput,
               previous.yaw == yaw, previous.zoom == zoom, previous.resetID == resetID { return }
            let shouldAnimate = animated && renderingEnabled && inspectionInput != nil
            inspectionInput = (yaw, zoom, resetID)
            // Start a new transition from the visible pose, including rapid taps
            // or a button pressed just after a drag. Old completions cannot stop it.
            cancelInspectionTransition(in: view)
            let transition = inspectionTransition
            isTransitioning = shouldAnimate
            updateRendering(in: view)
            let target = SIMD3<Float>(Float(inspectionTarget.x), Float(inspectionTarget.y), Float(inspectionTarget.z))
            let orbit = simd_quatf(angle: Float(yaw), axis: SIMD3<Float>(0, 1, 0))
            let offset = orbit.act(inspectionOrigin - target)
            SCNTransaction.begin()
            SCNTransaction.animationDuration = shouldAnimate ? 0.24 : 0
            SCNTransaction.animationTimingFunction = CAMediaTimingFunction(name: .easeInEaseOut)
            if shouldAnimate {
                SCNTransaction.completionBlock = { [weak self, weak view] in
                    DispatchQueue.main.async {
                        guard let self, let view, !self.invalidated,
                              self.inspectionTransition == transition else { return }
                        self.isTransitioning = false
                        self.updateRendering(in: view)
                        view.setNeedsDisplay()
                    }
                }
            }
            camera.simdWorldPosition = target + offset
            camera.look(at: inspectionTarget)
            camera.camera?.orthographicScale = inspectionScale / zoom
            view.defaultCameraController.pointOfView = camera
            view.defaultCameraController.target = inspectionTarget
            SCNTransaction.commit()
            // Only the finite transition needs a continuous clock. The preview
            // returns to on-demand drawing as soon as its camera settles.
            SCNTransaction.flush()
            view.setNeedsDisplay()
        }

        func observeCameraGestures(in view: SCNView, enabled: Bool) {
            inspectionEnabled = enabled
            inspectionView = view
            guard enabled else {
                removeCameraObservers()
                cancelInspectionTransition(in: view, preservingVisiblePose: false)
                return
            }
            // Keep SceneKit's own pan/pinch implementation and delegates. These
            // targets only control when it needs a continuous rendering clock.
            for gesture in view.gestureRecognizers ?? [] where !observedGestures.contains(gesture) {
                gesture.addTarget(self, action: #selector(cameraGestureChanged(_:)))
                observedGestures.add(gesture)
            }
        }

        func removeCameraObservers() {
            for gesture in observedGestures.allObjects {
                gesture.removeTarget(self, action: #selector(cameraGestureChanged(_:)))
            }
            observedGestures.removeAllObjects()
            activeGestures.removeAll()
        }

        func cancelInspectionTransition(in view: SCNView, preservingVisiblePose: Bool = true) {
            inspectionTransition += 1
            let wasTransitioning = isTransitioning
            isTransitioning = false
            guard wasTransitioning, let camera = view.pointOfView else { return }
            let pose = preservingVisiblePose ? camera.presentation : camera
            let transform = pose.simdTransform
            let scale = pose.camera?.orthographicScale
            SCNTransaction.begin()
            SCNTransaction.disableActions = true
            camera.removeAllAnimations()
            camera.camera?.removeAllAnimations()
            camera.simdTransform = transform
            if let scale { camera.camera?.orthographicScale = scale }
            SCNTransaction.commit()
        }

        func updateRendering(in view: SCNView) {
            let active = renderingEnabled && (lifeAnimating || inspectionEnabled)
            view.scene?.isPaused = !active
            view.isPlaying = active
            view.rendersContinuously = renderingEnabled && (lifeAnimating || isInspecting || isTransitioning)
            #if DEBUG
            if view.delegate != nil {
                frameProbe.configure(mode: lifeAnimating ? "home" : "preview",
                                     continuous: view.rendersContinuously,
                                     preferredFPS: view.preferredFramesPerSecond)
            }
            #endif
        }

        @objc private func cameraGestureChanged(_ gesture: UIGestureRecognizer) {
            guard inspectionEnabled, !invalidated, let view = inspectionView else { return }
            let wasInspecting = isInspecting
            switch gesture.state {
            case .began, .changed:
                if !wasInspecting { cancelInspectionTransition(in: view) }
                activeGestures.insert(ObjectIdentifier(gesture))
            case .ended, .cancelled, .failed: activeGestures.remove(ObjectIdentifier(gesture))
            case .possible: return
            @unknown default: activeGestures.remove(ObjectIdentifier(gesture))
            }
            updateRendering(in: view)
            if isInspecting && !wasInspecting { SCNTransaction.flush() }
            // The final camera position must render once after pan/pinch ends;
            // inertia is disabled, so no idle display loop is necessary.
            view.setNeedsDisplay()
        }
    }
    func makeCoordinator() -> Coordinator { Coordinator() }
    func makeUIView(context: Context) -> SCNView {
        let view = SCNView()
        view.backgroundColor = .clear
        view.isOpaque = false
        view.antialiasingMode = .multisampling4X
        view.preferredFramesPerSecond = preferredFramesPerSecond
        view.autoenablesDefaultLighting = false
        view.allowsCameraControl = false
        view.defaultCameraController.inertiaEnabled = false
        view.rendersContinuously = false
        #if DEBUG
        if CommandLine.arguments.contains("--debug-room-frames") {
            view.delegate = context.coordinator.frameProbe
        }
        #endif
        return view
    }
    func updateUIView(_ view: SCNView, context: Context) {
        let coordinator = context.coordinator
        coordinator.renderingEnabled = renderingEnabled
        coordinator.lifeAnimating = animated
        if view.preferredFramesPerSecond != preferredFramesPerSecond {
            view.preferredFramesPerSecond = preferredFramesPerSecond
        }
        coordinator.onActivity = onActivity
        coordinator.onInteract = onInteract
        coordinator.onPhoto = onPhoto
        coordinator.onArrive = onArrive
        let pauseReasonChanged = coordinator.playbackPauseReason != playbackPauseReason
        let resumed = animated && !coordinator.wasAnimating
        coordinator.playbackPauseReason = playbackPauseReason
        let key = equipped.sorted { $0.key < $1.key }.map { "\($0.key)=\($0.value)" }.joined(separator: ";")
            + "\(icon)" + (place?.rawValue ?? "") + layout.room + layout.id
        let sceneChanged = key != coordinator.key
        if sceneChanged {
            context.coordinator.key = key
            coordinator.sceneGeneration += 1
            let generation = coordinator.sceneGeneration
            coordinator.behavior?.stop()
            coordinator.outdoorCamera = nil; coordinator.roomFraming = nil
            let stage = icon ? nil : place.flatMap { $0.isOutdoor ? PiyakOutdoorScene.make(place: $0, equipped: equipped) : nil }
            view.scene = stage?.scene ?? PiyakScene.make(equipped: equipped, animated: false, icon: icon)
            if stage == nil, !icon, let scene = view.scene {
                PiyakRoomShell.apply(to: scene, layout: layout, theme: equipped["bg"])
            }
            view.pointOfView = view.scene?.rootNode.childNodes.first { $0.camera != nil }
            coordinator.captureInspectionCamera(in: view)
            if let stage {
                coordinator.outdoorCamera = stage.camera
                coordinator.behavior = PiyakOutdoorBehavior(stage: stage, place: place ?? .street) { [weak coordinator] label in
                    Task { @MainActor [weak coordinator] in
                        guard let coordinator, !coordinator.invalidated, coordinator.sceneGeneration == generation,
                              coordinator.wasAnimating, coordinator.playbackPauseReason == nil,
                              coordinator.behavior?.currentActivity == label,
                              coordinator.lastActivity != label else { return }
                        coordinator.lastActivity = label
                        coordinator.onActivity(label)
                    }
                }
            } else if let scene = view.scene, !icon {
                coordinator.behavior = PiyakBehavior(scene: scene, equipped: equipped, layout: layout) { [weak coordinator] label in
                    Task { @MainActor [weak coordinator] in
                        guard let coordinator, !coordinator.invalidated, coordinator.sceneGeneration == generation,
                              coordinator.wasAnimating, coordinator.playbackPauseReason == nil,
                              coordinator.behavior?.currentActivity == label,
                              coordinator.lastActivity != label else { return }
                        coordinator.lastActivity = label
                        coordinator.onActivity(label)
                    }
                }
            } else { coordinator.behavior = nil }
            view.setNeedsDisplay()
        }
        // Home framing: the outdoor camera eases between close and wide; the room
        // keeps its width and gains floor and wall when the panel grows.
        if let camera = coordinator.outdoorCamera {
            camera.setExpanded(expanded, animated: animated && renderingEnabled && !sceneChanged)
            if !animated { view.setNeedsDisplay() }
        } else if place?.isIndoor == true, !icon, coordinator.roomFraming != expanded,
                  let camera = view.pointOfView?.camera {
            let first = coordinator.roomFraming == nil
            coordinator.roomFraming = expanded
            SCNTransaction.begin()
            SCNTransaction.animationDuration = animated && renderingEnabled && !first ? 0.35 : 0
            camera.projectionDirection = .horizontal
            camera.orthographicScale = expanded ? 3.2 : 3.75
            SCNTransaction.commit()
            view.setNeedsDisplay()
        }
        let inspectionEnabled = allowsInspection && renderingEnabled
        let inspectionStarted = inspectionEnabled && !coordinator.inspectionEnabled
        view.allowsCameraControl = inspectionEnabled
        coordinator.enableCharacterTap(in: view, enabled: onInteract != nil && !allowsInspection)
        coordinator.observeCameraGestures(in: view, enabled: inspectionEnabled)
        if !animateInspection {
            coordinator.cancelInspectionTransition(in: view, preservingVisiblePose: false)
        }
        if inspectionStarted {
            // Some OS versions install default recognizers when the view joins
            // its window. Observe those once the current layout transaction ends.
            DispatchQueue.main.async { [weak view, weak coordinator] in
                guard let view, let coordinator, coordinator.inspectionEnabled, !coordinator.invalidated else { return }
                coordinator.observeCameraGestures(in: view, enabled: true)
            }
        }
        view.defaultCameraController.target = allowsInspection ? coordinator.inspectionTarget : SCNVector3(0, icon ? 1.3 : 1.0, 0)
        coordinator.applyInspection(in: view, yaw: inspectionYaw, zoom: inspectionZoom,
                                    resetID: inspectionResetID, animated: animateInspection)
        // Start the renderer before adding root custom actions. SceneKit cannot
        // infer a continuously changing surface from these actions alone.
        let rendererActive = renderingEnabled && (animated || inspectionEnabled)
        coordinator.updateRendering(in: view)
        if allowsInspection && !animated && view.scene?.rootNode.action(forKey: "piyak.life") != nil {
            coordinator.behavior?.stop()
        }
        if animated { coordinator.behavior?.configure(working: working, onBreak: onBreak) }
        if (animated && !coordinator.wasAnimating) || (rendererActive && sceneChanged) || inspectionStarted {
            SCNTransaction.flush()
            view.setNeedsDisplay()
        }
        coordinator.wasAnimating = animated
        if coordinator.lastInteractionID != interactionID {
            let hasPreviousValue = coordinator.lastInteractionID != nil
            coordinator.lastInteractionID = interactionID
            if hasPreviousValue, onInteract != nil {
                if animated {
                    if coordinator.behavior?.react() == true {
                        SCNTransaction.flush()
                        view.setNeedsDisplay()
                    }
                } else {
                    // A touch still receives a response while motion is paused.
                    // Never override Reduce Motion, low power, thermal or user pause.
                    let generation = coordinator.sceneGeneration
                    let expectedID = interactionID
                    Task { @MainActor [weak coordinator] in
                        guard let coordinator, !coordinator.invalidated,
                              coordinator.sceneGeneration == generation,
                              coordinator.lastInteractionID == expectedID,
                              !coordinator.wasAnimating else { return }
                        let label = coordinator.playbackPauseReason.map { "반가워! " + $0.status }
                            ?? "반가워! 쉬면서도 함께할게"
                        coordinator.lastActivity = label
                        coordinator.onActivity(label)
                    }
                }
            }
        }
        if !coordinator.talkSynced || coordinator.lastTalkID != talk?.id {
            let hasPreviousValue = coordinator.talkSynced
            coordinator.talkSynced = true
            coordinator.lastTalkID = talk?.id
            if hasPreviousValue, let talk {
                if animated, coordinator.behavior?.respond(to: talk.action, saying: talk.line) == true {
                    SCNTransaction.flush()
                    view.setNeedsDisplay()
                } else {
                    // Paused, or another reaction is still playing: the chick still answers.
                    // Paused, it also says why it is not moving, or the request looks ignored.
                    let generation = coordinator.sceneGeneration
                    Task { @MainActor [weak coordinator] in
                        guard let coordinator, !coordinator.invalidated,
                              coordinator.sceneGeneration == generation,
                              coordinator.lastTalkID == talk.id else { return }
                        let line = PiyakTalk.bubble(for: talk.line, still: coordinator.playbackPauseReason)
                        coordinator.lastActivity = line
                        coordinator.onActivity(line)
                    }
                }
            }
        }
        if !coordinator.placeActionSynced || coordinator.lastPlaceActionID != placeAction?.id {
            let hasPreviousValue = coordinator.placeActionSynced
            coordinator.placeActionSynced = true
            coordinator.lastPlaceActionID = placeAction?.id
            if hasPreviousValue, let placeAction {
                if animated, coordinator.behavior?.perform(placeAction.action) == true {
                    SCNTransaction.flush()
                    view.setNeedsDisplay()
                } else {
                    // Paused (Reduce Motion, low power): it still happened, in words.
                    let generation = coordinator.sceneGeneration
                    Task { @MainActor [weak coordinator] in
                        guard let coordinator, !coordinator.invalidated,
                              coordinator.sceneGeneration == generation,
                              coordinator.lastPlaceActionID == placeAction.id else { return }
                        coordinator.lastActivity = placeAction.action.line
                        coordinator.onActivity(placeAction.action.line)
                    }
                }
            }
        }
        if !coordinator.spotSynced || coordinator.lastSpotID != spotRequest?.id {
            let hasPreviousValue = coordinator.spotSynced
            coordinator.spotSynced = true
            coordinator.lastSpotID = spotRequest?.id
            if hasPreviousValue, let request = spotRequest {
                let generation = coordinator.sceneGeneration
                let arrive = { [weak coordinator] in
                    DispatchQueue.main.async {
                        guard let coordinator, !coordinator.invalidated, coordinator.sceneGeneration == generation,
                              coordinator.lastSpotID == request.id else { return }
                        coordinator.onArrive(request)
                    }
                }
                if animated, coordinator.behavior?.go(to: request.spot, admire: request.admire, arrived: arrive) == true {
                    SCNTransaction.flush()
                    view.setNeedsDisplay()
                } else if !request.admire {
                    // Paused (Reduce Motion, low power): the spot opens at once.
                    arrive()
                }
            }
        }
        // After the action, so a seed or a harvest is held until the chick gets to the plot.
        if let behavior = coordinator.behavior {
            behavior.showGarden(garden)
            if !animated { view.setNeedsDisplay() }
        }
        if coordinator.lastPhotoID != photoID {
            let hasPreviousValue = coordinator.lastPhotoID != nil
            coordinator.lastPhotoID = photoID
            if hasPreviousValue {
                let generation = coordinator.sceneGeneration
                let capture = { [weak view, weak coordinator] in
                    DispatchQueue.main.async {
                        guard let view, let coordinator, !coordinator.invalidated,
                              coordinator.sceneGeneration == generation else { return }
                        coordinator.onPhoto(Self.photo(of: view))
                    }
                }
                if animated, coordinator.behavior?.pose(forPhoto: photoID, moment: capture) == true {
                    SCNTransaction.flush()
                    view.setNeedsDisplay()
                } else {
                    capture()
                }
            }
        }
        if pauseReasonChanged || resumed {
            let generation = coordinator.sceneGeneration
            let expectedReason = playbackPauseReason
            // Deliver after SwiftUI's update transaction. On recovery, read the
            // current action rather than leaving the previous pause reason up
            // until the next furniture visit happens to start.
            Task { @MainActor [weak coordinator] in
                guard let coordinator, !coordinator.invalidated, coordinator.sceneGeneration == generation,
                      coordinator.playbackPauseReason == expectedReason else { return }
                let label: String
                if let expectedReason { label = expectedReason.status }
                else {
                    guard coordinator.wasAnimating else { return }
                    let current = coordinator.behavior?.currentActivity ?? ""
                    label = current.isEmpty ? "반가워! 오늘도 함께해" : current
                }
                guard coordinator.lastActivity != label else { return }
                coordinator.lastActivity = label
                coordinator.onActivity(label)
            }
        }
        #if DEBUG
        if let debugPlaybackGate, CommandLine.arguments.contains("--debug-room-status") {
            let state = coordinator.behavior?.debugSnapshot()
            let diagnostic = "[PiyakRoom] \(debugPlaybackGate) animated=\(animated) playing=\(view.isPlaying) continuous=\(view.rendersContinuously) paused=\(String(describing: view.scene?.isPaused)) behaviorWorking=\(String(describing: state?.working)) activity=\(state?.activity ?? "<no behavior>") actions=\(view.scene?.rootNode.actionKeys ?? [])"
            if diagnostic != coordinator.lastDiagnostic {
                coordinator.lastDiagnostic = diagnostic
                print(diagnostic)
            }
        }
        #endif
    }
    static func dismantleUIView(_ view: SCNView, coordinator: Coordinator) {
        coordinator.invalidated = true
        coordinator.sceneGeneration += 1
        coordinator.removeCameraObservers()
        coordinator.cancelInspectionTransition(in: view)
        coordinator.enableCharacterTap(in: view, enabled: false)
        coordinator.onInteract = nil
        coordinator.behavior?.stop(); coordinator.behavior = nil
        coordinator.wasAnimating = false
        view.rendersContinuously = false; view.isPlaying = false; view.scene = nil
    }
}

/// A spot picked on the home screen (갈 곳), for the scene to walk to once. A new `id` goes again.
struct SpotRequest: Equatable {
    let id: Int
    let spot: PiyakSpot
    /// After something new was set out there: the chick goes to see it and cheers, and nothing opens.
    var admire = false
}

/// Something done at a place, for the scene to play once. A new `id` plays again,
/// so buying the same snack twice is eaten twice.
struct PlaceActionRequest: Equatable {
    let id: Int
    let action: PlaceAction
}

enum PlaceAction: Equatable {
    /// A snack from the cart, or a drink from the vending machine (`Snack.isDrink`).
    case eat(Snack)
    case plant(Crop)
    case harvest(Crop)
    case roast
    /// The farm's wild flowers: a long sniff, then a sneeze.
    case sniff
    /// The roof's mat: soap bubbles blown toward the sunset.
    case bubbles
    /// The camp's hammock: a hop in, and a nap.
    case hammock
    /// The bedroom's bed and the attic's telescope, any time.
    case nap, stargaze

    /// Said instead when the scene cannot play it (Reduce Motion, low power).
    var line: String {
        switch self {
        case .eat(let snack): snack.line
        case .plant(let crop): "\(PiyakOutdoorBehavior.josa(crop.name, "을", "를")) 심었어! 일하면 쑥쑥 자랄 거야"
        case .harvest(let crop): crop.line
        case .roast: "마시멜로 구워 먹었어! 달콤해"
        case .sniff: "꽃향기 맡다가 에취! 재채기했어"
        case .bubbles: "비눗방울을 후~ 불었어!"
        case .hammock: "해먹에서 흔들흔들 낮잠 잤어"
        case .nap: "침대에서 새근새근 낮잠 잤어"
        case .stargaze: "망원경으로 별을 실컷 봤어"
        }
    }
}

/// What the farm plot shows: a crop and how far it has grown (0 seed ... 3 ready).
struct GardenPlot: Equatable {
    let crop: String
    let stage: Int
}

extension PiyakSceneView {
    /// The scene as a 4:5 picture around the chick, for the roof's photo spot.
    static func photo(of view: SCNView) -> UIImage? {
        let image = view.snapshot()
        let bounds = view.bounds
        guard let cg = image.cgImage, bounds.width > 0, bounds.height > 0 else { return nil }
        let scale = CGFloat(cg.width) / bounds.width
        var center = CGPoint(x: bounds.midX, y: bounds.midY)
        var height = min(bounds.height, bounds.width * 1.25)
        if let chick = view.scene?.rootNode.childNode(withName: "piyak", recursively: true) {
            let middle = view.projectPoint(chick.convertPosition(SCNVector3(0, 0.85, 0), to: nil))
            let feet = view.projectPoint(chick.convertPosition(SCNVector3(0, 0, 0), to: nil))
            let top = view.projectPoint(chick.convertPosition(SCNVector3(0, 1.75, 0), to: nil))
            if middle.z > 0, middle.z < 1 {
                center = CGPoint(x: CGFloat(middle.x), y: CGFloat(middle.y))
                // Close enough that the chick fills a good part of the print, never so close
                // that the picture gets blurry.
                let tall = CGFloat(abs(feet.y - top.y))
                height = min(height, max(tall * 2.3, 300))
            }
        }
        let width = height / 1.25
        let x = min(max(center.x - width / 2, 0), bounds.width - width)
        let y = min(max(center.y - height * 0.6, 0), bounds.height - height)
        let rect = CGRect(x: x * scale, y: y * scale, width: width * scale, height: height * scale).integral
        guard let cropped = cg.cropping(to: rect) else { return image }
        return UIImage(cgImage: cropped, scale: image.scale, orientation: .up)
    }
}
