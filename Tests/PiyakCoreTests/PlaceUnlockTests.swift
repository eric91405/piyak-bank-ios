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
