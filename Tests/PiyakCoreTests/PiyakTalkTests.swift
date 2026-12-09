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
    // "나왔어" in "보너스 나왔어" is not a greeting.
    #expect(PiyakTalk.match("이번 달 보너스 나왔어") == .cheer)
}

@Test func everydayPhrasesTheModelUsedToMisread() {
    // Measured on the Mac model: these went to comfort or cheer by mistake before the cues below.
    let expected: [String: PiyakTalkAction] = [
        "마음이 안 좋아": .comfort, "요즘 너무 지쳐": .comfort, "손님이 진상이었어": .comfort,
        "하품 나와": .nap, "잠깐 눈 붙일래": .nap, "이제 자야겠다": .nap,
        "허리가 뻐근해": .stretch, "어깨 결려": .stretch, "몸 풀자": .stretch,
        "씨앗 심자": .water, "새싹 돌봐 줘": .water,
        "소설 좋아해?": .read, "만화 같이 볼래?": .read, "영어 단어 외워야 돼": .read,
        "신나는 거 보여줘": .dance,
        "드디어 퇴근이다": .cheer, "나 오늘 시험 붙었어": .cheer, "이번 달 보너스 나왔어": .cheer, "박수 쳐 줘": .cheer,
        "잘 지냈어?": .greet, "여기 있니": .greet, "좋은 아침": .greet,
    ]
    for (text, action) in expected {
        #expect(PiyakTalk.match(text) == action, "\(text)")
    }
    // Good news still reads as good news; only "something fun to watch" turns into a dance.
    #expect(PiyakTalk.match("오늘 너무 신나") == .cheer)
}

@Test func moneyHealthAndPersonalNumbersOnlyGetAGreeting() {
    for text in ["비트코인 사야 할까", "감기약 뭐 먹어", "병원 가야 할까", "내 계좌 번호 알려줄게",
                 "주민번호 저장해 줘", "대출 받을까", "세금 얼마 내야 해", "이 전화번호로 걸어 줘"] {
        #expect(PiyakTalk.isOffTopic(text), "\(text)")
    }
    for text in ["오늘 월급날이야", "춤춰 줘", "오늘 힘들었어", "책 읽어 줘", "상추에 물 줄까?"] {
        #expect(!PiyakTalk.isOffTopic(text), "\(text)")
    }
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

@Test func aPausedChickSaysWhyItIsNotMoving() {
    let reply = PiyakTalk.reply(to: .dance, sequence: 0).line
    // Moving: the reply alone, as before.
    #expect(PiyakTalk.bubble(for: reply, still: nil) == reply)
    var stillLines = Set<String>()
    for pause in PiyakPause.allCases {
        let bubble = PiyakTalk.bubble(for: reply, still: pause)
        let still = PiyakTalk.stillLine(pause)
        // The reply stays first, and the reason follows on its own line.
        #expect(bubble == reply + "\n" + still)
        #expect(!still.isEmpty && still.count <= 20, "\(pause)")
        #expect(!pause.status.isEmpty)
        #expect(!still.contains("포인트") && !still.contains("원") && !still.contains("P"))
        stillLines.insert(still)
    }
    // Each reason reads differently: hot, Low Power Mode and Reduce Motion are fixed in different places.
    #expect(stillLines.count == PiyakPause.allCases.count)
    #expect(PiyakTalk.stillLine(.hot).contains("기기"))
    #expect(PiyakTalk.stillLine(.lowPower).contains("저전력"))
    #expect(PiyakTalk.stillLine(.reduceMotion).contains("동작 줄이기"))
}
