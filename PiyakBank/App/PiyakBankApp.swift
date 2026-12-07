import SwiftUI
import SwiftData
import UserNotifications
import Combine

@main
struct PiyakBankApp: App {
    // 위젯·Siri·잠금화면 버튼이 앱 화면 없이 깨워도 같은 저장소와 근무 서비스를 쓰도록 공유한다.
    @StateObject private var persistence = AppPersistence.shared
    @StateObject private var router = AppRouter()
    @StateObject private var services = ServiceHolder.shared
    init() {
        Self.applyStickerTitles()
        UNUserNotificationCenter.current().delegate = NotificationDelegate.shared
        WorkIntentRunner.handler = { action, expected in
            try await ServiceHolder.shared.perform(action, expectedSessionID: expected)
        }
    }
    /// Navigation titles use Jua, like the headings of the B-3 design.
    private static func applyStickerTitles() {
        guard let title = UIFont(name: "Jua-Regular", size: 18), let large = UIFont(name: "Jua-Regular", size: 32) else { return }
        let ink = UIColor(PB.C.textBrown)
        let bar = UINavigationBar.appearance()
        bar.titleTextAttributes = [.font: UIFontMetrics(forTextStyle: .headline).scaledFont(for: title), .foregroundColor: ink]
        bar.largeTitleTextAttributes = [.font: UIFontMetrics(forTextStyle: .largeTitle).scaledFont(for: large), .foregroundColor: ink]
    }

    var body: some Scene {
        WindowGroup {
            Group {
                if let container = persistence.container {
                    RootView().modelContainer(container).environmentObject(router).environmentObject(services)
                } else {
                    ContentUnavailableView {
                        Label("기록을 열지 못했어요", systemImage: "externaldrive.badge.exclamationmark")
                    } description: {
                        Text("기존 기록은 삭제하지 않았어요. 저장 공간을 확인하고 다시 시도해 주세요. 문제가 계속되면 지원팀에 문의해 주세요.")
                    } actions: {
                        Button("다시 시도") { persistence.load() }.buttonStyle(.borderedProminent)
                        Link("지원 문의", destination: URL(string: "mailto:\(AppConfig.supportEmail)")!)
                    }
                }
            }
            .modifier(DevelopmentDisplayOptions())
            .tint(PB.C.accent)
            .environment(\.locale, Locale(identifier: "ko_KR"))
            .onOpenURL { router.handle(url: $0) }
        }
    }
}

@MainActor
final class AppPersistence: ObservableObject {
    static let shared = AppPersistence()
    @Published var container: ModelContainer?
    init() { load() }
    func load() {
        let schema = Schema([CatalogItem.self, OwnedItem.self, PointTransaction.self, WorkSession.self, RewardReceipt.self])
        do {
            // An unavailable group or failed migration must show the recovery UI,
            // never open a blank database or resume writes to an obsolete copy.
            guard let shared = Self.sharedStoreURL() else { throw StoreMigration.Failure.incompleteStore }
            try StoreMigration.prepare(legacyCandidates: Self.legacyStoreURLs(schema: schema, destination: shared), destination: shared)
            container = try ModelContainer(for: schema, configurations: ModelConfiguration(url: shared))
            container?.mainContext.autosaveEnabled = false
        } catch { container = nil }
    }

    private static func sharedStoreURL() -> URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: AppConfig.appGroup)?
            .appending(path: "PiyakBank.store")
    }

    static func legacyStoreURLs(schema: Schema, destination: URL) -> [URL] {
        [ModelConfiguration(schema: schema).url,
         URL.applicationSupportDirectory.appending(path: "default.store"),
         destination.deletingLastPathComponent().appending(path: "default.store")]
    }

}

@MainActor
final class AppRouter: ObservableObject {
    enum Tab: Hashable { case home, decorate, history, settings }
    @Published var tab: Tab = .home
    #if DEBUG && targetEnvironment(simulator)
    init() { tab = ScreenshotDemo.initialTab }
    #endif
    func handle(url: URL) {
        guard url.scheme?.lowercased() == "piyakbank" else { return }
        switch url.host {
        case "home": tab = .home
        case "decorate": tab = .decorate
        case "history": tab = .history
        case "settings": tab = .settings
        default: break
        }
    }
}

