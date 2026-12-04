import SwiftUI
import SwiftData

struct HomeView: View {
    @EnvironmentObject private var session: SessionController
    @EnvironmentObject private var router: AppRouter
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    @Query private var transactions: [PointTransaction]
    @Query private var records: [WorkSession]
    @Query private var catalog: [CatalogItem]
    @Query private var owned: [OwnedItem]
    @AppStorage(PaySettings.kFirstWeekday, store: AppConfig.shared) private var firstWeekday = PayEstimates.defaultFirstWeekday
    @State private var showWage = false
    @State private var confirmStop = false
    @State private var stopSessionID: String?
    @State private var reward: WorkSettlement?
    @State private var interactionID = 0
    @State private var lastInteractionAt: TimeInterval = -.infinity
    @State private var activity = "반가워! 오늘도 함께해"
    @AppStorage("room_animations_enabled") private var roomAnimationsEnabled = true
    @AppStorage(PiyakPlace.storageKey) private var placeRaw = PiyakPlace.room.rawValue
    @AppStorage(PiyakPlace.expandedKey) private var expanded = false
    @State private var showPlaces = false
    @State private var showTalk = false
    @State private var canTalk = false
    @State private var talk: PiyakTalkRequest?
    @State private var talkSequence: UInt64 = 0
    @State private var talkTask: Task<Void, Never>?
    /// While the model thinks, the walk keeps going but must not replace "생각하는 중".
    @State private var thinking = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.scenePhase) private var scenePhase

    private var balance: Int { transactions.filter { $0.kind != .legacy }.reduce(0) { $0 + $1.amount } }
    private var earnedPoints: Int { transactions.filter { $0.kind == .accrual }.reduce(0) { $0 + $1.amount } }
    private var running: Bool { session.snapshot.isRunning }
    private var paused: Bool { session.snapshot.isPaused }
    private var unlockedPlaces: Set<String> {
        #if DEBUG
        // Launch-only visual QA override, like the display options in PiyakBankApp.
        if ProcessInfo.processInfo.arguments.contains("--piyak-open-places") { return Set(PlaceUnlock.prices.keys) }
        #endif
        return PlaceUnlock.unlocked(in: transactions)
    }
    private var place: PiyakPlace {
        let stored = PiyakPlace.stored(placeRaw)
        return PiyakPlace.selectable.contains(stored) && stored.isOpen(unlockedPlaces) ? stored : .room
    }

    var body: some View {
        NavigationStack {
            GeometryReader { proxy in
                ScrollView {
                    if horizontalSizeClass == .regular {
                        VStack(spacing: 18) {
                            header
                            HStack(alignment: .top, spacing: 22) {
                                VStack(spacing: 18) {
                                    scenePanel(height: expanded ? 600 : 420, topInset: 0)
                                        .clipShape(RoundedRectangle(cornerRadius: 32))
                                    growth
                                }.frame(maxWidth: .infinity)
                                VStack(spacing: 18) {
                                    TimelineView(.periodic(from: .now, by: 1)) { earnings(at: $0.date) }
                                    payGlance
                                    shopLink
                                }.frame(maxWidth: 340)
                            }
                        }
                        .padding(.horizontal, 20).padding(.vertical, 16)
                        .frame(maxWidth: 1080).frame(maxWidth: .infinity)
                    } else {
                        VStack(spacing: 0) {
                            scenePanel(height: panelHeight(proxy), topInset: proxy.safeAreaInsets.top)
                                .clipShape(UnevenRoundedRectangle(bottomLeadingRadius: 34, bottomTrailingRadius: 34))
                            VStack(spacing: 18) {
                                TimelineView(.periodic(from: .now, by: 1)) { context in
                                    if expanded { compactEarnings(at: context.date) } else { earnings(at: context.date) }
                                }
                                payGlance
                                growth
                                shopLink
                            }
                            .padding(.horizontal, 20).padding(.top, 18).padding(.bottom, 16)
                        }
                        .frame(maxWidth: 640).frame(maxWidth: .infinity)
                    }
                }
                .ignoresSafeArea(.container, edges: horizontalSizeClass == .regular ? [] : .top)
            }
            .background(PB.C.bg.ignoresSafeArea())
            .toolbar(.hidden, for: .navigationBar)
            .safeAreaInset(edge: .bottom, spacing: 0) { controls }
            .sheet(isPresented: $showPlaces) {
                PlacePickerSheet(selection: $placeRaw, unlocked: unlockedPlaces, balance: balance) { place in
                    try session.economy.unlockPlace(place.rawValue)
                }
            }
            .sheet(isPresented: $showTalk) {
                PiyakTalkSheet(onSend: send)
            }
            // Apple Intelligence or its Korean support can be turned on while the app is open.
            .task { canTalk = PiyakTalkModel.isAvailable }
            .onChange(of: scenePhase) { _, phase in
                if phase == .active { canTalk = PiyakTalkModel.isAvailable }
            }
            .sheet(isPresented: $showWage) {
                WageEntrySheet(initialWage: session.preferredWage) { wage in
                    if session.perform({ try session.start(wage: wage) }) {
                        session.preferredWage = wage
                        showWage = false
                    }
                }
            }
            .confirmationDialog("근무를 마치고 기록할까요?", isPresented: $confirmStop, titleVisibility: .visible) {
                Button("근무 마치기") {
                    session.perform {
                        guard let stopSessionID else { throw SessionController.RemoteError.changed }
                        reward = try session.stop(expectedSessionID: stopSessionID)
                    }
                }
            } message: { Text("휴식을 뺀 근무 6초당 1P (10분에 100P)를 같은 날끼리 합산해요. 한국 시간의 근무 날짜별로 최대 4,800P를 받아요. 시급은 포인트에 영향을 주지 않아요.") }
            .alert("오늘도 수고했어요!", isPresented: Binding(get: { reward != nil }, set: { if !$0 { reward = nil } })) {
                Button("삐약이와 계속하기") { reward = nil }
            } message: {
                Text(reward?.message(at: Date()) ?? "")
            }
            .sensoryFeedback(.success, trigger: reward?.sessionID)
            .sensoryFeedback(.selection, trigger: interactionID)
            .sensoryFeedback(.selection, trigger: talk?.id)
        }
    }

    private var payGlance: some View {
        Button { router.tab = .history } label: {
            PaySettingsReader { settings in
                TimelineView(.periodic(from: .now, by: 60)) { context in
                    PayGlanceRow(insights: PayInsights(records: records, settings: settings, now: context.date), now: context.date)
                }
            }
        }.buttonStyle(.plain)
    }

    private var nextMilestone: (milestone: Milestone, stats: WorkStats)? {
        var stats = WorkStats.make(records: records.map { ($0.segments, $0.isActive) }, now: .now, firstWeekday: firstWeekday)
        stats.earnedPoints = earnedPoints
        let ownedIDs = Set(owned.map(\.catalogId))
        stats.catalogItems = catalog.count
        stats.ownedItems = catalog.filter { ownedIDs.contains($0.id) }.count
        return Milestone.next(stats).map { ($0, stats) }
    }

    private var shopLink: some View {
Button { router.tab = .decorate } label: {
                        HStack(spacing: 14) {
                            Image(systemName: "gift.fill").font(.title2).foregroundStyle(PB.C.ink)
                                .frame(width: 48, height: 48).background(.white.opacity(0.6), in: RoundedRectangle(cornerRadius: 16))
                            VStack(alignment: .leading, spacing: 4) {
                                Text("작은 방, 커다란 취향").font(.headline)
                                Text("모은 포인트로 삐약이의 방을 꾸며요").font(.caption)
                            }
                            Spacer(minLength: 0)
                            Image(systemName: "chevron.right").font(.subheadline.bold())
                        }.foregroundStyle(PB.C.ink).gameCard(PB.C.mint)
                    }.buttonStyle(.plain)
    }

    private var header: some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: 3) {
                Text(Date(), format: .dateTime.month().day().weekday().locale(Locale(identifier: "ko_KR")))
                    .font(.caption.weight(.medium)).foregroundStyle(PB.C.secondary)
                Text("삐약이의 하루").font(.system(.title2, design: .rounded, weight: .heavy))
                    .foregroundStyle(PB.C.textBrown)
            }
            Spacer(minLength: 8)
            PointBadge(amount: balance)
        }
    }

    /// The 3D place fills the top of the screen; the stats ride on it like stickers.
    private func panelHeight(_ proxy: GeometryProxy) -> CGFloat {
        let top = proxy.safeAreaInsets.top
        let full = proxy.size.height + top
        // The side buttons start under the HUD row; all of them must fit above the rounded bottom.
        let buttons: CGFloat = canTalk ? 5 : 4
        let controls = top + 70 + buttons * 44 + (buttons - 1) * 10 + 16
        if verticalSizeClass == .compact { return expanded ? max(controls, full * 0.92) : max(controls, full * 0.7) }
        return expanded ? max(460, controls, full * 0.68) : max(controls, full * 0.44)
    }

    private var level: Int { max(1, earnedPoints / RewardPolicy.pointsPerLevel + 1) }
    private var levelProgress: Double {
        Double(max(0, earnedPoints % RewardPolicy.pointsPerLevel)) / Double(RewardPolicy.pointsPerLevel)
    }

    private func scenePanel(height: CGFloat, topInset: CGFloat) -> some View {
        ZStack(alignment: .top) {
            Group {
                if place == .room {
                    LinearGradient(colors: [Color(hex: 0xE5DCF5), Color(hex: 0xF7E7CB)], startPoint: .topLeading, endPoint: .bottomTrailing)
                } else {
                    place.backdrop
                }
            }
            CharacterComposite(isWorking: running && !paused,
                               animateLife: roomAnimationsEnabled && !showWage && reward == nil && !confirmStop && !showPlaces,
                               interactionID: interactionID, onInteract: playWithPiyak, talk: talk,
                               onActivity: { if !thinking { activity = $0 } }, place: place, expanded: expanded)
                // The room is wider than tall: in the tall panel it sits below the HUD row
                // instead of floating in the middle with empty floor space underneath.
                .padding(.top, place == .room && expanded ? topInset + 56 : 0)
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .center, spacing: 10) {
                    levelBadge
                    Spacer(minLength: 8)
                    PointBadge(amount: balance)
                }
                Label(activity, systemImage: paused ? "moon.zzz.fill" : "sparkles")
                    .font(.system(.footnote, design: .rounded, weight: .semibold))
                    .foregroundStyle(PB.C.ink)
                    .padding(.horizontal, 12).padding(.vertical, 8)
                    .background(.white.opacity(0.92), in: UnevenRoundedRectangle(topLeadingRadius: 14, bottomLeadingRadius: 4,
                                                                                  bottomTrailingRadius: 14, topTrailingRadius: 14))
                    .shadow(color: .black.opacity(0.06), radius: 6, y: 2)
                    .padding(.trailing, 70)
                    .accessibilityLabel("삐약이 지금: \(activity)")
            }
            .padding(.horizontal, 16).padding(.top, topInset + 10)
            .frame(maxWidth: .infinity, alignment: .leading)
            sideButtons
                .padding(.trailing, 14).padding(.top, topInset + 70)
                .frame(maxWidth: .infinity, alignment: .trailing)
        }
        .frame(height: height)
        .animation(reduceMotion ? nil : .spring(response: 0.42, dampingFraction: 0.86), value: expanded)
    }

    private var levelBadge: some View {
        HStack(spacing: 8) {
            Text("Lv. \(level)").font(.system(.caption, design: .rounded, weight: .heavy))
            ProgressView(value: levelProgress).tint(PB.C.accent).frame(width: 64)
        }
        .foregroundStyle(PB.C.ink)
        .padding(.horizontal, 12).padding(.vertical, 9)
        .background(.white.opacity(0.92), in: Capsule())
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("레벨 \(level), 다음 레벨까지 \(Int(((1 - levelProgress) * 100).rounded()))퍼센트")
    }

    private var sideButtons: some View {
        VStack(spacing: 10) {
            roundButton(expanded ? "arrow.down.right.and.arrow.up.left" : "arrow.up.left.and.arrow.down.right",
                        label: expanded ? "\(place.title) 작게 보기" : "\(place.title) 크게 보기") { expanded.toggle() }
            roundButton(place.symbol, label: "삐약이가 지낼 곳 고르기, 지금 \(place.title)") { showPlaces = true }
            roundButton(roomAnimationsEnabled ? "pause.fill" : "play.fill",
                        label: roomAnimationsEnabled ? "삐약이 움직임 멈추기" : "삐약이 움직임 재생") {
                roomAnimationsEnabled.toggle()
                activity = roomAnimationsEnabled ? "삐약이가 다시 움직여요" : "움직임을 잠시 쉬고 있어요"
            }
            roundButton("hand.tap.fill", label: "삐약이와 놀아주기", tint: PB.C.brandYellow, action: playWithPiyak)
                .accessibilityHint(place == .room ? "삐약이가 인사하거나 방 안의 가구와 소품으로 놀아요" : "삐약이가 인사하거나 기뻐해요")
            if canTalk {
                roundButton("bubble.left.fill", label: "삐약이에게 말 걸기") { showTalk = true }
                    .accessibilityHint("춤춰 줘, 오늘 힘들었어처럼 말하면 삐약이가 행동으로 답해요")
            }
        }
    }

    private func roundButton(_ symbol: String, label: String, tint: Color = .white, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.subheadline.bold()).foregroundStyle(PB.C.ink)
                .frame(width: 44, height: 44)
                .background(tint.opacity(tint == .white ? 0.92 : 1), in: Circle())
                .shadow(color: .black.opacity(0.08), radius: 6, y: 2)
        }
        .accessibilityLabel(label)
    }

    /// The expanded panel leaves room for a short card; the full one stays in the small view.
    private func compactEarnings(at date: Date) -> some View {
        let seconds = EarningsCalculator.workingSeconds(session.snapshot.segments ?? [], until: date)
        let today = session.snapshot.today(at: date).won
        return VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .center, spacing: 12) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(running ? (paused ? "쉬는 중 · 휴식 제외" : "근무 중 · 휴식 제외") : "오늘의 예상 수익")
                        .font(.caption.bold()).foregroundStyle(running ? PB.C.accent : PB.C.secondary)
                    Text(running ? Self.clock(seconds) : today)
                        .font(.system(size: 34, weight: .heavy, design: .rounded))
                        .monospacedDigit().foregroundStyle(PB.C.textBrown)
                        .minimumScaleFactor(0.6).lineLimit(1)
                }
                Spacer(minLength: 8)
                if running {
                    VStack(alignment: .trailing, spacing: 2) {
                        Text("오늘 예상").font(.caption.bold()).foregroundStyle(PB.C.secondary)
                        Text(today).font(.system(.title3, design: .rounded, weight: .heavy)).monospacedDigit()
                            .foregroundStyle(PB.C.textBrown).minimumScaleFactor(0.6).lineLimit(1)
                        Text("이번 근무 \(session.snapshot.amount(at: date).won)").font(.caption2).foregroundStyle(PB.C.secondary)
                    }
                }
            }
            Text("세전 단순 추정치 · 실제 급여와 다를 수 있어요")
                .font(.caption2).foregroundStyle(PB.C.secondary)
        }
        .gameCard()
        .accessibilityElement(children: .combine)
    }

    private static func clock(_ seconds: TimeInterval) -> String {
        let total = max(0, Int(seconds))
        return String(format: "%d:%02d:%02d", total / 3600, total % 3600 / 60, total % 60)
    }

    /// Common phrases answer at once; anything else asks the on-device model,
    /// which falls back to a kind greeting when it cannot tell.
    private func send(_ text: String) {
        let words = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !words.isEmpty else { return }
        showTalk = false
        talkTask?.cancel()
        if let action = PiyakTalk.match(words) { answer(action); return }
        activity = "삐약이가 생각하는 중…"
        thinking = true
        talkTask = Task { @MainActor in
            let action = await PiyakTalkModel.choose(words)
            guard !Task.isCancelled else { return }
            answer(action)
        }
    }

    private func answer(_ action: PiyakTalkAction?) {
        thinking = false
        let reply = PiyakTalk.reply(to: action, sequence: talkSequence)
        talkSequence &+= 1
        talk = PiyakTalkRequest(id: (talk?.id ?? 0) &+ 1, action: reply.action, line: reply.line)
    }

    private func playWithPiyak() {
        let now = ProcessInfo.processInfo.systemUptime
        guard now - lastInteractionAt >= 0.8 else { return }
        lastInteractionAt = now
        interactionID &+= 1
    }

    private func earnings(at date: Date) -> some View {
        let seconds = EarningsCalculator.workingSeconds(session.snapshot.segments ?? [], until: date)
        let todayPoints = transactions.filter {
            $0.kind == .accrual && RewardPolicy.calendar.isDate($0.date, inSameDayAs: date)
        }.reduce(0) { $0 + $1.amount }
        return VStack(alignment: .leading, spacing: 13) {
            HStack {
                Label("오늘의 예상 수익", systemImage: "sun.max.fill").font(.subheadline.weight(.semibold))
                    .foregroundStyle(PB.C.secondary)
                Spacer()
                if running {
                    Label(paused ? "쉬는 중" : "근무 중", systemImage: paused ? "pause.circle.fill" : "record.circle")
                        .font(.caption.bold()).foregroundStyle(PB.C.accent)
                }
            }
            Text(session.snapshot.today(at: date).won)
                .font(.system(.largeTitle, design: .rounded, weight: .heavy))
                .monospacedDigit().foregroundStyle(PB.C.textBrown)
                .minimumScaleFactor(0.6).lineLimit(1)
                .accessibilityLabel("오늘의 예상 수익 \(session.snapshot.today(at: date).won)")
            if running {
                ViewThatFits(in: .horizontal) {
                    HStack { details(seconds: seconds); Spacer(); Text("이번 근무 \(session.snapshot.amount(at: date).won)") }
                    VStack(alignment: .leading, spacing: 5) { details(seconds: seconds); Text("이번 근무 \(session.snapshot.amount(at: date).won)") }
                }.font(.caption).foregroundStyle(PB.C.secondary)
                if let start = session.snapshot.startedAt, date.timeIntervalSince(start) > 12 * 3600 {
                    Label("근무를 마쳤나요? 한 타이머의 보상은 누적 유급 24시간까지만 계산돼요. 그 뒤에는 근무를 마치고 새로 시작해 주세요. 예상 수익은 계속 기록돼요.", systemImage: "clock.badge.exclamationmark")
                        .font(.caption).foregroundStyle(PB.C.accent)
                }
            }
            Text("세전 단순 추정치 · 실제 급여와 다를 수 있어요")
                .font(.caption2).foregroundStyle(PB.C.secondary)
            Divider()
            ViewThatFits(in: .horizontal) {
                HStack {
                    Text("오늘 근무로 적립된 포인트")
                    Spacer()
                    Text("\(todayPoints.points) / \(RewardPolicy.pointsPerDay.points)").bold().monospacedDigit()
                }
                VStack(alignment: .leading, spacing: 4) {
                    Text("오늘 근무로 적립된 포인트")
                    Text("\(todayPoints.points) / \(RewardPolicy.pointsPerDay.points)").bold().monospacedDigit()
                }
            }.font(.caption).foregroundStyle(PB.C.textBrown)
            Text("시급과 무관하게 타이머 10분에 100P · 근무를 마치면 적립돼요")
                .font(.caption2).foregroundStyle(PB.C.secondary)
            Text("한국 시간 기준 · 자정을 넘긴 근무는 날짜별로 나눠 적립해요")
                .font(.caption2).foregroundStyle(PB.C.secondary)
            if let notice = Self.rewardDayNotice(at: date) {
                Label(notice, systemImage: "globe.asia.australia")
                    .font(.caption2).foregroundStyle(PB.C.accent)
            } else {
                Text("하루 한도는 한국 시간 00시에 새로 시작해요")
                    .font(.caption2).foregroundStyle(PB.C.secondary)
            }
        }.gameCard()
    }
    /// Earnings and the calendar follow the device's day; the point cap follows a
    /// fixed KST day. Outside KST those are different "todays", so say when the cap
    /// actually resets on the clock the person is looking at.
    static func rewardDayNotice(at date: Date) -> String? {
        let rewardZone = RewardPolicy.calendar.timeZone
        guard TimeZone.current.secondsFromGMT(for: date) != rewardZone.secondsFromGMT(for: date) else { return nil }
        let start = RewardPolicy.calendar.startOfDay(for: date)
        guard let reset = RewardPolicy.calendar.date(byAdding: .day, value: 1, to: start) else { return nil }
        let clock = reset.formatted(.dateTime.month().day().hour().minute().locale(Locale(identifier: "ko_KR")))
        return "포인트 하루 한도는 한국 시간 00시, 내 기기 시각으로 \(clock)에 새로 시작해요. 예상 수익과 달력은 기기 시간대를 따라요."
    }

    private func details(seconds: TimeInterval) -> some View {
        Label("\(Int(seconds) / 3600)시간 \(Int(seconds) % 3600 / 60)분 · 휴식 제외", systemImage: "clock")
    }
    private var growth: some View {
        let next = nextMilestone
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Label("삐약이의 성장 노트", systemImage: "leaf.fill").font(.subheadline.bold())
                Spacer()
                Text("\(max(0, earnedPoints % RewardPolicy.pointsPerLevel).points) / \(RewardPolicy.pointsPerLevel.points)")
                    .font(.caption).foregroundStyle(PB.C.secondary)
            }
            ProgressView(value: Double(max(0, earnedPoints % RewardPolicy.pointsPerLevel)), total: Double(RewardPolicy.pointsPerLevel)).tint(PB.C.accent)
            Text("타이머 보상 4,800P를 모을 때마다 한 레벨씩 자라요. 하루 한도 안에서 인정된 근무 8시간에 해당해요. 포인트를 써도 레벨은 유지돼요.")
                .font(.caption).foregroundStyle(PB.C.secondary)
            Divider()
            NavigationLink { CollectionView() } label: {
                HStack(spacing: 10) {
                    Image(systemName: next?.milestone.symbol ?? "rosette").foregroundStyle(PB.C.accent)
                        .frame(width: 30, height: 30).background(PB.C.accent.opacity(0.1), in: Circle())
                    VStack(alignment: .leading, spacing: 2) {
                        if let next {
                            Text("다음 배지 · \(next.milestone.title)").font(.caption.bold())
                            Text(next.milestone.detail).font(.caption2).foregroundStyle(PB.C.secondary)
                        } else {
                            Text("모든 배지를 모았어요").font(.caption.bold())
                        }
                    }
                    Spacer(minLength: 0)
                    Text("도감").font(.caption.bold()).foregroundStyle(PB.C.accent)
                    Image(systemName: "chevron.right").font(.caption.bold()).foregroundStyle(PB.C.secondary)
                }.contentShape(Rectangle())
            }.buttonStyle(.plain)
            .accessibilityHint("도감과 배지를 열어요")
        }.foregroundStyle(PB.C.textBrown).gameCard()
    }
    private var controls: some View {
        HStack(spacing: 12) {
            if running {
                Button { session.perform { if paused { try session.resume() } else { try session.pause() } } } label: {
                    Label(paused ? "계속 일하기" : "잠깐 쉬기", systemImage: paused ? "play.fill" : "pause.fill")
                }.buttonStyle(GameButtonStyle(color: PB.C.lilac))
                Button { stopSessionID = session.snapshot.sessionId; confirmStop = true } label: { Label("근무 마치기", systemImage: "checkmark") }
                    .buttonStyle(GameButtonStyle())
            } else {
                Button { showWage = true } label: { Label("삐약이와 근무 시작", systemImage: "play.fill") }
                    .buttonStyle(GameButtonStyle())
            }
        }
        .padding(.horizontal, 20).padding(.top, 10).padding(.bottom, 14)
        .frame(maxWidth: 640).frame(maxWidth: .infinity).background(PB.C.bg.opacity(0.96))
    }
}

