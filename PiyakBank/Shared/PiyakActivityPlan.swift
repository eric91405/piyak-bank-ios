import Foundation

/// The little room has a clear front aisle. Every walk uses it rather than crossing furniture.
struct PiyakRoomPoint: Equatable, Sendable {
    var x: Double
    var z: Double
    func distance(to other: Self) -> Double { hypot(other.x - x, other.z - z) }
}

enum PiyakActivity: String, Sendable {
    case greet, celebrate, lookAround, stretch, water, read, work, piano, rest, watch, pet, play, inspect, tidy
    // The attic's telescope.
    case stargaze
    // Only on request (말 걸기); never part of the routine walk.
    case dance, comfort, nap

    var title: String {
        switch self {
        case .greet: "반가워! 오늘도 함께해"
        case .celebrate: "같이 놀아 주니 신나!"
        case .lookAround: "우리 방을 산책하는 중"
        case .stretch: "쭉쭉, 기지개 켜는 중"
        case .water: "초록 친구에게 물 주는 중"
        case .read: "좋아하는 책을 읽는 중"
        case .work: "책상에서 꼼지락꼼지락"
        case .piano: "작은 연주회를 여는 중"
        case .rest: "소파에서 잠깐 쉬는 중"
        case .watch: "재미있는 장면을 구경하는 중"
        case .pet: "강아지 친구를 쓰다듬는 중"
        case .play: "장난감을 가지고 노는 중"
        case .inspect: "새로운 소품을 살펴보는 중"
        case .tidy: "내 물건을 가지런히 정리하는 중"
        case .stargaze: "망원경으로 하늘을 보는 중"
        case .dance: "신나게 춤추는 중"
        case .comfort: "토닥토닥 위로하는 중"
        case .nap: "꾸벅꾸벅 조는 중"
        }
    }
}

struct PiyakRoomVisit: Equatable, Sendable {
    var activity: PiyakActivity
    var point: PiyakRoomPoint
    var facing: PiyakRoomPoint
    var duration: TimeInterval
    /// For `.rest`: the node the chick sits on (the sofa's seat unless set; the bed's in the bedroom).
    var seat: String? = nil
    /// Shown instead of the activity's own line.
    var label: String? = nil
    /// Falls asleep: little z's float up once the eyes close (the bedroom's nap).
    var dozes = false

    var title: String { label ?? activity.title }
}

enum PiyakActivityPlan {
    static let home = PiyakRoomPoint(x: 0.15, z: 0.45)
    static let frontAisle = 1.12

    static func itinerary(equipped: [String: String], working: Bool,
                          layout: PiyakRoomLayout = .standard) -> [PiyakRoomVisit] {
        var visits = [visit(.greet, home, facing: .init(x: 2, z: 6), seconds: 4)]
        let prop = equipped["floorProp"].map { id -> PiyakRoomVisit in
            let activity: PiyakActivity
            switch id {
            case "floorProp.plant", "floorProp.cactus": activity = .water
            case "floorProp.books": activity = .read
            case "floorProp.puppy": activity = .pet
            case "floorProp.balloons", "floorProp.toybox": activity = .play
            case "floorProp.coin_pile": activity = .tidy
            default: activity = .inspect
            }
            return visit(activity, layout.prop.visit, facing: layout.prop.point, seconds: 7)
        }
        let furniture = equipped["bigFurniture"].map { id -> PiyakRoomVisit in
            let activity: PiyakActivity
            switch id {
            case "bigFurniture.sofa": activity = .rest
            case "bigFurniture.piano": activity = .piano
            case "bigFurniture.desk": activity = working ? .work : .read
            case "bigFurniture.bookshelf", "bigFurniture.shelf": activity = .read
            case "bigFurniture.tv": activity = .watch
            default: activity = .tidy
            }
            return visit(activity, layout.furniture.visit, facing: layout.furniture.point, seconds: 9)
        }
        // While working, spend the first longer visit at the desk; otherwise greet the pet/plant first.
        if working, let furniture { visits.append(furniture) }
        if let prop { visits.append(prop) }
        visits.append(visit(.lookAround, .init(x: -0.45, z: 1.12), facing: .init(x: -2, z: 2), seconds: 3))
        if !working, let furniture { visits.append(furniture) }
        // The room's own bed or telescope, between shifts.
        if !working { visits += layout.extras }
        visits.append(visit(.stretch, .init(x: 0.05, z: 0.66), facing: .init(x: 2, z: 6), seconds: 5))
        visits.append(visit(.lookAround, .init(x: 0.58, z: 1.12), facing: .init(x: 2, z: -1), seconds: 3))
        return visits
    }

    /// Touches cycle deterministically, so quick repeat taps never start random
    /// competing actions. Greetings stay on the current safe floor waypoint;
    /// equipped-object visits reuse the same contact points as the normal walk.
    static func reaction(equipped: [String: String], working: Bool,
                         sequence: UInt64, at point: PiyakRoomPoint,
                         layout: PiyakRoomLayout = .standard) -> PiyakRoomVisit {
        var choices = [visit(.greet, point, facing: .init(x: 2, z: 6), seconds: 2.4),
                       visit(.celebrate, point, facing: .init(x: 2, z: 6), seconds: 2.8)]
        choices += itinerary(equipped: equipped, working: working, layout: layout)
            .filter { ![.greet, .lookAround, .stretch].contains($0.activity) }
            .map { original in
                var choice = original
                choice.duration = original.activity == .rest ? 6 : 5
                return choice
            }
        return choices[Int(sequence % UInt64(choices.count))]
    }

    /// A spoken request. Water, read and nap use the matching equipped object
    /// (plant, bookshelf or desk, sofa) at the same contact point as the walk;
    /// everything else, or a request with no such object, plays where the chick stands.
    static func request(_ activity: PiyakActivity, equipped: [String: String], working: Bool,
                        at point: PiyakRoomPoint, layout: PiyakRoomLayout = .standard) -> PiyakRoomVisit {
        let object: PiyakActivity? = switch activity {
        case .water, .read: activity
        case .nap: .rest
        default: nil
        }
        if let object, var visit = itinerary(equipped: equipped, working: working, layout: layout)
            .first(where: { $0.activity == object }) {
            visit.duration = object == .rest ? 6 : 5
            return visit
        }
        let seconds: TimeInterval = switch activity {
        case .greet: 2.4
        case .celebrate: 2.8
        case .nap: 6
        case .read, .water: 5
        default: 4.2
        }
        return visit(activity, point, facing: .init(x: 2, z: 6), seconds: seconds)
    }

    static func route(from start: PiyakRoomPoint, to end: PiyakRoomPoint) -> [PiyakRoomPoint] {
        guard start.distance(to: end) > 0.025 else { return [] }
        if abs(start.x - end.x) < 0.025 { return [end] }
        // Travel sideways only in front of both furniture and the floor prop.
        let candidates = [PiyakRoomPoint(x: start.x, z: frontAisle),
                          PiyakRoomPoint(x: end.x, z: frontAisle), end]
        var cursor = start
        return candidates.filter { point in
            guard cursor.distance(to: point) > 0.025 else { return false }
            cursor = point
            return true
        }
    }

    private static func visit(_ activity: PiyakActivity, _ point: PiyakRoomPoint,
                              facing: PiyakRoomPoint, seconds: TimeInterval) -> PiyakRoomVisit {
        .init(activity: activity, point: point, facing: facing, duration: seconds)
    }
}
