import Testing
@testable import PiyakCore

@Test func commonPhrasesPickTheirAction() {
    let expected: [String: PiyakTalkAction] = [
        "춤춰 줘": .dance, "노래 불러줘!": .dance, "심심해": .dance,
        "책 읽어 줘": .read, "동화 들려줘": .read,
        "물 주자": .water, "상추에 물 줄까?": .water,
        "같이 기지개 켜자": .stretch, "운동하자": .stretch,
        "산책 가자": .lookAround, "뭐 해?": .lookAround,
        "졸려": .nap, "잘 자": .nap, "피곤해": .nap,
        "오늘 힘들었어": .comfort, "사장님한테 혼났어 ㅠㅠ": .comfort,
        "힘내!": .cheer, "오늘 월급날이야": .cheer, "너 진짜 귀엽다": .cheer,
        "안녕": .greet, "삐약아": .greet,
    ]
    for (text, action) in expected {
        #expect(PiyakTalk.match(text) == action, "\(text)")
    }
}

@Test func overlappingWordsKeepTheIntendedMeaning() {
    // "산책" contains "책"; "힘들어" must not read as "힘내"; a name call does not hide the request.
    #expect(PiyakTalk.match("산책하자") == .lookAround)
    #expect(PiyakTalk.match("힘들어") == .comfort)
    #expect(PiyakTalk.match("삐약아 춤춰") == .dance)
    #expect(PiyakTalk.match("  ") == nil)
    #expect(PiyakTalk.match("비트코인 사야 할까") == nil)
}

@Test func repliesRotateAndNeverComeOutEmpty() {
    for action in PiyakTalkAction.allCases {
        let first = PiyakTalk.reply(to: action, sequence: 0), second = PiyakTalk.reply(to: action, sequence: 1)
        #expect(first.action == action)
        #expect(!first.line.isEmpty && first.line.count <= 20)
        #expect(first.line != second.line)
    }
    // Not understood: still a kind answer, as a greeting.
    #expect(PiyakTalk.reply(to: nil, sequence: 0).action == .greet)
    // Lines never promise points or money.
    for action in PiyakTalkAction.allCases {
        for sequence in 0..<4 {
            let line = PiyakTalk.reply(to: action, sequence: UInt64(sequence)).line
            #expect(!line.contains("포인트") && !line.contains("원") && !line.contains("P"))
        }
    }
}

@Test func spokenRequestsUseEquippedObjectsOrStayInPlace() {
    let here = PiyakRoomPoint(x: 0.3, z: 0.9)
    let sofa = ["bigFurniture": "bigFurniture.sofa", "floorProp": "floorProp.plant"]
    let nap = PiyakActivityPlan.request(.nap, equipped: sofa, working: false, at: here)
    #expect(nap.activity == .rest)
    #expect(nap.point == PiyakActivityPlan.itinerary(equipped: sofa, working: false).first { $0.activity == .rest }?.point)
    #expect(PiyakActivityPlan.request(.water, equipped: sofa, working: false, at: here).point == PiyakRoomPoint(x: 0.83, z: 0.73))

    let floorNap = PiyakActivityPlan.request(.nap, equipped: [:], working: false, at: here)
    #expect(floorNap.activity == .nap && floorNap.point == here)
    for activity in [PiyakActivity.dance, .comfort, .stretch, .greet, .celebrate, .read, .water] {
        let visit = PiyakActivityPlan.request(activity, equipped: [:], working: true, at: here)
        #expect(visit.activity == activity && visit.point == here && visit.duration > 2)
    }
}