struct PlacePickerSheet: View {
    @Binding var selection: String
    let unlocked: Set<String>
    let balance: Int
    let unlock: (PiyakPlace) throws -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var asking: PiyakPlace?
    @State private var notice: (title: String, message: String)?

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(PiyakPlace.selectable) { place in
                        let open = place.isOpen(unlocked)
                        let selected = open && PiyakPlace.stored(selection) == place
                        Button { choose(place, open: open) } label: { row(place, open: open, selected: selected) }
                            .buttonStyle(.plain)
                            .accessibilityAddTraits(selected ? .isSelected : [])
                            .accessibilityHint(open ? "" : "\((place.price ?? 0).points)로 열 수 있어요")
                    }
                } header: {
                    Text("보유 포인트 \(balance.points)")
                } footer: {
                    Text("한 번 연 곳은 계속 갈 수 있어요. 바깥에는 삐약이가 입은 옷·모자·안경·목 장식이 함께 나가요. 방 가구와 소품은 우리 방에서 보여요.")
                }
            }
            .navigationTitle("삐약이가 지낼 곳").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("닫기") { dismiss() } } }
            .confirmationDialog(asking.map { "\($0.title) 열기" } ?? "",
                                isPresented: Binding(get: { asking != nil }, set: { if !$0 { asking = nil } }),
                                titleVisibility: .visible, presenting: asking) { place in
                Button("\((place.price ?? 0).points)로 열고 가기") { open(place) }
                Button("취소", role: .cancel) {}
            } message: { place in
                Text("지금 \(balance.points)가 있어요. 열고 나면 \((balance - (place.price ?? 0)).points)가 남아요.")
            }
            .alert(notice?.title ?? "", isPresented: Binding(get: { notice != nil }, set: { if !$0 { notice = nil } })) {
                Button("확인") { notice = nil }
            } message: { Text(notice?.message ?? "") }
        }
        .presentationDetents([.medium, .large])
    }

    private func row(_ place: PiyakPlace, open: Bool, selected: Bool) -> some View {
        HStack(spacing: 14) {
            Image(systemName: place.symbol).font(.title3).foregroundStyle(PB.C.ink)
                .frame(width: 46, height: 46).background(place.backdrop, in: RoundedRectangle(cornerRadius: 14))
            VStack(alignment: .leading, spacing: 3) {
                Text(place.title).font(.headline).foregroundStyle(PB.C.textBrown)
                Text(place.summary).font(.caption).foregroundStyle(PB.C.secondary)
            }
            Spacer(minLength: 8)
            if selected {
                Image(systemName: "checkmark.circle.fill").font(.title3).foregroundStyle(PB.C.accent)
            } else if !open, let price = place.price {
                Label(price.points, systemImage: "lock.fill")
                    .font(.system(.caption, design: .rounded, weight: .bold)).monospacedDigit()
                    .foregroundStyle(PB.C.ink).padding(.horizontal, 10).padding(.vertical, 6)
                    .background(PB.C.brandYellow.opacity(balance >= price ? 1 : 0.45), in: Capsule())
            }
        }.contentShape(Rectangle())
    }

    private func choose(_ place: PiyakPlace, open: Bool) {
        if open { selection = place.rawValue; dismiss(); return }
        guard let price = place.price else { return }
        if balance >= price { asking = place; return }
        notice = ("포인트가 조금 부족해요",
                  "\(place.title)은 \(price.points)로 열 수 있어요. \((price - balance).points) 더 모으면 돼요. 휴식을 뺀 타이머 10분마다 100P를 받아요.")
    }

    private func open(_ place: PiyakPlace) {
        do {
            try unlock(place)
            selection = place.rawValue
            dismiss()
        } catch {
            notice = ("열지 못했어요", error.localizedDescription)
        }
    }
}

