import Foundation
import SwiftData
import Testing
@testable import PiyakCore

@MainActor private func makeGarden(points: Int, openFarm: Bool = true) throws -> (ModelContainer, EconomyStore) {
    let schema = Schema([CatalogItem.self, OwnedItem.self, PointTransaction.self, WorkSession.self, RewardReceipt.self])
    let container = try ModelContainer(for: schema, configurations: ModelConfiguration(isStoredInMemoryOnly: true))
    container.mainContext.autosaveEnabled = false
    let store = EconomyStore(context: container.mainContext)
    try store.migrateRewardsIfNeeded()
    try store.seedIfNeeded()
    let farm = openFarm ? PlaceUnlock.prices["farm"] ?? 0 : 0
    try store.transaction { container.mainContext.insert(PointTransaction(amount: points + farm, kind: .accrual, relatedId: "test")) }
    if openFarm { try store.unlockPlace("farm") }
    return (container, store)
}

private let t0 = Date(timeIntervalSince1970: 1_800_000_000)
private func at(_ minutes: Double) -> Date { t0.addingTimeInterval(minutes * 60) }

/// A timer record: work, a break (0 won), then work again.
@MainActor private func timerShift(_ context: ModelContext, from: Double, segments: [(minutes: Double, wage: Int)], active: Bool = false) throws {
    let session = WorkSession(startedAt: at(from), wage: segments[0].wage)
    var start = from
    session.segments = segments.enumerated().map { index, part in
        defer { start += part.minutes }
        let last = index == segments.count - 1
        return WageSegment(start: at(start), end: last && active ? nil : at(start + part.minutes), hourlyWage: part.wage)
    }
    session.isActive = active
    session.endedAt = active ? nil : at(start)
    try session.setRewardTracking(RewardTracking(date: at(from), tick: 0, working: true, bootSessionID: "boot"))
    context.insert(session)
    try context.save()
}

@Test @MainActor func seedsSpendPointsAndOnlyOneCropGrowsAtATime() throws {
    let (container, store) = try makeGarden(points: 1_000)
    let owned = try store.ownedAll().count
    let crop = try store.plant("lettuce", now: at(0))
    #expect(crop.name == "상추")
    #expect(try store.balance() == 900)
    #expect(throws: GardenError.plotBusy) { try store.plant("carrot", now: at(1)) }
    #expect(try store.balance() == 900)
    let planting = try #require(try store.gardenPlanting(now: at(5)))
    #expect(planting.crop.id == "lettuce" && planting.plantedAt == at(0) && planting.grown == 0 && planting.stage == 0)
    // Seeds are not items and never raise the level.
    let ledger = try container.mainContext.fetch(FetchDescriptor<PointTransaction>())
    #expect(ledger.filter { $0.kind == .accrual }.reduce(0) { $0 + $1.amount } == 1_000 + 3_000)
    #expect(try store.ownedAll().count == owned)
    #expect(try store.snacksEaten().isEmpty)
}

@Test @MainActor func cropsGrowWithTimerWorkAfterPlantingWithoutBreaksOrManualRecords() throws {
    let (container, store) = try makeGarden(points: 1_000)
    let context = container.mainContext
    // Work before planting does not count.
    try timerShift(context, from: -120, segments: [(100, 10_320)])
    try store.plant("carrot", now: at(0))
    // 40 min work, 20 min break, 30 min work.
    try timerShift(context, from: 10, segments: [(40, 10_320), (20, 0), (30, 10_320)])
    // A record added by hand has no timer proof: it does not grow the crop.
    let manual = WorkSession(startedAt: at(200), wage: 10_320)
    manual.segments = [WageSegment(start: at(200), end: at(400), hourlyWage: 10_320)]
    manual.isActive = false; manual.endedAt = at(400)
    context.insert(manual); try context.save()
    var planting = try #require(try store.gardenPlanting(now: at(500)))
    #expect(planting.grown == 70 * 60)
    #expect(planting.stage == 2 && !planting.isReady && planting.remaining == 50 * 60)
    #expect(throws: GardenError.notReady) { try store.harvest(now: at(500)) }
    // The running shift counts up to now: 50 more minutes reaches two hours.
    try timerShift(context, from: 600, segments: [(60, 10_320)], active: true)
    planting = try #require(try store.gardenPlanting(now: at(649)))
    #expect(!planting.isReady && planting.stage == 2)
    planting = try #require(try store.gardenPlanting(now: at(650)))
    #expect(planting.isReady && planting.stage == 3 && planting.remaining == 0)
}