struct RootView: View {
    @EnvironmentObject private var router: AppRouter
    @Environment(\.modelContext) private var context
    @Environment(\.scenePhase) private var phase
    @AppStorage("did_onboard") private var didOnboard = false
    @EnvironmentObject private var services: ServiceHolder
    @StateObject private var celebrations = CelebrationCenter()
    @State private var keyboardShown = false
    var body: some View {
        Group {
            if let session = services.session {
                Group {
                    if didOnboard {
                        // The system bar is hidden in favour of the sticker tab bar of the B-3 design.
                        // The bar sits under the tabs, not over them: a bottom inset given from out here
                        // did not reach the scroll views inside each tab's NavigationStack, so their last
                        // rows ended behind the bar and could not be scrolled into view.
                        VStack(spacing: 0) {
                            TabView(selection: $router.tab) {
                                HomeView().tabItem { Label("삐약이", systemImage: "house.fill") }.tag(AppRouter.Tab.home)
                                    .toolbar(.hidden, for: .tabBar)
                                DecorateView().tabItem { Label("꾸미기", systemImage: "sparkles") }.tag(AppRouter.Tab.decorate)
                                    .toolbar(.hidden, for: .tabBar)
                                HistoryView().tabItem { Label("기록", systemImage: "calendar") }.tag(AppRouter.Tab.history)
                                    .toolbar(.hidden, for: .tabBar)
                                SettingsView().tabItem { Label("설정", systemImage: "gearshape.fill") }.tag(AppRouter.Tab.settings)
                                    .toolbar(.hidden, for: .tabBar)
                            }
                            // Like the system tab bar, it stays behind the keyboard: in this stack it
                            // rode up on top of the number pad and covered the field being typed in.
                            if !keyboardShown {
                                StickerTabBar(selection: $router.tab)
                                    .padding(.horizontal, 20).padding(.top, 6).padding(.bottom, 8)
                                    .frame(maxWidth: 640).frame(maxWidth: .infinity)
                                    .background(PB.C.bg.ignoresSafeArea(edges: .bottom))
                            }
                        }
                        .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillChangeFrameNotification)) { note in
                            // A hardware keyboard leaves only a short bar on screen; keep the tabs then.
                            let frame = (note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? CGRect) ?? .zero
                            let screen = (note.object as? UIScreen)?.bounds ?? UIScreen.main.bounds
                            keyboardShown = frame.intersection(screen).height > 120
                        }
                        .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillHideNotification)) { _ in
                            keyboardShown = false
                        }
                        // New badges and 도감 items get a card, confetti and a tap of the haptics.
                        .background { AchievementWatcher() }
                        .overlay { CelebrationOverlay() }
                        .environmentObject(celebrations)
                    } else {
                        OnboardingView { didOnboard = true }
                    }
                }
                .environmentObject(session)
                .alert(session.errorMessage == nil ? "근무 기록을 복구했어요" : "변경을 완료하지 못했어요",
                       isPresented: Binding(get: { session.errorMessage != nil || session.recoveryMessage != nil },
                                            set: { if !$0 { session.errorMessage = nil; session.recoveryMessage = nil } })) {
                    Button("확인") { session.errorMessage = nil; session.recoveryMessage = nil }
                } message: { Text(session.errorMessage ?? session.recoveryMessage ?? "다시 시도해 주세요.") }
            } else if let error = services.error {
                ContentUnavailableView {
                    Label("준비를 마치지 못했어요", systemImage: "externaldrive.badge.exclamationmark")
                } description: { Text(error) } actions: {
                    Button("다시 시도") { services.bootstrap(context: context) }
                    Link("지원 문의", destination: URL(string: "mailto:\(AppConfig.supportEmail)")!)
                }
            } else { ProgressView("삐약이의 방을 여는 중") }
        }
        .task {
            NotificationRouting.install { [weak router] url in router?.handle(url: url) }
            services.bootstrap(context: context)
        }
        .onChange(of: phase) { _, value in
            if value == .active { services.refresh() }
            else { services.checkpointRewards() }
            // A badge earned by a stop on the watch waits until the app is in front.
            celebrations.hold("background", value != .active)
        }
        .onAppear { celebrations.hold("background", phase != .active) }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.significantTimeChangeNotification)) { _ in services.refresh() }
    }
}

