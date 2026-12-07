import Foundation

/// A spot in a place that the chick can be sent to from the home screen (갈 곳). What a
/// place sells is sold there: the chick walks over first, and only then does the spot open.
struct PiyakSpot: Identifiable, Equatable, Sendable {
    enum Kind: String, CaseIterable, Sendable {
        /// The rooms: the big furniture, the floor prop, the wall and the rug under the chick.
        case furniture, floorProp, wall, rug
        /// The bedroom's bed and the attic's telescope, where the chick can be sent any time,
        /// not only on a break.
        case bed, telescope
        /// The street's snack cart, vending machine and clothes shop, the farm plot and wild
        /// flowers, the roof's photo spot and mat, the camp fire and hammock, and each outdoor
        /// place's own prop spot.
        case snackStall, vending, outfitShop, garden, flowers, photo, bubbles, campfire, hammock, placeProp
    }

    let kind: Kind
    let title: String
    let caption: String
    let symbol: String
    /// What the chick says when it gets there, as the spot opens.
    let arrival: String
    /// The decor slots sold here, in order. Empty where the spot has its own sheet or action.
    let slots: [DecorSlot]
    var id: String { kind.rawValue }
    /// "간식 수레로 가는 중", "옷가게로 가는 중".
    var walkLabel: String { "\(title)\(PiyakSpots.josa(title, "으로", "로")) 가는 중" }
}

enum PiyakSpots {
    /// The spots of a place (`PiyakPlace` raw value), in the order the list shows them.
    static func spots(for place: String) -> [PiyakSpot] {
        switch place {
        case "street": [snackStall, vending, outfitShop, prop("street")]
        case "farm": [garden, flowers, prop("farm")]
        case "roof": [photo, bubbles, prop("roof")]
        case "camp": [campfire, hammock, prop("camp")]
        case "bedroom": [bed] + room
        case "attic": [telescope] + room
        default: room
        }
    }

    static func spot(_ kind: PiyakSpot.Kind, in place: String) -> PiyakSpot? {
        spots(for: place).first { $0.kind == kind }
    }

    private static let room: [PiyakSpot] = [
        .init(kind: .furniture, title: "큰 가구 자리", caption: "가구를 들이고, 놓을 자리도 바꿔요", symbol: "sofa.fill",
              arrival: "여기에 어떤 가구를 둘까?", slots: [.bigFurniture]),
        .init(kind: .floorProp, title: "소품 자리", caption: "화분이나 장난감 같은 소품을 놓아요", symbol: "leaf.fill",
              arrival: "여기엔 어떤 소품이 어울릴까?", slots: [.floorProp]),
        .init(kind: .wall, title: "벽 앞", caption: "벽 장식과 방 테마를 골라요", symbol: "photo.artframe",
              arrival: "벽을 어떻게 꾸며 볼까?", slots: [.wallDeco, .bg]),
        .init(kind: .rug, title: "러그 위", caption: "발밑에 깔 러그를 골라요", symbol: "square.stack.3d.down.right.fill",
              arrival: "폭신한 러그가 있으면 좋겠다!", slots: [.rug]),
    ]
    private static let snackStall = PiyakSpot(
        kind: .snackStall, title: "간식 수레", caption: "붕어빵·호떡을 사 주면 그 자리에서 먹어요",
        symbol: "takeoutbag.and.cup.and.straw.fill", arrival: "간식 수레에 왔어! 뭐 먹을까?", slots: [])
    private static let outfitShop = PiyakSpot(
        kind: .outfitShop, title: "옷가게", caption: "옷·모자·안경·목 장식을 입어 봐요",
        symbol: "tshirt.fill", arrival: "옷가게에 왔어! 뭘 입어 볼까?", slots: [.bodyFront, .headTop, .eyes, .neck])
    private static let garden = PiyakSpot(
        kind: .garden, title: "내 텃밭", caption: "씨앗을 심고, 다 자라면 수확해요",
        symbol: "leaf.fill", arrival: "텃밭에 왔어! 오늘은 뭘 할까?", slots: [])
    private static let photo = PiyakSpot(
        kind: .photo, title: "사진 찍는 자리", caption: "도시를 배경으로 사진을 찍어요",
        symbol: "camera.fill", arrival: "여기서 찍어 줘!", slots: [])
    private static let campfire = PiyakSpot(
        kind: .campfire, title: "모닥불", caption: "마시멜로를 구워 먹어요",
        symbol: "flame.fill", arrival: "모닥불 앞에 왔어!", slots: [])
    private static let vending = PiyakSpot(
        kind: .vending, title: "자판기", caption: "음료를 사 주면 그 자리에서 마셔요",
        symbol: "cup.and.saucer.fill", arrival: "자판기 앞에 왔어! 뭐 마실까?", slots: [])
    private static let flowers = PiyakSpot(
        kind: .flowers, title: "들꽃", caption: "길가에 핀 꽃향기를 맡아요",
        symbol: "camera.macro", arrival: "와, 꽃이 활짝 폈어!", slots: [])
    private static let bubbles = PiyakSpot(
        kind: .bubbles, title: "매트 위", caption: "노을 쪽으로 비눗방울을 불어요",
        symbol: "bubbles.and.sparkles.fill", arrival: "비눗방울 불어 볼까?", slots: [])
    private static let hammock = PiyakSpot(
        kind: .hammock, title: "해먹", caption: "해먹에 폭 들어가 낮잠을 자요",
        symbol: "moon.zzz.fill", arrival: "해먹에서 쉬어 볼까?", slots: [])
    private static let bed = PiyakSpot(
        kind: .bed, title: "침대", caption: "포근한 침대에서 낮잠을 자요",
        symbol: "bed.double.fill", arrival: "잠깐 눈 좀 붙일까?", slots: [])
    private static let telescope = PiyakSpot(
        kind: .telescope, title: "망원경", caption: "둥근 창 너머 별을 봐요",
        symbol: "sparkles", arrival: "오늘은 어떤 별이 보일까?", slots: [])

