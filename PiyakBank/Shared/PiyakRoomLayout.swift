import Foundation

/// Where a room's big furniture, floor prop and wall decoration stand, and where the chick
/// stands to use them. Every room keeps the same floor, walls and front aisle, so the walk
/// (`PiyakActivityPlan.route`) never changes; a layout only moves the objects and their stops.
struct PiyakRoomLayout: Equatable, Sendable, Identifiable {
    /// An object on the floor and the floor point the chick uses it from. The chick faces the object.
    struct Anchor: Equatable, Sendable {
        var x: Double
        var z: Double
        var visit: PiyakRoomPoint
        var point: PiyakRoomPoint { .init(x: x, z: z) }
    }

    /// A wall decoration's centre. `yaw` turns it to face into the room (0 on the back wall).
    struct WallSpot: Equatable, Sendable {
        var x: Double
        var y: Double
        var z: Double
        var yaw: Double = 0
    }

    /// The room this layout belongs to (`PiyakPlace` raw value: room, bedroom, attic).
    let room: String
    let id: String
    let title: String
    let summary: String
    let furniture: Anchor
    let prop: Anchor
    let wall: WallSpot
    /// Where the chick stands to look at the wall (갈 곳 → 벽 앞), clear of everything else.
    let wallVisit: PiyakRoomPoint
    /// Visits to what is built into the room (the bed, the telescope). Only when not working.
    var extras: [PiyakRoomVisit] = []
    /// What the chick does with a paused shift (잠깐 쉬기), if the room has something for it.
    var breakVisit: PiyakRoomVisit?
    /// Built-in pieces the walk must keep clear of: centre and half size on the floor.
    var fixtures: [Fixture] = []

    struct Fixture: Equatable, Sendable {
        var x: Double
        var z: Double
        var halfX: Double
        var halfZ: Double
    }

    /// The classic room, exactly as it was before layouts existed.
    static let standard = PiyakRooms.layouts(for: "room")[0]
}

enum PiyakRooms {
    /// One stored value for every room: `room=window;bedroom=center`.
    static let storageKey = "piyak_room_layouts"
    static let rooms = ["room", "bedroom", "attic"]

    static func layouts(for room: String) -> [PiyakRoomLayout] {
        switch room {
        case "bedroom": bedroom
        case "attic": attic
        default: living
        }
    }

    /// The chosen layout of a room, or its first one.
    static func layout(for room: String, stored: String) -> PiyakRoomLayout {
        let options = layouts(for: room)
        let id = choices(stored)[room]
        return options.first { $0.id == id } ?? options[0]
    }

    /// The stored value after choosing `layout` for `room`; other rooms keep their choice.
    static func storing(_ layout: String, for room: String, in stored: String) -> String {
        var all = choices(stored)
        all[room] = layout
        return all.keys.sorted().map { "\($0)=\(all[$0] ?? "")" }.joined(separator: ";")
    }

    private static func choices(_ stored: String) -> [String: String] {
        var result: [String: String] = [:]
        for pair in stored.split(separator: ";") {
            let parts = pair.split(separator: "=", maxSplits: 1).map(String.init)
            if parts.count == 2, !parts[0].isEmpty, !parts[1].isEmpty { result[parts[0]] = parts[1] }
        }
        return result
    }

    // MARK: - The rooms

    private static func anchor(_ x: Double, _ z: Double, visit: (Double, Double)) -> PiyakRoomLayout.Anchor {
        .init(x: x, z: z, visit: .init(x: visit.0, z: visit.1))
    }

    /// 우리 방: the window is on the back wall to the right, the door on the left wall.
    private static let living: [PiyakRoomLayout] = [
        .init(room: "room", id: "corner", title: "왼쪽 구석", summary: "큰 가구는 왼쪽 구석, 소품은 오른쪽 앞",
              furniture: anchor(-1.45, -0.9, visit: (-1.28, 0.16)),
              prop: anchor(1.65, 0.5, visit: (0.83, 0.73)),
              wall: .init(x: -0.45, y: 1.92, z: -1.76),
              wallVisit: .init(x: -0.3, z: -0.2)),
        .init(room: "room", id: "window", title: "창가", summary: "큰 가구는 창문 아래, 소품은 왼쪽 앞",
              furniture: anchor(1.25, -0.95, visit: (1.08, 0.14)),
              prop: anchor(-1.55, 0.45, visit: (-0.73, 0.68)),
              wall: .init(x: -1.3, y: 1.75, z: -1.76),
              wallVisit: .init(x: -0.75, z: -0.45)),
        .init(room: "room", id: "center", title: "벽 가운데", summary: "큰 가구는 뒷벽 가운데, 벽 장식은 왼쪽 벽",
              furniture: anchor(-0.45, -0.95, visit: (-0.28, 0.14)),
              prop: anchor(1.65, 0.5, visit: (0.83, 0.73)),
              wall: .init(x: -2.24, y: 1.75, z: -0.6, yaw: .pi / 2),
              wallVisit: .init(x: -1.55, z: -0.35)),
    ]

