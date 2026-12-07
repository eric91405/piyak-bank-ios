#if os(iOS)
import AppIntents
import Foundation

/// 위젯·잠금화면·다이나믹 아일랜드·Siri에서 앱을 열지 않고 근무를 바꾸는 동작.
/// `LiveActivityIntent`라서 위젯에서 눌러도 앱 프로세스에서 실행되고,
/// 저장 규칙(원장 트랜잭션·보상 시계·워치 동기화)은 앱의 `SessionController`가 그대로 지킨다.
enum WorkIntentAction: String, Sendable {
    case start, pause, resume, stop
}

struct WorkIntentOutcome: Sendable {
    var message: String
}

@MainActor
enum WorkIntentRunner {
    /// 앱이 시작될 때 설정한다. 위젯 확장 프로세스에는 없다.
    static var handler: ((WorkIntentAction, String?) async throws -> WorkIntentOutcome)?

    static func run(_ action: WorkIntentAction, expectedSessionID: String? = nil) async throws -> WorkIntentOutcome {
        guard let handler else { throw WorkIntentError.appUnavailable }
        return try await handler(action, expectedSessionID)
    }
}

enum WorkIntentError: LocalizedError {
    case appUnavailable, onboarding, notWorking, alreadyWorking, changed

    var errorDescription: String? {
        switch self {
        case .appUnavailable: "삐약뱅크를 열어 다시 시도해 주세요."
        case .onboarding: "삐약뱅크 앱에서 처음 설정을 먼저 마쳐 주세요."
        case .notWorking: "진행 중인 근무가 없어요."
        case .alreadyWorking: "이미 근무 중이에요."
        case .changed: "근무 상태가 바뀌었어요. 앱에서 확인해 주세요."
        }
    }
}

struct StartWorkIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "근무 시작"
    static let description = IntentDescription("기본 시급으로 삐약뱅크 근무 타이머를 시작해요.")

    init() {}

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        .result(dialog: IntentDialog(stringLiteral: try await WorkIntentRunner.run(.start).message))
    }
}

struct PauseWorkIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "잠깐 쉬기"
    static let description = IntentDescription("진행 중인 근무를 휴식으로 바꿔요. 휴식은 무급으로 계산해요.")

    init() {}

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        .result(dialog: IntentDialog(stringLiteral: try await WorkIntentRunner.run(.pause).message))
    }
}

struct ResumeWorkIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "다시 일하기"
    static let description = IntentDescription("쉬던 근무를 같은 시급으로 다시 시작해요.")

    init() {}

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        .result(dialog: IntentDialog(stringLiteral: try await WorkIntentRunner.run(.resume).message))
    }
}

struct StopWorkIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "근무 마치기"
    static let description = IntentDescription("진행 중인 근무를 기록하고 꾸미기 포인트를 적립해요.")
    // 잠긴 화면에서 실수로 근무를 끝내지 않게 기기 잠금 해제를 요구한다.
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresAuthentication

    init() {}

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        .result(dialog: IntentDialog(stringLiteral: try await WorkIntentRunner.run(.stop).message))
    }
}

/// 잠금화면·다이나믹 아일랜드의 '근무 마치기'. 화면에 보이던 근무가 그대로일 때만 끝낸다.
struct StopShownWorkIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "보이는 근무 마치기"
    static let isDiscoverable = false
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresAuthentication

    @Parameter(title: "근무")
    var sessionID: String

    init() {}
    init(sessionID: String) { self.sessionID = sessionID }

    @MainActor
    func perform() async throws -> some IntentResult {
        _ = try await WorkIntentRunner.run(.stop, expectedSessionID: sessionID)
        return .result()
    }
}
/// 제어 센터·잠금화면 토글(iOS 18). 켜면 시작, 끄면 마치기. 잠긴 화면에서는 잠금 해제를 요구한다.
@available(iOS 18.0, *)
struct SetWorkingIntent: SetValueIntent, LiveActivityIntent {
    static let title: LocalizedStringResource = "근무 켜고 끄기"
    static let isDiscoverable = false
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresAuthentication

    @Parameter(title: "근무 중")
    var value: Bool

    init() {}

    @MainActor
    func perform() async throws -> some IntentResult {
        _ = try await WorkIntentRunner.run(value ? .start : .stop)
        return .result()
    }
}
#endif
