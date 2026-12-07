import Foundation
import SwiftData

/// 텃밭 농장에 심는 작물 하나. 씨앗을 포인트로 사서 심으면 근무 타이머로 일한 시간만큼 자란다.
struct Crop: Identifiable, Equatable, Sendable {
    let id: String
    let name: String
    let price: Int
    /// 다 자라는 데 필요한 근무 시간(휴식 제외).
    let growTime: TimeInterval
    /// 씨앗 봉투에 적힌 한 줄 소개.
    let blurb: String
    /// 수확하면서 하는 말. `PiyakTalk`처럼 정해 둔 문장만 쓴다.
    let line: String
}

enum GardenError: LocalizedError, Equatable {
    case plotBusy, notReady, nothingPlanted
    var errorDescription: String? {
        switch self {
        case .plotBusy: "텃밭에 이미 작물이 자라고 있어요. 수확한 뒤에 새로 심을 수 있어요."
        case .notReady: "아직 다 자라지 않았어요. 근무 타이머를 켜고 일하면 자라요."
        case .nothingPlanted: "텃밭에 심은 작물이 없어요."
        }
    }
}

/// 텃밭은 한 칸이다. 심기는 원장에 `seed.<id>` 구매 기록(-가격), 수확은 `harvest.<id>` 0포인트
/// 기록으로만 남는다. 아이템 카탈로그·도감 개수·레벨은 그대로이고, 작물은 근무 타이머로 일한
/// 시간(휴식과 직접 추가한 기록 제외)으로만 자란다. 시들거나 줄어드는 값은 없다.
enum Garden {
    static let seedPrefix = "seed."
    static let harvestPrefix = "harvest."
    static let seedNote = "씨앗"
    static let harvestNote = "수확"
    static let place = "farm"

    static let crops: [Crop] = [
        Crop(id: "lettuce", name: "상추", price: 100, growTime: 1 * 3600, blurb: "한 시간이면 쑥쑥",
             line: "상추 수확! 아삭아삭 싱싱해!"),
        Crop(id: "carrot", name: "당근", price: 150, growTime: 2 * 3600, blurb: "땅속에서 주황색으로",
             line: "당근 쏙! 주황색이 예쁘다!"),
        Crop(id: "tomato", name: "방울토마토", price: 200, growTime: 3 * 3600, blurb: "빨갛게 익으면 따요",
             line: "방울토마토 주렁주렁, 빨갛게 익었어!"),
        Crop(id: "strawberry", name: "딸기", price: 200, growTime: 4 * 3600, blurb: "새콤달콤 봄 맛",
             line: "딸기 수확! 새콤달콤해!"),
        Crop(id: "corn", name: "옥수수", price: 250, growTime: 6 * 3600, blurb: "키가 쑥쑥 자라요",
             line: "옥수수 수확! 알이 꽉 찼어!"),
        Crop(id: "watermelon", name: "수박", price: 300, growTime: 8 * 3600, blurb: "하루 근무만큼 기다려요",
             line: "수박 수확! 이렇게 크게 자랐어!"),
    ]

    static func crop(_ id: String) -> Crop? { crops.first { $0.id == id } }

    /// What grows in the plot now.
    struct Planting: Equatable, Sendable {
        let crop: Crop
        let plantedAt: Date
        /// Timer work since planting, without breaks.
        let grown: TimeInterval

        var progress: Double { min(1, max(0, grown / crop.growTime)) }
        var isReady: Bool { grown >= crop.growTime }
        var remaining: TimeInterval { max(0, crop.growTime - grown) }
        /// 0 씨앗, 1 새싹, 2 자라는 중, 3 다 자람.
        var stage: Int { isReady ? 3 : progress >= 0.5 ? 2 : progress >= 0.12 ? 1 : 0 }
    }

