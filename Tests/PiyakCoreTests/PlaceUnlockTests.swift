import Foundation
import SwiftData
import Testing
@testable import PiyakCore

@MainActor private func makeStore(points: Int) throws -> (ModelContainer, EconomyStore) {
    let schema = Schema([CatalogItem.self, OwnedItem.self, PointTransaction.self, WorkSession.self, RewardReceipt.self])
    let container = try ModelContainer(for: schema, configurations: ModelConfiguration(isStoredInMemoryOnly: true))
    container.mainContext.autosaveEnabled = false
    let store = EconomyStore(context: container.mainContext)
    try store.migrateRewardsIfNeeded()
    try store.seedIfNeeded()
    if points > 0 {
        try store.transaction { container.mainContext.insert(PointTransaction(amount: points, kind: .accrual, relatedId: "test")) }
    }
    return (container, store)
}

@Test @MainActor func unlockingPlaceSpendsPointsOnceWithoutTouchingCatalog() throws {
    let (container, store) = try makeStore(points: 3_500)
    let catalogCount = try container.mainContext.fetchCount(FetchDescriptor<CatalogItem>())
    let ownedCount = try store.ownedAll().count

    try store.unlockPlace("farm")
    #expect(try store.balance() == 500)
    #expect(try store.unlockedPlaces() == ["farm"])
    #expect(throws: EconomyStore.StoreError.self) { try store.unlockPlace("farm") }
    #expect(try store.balance() == 500)
    #expect(try container.mainContext.fetchCount(FetchDescriptor<CatalogItem>()) == catalogCount)
    #expect(try store.ownedAll().count == ownedCount)
}

@Test @MainActor func lockedPlaceNeedsEnoughPointsAndAKnownName() throws {
    let (container, store) = try makeStore(points: 4_999)
    defer { withExtendedLifetime(container) {} }
    #expect(throws: EconomyStore.StoreError.self) { try store.unlockPlace("camp") }
    #expect(throws: EconomyStore.StoreError.self) { try store.unlockPlace("street") }
    #expect(throws: EconomyStore.StoreError.self) { try store.unlockPlace("room") }
    #expect(try store.balance() == 4_999)
    #expect(try store.unlockedPlaces().isEmpty)
}

@Test @MainActor func failedSaveLeavesPlaceLocked() throws {
    let (container, _) = try makeStore(points: 5_000)
    struct DiskFailure: Error {}
    let failing = EconomyStore(context: container.mainContext, save: { throw DiskFailure() })
    #expect(throws: DiskFailure.self) { try failing.unlockPlace("roof") }
    #expect(try failing.unlockedPlaces().isEmpty)
    #expect(try failing.balance() == 5_000)
}

@Test @MainActor func resetLocksPlacesAgain() throws {
    let (container, store) = try makeStore(points: 4_000)
    defer { withExtendedLifetime(container) {} }
    try store.unlockPlace("roof")
    try store.resetAll()
    #expect(try store.unlockedPlaces().isEmpty)
}

@Test @MainActor func placePropIsSoldOnlyOnceItsPlaceIsOpen() throws {
    let (container, store) = try makeStore(points: 5_000)
    defer { withExtendedLifetime(container) {} }
    #expect(throws: EconomyStore.StoreError.placeLocked) { try store.purchase("farmProp.beehive", equip: true) }
    #expect(try store.balance() == 5_000)
    #expect(try store.owned("farmProp.beehive") == nil)

    try store.unlockPlace("farm")
    try store.purchase("farmProp.beehive", equip: true)
    #expect(try store.balance() == 5_000 - 3_000 - 700)
    #expect(try store.equippedMap()["farmProp"] == "farmProp.beehive")
    // The free street needs no unlock, and each place keeps its own prop.
    try store.purchase("streetProp.mailbox", equip: true)
    #expect(try store.equippedMap()["farmProp"] == "farmProp.beehive")
    #expect(try store.equippedMap()["streetProp"] == "streetProp.mailbox")
}

@Test func everyOutdoorPlaceHasItsOwnProps() {
    for place in ["street", "farm", "roof", "camp"] {
        let slot = DecorSlot.placeProp(place)
        #expect(slot?.isRoom == false)
        #expect(CatalogSeed.items.filter { $0.slot == slot }.count == 4)
    }
    #expect(DecorSlot.placeProp("room") == nil)
    #expect(CatalogSeed.items.allSatisfy { $0.price > 0 || $0.slot.outdoorPlace == nil })
}
