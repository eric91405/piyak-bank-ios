import Foundation

/// What the chick can do when spoken to. Every action works in the room and outdoors.
enum PiyakTalkAction: String, CaseIterable, Sendable {
    case greet, cheer, dance, read, water, stretch, lookAround, nap, comfort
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
    /// Order matters: "산책" contains "책", "힘들어" must win over "힘내".
    static func match(_ text: String) -> PiyakTalkAction? {
        let words = normalized(text)
        guard !words.isEmpty else { return nil }
        return keywords.first { _, cues in cues.contains { words.contains($0) } }?.0
    }

    static func normalized(_ text: String) -> String {
        String(text.lowercased().filter { !$0.isWhitespace && !$0.isPunctuation && !$0.isSymbol }.prefix(maxLength))
    }

    /// `nil` means nothing was understood: the chick still answers kindly with a greeting.
    static func reply(to action: PiyakTalkAction?, sequence: UInt64) -> (action: PiyakTalkAction, line: String) {
        guard let action else { return (.greet, pick(unsure, sequence)) }
        return (action, pick(lines[action] ?? unsure, sequence))
    }

    private static func pick(_ options: [String], _ sequence: UInt64) -> String {
        options[Int(sequence % UInt64(options.count))]
    }

    private static let keywords: [(PiyakTalkAction, [String])] = [
        (.comfort, ["힘들", "지쳤", "지친", "우울", "슬퍼", "슬프", "속상", "위로", "안아", "토닥", "스트레스", "짜증", "혼났", "외로"]),
        (.nap, ["졸려", "졸리", "졸린", "낮잠", "잘자", "자자", "자러", "피곤", "쉬자", "쉴래", "쉬고싶", "휴식", "sleep"]),
        (.stretch, ["기지개", "스트레칭", "운동", "체조", "쭉쭉", "stretch"]),
        (.water, ["물주", "물줘", "물을주", "화분", "식물", "꽃", "상추", "채소", "텃밭", "water"]),
        (.lookAround, ["산책", "구경", "둘러", "뭐해", "뭐하", "주변", "walk"]),
        (.read, ["책", "읽어", "읽자", "독서", "동화", "이야기", "공부", "read"]),
        (.dance, ["춤", "댄스", "노래", "흔들", "놀자", "놀아", "심심", "dance", "ㅋㅋ"]),
        (.cheer, ["응원", "파이팅", "화이팅", "힘내", "잘했", "칭찬", "신나", "축하", "최고", "기뻐", "월급", "귀여", "귀엽", "좋아", "사랑"]),
        (.greet, ["안녕", "반가", "하이", "삐약", "hello"]),
    ]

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
}