struct WageEntrySheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var text: String
    let onConfirm: (Int) -> Void
    init(initialWage: Int, onConfirm: @escaping (Int) -> Void) {
        _text = State(initialValue: String(initialWage)); self.onConfirm = onConfirm
    }
    private var valid: Bool { (1...EarningsCalculator.maximumWage).contains(Int(text) ?? 0) }
    var body: some View {
        NavigationStack {
            Form {
                Section {
                    HStack {
                        TextField("시급", text: $text).keyboardType(.numberPad)
                            .font(.system(.title2, design: .rounded, weight: .bold))
                            .accessibilityLabel("시급, 원")
                        Text("원 / 시간").foregroundStyle(.secondary)
                    }
                } header: { Text("오늘의 시급") } footer: { Text("1~1,000,000원. 입력한 시급은 다음 근무에도 기억해요. 휴식은 무급으로 계산해요.") }
                Section {
                    Text("시급은 예상 수익에만 반영돼요. 꾸미기 포인트는 휴식을 뺀 타이머 10분에 100P, 하루 최대 4,800P예요. 현금으로 바꿀 수 없어요.")
                        .font(.footnote).foregroundStyle(.secondary)
                    Text("예상 수익에는 세금·수당·사업장별 정산 규칙이 반영되지 않아요.")
                        .font(.footnote).foregroundStyle(.secondary)
                    Button("근무 시작") { if let wage = Int(text), valid { onConfirm(wage) } }
                        .buttonStyle(GameButtonStyle()).disabled(!valid)
                }
            }
            .navigationTitle("출근 준비").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("취소") { dismiss() } } }
        }.presentationDetents([.medium, .large])
    }
}
