import AppIntents

/// Siri·단축어·Spotlight에 바로 보이는 근무 동작. 문구마다 앱 이름이 들어가야 한다.
struct PiyakShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: StartWorkIntent(), phrases: [
            "\(.applicationName) 근무 시작",
            "\(.applicationName) 출근",
            "\(.applicationName)에서 근무 시작해 줘"
        ], shortTitle: "근무 시작", systemImageName: "play.fill")
        AppShortcut(intent: PauseWorkIntent(), phrases: [
            "\(.applicationName) 잠깐 쉬기",
            "\(.applicationName) 휴식"
        ], shortTitle: "잠깐 쉬기", systemImageName: "pause.fill")
        AppShortcut(intent: ResumeWorkIntent(), phrases: [
            "\(.applicationName) 다시 일하기",
            "\(.applicationName) 휴식 끝"
        ], shortTitle: "다시 일하기", systemImageName: "play.circle.fill")
        AppShortcut(intent: StopWorkIntent(), phrases: [
            "\(.applicationName) 근무 마치기",
            "\(.applicationName) 퇴근"
        ], shortTitle: "근무 마치기", systemImageName: "checkmark.circle.fill")
    }

    static let shortcutTileColor: ShortcutTileColor = .yellow
}
