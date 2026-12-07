import SwiftUI

/// Where the chick spends the home screen. The rooms (우리 방, 침실, 다락방) keep every
/// decoration; outdoor places carry what the chick wears and their own prop (`DecorSlot.placeProp`).
enum PiyakPlace: String, CaseIterable, Identifiable {
    case room, bedroom, attic, street, farm, roof, camp

    static let storageKey = "piyak_place"
    static let expandedKey = "home_scene_expanded"

    var id: String { rawValue }
    var isIndoor: Bool { [.room, .bedroom, .attic].contains(self) }
    var isOutdoor: Bool { !isIndoor }

    var title: String {
        switch self {
        case .room: "우리 방"
        case .bedroom: "포근한 침실"
        case .attic: "별빛 다락방"
        case .street: "상점가 골목"
        case .farm: "텃밭 농장"
        case .roof: "옥상 정원"
        case .camp: "숲속 캠핑장"
        }
    }

    var summary: String {
        switch self {
        case .room: "꾸민 가구와 소품이 모두 보여요"
        case .bedroom: "쉬는 시간엔 침대에서 낮잠을 자요"
        case .attic: "쉬는 시간엔 망원경으로 별을 봐요"
        case .street: "카페와 빵집 앞을 걷고, 노점 간식을 먹어요"
        case .farm: "씨앗을 심고, 일한 만큼 키워서 수확해요"
        case .roof: "노을 지는 옥상에서 삐약이 사진을 찍어요"
        case .camp: "쉬는 시간엔 모닥불에 마시멜로를 구워요"
        }
    }

    var symbol: String {
        switch self {
        case .room: "house.fill"
        case .bedroom: "bed.double.fill"
        case .attic: "moon.stars.fill"
        case .street: "storefront.fill"
        case .farm: "carrot.fill"
        case .roof: "building.2.fill"
        case .camp: "tent.fill"
        }
    }

    /// Shown behind the 3D view while it loads and around rounded corners.
    var backdrop: Color {
        switch self {
        case .room, .bedroom: Color(hex: 0xEDE3F2)
        case .attic: Color(hex: 0xE9DCCB)
        case .street: Color(hex: 0xC4E4FF)
        case .farm: Color(hex: 0xBFE6A8)
        case .roof: Color(hex: 0xF8CBBE)
        case .camp: Color(hex: 0xA98FD0)
        }
    }

    /// Every place shown in the picker.
    static let selectable: [PiyakPlace] = PiyakPlace.allCases

    /// Points to open the place once; nil means it is free (우리 방 and the street).
    var price: Int? { PlaceUnlock.prices[rawValue] }
    var isFree: Bool { price == nil }
    func isOpen(_ unlocked: Set<String>) -> Bool { isFree || unlocked.contains(rawValue) }

    static func stored(_ raw: String) -> PiyakPlace { PiyakPlace(rawValue: raw) ?? .room }
}