@Test @MainActor func harvestRecordsTheCropFreesThePlotAndGivesNoPoints() throws {
    let (container, store) = try makeGarden(points: 1_000)
    #expect(throws: GardenError.nothingPlanted) { try store.harvest(now: at(0)) }
    try store.plant("lettuce", now: at(0))
    try timerShift(container.mainContext, from: 5, segments: [(60, 10_320)])
    let balance = try store.balance()
    let crop = try store.harvest(now: at(70))
    #expect(crop.id == "lettuce")
    #expect(try store.balance() == balance)
    #expect(try store.cropsHarvested() == ["lettuce": 1])
    #expect(try store.gardenPlanting(now: at(71)) == nil)
    // The plot is free again; earlier work does not grow the new seed.
    try store.plant("lettuce", now: at(80))
    #expect(try store.gardenPlanting(now: at(90))?.grown == 0)
    #expect(try store.cropsHarvested() == ["lettuce": 1])
}

@Test @MainActor func plantingNeedsTheFarmEnoughPointsAndAKnownSeed() throws {
    let (locked, lockedStore) = try makeGarden(points: 1_000, openFarm: false)
    defer { withExtendedLifetime(locked) {} }
    #expect(throws: EconomyStore.StoreError.placeLocked) { try lockedStore.plant("lettuce") }
    let (container, store) = try makeGarden(points: 120)
    defer { withExtendedLifetime(container) {} }
    #expect(throws: EconomyStore.StoreError.insufficient) { try store.plant("watermelon") }
    #expect(throws: EconomyStore.StoreError.notFound) { try store.plant("rose") }
    #expect(try store.gardenPlanting() == nil)
    try store.plant("lettuce")
    #expect(try store.balance() == 20)
}

@Test @MainActor func failedSaveLeavesThePlotAndPointsAsTheyWere() throws {
    let (container, store) = try makeGarden(points: 500)
    struct DiskFailure: Error {}
    let failing = EconomyStore(context: container.mainContext, save: { throw DiskFailure() })
    #expect(throws: DiskFailure.self) { try failing.plant("lettuce", now: at(0)) }
    #expect(try store.balance() == 500)
    #expect(try store.gardenPlanting(now: at(1)) == nil)
    try store.plant("lettuce", now: at(0))
    try timerShift(container.mainContext, from: 1, segments: [(60, 10_320)])
    #expect(throws: DiskFailure.self) { try failing.harvest(now: at(90)) }
    #expect(try store.cropsHarvested().isEmpty)
    #expect(try store.gardenPlanting(now: at(90))?.isReady == true)
}

@Test @MainActor func resetClearsThePlotAndTheHarvestBook() throws {
    let (container, store) = try makeGarden(points: 500)
    defer { withExtendedLifetime(container) {} }
    try store.plant("lettuce", now: at(0))
    try store.resetAll()
    #expect(try store.gardenPlanting() == nil)
    #expect(try store.cropsHarvested().isEmpty)
}

@Test func harvestBookAndPlotReadOnlyTheirOwnEntries() {
    let ledger = [
        PointTransaction(amount: -100, kind: .purchase, date: at(0), relatedId: "seed.lettuce"),
        PointTransaction(amount: 0, kind: .purchase, date: at(90), relatedId: "harvest.lettuce"),
        PointTransaction(amount: -200, kind: .purchase, date: at(100), relatedId: "seed.tomato"),
        PointTransaction(amount: -100, kind: .purchase, relatedId: "snack.bungeoppang"),
        PointTransaction(amount: 0, kind: .legacy, relatedId: "harvest.corn"),
    ]
    #expect(Garden.harvested(in: ledger) == ["lettuce": 1])
    #expect(Garden.planted(in: ledger)?.crop.id == "tomato")
    #expect(SnackStall.eaten(in: ledger) == ["bungeoppang": 1])
    #expect(PlaceUnlock.unlocked(in: ledger).isEmpty)
    // A harvest dated before its seed (clock changed) still frees the plot.
    let skewed = [PointTransaction(amount: -100, kind: .purchase, date: at(50), relatedId: "seed.lettuce"),
                  PointTransaction(amount: 0, kind: .purchase, date: at(10), relatedId: "harvest.lettuce")]
    #expect(Garden.planted(in: skewed) == nil)
    #expect(Set(Garden.crops.map(\.id)).count == Garden.crops.count)
    #expect(Garden.crops.allSatisfy { $0.price > 0 && $0.price <= 300 && $0.growTime >= 3600 })
}