    /// The crop in the plot: the latest seed, while there are more seeds than harvests.
    /// Counting instead of ordering by date keeps a changed clock from hiding a crop.
    static func planted(in ledger: [PointTransaction]) -> (crop: Crop, plantedAt: Date)? {
        var seeds: [PointTransaction] = []
        var harvests = 0
        for tx in ledger where tx.kind == .purchase {
            guard let id = tx.relatedId else { continue }
            if id.hasPrefix(seedPrefix) { seeds.append(tx) } else if id.hasPrefix(harvestPrefix) { harvests += 1 }
        }
        guard seeds.count > harvests, let latest = seeds.max(by: { $0.date < $1.date }),
              let crop = crop(String(latest.relatedId?.dropFirst(seedPrefix.count) ?? "")) else { return nil }
        return (crop, latest.date)
    }

    /// Harvest counts per crop (수확 도감).
    static func harvested(in ledger: [PointTransaction]) -> [String: Int] {
        var counts: [String: Int] = [:]
        for tx in ledger where tx.kind == .purchase {
            guard let id = tx.relatedId, id.hasPrefix(harvestPrefix) else { continue }
            counts[String(id.dropFirst(harvestPrefix.count)), default: 0] += 1
        }
        return counts
    }

    /// Work since `start`, from timer records only: breaks are 0-won segments and records
    /// added by hand have no timer proof. The running shift counts up to `now`.
    static func workTime(since start: Date, in records: [(segments: [WageSegment], timed: Bool)], now: Date) -> TimeInterval {
        var total: TimeInterval = 0
        for record in records where record.timed {
            for segment in record.segments where segment.hourlyWage > 0 {
                let from = max(segment.start, start)
                let to = min(segment.end ?? now, now)
                if to > from { total += to.timeIntervalSince(from) }
            }
        }
        return total
    }

    static func planting(ledger: [PointTransaction], records: [(segments: [WageSegment], timed: Bool)], now: Date) -> Planting? {
        guard let (crop, plantedAt) = planted(in: ledger) else { return nil }
        return Planting(crop: crop, plantedAt: plantedAt, grown: workTime(since: plantedAt, in: records, now: now))
    }

    static func records(_ sessions: [WorkSession]) -> [(segments: [WageSegment], timed: Bool)] {
        sessions.map { ($0.segments, $0.rewardTrackingData != nil) }
    }
}

extension EconomyStore {
    /// 씨앗 하나를 사서 텃밭에 심는다. 텃밭을 연 뒤에만, 한 번에 한 작물만 심을 수 있다.
    @discardableResult
    func plant(_ id: String, now: Date = .now) throws -> Crop {
        guard let crop = Garden.crop(id) else { throw StoreError.notFound }
        guard try unlockedPlaces().contains(Garden.place) else { throw StoreError.placeLocked }
        let ledger = try context.fetch(FetchDescriptor<PointTransaction>())
        guard Garden.planted(in: ledger) == nil else { throw GardenError.plotBusy }
        guard try balance() >= crop.price else { throw StoreError.insufficient }
        try transaction {
            context.insert(PointTransaction(amount: -crop.price, kind: .purchase, date: now,
                                            relatedId: Garden.seedPrefix + crop.id, note: Garden.seedNote))
        }
        return crop
    }

    /// 다 자란 작물을 거둔다. 포인트는 생기지 않고 수확 도감에만 남는다.
    @discardableResult
    func harvest(now: Date = .now) throws -> Crop {
        let ledger = try context.fetch(FetchDescriptor<PointTransaction>())
        let records = Garden.records(try context.fetch(FetchDescriptor<WorkSession>()))
        guard let planting = Garden.planting(ledger: ledger, records: records, now: now) else { throw GardenError.nothingPlanted }
        guard planting.isReady else { throw GardenError.notReady }
        try transaction {
            context.insert(PointTransaction(amount: 0, kind: .purchase, date: now,
                                            relatedId: Garden.harvestPrefix + planting.crop.id, note: Garden.harvestNote))
        }
        return planting.crop
    }

    func gardenPlanting(now: Date = .now) throws -> Garden.Planting? {
        Garden.planting(ledger: try context.fetch(FetchDescriptor<PointTransaction>()),
                        records: Garden.records(try context.fetch(FetchDescriptor<WorkSession>())), now: now)
    }

    func cropsHarvested() throws -> [String: Int] {
        Garden.harvested(in: try context.fetch(FetchDescriptor<PointTransaction>()))
    }
}
