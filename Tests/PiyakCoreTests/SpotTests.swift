import Foundation
import Testing
@testable import PiyakCore

private let places = ["room", "bedroom", "attic", "street", "farm", "roof", "camp"]

@Test func everyPlaceHasSpotsAndEachSellsWhatBelongsThere() {
    for place in places {
        let spots = PiyakSpots.spots(for: place)
        #expect(!spots.isEmpty, "\(place) has nowhere to go")
        #expect(Set(spots.map(\.id)).count == spots.count)
        for spot in spots {
            #expect(!spot.title.isEmpty && !spot.caption.isEmpty && !spot.arrival.isEmpty)
            #expect(PiyakSpots.spot(spot.kind, in: place) == spot)
            for slot in spot.slots {
                // A room spot sells room things; an outdoor prop spot only that place's prop.
                if let outdoor = slot.outdoorPlace { #expect(outdoor == place && spot.kind == .placeProp) }
            }
        }
    }
    // Every room slot is sold at one of the room's spots, and nowhere twice.
    let roomSlots = PiyakSpots.spots(for: "room").flatMap(\.slots)
    #expect(Set(roomSlots) == Set(DecorSlot.allCases.filter(\.isRoom)) && roomSlots.count == Set(roomSlots).count)
    #expect(PiyakSpots.spots(for: "bedroom") == PiyakSpots.spots(for: "room"))
    // Outfits are sold at the street's clothes shop; snacks, seeds and photos have their own spots.
    #expect(PiyakSpots.spot(.outfitShop, in: "street")?.slots == [.bodyFront, .headTop, .eyes, .neck])
    #expect(PiyakSpots.spot(.snackStall, in: "street")?.slots.isEmpty == true)
    #expect(PiyakSpots.spot(.garden, in: "farm") != nil && PiyakSpots.spot(.photo, in: "roof") != nil)
    #expect(PiyakSpots.spot(.campfire, in: "camp") != nil && PiyakSpots.spot(.snackStall, in: "camp") == nil)
}

@Test func theWalkLabelUsesTheRightParticle() {
    #expect(PiyakSpots.spot(.snackStall, in: "street")?.walkLabel == "간식 수레로 가는 중")
    #expect(PiyakSpots.spot(.outfitShop, in: "street")?.walkLabel == "옷가게로 가는 중")
    #expect(PiyakSpots.spot(.garden, in: "farm")?.walkLabel == "내 텃밭으로 가는 중")
    #expect(PiyakSpots.spot(.furniture, in: "room")?.walkLabel == "큰 가구 자리로 가는 중")
    #expect(PiyakSpots.spot(.wall, in: "room")?.walkLabel == "벽 앞으로 가는 중")
    #expect(PiyakSpots.spot(.campfire, in: "camp")?.walkLabel == "모닥불로 가는 중")
    #expect(PiyakSpots.josa("마을", "으로", "로") == "로")
}

@Test func roomSpotsFaceWhatTheyAreAbout() {
    for room in PiyakRooms.rooms {
        for layout in PiyakRooms.layouts(for: room) {
            let furniture = layout.stand(at: .furniture), prop = layout.stand(at: .floorProp)
            #expect(furniture?.point == layout.furniture.visit && furniture?.facing == layout.furniture.point)
            #expect(prop?.point == layout.prop.visit && prop?.facing == layout.prop.point)
            #expect(layout.stand(at: .rug)?.point == PiyakActivityPlan.home)
            #expect(layout.stand(at: .snackStall) == nil)
            // The wall spot looks at the wall decoration, from in front of it.
            guard let wall = layout.stand(at: .wall) else { Issue.record("\(room).\(layout.id) has no wall spot"); continue }
            if abs(layout.wall.yaw) > 0.1 {
                #expect(wall.facing.x < wall.point.x && abs(wall.facing.z - layout.wall.z) < 0.01)
            } else {
                #expect(wall.facing.z < wall.point.z && abs(wall.facing.x - layout.wall.x) < 0.01)
            }
        }
    }
}
