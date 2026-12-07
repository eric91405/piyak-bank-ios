import Foundation
import Testing
@testable import PiyakCore

private let chick = 0.38
private let floorX = -2.25...2.4
private let floorZ = -1.82...1.95

/// How close a walk segment comes to a box on the floor (centre, half size).
private func clearance(_ a: PiyakRoomPoint, _ b: PiyakRoomPoint, box x: Double, _ z: Double, _ hx: Double, _ hz: Double) -> Double {
    let steps = max(1, Int(a.distance(to: b) / 0.02))
    return (0...steps).map { i -> Double in
        let t = Double(i) / Double(steps)
        let px = a.x + (b.x - a.x) * t, pz = a.z + (b.z - a.z) * t
        return hypot(max(0, abs(px - x) - hx), max(0, abs(pz - z) - hz))
    }.min() ?? .infinity
}

private func clearance(_ a: PiyakRoomPoint, _ b: PiyakRoomPoint, circle x: Double, _ z: Double) -> Double {
    clearance(a, b, box: x, z, 0, 0)
}

/// Every place the chick walks in a room with furniture and a prop: the loop, working or not,
/// the touch reactions and the paused shift.
private func walks(_ layout: PiyakRoomLayout) -> [(PiyakRoomPoint, PiyakRoomPoint)] {
    let equipped = ["bigFurniture": "bigFurniture.sofa", "floorProp": "floorProp.toybox"]
    var stops: [PiyakRoomPoint] = []
    for working in [false, true] {
        stops += [PiyakActivityPlan.home] + PiyakActivityPlan.itinerary(equipped: equipped, working: working, layout: layout).map(\.point)
            + [PiyakActivityPlan.home]
    }
    if let rest = layout.breakVisit { stops += [rest.point, PiyakActivityPlan.home] }
    // The spots picked on the home screen (갈 곳).
    stops += [PiyakSpot.Kind.furniture, .floorProp, .wall, .rug].compactMap { layout.stand(at: $0)?.point }
    var segments: [(PiyakRoomPoint, PiyakRoomPoint)] = []
    for (from, to) in zip(stops, stops.dropFirst()) {
        var cursor = from
        for point in PiyakActivityPlan.route(from: from, to: to) { segments.append((cursor, point)); cursor = point }
    }
    // Any stop can be followed by any other after a touch.
    for from in stops { for to in stops {
        var cursor = from
        for point in PiyakActivityPlan.route(from: from, to: to) { segments.append((cursor, point)); cursor = point }
    } }
    return segments
}

@Test func everyRoomLayoutKeepsTheWalkClearOfFurniturePropsAndBuiltIns() {
    for room in PiyakRooms.rooms {
        let layouts = PiyakRooms.layouts(for: room)
        #expect(!layouts.isEmpty)
        #expect(Set(layouts.map(\.id)).count == layouts.count)
        for layout in layouts {
            #expect(layout.room == room)
            for (a, b) in walks(layout) {
                let furniture = clearance(a, b, box: layout.furniture.x, layout.furniture.z, 0.66, 0.4)
                let prop = clearance(a, b, circle: layout.prop.x, layout.prop.z) - 0.4
                #expect(furniture >= chick, "\(room).\(layout.id): \(a) → \(b) brushes the furniture (\(furniture))")
                #expect(prop >= chick, "\(room).\(layout.id): \(a) → \(b) brushes the prop (\(prop))")
                for fixture in layout.fixtures {
                    let gap = clearance(a, b, box: fixture.x, fixture.z, fixture.halfX, fixture.halfZ)
                    #expect(gap >= chick, "\(room).\(layout.id): \(a) → \(b) brushes a built-in piece (\(gap))")
                }
                #expect(floorX.contains(a.x) && floorZ.contains(a.z))
            }
        }
    }
}