    /// 침실: a bed against the back wall on the left, its window on the left wall above it.
    static let bed = PiyakRoomLayout.Fixture(x: -1.475, z: -1.025, halfX: 0.725, halfZ: 0.825)
    private static let bedside = PiyakRoomPoint(x: -0.3, z: -0.05)
    private static let bedVisits = [
        PiyakRoomVisit(activity: .rest, point: bedside, facing: .init(x: -1.45, z: -1.2), duration: 8,
                       seat: "interaction.bed", label: "침대에 폭 앉아 쉬는 중")
    ]
    private static let bedNap = PiyakRoomVisit(activity: .rest, point: bedside, facing: .init(x: -1.45, z: -1.2),
                                               duration: 40, seat: "interaction.bed", label: "침대에서 새근새근 낮잠 자는 중",
                                               dozes: true)
    private static let bedroom: [PiyakRoomLayout] = [
        .init(room: "bedroom", id: "right", title: "오른쪽 벽", summary: "큰 가구는 오른쪽 벽, 소품은 왼쪽 앞, 벽 장식은 침대 위",
              furniture: anchor(1.2, -0.95, visit: (1.03, 0.12)),
              prop: anchor(-1.5, 0.75, visit: (-0.68, 0.98)),
              wall: .init(x: -1.45, y: 1.85, z: -1.76),
              wallVisit: .init(x: -0.25, z: 0.1),
              extras: bedVisits, breakVisit: bedNap, fixtures: [bed]),
        .init(room: "bedroom", id: "center", title: "침대 옆", summary: "큰 가구는 침대 바로 옆, 소품은 오른쪽 앞",
              furniture: anchor(0.3, -0.95, visit: (0.47, 0.12)),
              prop: anchor(1.65, 0.5, visit: (0.83, 0.73)),
              wall: .init(x: 1.35, y: 1.85, z: -1.76),
              wallVisit: .init(x: 0.15, z: 0.1),
              extras: bedVisits, breakVisit: bedNap, fixtures: [bed]),
    ]

    /// 다락방: the roof slopes down to a low wall on the left; a round window and a
    /// telescope on the right. Tall furniture stands where the ceiling is high enough, and the
    /// floor prop stays on the left, clear of the chick at the telescope.
    /// The ceiling's height over a point of the floor, up from the low wall's top to the ridge.
    static func atticCeiling(_ x: Double) -> Double { 1.15 + (x + 2.33) * 0.75 }
    static let atticRidge = 0.5
    /// The round window on the gable, right of the ridge: centre on the wall and radius.
    static let atticWindow = (x: 1.9, y: 1.3, radius: 0.38)
    /// The telescope's tripod. Its tube runs along the back wall up to the round window, so the
    /// chick at the eyepiece stands beside it and is seen from the side, not in front of it.
    static let telescopeStand = PiyakRoomPoint(x: 1.1, z: -1.3)
    /// The tripod's three feet (front left, front right, back).
    static let telescope = PiyakRoomLayout.Fixture(x: 1.1, z: -1.365, halfX: 0.225, halfZ: 0.195)
    static let boxes = PiyakRoomLayout.Fixture(x: -1.85, z: -1.45, halfX: 0.4, halfZ: 0.4)
    private static let eyepiece = PiyakRoomPoint(x: 0.48, z: -0.9)
    private static let skyward = PiyakRoomPoint(x: atticWindow.x, z: -1.82)
    private static let telescopeVisits = [
        PiyakRoomVisit(activity: .stargaze, point: eyepiece, facing: skyward, duration: 7)
    ]
    private static let stargazing = PiyakRoomVisit(activity: .stargaze, point: eyepiece, facing: skyward,
                                                   duration: 20, label: "망원경으로 별을 세는 중")
    private static let attic: [PiyakRoomLayout] = [
        .init(room: "attic", id: "hatch", title: "다락 문 옆", summary: "소품은 다락 문 옆 앞쪽, 큰 가구는 천장이 높은 곳",
              furniture: anchor(-0.6, -0.95, visit: (-0.43, 0.12)),
              prop: anchor(-1.3, 0.55, visit: (-0.45, 0.7)),
              wall: .init(x: 0.3, y: 2.05, z: -1.76),
              wallVisit: .init(x: 0.45, z: -0.45),
              extras: telescopeVisits, breakVisit: stargazing, fixtures: [telescope, boxes]),
        .init(room: "attic", id: "nook", title: "낮은 지붕 아래", summary: "소품은 낮은 지붕 아래 상자 옆",
              furniture: anchor(-0.6, -0.95, visit: (-0.43, 0.12)),
              prop: anchor(-1.6, -0.1, visit: (-0.8, 0.1)),
              wall: .init(x: 0.3, y: 2.05, z: -1.76),
              wallVisit: .init(x: 0.45, z: -0.45),
              extras: telescopeVisits, breakVisit: stargazing, fixtures: [telescope, boxes]),
    ]
}
