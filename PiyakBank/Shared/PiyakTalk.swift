import Foundation

/// What the chick can do when spoken to. Every action works in the room and outdoors.
enum PiyakTalkAction: String, CaseIterable, Sendable {
    case greet, cheer, dance, read, water, stretch, lookAround, nap, comfort
}

/// Why the chick stands still on the home screen. The scene stops moving for each of these,
/// so the bubble says which one it is instead of leaving a request unanswered in motion.
enum PiyakPause: Equatable, Sendable, CaseIterable {
    /// The device is hot (thermal state serious or critical).
    case hot
    case lowPower
    case reduceMotion

    /// Shown in the bubble while the chick rests.
    var status: String {
        switch self {
        case .hot: "기기가 식을 때까지 쉬고 있어요"
        case .lowPower: "저전력 모드에서는 쉬고 있어요"
        case .reduceMotion: "동작 줄이기 설정으로 쉬고 있어요"
        }
    }
}

/// One spoken request on its way to the scene. `id` changes for every request,
/// so the same words twice still play twice.
struct PiyakTalkRequest: Equatable, Sendable {
    var id: Int
    var action: PiyakTalkAction
    var line: String
}

/// Understands short requests and picks the chick's reply.
/// Lines are written here, never generated: the model only chooses an action.
enum PiyakTalk {
    static let maxLength = 80
    static let suggestions = ["춤춰 줘", "책 읽어 줘", "오늘 힘들었어", "같이 기지개 켜자", "졸려"]

    /// Common phrases are understood instantly and the same way on every phone.
    /// Order matters: "산책" contains "책", "힘들어" must win over "힘내", "안 좋아" over "좋아",
    /// "신나는 거" (show me something fun) over "신나" (good news).
    static func match(_ text: String) -> PiyakTalkAction? {
        let words = normalized(text)
        guard !words.isEmpty else { return nil }
        return keywords.first { _, cues in cues.contains { words.contains($0) } }?.0
    }

    /// Money, health and personal numbers: the chick only greets, and the words never reach the model.
    static func isOffTopic(_ text: String) -> Bool {
        let words = normalized(text)
        return offTopic.contains { words.contains($0) }
    }

    static func normalized(_ text: String) -> String {
        String(text.lowercased().filter { !$0.isWhitespace && !$0.isPunctuation && !$0.isSymbol }.prefix(maxLength))
    }

    /// `nil` means nothing was understood: the chick still answers kindly with a greeting.
    static func reply(to action: PiyakTalkAction?, sequence: UInt64) -> (action: PiyakTalkAction, line: String) {
        guard let action else { return (.greet, pick(unsure, sequence)) }
        return (action, pick(lines[action] ?? unsure, sequence))
    }

    /// The reply as the bubble shows it. While the chick cannot move, a second line says why,
    /// so "춤 한 곡!" from a chick standing still does not look like a broken screen.
    static func bubble(for line: String, still pause: PiyakPause?) -> String {
        guard let pause else { return line }
        return line + "\n" + stillLine(pause)
    }

    private static func pick(_ options: [String], _ sequence: UInt64) -> String {
        options[Int(sequence % UInt64(options.count))]
    }

    private static let keywords: [(PiyakTalkAction, [String])] = [
        (.comfort, ["힘들", "지쳤", "지친", "지쳐", "우울", "슬퍼", "슬프", "속상", "위로", "안아", "토닥", "스트레스", "짜증", "혼났", "외로",
                    "안좋", "울었", "눈물", "서러", "괴로", "일하기싫", "출근하기싫", "진상"]),
        (.nap, ["졸려", "졸리", "졸린", "졸음", "하품", "눈붙", "낮잠", "잘자", "자자", "자러", "자야겠", "자야지", "잠와", "잠이와", "잠온",
                "굿나잇", "피곤", "쉬자", "쉴래", "쉬고싶", "휴식", "sleep"]),
        (.stretch, ["기지개", "스트레칭", "운동", "체조", "쭉쭉", "뻐근", "결려", "결리", "몸풀", "요가", "찌뿌", "팔벌려", "stretch"]),
        (.water, ["물주", "물줘", "물을주", "화분", "식물", "꽃", "상추", "채소", "텃밭", "씨앗", "새싹", "water"]),
        (.lookAround, ["산책", "구경", "둘러", "뭐해", "뭐하", "주변", "탐험", "walk"]),
        (.read, ["책", "읽어", "읽자", "독서", "동화", "이야기", "옛날얘기", "소설", "만화", "공부", "숙제", "외워", "암기", "read"]),
        (.dance, ["춤", "댄스", "노래", "흔들", "놀자", "놀아", "심심", "신나는", "dance", "ㅋㅋ"]),
        (.cheer, ["응원", "파이팅", "화이팅", "힘내", "잘했", "칭찬", "신나", "축하", "최고", "기뻐", "월급", "귀여", "귀엽", "좋아", "사랑",
                  "합격", "붙었", "승진", "퇴근이다", "퇴근했", "끝냈", "해냈", "박수", "보너스"]),
        (.greet, ["안녕", "반가", "하이", "삐약", "좋은아침", "보고싶", "잘지냈", "여기있", "거기있", "어디있", "기억해", "기억나", "hello"]),
    ]

    private static let offTopic = ["병원", "약먹", "약뭐", "무슨약", "감기약", "두통약", "진통제", "처방", "대출", "주식", "코인", "투자",
                                   "세금", "계좌", "주민번호", "비밀번호", "카드번호", "전화번호"]

    private static let lines: [PiyakTalkAction: [String]] = [
        .greet: ["안녕! 불러 줘서 기뻐", "삐약! 나 여기 있어"],
        .cheer: ["최고야! 삐약삐약!", "나도 같이 기뻐할게!"],
        .dance: ["삐약삐약, 춤 한 곡!", "신나게 흔들어 볼게"],
        .read: ["책 읽어 줄게, 들어 봐", "한 장씩 넘겨 볼까"],
        .water: ["물 주는 거 도와줄게", "쑥쑥 자라라, 쪼르륵"],
        .stretch: ["같이 쭉쭉, 기지개!", "어깨를 쭉 펴 볼까"],
        .lookAround: ["어디 보자, 뭐가 있나", "같이 둘러보자!"],
        .nap: ["조금만 쉬었다 하자", "꾸벅꾸벅… 졸려"],
        .comfort: ["오늘 정말 고생 많았어", "토닥토닥, 내가 옆에 있을게"],
    ]
    private static let unsure = ["삐약? 잘 몰라도 반가워!", "삐약! 무슨 말인지 궁금해"]
    /// Said under a reply while the scene is paused: the request is heard, only not acted out.
    static func stillLine(_ pause: PiyakPause) -> String {
        switch pause {
        case .hot: "기기가 식을 때까지 말로만 할게"
        case .lowPower: "저전력 모드라 지금은 말로만 할게"
        case .reduceMotion: "동작 줄이기 설정이라 말로만 할게"
        }
    }
}