@Test func objectsStayOnTheFloorApartAndUnderTheAtticRoof() {
    for room in PiyakRooms.rooms {
        for layout in PiyakRooms.layouts(for: room) {
            let f = layout.furniture, p = layout.prop
            #expect(floorX.contains(f.x - 0.66) && floorX.contains(f.x + 0.66) && floorZ.contains(f.z - 0.4))
            #expect(floorX.contains(p.x - 0.4) && floorX.contains(p.x + 0.4) && floorZ.contains(p.z + 0.4))
            // Furniture and prop do not touch each other or the room's own pieces.
            #expect(hypot(max(0, abs(p.x - f.x) - 0.66), max(0, abs(p.z - f.z) - 0.4)) > 0.45)
            for fixture in layout.fixtures {
                #expect(hypot(max(0, abs(p.x - fixture.x) - fixture.halfX), max(0, abs(p.z - fixture.z) - fixture.halfZ)) > 0.45)
                #expect(abs(f.x - fixture.x) > 0.66 + fixture.halfX + 0.05 || abs(f.z - fixture.z) > 0.4 + fixture.halfZ + 0.05)
            }
            if room == "attic" {
                // The wardrobe (1.76 tall) fits under the slope; so does a lamp or balloons.
                #expect(PiyakRooms.atticCeiling(f.x - 0.67) >= 1.85)
                #expect(PiyakRooms.atticCeiling(p.x) >= 1.6 && PiyakRooms.atticCeiling(p.x - 0.37) >= 1.4)
                #expect(PiyakRooms.atticCeiling(layout.wall.x - 0.7) >= layout.wall.y + 0.38)
            }
        }
    }
}

@Test func theClassicRoomKeepsItsSpotsAndOnlyNewRoomsHaveBuiltIns() {
    let standard = PiyakRoomLayout.standard
    #expect(standard.room == "room" && standard.id == "corner")
    #expect(standard.furniture.point == .init(x: -1.45, z: -0.9) && standard.furniture.visit == .init(x: -1.28, z: 0.16))
    #expect(standard.prop.point == .init(x: 1.65, z: 0.5) && standard.prop.visit == .init(x: 0.83, z: 0.73))
    #expect(PiyakRooms.layouts(for: "room").allSatisfy { $0.extras.isEmpty && $0.breakVisit == nil && $0.fixtures.isEmpty })
    let equipped = ["bigFurniture": "bigFurniture.piano"]
    let bedroom = PiyakRooms.layouts(for: "bedroom")[0]
    // The bed between shifts and for a paused one; not while working.
    #expect(PiyakActivityPlan.itinerary(equipped: equipped, working: false, layout: bedroom).contains { $0.seat == "interaction.bed" })
    #expect(!PiyakActivityPlan.itinerary(equipped: equipped, working: true, layout: bedroom).contains { $0.seat != nil })
    #expect(bedroom.breakVisit?.activity == .rest && bedroom.breakVisit?.seat == "interaction.bed")
    // "낮잠 자" goes to the bed when there is no sofa.
    #expect(PiyakActivityPlan.request(.nap, equipped: equipped, working: false, at: PiyakActivityPlan.home, layout: bedroom).seat == "interaction.bed")
    let attic = PiyakRooms.layouts(for: "attic")[1]
    #expect(attic.breakVisit?.activity == .stargaze)
    #expect(PiyakActivityPlan.itinerary(equipped: [:], working: false, layout: attic).contains { $0.activity == .stargaze })
    // The piano moves with the layout, and so does its visit.
    let window = PiyakRooms.layouts(for: "room")[1]
    let piano = PiyakActivityPlan.itinerary(equipped: equipped, working: false, layout: window).first { $0.activity == .piano }
    #expect(piano?.point == window.furniture.visit && piano?.facing == window.furniture.point)
}

@Test func eachRoomRemembersItsOwnLayout() {
    #expect(PiyakRooms.layout(for: "room", stored: "").id == "corner")
    var stored = PiyakRooms.storing("window", for: "room", in: "")
    stored = PiyakRooms.storing("center", for: "bedroom", in: stored)
    #expect(stored == "bedroom=center;room=window")
    #expect(PiyakRooms.layout(for: "room", stored: stored).id == "window")
    #expect(PiyakRooms.layout(for: "bedroom", stored: stored).id == "center")
    #expect(PiyakRooms.layout(for: "attic", stored: stored).id == "hatch")
    stored = PiyakRooms.storing("corner", for: "room", in: stored)
    #expect(PiyakRooms.layout(for: "room", stored: stored).id == "corner")
    #expect(PiyakRooms.layout(for: "bedroom", stored: stored).id == "center")
    // Unknown or broken values fall back to the room's first layout.
    #expect(PiyakRooms.layout(for: "room", stored: "room=sofa_on_roof;=;x").id == "corner")
    #expect(PiyakRooms.layout(for: "basement", stored: "basement=window").room == "room")
}

@Test func newRoomsAreOpenedWithPointsLikePlaces() throws {
    #expect(PlaceUnlock.prices["bedroom"] == 3_500 && PlaceUnlock.prices["attic"] == 4_500)
    #expect(PlaceUnlock.prices["room"] == nil)
    let ledger = [PointTransaction(amount: -3_500, kind: .purchase, relatedId: "place.bedroom")]
    #expect(PlaceUnlock.unlocked(in: ledger) == ["bedroom"])
}
