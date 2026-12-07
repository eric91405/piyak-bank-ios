import Foundation
import SwiftData

/// 상점가 골목의 간식 수레나 자판기에서 파는 것 하나. 사면 삐약이가 바로 먹거나 마신다.
struct Snack: Identifiable, Equatable, Sendable {
    let id: String
    let name: String
    let price: Int
    /// 노점 메뉴판에 적힌 한 줄 소개.
    let blurb: String
    /// 먹으면서 하는 말. `PiyakTalk`처럼 정해 둔 문장만 쓴다.
    let line: String
    /// 자판기 음료. 먹는 대신 마시고, 맛 도감에는 간식과 함께 남는다.
    var isDrink = false
}

/// 간식은 원장에 `snack.<id>` 구매 기록으로만 남는다. 아이템 카탈로그·도감과 별개이고,
/// 레벨은 타이머 보상으로만 오르므로 간식을 사도 그대로다. 배고픔 같은 줄어드는 값은 없다.
enum SnackStall {
    static let prefix = "snack."
    static let note = "간식"

    static let menu: [Snack] = [
        Snack(id: "bungeoppang", name: "붕어빵", price: 100, blurb: "팥이 꽉 찬 겨울 간식", line: "붕어빵 냠냠, 꼬리까지 바삭해!"),
        Snack(id: "gyeranppang", name: "계란빵", price: 150, blurb: "폭신한 빵 위에 계란 하나", line: "계란빵 냠냠, 폭신폭신해!"),
        Snack(id: "hotteok", name: "호떡", price: 150, blurb: "꿀이 흐르는 쫀득한 호떡", line: "호떡 냠냠, 꿀이 달콤해!"),
        Snack(id: "eomuk", name: "어묵 꼬치", price: 200, blurb: "국물까지 따끈한 꼬치", line: "어묵 냠냠, 국물까지 따뜻해!"),
        Snack(id: "goguma", name: "군고구마", price: 200, blurb: "호호 불어 먹는 군고구마", line: "군고구마 호호, 달고 따끈해!"),
        Snack(id: "tteokbokki", name: "떡볶이", price: 250, blurb: "살짝 매콤한 컵 떡볶이", line: "떡볶이 냠냠, 살짝 매콤해!"),
    ]

    /// 골목 자판기의 음료. 원장에는 간식과 같은 `snack.<id>`로 남는다.
    static let drinks: [Snack] = [
        Snack(id: "banana_milk", name: "바나나 우유", price: 120, blurb: "달콤하고 부드러운 노란 우유",
              line: "바나나 우유 쪼옥, 달콤해!", isDrink: true),
        Snack(id: "strawberry_milk", name: "딸기 우유", price: 120, blurb: "분홍빛 새콤달콤 우유",
              line: "딸기 우유 쪼옥, 새콤달콤해!", isDrink: true),
        Snack(id: "cider", name: "사이다", price: 100, blurb: "톡 쏘는 시원한 탄산",
              line: "사이다 꿀꺽, 톡톡 시원해!", isDrink: true),
        Snack(id: "sikhye", name: "식혜", price: 150, blurb: "밥알이 동동 뜨는 달달한 식혜",
              line: "식혜 꿀꺽, 밥알이 동동!", isDrink: true),
    ]

    /// 맛 도감에 오르는 모든 것: 수레 간식, 그다음 자판기 음료.
    static let all = menu + drinks

    static func snack(_ id: String) -> Snack? { all.first { $0.id == id } }

    /// 간식별로 먹은 횟수(맛 도감). 메뉴에서 빠진 간식의 기록도 그대로 센다.
    static func eaten(in ledger: [PointTransaction]) -> [String: Int] {
        var counts: [String: Int] = [:]
        for tx in ledger where tx.kind == .purchase {
            guard let id = tx.relatedId, id.hasPrefix(prefix) else { continue }
            counts[String(id.dropFirst(prefix.count)), default: 0] += 1
        }
        return counts
    }
}

extension EconomyStore {
    /// 간식 하나를 포인트로 산다. 저장에 실패하면 포인트도 기록도 바뀌지 않는다.
    @discardableResult
    func buySnack(_ id: String, now: Date = .now) throws -> Snack {
        guard let snack = SnackStall.snack(id) else { throw StoreError.notFound }
        guard try balance() >= snack.price else { throw StoreError.insufficient }
        try transaction {
            context.insert(PointTransaction(amount: -snack.price, kind: .purchase, date: now,
                                            relatedId: SnackStall.prefix + snack.id, note: SnackStall.note))
        }
        return snack
    }

    func snacksEaten() throws -> [String: Int] {
        SnackStall.eaten(in: try context.fetch(FetchDescriptor<PointTransaction>()))
    }
}