    /// An outdoor place's own prop spot; its prop is only seen there.
    private static func prop(_ place: String) -> PiyakSpot {
        let slot = DecorSlot.placeProp(place) ?? .streetProp
        let (title, caption): (String, String) = switch place {
        case "farm": ("텃밭 소품 자리", "벌통이나 원두막을 놓을 수 있어요")
        case "roof": ("옥상 소품 자리", "그네나 풀장을 놓을 수 있어요")
        case "camp": ("캠핑 소품 자리", "카누나 캠핑카를 놓을 수 있어요")
        default: ("골목 소품 자리", "우체통이나 꽃 수레를 놓을 수 있어요")
        }
        return .init(kind: .placeProp, title: title, caption: caption, symbol: "mappin.and.ellipse",
                     arrival: "여기에 뭘 놓으면 좋을까?", slots: [slot])
    }

    /// The particle that follows `word`: `afterConsonant` after a final consonant (but
    /// 로 after ㄹ, as in 마을로), `afterVowel` otherwise.
    static func josa(_ word: String, _ afterConsonant: String, _ afterVowel: String) -> String {
        guard let last = word.unicodeScalars.last, (0xAC00...0xD7A3).contains(last.value) else { return afterVowel }
        let final = (last.value - 0xAC00) % 28
        if final == 0 || (afterVowel == "로" && final == 8) { return afterVowel }
        return afterConsonant
    }
}

extension PiyakRoomLayout {
    /// Where the chick stands at a room spot and what it faces there.
    func stand(at kind: PiyakSpot.Kind) -> (point: PiyakRoomPoint, facing: PiyakRoomPoint)? {
        switch kind {
        case .furniture: (furniture.visit, furniture.point)
        case .floorProp: (prop.visit, prop.point)
        case .wall: (wallVisit, abs(wall.yaw) > 0.1 ? .init(x: -2.4, z: wall.z) : .init(x: wall.x, z: -1.9))
        case .rug: (PiyakActivityPlan.home, .init(x: PiyakActivityPlan.home.x + 0.6, z: 6))
        // Beside the bed or at the eyepiece: where a break is spent in this room.
        case .bed where breakVisit?.activity == .rest, .telescope where breakVisit?.activity == .stargaze:
            breakVisit.map { ($0.point, $0.facing) }
        default: nil
        }
    }
}