@MainActor
final class ServiceHolder: ObservableObject {
    static let shared = ServiceHolder()
    @Published var session: SessionController?
    @Published var error: String?
    private var watch: WatchSync?
    private var bridge: WatchBridge?
    private var equipmentObserver: AnyCancellable?
    private var snapshotObserver: AnyCancellable?

    func bootstrap(context: ModelContext) {
        guard session == nil else { return }
        do {
            let economy = EconomyStore(context: context)
            try economy.migrateRewardsIfNeeded()
            try economy.seedIfNeeded()
            #if DEBUG && targetEnvironment(simulator)
            // Launch-only QA: try place unlocking in the simulator without hours of timer work.
            if ProcessInfo.processInfo.arguments.contains("--piyak-test-points") {
                let balance = try economy.balance()
                if balance < 15_000 {
                    try economy.transaction {
                        context.insert(PointTransaction(amount: 15_000 - balance, kind: .adjust, note: "시뮬레이터 테스트 포인트"))
                    }
                }
            }
            try ScreenshotDemo.seedIfRequested(context: context, economy: economy)
            #endif
            let controller = SessionController(context: context, economy: economy, scheduler: NotificationScheduler(), beforeReset: {
                guard let storeURL = context.container.configurations.first?.url else { throw StoreMigration.Failure.incompleteStore }
                try StoreMigration.removeLegacyCopies(
                    legacyCandidates: AppPersistence.legacyStoreURLs(schema: context.container.schema, destination: storeURL),
                    destination: storeURL)
            })
            try controller.recoverIfNeeded()
            let watch = WatchSync()
            self.watch = watch
            watch.onRemoteCommand = { [weak controller] command in
                guard UserDefaults.standard.bool(forKey: "did_onboard") else { throw SetupError.onboarding }
                try controller?.handleRemoteCommand(command)
            }
            watch.onRequestSnapshot = { [weak controller] in controller?.refresh() }
            let bridge = WatchBridge(watch: watch)
            self.bridge = bridge
            controller.syncDelegate = bridge
            self.session = controller
            #if DEBUG && targetEnvironment(simulator)
            ScreenshotDemo.startIfRequested(controller)
            #endif
            self.error = nil
            WorkActivityManager.shared.savedSegments = { id in
                var descriptor = FetchDescriptor<WorkSession>(predicate: #Predicate { $0.id == id && $0.isActive == false })
                descriptor.fetchLimit = 1
                return (try? context.fetch(descriptor))?.first?.segments
            }
            // 복구가 끝난 상태부터 구독한다. 첫 값이 빈 상태면 남아 있던 라이브 액티비티를 잘못 끝낼 수 있다.
            snapshotObserver = controller.$snapshot
                .removeDuplicates { $0.isRunning == $1.isRunning && $0.isPaused == $1.isPaused
                    && $0.sessionId == $1.sessionId && $0.segments == $1.segments }
                .sink { WorkActivityManager.shared.sync($0) }
            equipmentObserver = NotificationCenter.default.publisher(for: .piyakEquippedChanged)
                .sink { [weak self] _ in Task { @MainActor in self?.refreshEquipment() } }
            try watch.send(equipped: economy.equippedMap())
            watch.activate()
            controller.refreshSnapshot()
        } catch {
            self.error = "기존 기록을 보존했어요. \(error.localizedDescription)"
        }
    }
    func refresh() {
        session?.refresh()
        refreshEquipment()
        // 백그라운드에서 시작된 근무(워치 등)는 그때 라이브 액티비티를 띄우지 못했으니 앱을 열 때 맞춘다.
        if let session { WorkActivityManager.shared.sync(session.snapshot) }
    }

    /// 위젯·Siri·잠금화면 버튼에서 온 동작. 앱 화면이 없어도 저장소를 열어 같은 규칙으로 처리한다.
    func perform(_ action: WorkIntentAction, expectedSessionID: String?) async throws -> WorkIntentOutcome {
        if session == nil, let container = AppPersistence.shared.container {
            bootstrap(context: container.mainContext)
        }
        guard let session else { throw WorkIntentError.appUnavailable }
        guard UserDefaults.standard.bool(forKey: "did_onboard") else { throw WorkIntentError.onboarding }
        // 앱이 오래 멈춰 있었을 수 있으니 저장소 기준으로 현재 근무를 다시 읽는다.
        try session.recoverIfNeeded()
        let running = session.current?.isActive == true
        let paused = running && session.current?.currentWage == 0
        switch action {
        case .start:
            guard !running else { return WorkIntentOutcome(message: "이미 근무 중이에요.") }
            try session.start()
            return WorkIntentOutcome(message: "근무를 시작했어요. 시급 \(session.preferredWage.won)으로 계산해요.")
        case .pause:
            guard running else { throw WorkIntentError.notWorking }
            guard !paused else { return WorkIntentOutcome(message: "이미 쉬는 중이에요.") }
            try session.pause()
            return WorkIntentOutcome(message: "잠깐 쉬어요. 휴식 시간은 무급으로 계산해요.")
        case .resume:
            guard running else { throw WorkIntentError.notWorking }
            guard paused else { return WorkIntentOutcome(message: "이미 근무 중이에요.") }
            try session.resume()
            return WorkIntentOutcome(message: "다시 일을 시작했어요.")
        case .stop:
            guard let current = session.current, current.isActive else { throw WorkIntentError.notWorking }
            if let expectedSessionID, expectedSessionID != current.id { throw WorkIntentError.changed }
            let settlement = try session.stop(expectedSessionID: current.id)
            return WorkIntentOutcome(message: settlement.points > 0
                ? "근무를 저장하고 \(settlement.points.points)를 적립했어요."
                : "근무를 저장했어요.")
        }
    }
    func checkpointRewards() {
        session?.perform { try session?.checkpointRewards() }
    }
    private func refreshEquipment() {
        guard let session else { return }
        do { try watch?.send(equipped: session.economy.equippedMap()) }
        catch { session.errorMessage = error.localizedDescription }
    }
    private enum SetupError: LocalizedError {
        case onboarding
        var errorDescription: String? { "iPhone 앱에서 처음 설정을 마쳐 주세요." }
    }
}

@MainActor
final class WatchBridge: SessionSyncing {
    let watch: WatchSync
    init(watch: WatchSync) { self.watch = watch }
    func didUpdateSession(_ snapshot: SessionSnapshot) { watch.send(snapshot: snapshot) }
}

/// Set by the root view once the router exists. Routing in-process beats asking
/// the system to re-open our own URL scheme just to switch tabs.
@MainActor
enum NotificationRouting {
    private static var open: ((URL) -> Void)?
    private static var pendingURL: URL?
    static func install(_ handler: @escaping (URL) -> Void) {
        open = handler
        if let pendingURL { handler(pendingURL); self.pendingURL = nil }
    }
    static func route(_ url: URL) {
        if let open { open(url) } else { pendingURL = url }
    }
}

final class NotificationDelegate: NSObject, UNUserNotificationCenterDelegate {
    static let shared = NotificationDelegate()
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        [.banner, .sound]
    }
    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        guard let link = response.notification.request.content.userInfo["deeplink"] as? String,
              let url = URL(string: link), url.scheme == "piyakbank" else { return }
        await MainActor.run { NotificationRouting.route(url) }
    }
}

// Launch-only visual QA overrides. They never exist in a Release build and do not
// change system preferences or the user's stored app settings.
private struct DevelopmentDisplayOptions: ViewModifier {
    @ViewBuilder func body(content: Content) -> some View {
        #if DEBUG
        if ProcessInfo.processInfo.arguments.contains("--piyak-accessibility") {
            content.environment(\.dynamicTypeSize, .accessibility3)
                .preferredColorScheme(ProcessInfo.processInfo.arguments.contains("--piyak-dark") ? .dark : nil)
        } else {
            content.preferredColorScheme(ProcessInfo.processInfo.arguments.contains("--piyak-dark") ? .dark : nil)
        }
        #else
        content
        #endif
    }
}

