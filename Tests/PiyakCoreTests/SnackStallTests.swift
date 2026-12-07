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

@Test @MainActor func snacksSpendPointsAndFillTheTasteBookWithoutTouchingItemsOrLevel() throws {
    let (container, store) = try makeStore(points: 1_000)
    let owned = try store.ownedAll().count
    let catalog = try container.mainContext.fetchCount(FetchDescriptor<CatalogItem>())

    let first = try store.buySnack("bungeoppang")
    #expect(first.name == "붕어빵")
    try store.buySnack("bungeoppang")
    try store.buySnack("tteokbokki")
    #expect(try store.balance() == 1_000 - 100 - 100 - 250)
    #expect(try store.snacksEaten() == ["bungeoppang": 2, "tteokbokki": 1])

    // Points spent on snacks never lower the level (accruals) or add 도감 items or places.
    let ledger = try container.mainContext.fetch(FetchDescriptor<PointTransaction>())
    #expect(ledger.filter { $0.kind == .accrual }.reduce(0) { $0 + $1.amount } == 1_000)
    #expect(try store.ownedAll().count == owned)
    #expect(try container.mainContext.fetchCount(FetchDescriptor<CatalogItem>()) == catalog)
    #expect(try store.unlockedPlaces().isEmpty)
}

@Test @MainActor func snackNeedsEnoughPointsAndAKnownMenu() throws {
    let (container, store) = try makeStore(points: 120)
    defer { withExtendedLifetime(container) {} }
    #expect(throws: EconomyStore.StoreError.insufficient) { try store.buySnack("tteokbokki") }
    #expect(throws: EconomyStore.StoreError.notFound) { try store.buySnack("pizza") }
    #expect(try store.balance() == 120)
    #expect(try store.snacksEaten().isEmpty)
    // Exactly enough is enough.
    try store.buySnack("bungeoppang")
    #expect(try store.balance() == 20)
}

@Test @MainActor func failedSaveKeepsPointsAndTasteBook() throws {
    let (container, _) = try makeStore(points: 500)
    struct DiskFailure: Error {}
    let failing = EconomyStore(context: container.mainContext, save: { throw DiskFailure() })
    #expect(throws: DiskFailure.self) { try failing.buySnack("hotteok") }
    #expect(try failing.balance() == 500)
    #expect(try failing.snacksEaten().isEmpty)
}

@Test @MainActor func resetClearsTheTasteBook() throws {
    let (container, store) = try makeStore(points: 500)
    defer { withExtendedLifetime(container) {} }
    try store.buySnack("goguma")
    try store.resetAll()
    #expect(try store.snacksEaten().isEmpty)
}

@Test func tasteBookCountsOnlySnackPurchases() {
    let ledger = [
        PointTransaction(amount: -100, kind: .purchase, relatedId: "snack.bungeoppang"),
        PointTransaction(amount: -3_000, kind: .purchase, relatedId: "place.farm"),
        PointTransaction(amount: -900, kind: .purchase, relatedId: "streetProp.flower_cart"),
        PointTransaction(amount: -100, kind: .legacy, relatedId: "snack.bungeoppang"),
        PointTransaction(amount: 100, kind: .accrual, relatedId: "snack.hotteok"),
    ]
    #expect(SnackStall.eaten(in: ledger) == ["bungeoppang": 1])
    // Snack purchases are not places.
    #expect(PlaceUnlock.unlocked(in: ledger) == ["farm"])
    #expect(Set(SnackStall.menu.map(\.id)).count == SnackStall.menu.count)
    #expect(SnackStall.menu.allSatisfy { $0.price > 0 && $0.price <= 300 })
}

@Test @MainActor func vendingMachineDrinksAreBoughtLikeSnacksAndJoinTheTasteBook() throws {
    let (container, store) = try makeStore(points: 500)
    defer { withExtendedLifetime(container) {} }
    let milk = try store.buySnack("banana_milk")
    #expect(milk.isDrink && milk.name == "바나나 우유")
    try store.buySnack("cider")
    #expect(try store.balance() == 500 - 120 - 100)
    #expect(try store.snacksEaten() == ["banana_milk": 1, "cider": 1])
    // The cart sells food and the machine drinks; the taste book has both, each once.
    #expect(SnackStall.menu.allSatisfy { !$0.isDrink } && SnackStall.drinks.allSatisfy(\.isDrink))
    #expect(SnackStall.all.count == SnackStall.menu.count + SnackStall.drinks.count)
    #expect(Set(SnackStall.all.map(\.id)).count == SnackStall.all.count)
    #expect(SnackStall.drinks.allSatisfy { $0.price > 0 && $0.price <= 300 && !$0.line.isEmpty })
}
