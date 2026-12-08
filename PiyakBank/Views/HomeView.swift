import SwiftUI
import SwiftData

struct HomeView: View {
    @EnvironmentObject private var session: SessionController
    @EnvironmentObject private var router: AppRouter
    @EnvironmentObject private var celebrations: CelebrationCenter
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
    @AppStorage(PiyakPlace.storageKey) private var placeRaw = PiyakPlace.room.rawValue
    @AppStorage(PiyakPlace.expandedKey) private var expanded = false
    @State private var showPlaces = false
    @State private var showTalk = false
    /// The street's snack cart or vending machine, while its sheet is up.
    @State private var stand: SnackStand?
    @State private var showGarden = false
    /// 갈 곳: the list of the place's spots, the walk to the one picked, and what opens there.
    @State private var showSpots = false
    @State private var spotRequest: SpotRequest?
    @State private var spotShop: PiyakSpot?
    @State private var spotChanged = false
    @State private var placeAction: PlaceActionRequest?
    /// The roof's photo spot: a new id asks the scene for a picture.
    @State private var photoID = 0
    @State private var takingPhoto = false
    @State private var photo: PiyakPhoto?
    @State private var flash = 0.0
    #if DEBUG && targetEnvironment(simulator)
    @State private var screenshotCollection = ScreenshotDemo.opensCollection
    #endif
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
                    Group {
                        if horizontalSizeClass == .regular {
                            VStack(spacing: 18) {
                                header
                                HStack(alignment: .top, spacing: 22) {
                                    VStack(spacing: 18) {
                                        scenePanel(height: expanded ? 600 : 420, topInset: 0)
                                            .clipShape(RoundedRectangle(cornerRadius: 32, style: .continuous))
                                            .overlay(RoundedRectangle(cornerRadius: 32, style: .continuous).strokeBorder(PB.C.line, lineWidth: 2.5))
                                        growth
                                    }.frame(maxWidth: .infinity)
                                    VStack(spacing: 18) {
                                        TimelineView(.periodic(from: .now, by: 1)) { workCard(at: $0.date, compact: false) }
                                        questCards
                                        todayPoints
                                        shopLink
                                    }.frame(maxWidth: 360)
                                }
                            }
                            .padding(.horizontal, 20).padding(.vertical, 16)
                            .frame(maxWidth: 1080).frame(maxWidth: .infinity)
                        } else {
                            VStack(spacing: 0) {
                                scenePanel(height: panelHeight(proxy), topInset: proxy.safeAreaInsets.top)
                                    .clipShape(UnevenRoundedRectangle(bottomLeadingRadius: 36, bottomTrailingRadius: 36, style: .continuous))
                                    .overlay { PanelEdge(radius: 36).stroke(PB.C.line, lineWidth: 2.5) }
                                // The work card is a sticker half on the 3D place, as in the B-3 design.
                                TimelineView(.periodic(from: .now, by: 1)) { context in
                                    workCard(at: context.date, compact: expanded)
                                }
                                .padding(.horizontal, 20).padding(.top, -Self.cardOverlap(expanded))
                                VStack(spacing: 18) {
                                    if expanded { glanceChips } else { questCards }
                                    todayPoints
                                    growth
                                    shopLink
                                }
                                .padding(.horizontal, 20).padding(.top, expanded ? 12 : 16).padding(.bottom, 16)
                            }
                            .frame(maxWidth: 640).frame(maxWidth: .infinity)
                        }
                    }
                    // Pulling the top down opened an empty band above the place, like a refresh with nothing to refresh.
                    .background(ScrollBounceOff())
                }
                .ignoresSafeArea(.container, edges: horizontalSizeClass == .regular ? [] : .top)
                // On the scroll view itself: an inset from outside the NavigationStack moved the
                // buttons up but did not reach the scroll content, so the last card sat behind them.
                .safeAreaInset(edge: .bottom, spacing: 0) { controls }
            }
            .background(PB.C.bg.ignoresSafeArea())
            .toolbar(.hidden, for: .navigationBar)
            #if DEBUG && targetEnvironment(simulator)
            .navigationDestination(isPresented: $screenshotCollection) { CollectionView() }
            #endif
            .sheet(isPresented: $showPlaces) {
                PlacePickerSheet(selection: $placeRaw, unlocked: unlockedPlaces, balance: balance) { place in
                    try session.economy.unlockPlace(place.rawValue)
                }
            }
            .sheet(isPresented: $showTalk) {
                PiyakTalkSheet(onSend: send)
            }
            .sheet(item: $stand) { stand in
                SnackStallSheet(stand: stand) { choice in
                    let bought = try session.economy.buySnack(choice.id)
                    // The sheet closes next, and the chick eats as the place comes back into view.
                    act(.eat(bought))
                }
            }
            .sheet(isPresented: $showGarden) {
                GardenSheet(plant: { crop in
                    act(.plant(try session.economy.plant(crop.id)))
                }, harvest: {
                    act(.harvest(try session.economy.harvest()))
                })
            }
            .sheet(item: $spotShop, onDismiss: spotShopClosed) { spot in
                SpotShopSheet(spot: spot, place: place) { spotChanged = true }
                    .environmentObject(session)
            }
            .sheet(item: $photo, onDismiss: { takingPhoto = false }) { photo in
                PiyakPhotoSheet(photo: photo)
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
            // The alert would cover the card: badges from this stop wait until it closes.
            .onChange(of: reward?.sessionID) { _, id in celebrations.hold("reward", id != nil) }
            .sensoryFeedback(.selection, trigger: interactionID)
            .sensoryFeedback(.selection, trigger: talk?.id)
            .sensoryFeedback(.success, trigger: placeAction?.id)
            .sensoryFeedback(.impact(weight: .light), trigger: photoID)
        }
    }

    /// Weekly-allowance progress and the next badge, side by side (B-3).
    private var questCards: some View {
        PaySettingsReader { settings in
            TimelineView(.periodic(from: .now, by: 60)) { context in
                let insights = PayInsights(records: records, settings: settings, now: context.date)
                HStack(alignment: .top, spacing: 12) {
                    Button { router.tab = .history } label: { weekQuest(insights) }
                        .buttonStyle(.plain)
                        .accessibilityHint("기록 탭에서 자세히 봐요")
                    NavigationLink { CollectionView() } label: { badgeQuest }
                        .buttonStyle(.plain)
                        .accessibilityHint("도감과 배지를 열어요")
                }
                .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private func weekQuest(_ insights: PayInsights) -> some View {
        let week = insights.week
        if insights.settings.allowanceEnabled {
            let ratio = week.paidSeconds / PayEstimates.weeklyAllowanceThreshold
            return questCard(title: "주휴 퀘스트", value: "\(Int((min(1, ratio) * 100).rounded(.down)))%", ratio: ratio,
                             bar: PB.C.ink, fill: PB.C.lilac,
                             detail: week.qualifies ? "예상 주휴수당 \(week.allowance.won)"
                                                    : "15시간까지 \(PayText.hours(week.remainingToThreshold))")
        }
        return questCard(title: "이번 주 근무", value: PayText.hours(week.paidSeconds),
                         ratio: week.paidSeconds / PayEstimates.fullTimeWeek, bar: PB.C.ink, fill: PB.C.lilac,
                         detail: "주 40시간 기준")
    }

    private var badgeQuest: some View {
        guard let next = nextMilestone else {
            return questCard(title: "배지", value: "완료", ratio: 1, bar: PB.C.peach, fill: PB.C.surface,
                             detail: "모든 배지를 모았어요")
        }
        let progress = next.milestone.progress(next.stats)
        return questCard(title: "다음 배지", value: "\(progress.value)/\(progress.target)\(next.milestone.unit)",
                         ratio: next.milestone.ratio(next.stats), bar: PB.C.peach, fill: PB.C.surface,
                         detail: next.milestone.title)
    }

    private func questCard(title: String, value: String, ratio: Double, bar: Color, fill: Color, detail: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text(title).font(PB.F.display(15, relativeTo: .subheadline)).lineLimit(1)
                Spacer(minLength: 2)
                Text(value).font(PB.F.display(13, relativeTo: .caption)).monospacedDigit()
                    .lineLimit(1).minimumScaleFactor(0.7)
            }
            StickerProgress(value: ratio, fill: bar, track: fill == PB.C.surface ? PB.C.track : .white)
            Text(detail).font(.caption2.bold()).fixedSize(horizontal: false, vertical: true)
        }
        .foregroundStyle(fill == PB.C.surface ? PB.C.textBrown : PB.C.ink)
        .padding(.horizontal, 14).padding(.vertical, 11)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .sticker(fill, radius: 18, depth: 3)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    /// The tall view keeps the same facts as one row of small stickers (B-3 크게 보기).
    private var glanceChips: some View {
        PaySettingsReader { settings in
            TimelineView(.periodic(from: .now, by: 60)) { context in
                let insights = PayInsights(records: records, settings: settings, now: context.date)
                let week = insights.week
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        Button { router.tab = .history } label: {
                            StickerChip(text: !settings.allowanceEnabled ? "이번 주 \(PayText.hours(week.paidSeconds))"
                                        : week.qualifies ? "주휴 조건 채웠어요" : "주휴까지 \(PayText.hours(week.remainingToThreshold))",
                                        color: PB.C.lilac)
                        }.buttonStyle(.plain)
                        NavigationLink { CollectionView() } label: {
                            if let next = nextMilestone {
                                let progress = next.milestone.progress(next.stats)
                                StickerChip(text: "배지 \(progress.value)/\(progress.target)\(next.milestone.unit)")
                            } else {
                                StickerChip(text: "배지 모두 모음")
                            }
                        }.buttonStyle(.plain)
                        if let days = insights.daysUntilPayday(from: context.date) {
                            Button { router.tab = .history } label: {
                                StickerChip(text: "월급날 \(PayText.dDay(days))", color: PB.C.peach)
                            }.buttonStyle(.plain)
                        }
                    }
                    .padding(.vertical, 4).padding(.trailing, 4)
                }
                .scrollClipDisabled()
            }
        }
    }

    /// The payday as a tilted peach sticker on the 3D place (B-3), when a payday is set.
    private var paydaySticker: some View {
        PaySettingsReader { settings in
            TimelineView(.periodic(from: .now, by: 60)) { context in
                if let days = PayInsights(records: records, settings: settings, now: context.date).daysUntilPayday(from: context.date) {
                    Button { router.tab = .history } label: {
                        VStack(spacing: 0) {
                            Text("월급날").font(PB.F.display(11, relativeTo: .caption2))
                            Text(days == 0 ? "오늘" : "D-\(days)").font(PB.F.display(20, relativeTo: .headline))
                        }
                        .foregroundStyle(PB.C.ink)
                        .padding(.horizontal, 10).padding(.vertical, 5)
                        .sticker(PB.C.peach, radius: 14)
                        .rotationEffect(.degrees(-4))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("월급날 \(PayText.dDay(days))")
                }
            }
        }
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
                                .frame(width: 48, height: 48).sticker(.white, radius: 16, depth: 0, line: 2)
                            VStack(alignment: .leading, spacing: 4) {
                                Text("작은 방, 커다란 취향").font(PB.F.display(17, relativeTo: .headline))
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
                Text("삐약이의 하루").font(PB.F.display(26, relativeTo: .title2))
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
        let buttons: CGFloat = 3 + (canTalk ? 1 : 0)
        // ...and above the work card, which covers the bottom of the panel.
        let controls = top + 70 + buttons * 44 + (buttons - 1) * 10 + 16 + Self.cardOverlap(expanded)
        if verticalSizeClass == .compact { return expanded ? max(controls, full * 0.92) : max(controls, full * 0.7) }
        return expanded ? max(500, controls, full * 0.7) : max(controls, full * 0.56)
    }

    private static func cardOverlap(_ expanded: Bool) -> CGFloat { expanded ? 44 : 50 }

    private var pointsToNextLevel: Int {
        RewardPolicy.pointsPerLevel - max(0, earnedPoints % RewardPolicy.pointsPerLevel)
    }

    private var level: Int { max(1, earnedPoints / RewardPolicy.pointsPerLevel + 1) }
    private var levelProgress: Double {
        Double(max(0, earnedPoints % RewardPolicy.pointsPerLevel)) / Double(RewardPolicy.pointsPerLevel)
    }

    private func scenePanel(height: CGFloat, topInset: CGFloat) -> some View {
        ZStack(alignment: .top) {
            Group {
                if place.isIndoor {
                    DotPaper()
                } else {
                    place.backdrop
                }
            }
            // The farm plot grows with work, so the farm checks it twice a minute during a shift.
            TimelineView(.periodic(from: .now, by: place == .farm && running ? 30 : 3_600)) { context in
                CharacterComposite(isWorking: running && !paused,
                                   animateLife: !showWage && reward == nil && !confirmStop && !showPlaces && stand == nil && !showGarden
                                       && spotShop == nil
                                       && photo == nil,
                                   interactionID: interactionID, onInteract: playWithPiyak, talk: talk,
                                   placeAction: placeAction, garden: place == .farm ? gardenPlot(at: context.date) : nil,
                                   onBreak: running && paused, photoID: photoID, onPhoto: tookPhoto,
                                   spotRequest: spotRequest, onArrive: arrived,
                                   onActivity: { if !thinking { activity = $0 } }, place: place, expanded: expanded)
            }
            // The room is wider than tall: in the tall panel it sits below the HUD row
            // instead of floating in the middle with empty floor space underneath.
            .padding(.top, place.isIndoor && expanded ? topInset + 56 : 0)
            Color.white.opacity(flash).allowsHitTesting(false).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 10) {
                ViewThatFits(in: .horizontal) {
                    HStack(alignment: .center, spacing: 10) {
                        levelBadge
                        Spacer(minLength: 6)
                        if !expanded { paydaySticker }
                        PointBadge(amount: balance)
                    }
                    HStack(alignment: .center, spacing: 10) {
                        levelBadge
                        Spacer(minLength: 6)
                        PointBadge(amount: balance)
                    }
                }
                Label(activity, systemImage: paused ? "moon.zzz.fill" : "sparkles")
                    .font(PB.F.display(15, relativeTo: .subheadline))
                    .foregroundStyle(PB.C.ink)
                    .padding(.horizontal, 12).padding(.vertical, 8)
                    .background(Self.bubble.fill(.white))
                    .overlay(Self.bubble.strokeBorder(PB.C.line, lineWidth: 2))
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

    private static let bubble = UnevenRoundedRectangle(topLeadingRadius: 14, bottomLeadingRadius: 4,
                                                       bottomTrailingRadius: 14, topTrailingRadius: 14)

    private var levelBadge: some View {
        HStack(spacing: 8) {
            VStack(spacing: -1) {
                Text("Lv.").font(PB.F.display(9, relativeTo: .caption2))
                Text("\(level)").font(PB.F.display(15, relativeTo: .caption)).lineLimit(1).minimumScaleFactor(0.6)
            }
            .frame(width: 34, height: 34)
            .background(Circle().fill(PB.C.brandYellow))
            .overlay(Circle().strokeBorder(PB.C.line, lineWidth: 2))
            VStack(alignment: .leading, spacing: 3) {
                Text("다음 레벨까지 \(pointsToNextLevel.grouped)P").font(.caption2.bold()).lineLimit(1)
                StickerProgress(value: levelProgress, height: 9, track: .white).frame(width: 116)
            }
        }
        .foregroundStyle(PB.C.ink)
        .padding(.leading, 4).padding(.trailing, 12).frame(minHeight: 44)
        .sticker(.white, radius: 999)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("레벨 \(level), 다음 레벨까지 \(pointsToNextLevel.points)")
    }

    private var sideButtons: some View {
        VStack(spacing: 10) {
            roundButton(expanded ? "arrow.down.right.and.arrow.up.left" : "arrow.up.left.and.arrow.down.right",
                        label: expanded ? "\(place.title) 작게 보기" : "\(place.title) 크게 보기") { expanded.toggle() }
            roundButton(place.symbol, label: "삐약이가 지낼 곳 고르기, 지금 \(place.title)") { showPlaces = true }
            let ready = place == .farm && gardenPlot(at: .now)?.stage == 3
            roundButton("mappin.and.ellipse", label: ready ? "삐약이가 갈 곳 고르기, 텃밭을 수확할 수 있어요" : "삐약이가 갈 곳 고르기",
                        tint: ready ? PB.C.brandYellow : PB.C.peach) { showSpots = true }
                .overlay(alignment: .topTrailing) {
                    if ready {
                        Circle().fill(PB.C.accent).frame(width: 12, height: 12)
                            .overlay(Circle().strokeBorder(.white, lineWidth: 2)).offset(x: 2, y: -2)
                            .accessibilityHidden(true)
                    }
                }
                .accessibilityHint("고른 곳으로 삐약이가 걸어가면, 그곳에서 사고 꾸밀 수 있어요")
                .popover(isPresented: $showSpots, arrowEdge: .trailing) {
                    SpotPicker(place: place, detail: spotDetail, waiting: { $0.kind == .garden && ready }, pick: go)
                        .presentationCompactAdaptation(.popover)
                }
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
                .sticker(tint, radius: 22, depth: 2)
        }
        .accessibilityLabel(label)
    }

    /// The yellow work card (B-3): the running clock, or today's estimate before work.
    private func workCard(at date: Date, compact: Bool) -> some View {
        let seconds = EarningsCalculator.workingSeconds(session.snapshot.segments ?? [], until: date)
        let today = session.snapshot.today(at: date).won
        let tag = running ? (paused ? "쉬는 중 · 휴식 제외" : "근무 중 · 휴식 제외") : "오늘의 예상 수익"
        return HStack(alignment: .center, spacing: 10) {
            VStack(alignment: .leading, spacing: 4) {
                Text(tag).font(PB.F.display(13, relativeTo: .caption)).foregroundStyle(PB.C.brandYellow)
                    .padding(.horizontal, 8).padding(.vertical, 3)
                    .background(PB.C.ink, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                Text(running ? Self.clock(seconds) : today)
                    .font(PB.F.display(compact ? 40 : 50, relativeTo: .largeTitle)).monospacedDigit()
                    .lineLimit(1).minimumScaleFactor(0.5)
            }
            .layoutPriority(1)
            Spacer(minLength: 4)
            VStack(alignment: .trailing, spacing: 2) {
                if running {
                    Text("오늘 예상").font(.caption.bold())
                    Text(today).font(PB.F.display(compact ? 22 : 24, relativeTo: .title3)).monospacedDigit()
                        .lineLimit(1).minimumScaleFactor(0.6)
                    Text("시급 \(session.snapshot.wage.won) · 세전").font(.caption)
                } else {
                    Text("오늘 적립").font(.caption.bold())
                    Text(todayPoints(at: date).points).font(PB.F.display(compact ? 22 : 24, relativeTo: .title3))
                        .monospacedDigit().lineLimit(1).minimumScaleFactor(0.6)
                    Text("하루 최대 \(RewardPolicy.pointsPerDay.points)").font(.caption)
                }
            }
            .lineLimit(1).minimumScaleFactor(0.8)
        }
        .foregroundStyle(PB.C.ink)
        .padding(.horizontal, compact ? 16 : 18).padding(.vertical, compact ? 12 : 14)
        .sticker(PB.C.brandYellow, radius: compact ? 22 : 24, depth: 5)
        .accessibilityElement(children: .combine)
    }

    private func todayPoints(at date: Date) -> Int {
        transactions.filter {
            $0.kind == .accrual && RewardPolicy.calendar.isDate($0.date, inSameDayAs: date)
        }.reduce(0) { $0 + $1.amount }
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
        if PiyakTalk.isOffTopic(words) { answer(nil); return }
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

    /// 갈 곳: the chick walks to the spot, and `arrived` opens it.
    private func go(to spot: PiyakSpot) {
        showSpots = false
        spotRequest = SpotRequest(id: (spotRequest?.id ?? 0) &+ 1, spot: spot)
    }

    private func arrived(_ request: SpotRequest) {
        guard !request.admire, PiyakSpots.spot(request.spot.kind, in: place.rawValue) == request.spot else { return }
        switch request.spot.kind {
        case .snackStall: stand = .cart
        case .vending: stand = .vending
        case .garden: showGarden = true
        case .photo: takePhoto()
        case .campfire: act(.roast)
        case .flowers: act(.sniff)
        case .bubbles: act(.bubbles)
        case .hammock: act(.hammock)
        case .bed: act(.nap)
        case .telescope: act(.stargaze)
        case .furniture, .floorProp, .wall, .rug, .outfitShop, .placeProp: spotShop = request.spot
        }
    }

    /// After something was bought or set out at a spot, the chick goes to see it.
    private func spotShopClosed() {
        guard spotChanged, let spot = spotRequest?.spot else { spotChanged = false; return }
        spotChanged = false
        spotRequest = SpotRequest(id: (spotRequest?.id ?? 0) &+ 1, spot: spot, admire: true)
    }

    /// What is at a spot now, for the list: the piece set out there, or that it is empty.
    private func spotDetail(_ spot: PiyakSpot) -> String? {
        switch spot.kind {
        case .garden:
            guard let plot = gardenPlot(at: .now), let crop = Garden.crop(plot.crop) else { return nil }
            return plot.stage == 3 ? "\(crop.name) 다 자랐어요! 수확하러 가요" : "\(crop.name) 자라는 중"
        case .furniture, .floorProp, .rug, .placeProp:
            guard let slot = spot.slots.first else { return nil }
            let name = equippedID(slot).flatMap { id in catalog.first { $0.id == id }?.displayName }
            return name.map { "지금: \($0)" } ?? "비어 있어요 · \(spot.caption)"
        case .wall:
            // The room theme is always set, so only the wall decoration is named.
            let name = equippedID(.wallDeco).flatMap { id in catalog.first { $0.id == id }?.displayName }
            return name.map { "지금: \($0) · 방 테마도 골라요" }
        default: return nil
        }
    }

    private func equippedID(_ slot: DecorSlot) -> String? {
        owned.first { $0.equippedSlotRaw == slot.rawValue }?.catalogId
    }

    /// Plays something done at the place: a snack, a seed, a harvest, a marshmallow.
    private func act(_ action: PlaceAction) {
        placeAction = PlaceActionRequest(id: (placeAction?.id ?? 0) &+ 1, action: action)
    }

    /// The farm plot as the scene draws it: the crop and how far it has grown.
    private func gardenPlot(at date: Date) -> GardenPlot? {
        #if DEBUG && targetEnvironment(simulator)
        // Launch-only visual QA: `-piyak_garden_preview corn:3` shows a crop at a stage without hours of work.
        if let preview = UserDefaults.standard.string(forKey: "piyak_garden_preview") {
            let parts = preview.split(separator: ":")
            return GardenPlot(crop: String(parts.first ?? "lettuce"), stage: Int(parts.last ?? "3") ?? 3)
        }
        #endif
        return Garden.planting(ledger: transactions, records: Garden.records(records), now: date)
            .map { GardenPlot(crop: $0.crop.id, stage: $0.stage) }
    }

    /// The roof's photo spot: the chick strikes a pose and the scene takes the picture.
    private func takePhoto() {
        guard !takingPhoto else { return }
        takingPhoto = true
        photoID &+= 1
    }

    private func tookPhoto(_ picture: UIImage?) {
        guard let picture, let framed = PiyakPhoto.framed(picture, place: place) else {
            takingPhoto = false
            activity = "사진을 찍지 못했어요. 다시 해 볼까?"
            return
        }
        if !reduceMotion {
            flash = 0.85
            withAnimation(.easeOut(duration: 0.45)) { flash = 0 }
        }
        // A beat to see the pose and the flash before the print comes up.
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(reduceMotion ? 0 : 700))
            photo = framed
        }
    }

    /// How points and the estimate work, below the first screen.
    private var todayPoints: some View {
        TimelineView(.periodic(from: .now, by: 30)) { context in
            let date = context.date
            VStack(alignment: .leading, spacing: 10) {
                ViewThatFits(in: .horizontal) {
                    HStack {
                        Text("오늘 근무로 적립된 포인트").font(PB.F.display(16, relativeTo: .subheadline))
                        Spacer()
                        Text("\(todayPoints(at: date).points) / \(RewardPolicy.pointsPerDay.points)").bold().monospacedDigit()
                    }
                    VStack(alignment: .leading, spacing: 4) {
                        Text("오늘 근무로 적립된 포인트").font(PB.F.display(16, relativeTo: .subheadline))
                        Text("\(todayPoints(at: date).points) / \(RewardPolicy.pointsPerDay.points)").bold().monospacedDigit()
                    }
                }.font(.subheadline).foregroundStyle(PB.C.textBrown)
                if running, let start = session.snapshot.startedAt, date.timeIntervalSince(start) > 12 * 3600 {
                    Label("근무를 마쳤나요? 한 타이머의 보상은 누적 유급 24시간까지만 계산돼요. 그 뒤에는 근무를 마치고 새로 시작해 주세요. 예상 수익은 계속 기록돼요.", systemImage: "clock.badge.exclamationmark")
                        .font(.caption.bold()).foregroundStyle(PB.C.ink)
                        .padding(10).sticker(PB.C.peach, radius: 14, depth: 0, line: 2)
                }
                if running {
                    Text("이번 근무 \(session.snapshot.amount(at: date).won) · 세전 단순 추정치")
                        .font(.caption).foregroundStyle(PB.C.secondary)
                }
                Text("시급과 무관하게 타이머 10분에 100P · 근무를 마치면 적립돼요")
                Text("한국 시간 기준 · 자정을 넘긴 근무는 날짜별로 나눠 적립해요")
                if let notice = Self.rewardDayNotice(at: date) {
                    Label(notice, systemImage: "globe.asia.australia").foregroundStyle(PB.C.accent)
                } else {
                    Text("하루 한도는 한국 시간 00시에 새로 시작해요")
                }
                Text("예상 수익은 세전 단순 추정치라 실제 급여와 다를 수 있어요")
            }
            .font(.caption).foregroundStyle(PB.C.secondary)
            .gameCard()
        }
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

    private var growth: some View {
        let next = nextMilestone
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Label("삐약이의 성장 노트", systemImage: "leaf.fill").font(PB.F.display(16, relativeTo: .subheadline))
                Spacer()
                Text("\(max(0, earnedPoints % RewardPolicy.pointsPerLevel).points) / \(RewardPolicy.pointsPerLevel.points)")
                    .font(.caption).foregroundStyle(PB.C.secondary)
            }
            StickerProgress(value: levelProgress)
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
                }.buttonStyle(paused ? GameButtonStyle() : GameButtonStyle.white)
                Button { stopSessionID = session.snapshot.sessionId; confirmStop = true } label: { Label("근무 마치기", systemImage: "checkmark") }
                    .buttonStyle(GameButtonStyle.dark)
            } else {
                Button { showWage = true } label: { Label("삐약이와 근무 시작", systemImage: "play.fill") }
                    .buttonStyle(GameButtonStyle())
            }
        }
        .padding(.horizontal, 20).padding(.top, 10).padding(.bottom, 8)
        .frame(maxWidth: 640).frame(maxWidth: .infinity).background(PB.C.bg)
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
                    StickerHeader("보유 포인트 \(balance.points)")
                } footer: {
                    Text("한 번 연 곳은 계속 갈 수 있어요. 방 가구와 소품은 우리 방·침실·다락방에 모두 놓여요. 바깥에는 삐약이가 입은 옷·모자·안경·목 장식이 함께 나가고, 장소마다 꾸미기 상점의 ‘바깥 장소’에서 전용 소품을 하나씩 놓을 수 있어요.")
                }
                .stickerRows()
            }
            .stickerFormBackground()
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
                .frame(width: 46, height: 46).sticker(place.backdrop, radius: 14, depth: 0, line: 2)
            VStack(alignment: .leading, spacing: 3) {
                Text(place.title).font(PB.F.display(18, relativeTo: .headline)).foregroundStyle(PB.C.textBrown)
                Text(place.summary).font(.caption).foregroundStyle(PB.C.secondary)
            }
            Spacer(minLength: 8)
            if selected {
                // The current place: a round yellow sticker with a check.
                Image(systemName: "checkmark").font(.subheadline.weight(.black)).foregroundStyle(PB.C.ink)
                    .frame(width: 30, height: 30)
                    .background(Circle().fill(PB.C.brandYellow))
                    .overlay(Circle().strokeBorder(PB.C.line, lineWidth: 2))
            } else if !open, let price = place.price {
                // Yellow when affordable, an outlined plain tag when not.
                Label(price.points, systemImage: "lock.fill")
                    .font(PB.F.display(14, relativeTo: .caption)).monospacedDigit()
                    .foregroundStyle(balance >= price ? PB.C.ink : PB.C.textBrown)
                    .padding(.horizontal, 10).padding(.vertical, 6)
                    .sticker(balance >= price ? PB.C.brandYellow : PB.C.surface, radius: 999,
                             depth: balance >= price ? 2 : 0, line: 2)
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
                            .font(PB.F.display(28, relativeTo: .title2))
                            .accessibilityLabel("시급, 원")
                        Text("원 / 시간").foregroundStyle(.secondary)
                    }
                } header: { StickerHeader("오늘의 시급") } footer: { Text("1~1,000,000원. 입력한 시급은 다음 근무에도 기억해요. 휴식은 무급으로 계산해요.") }
                .stickerRows()
                Section {
                    Text("시급은 예상 수익에만 반영돼요. 꾸미기 포인트는 휴식을 뺀 타이머 10분에 100P, 하루 최대 4,800P예요. 현금으로 바꿀 수 없어요.")
                        .font(.footnote).foregroundStyle(.secondary)
                    Text("예상 수익에는 세금·수당·사업장별 정산 규칙이 반영되지 않아요.")
                        .font(.footnote).foregroundStyle(.secondary)
                    Button("근무 시작") { if let wage = Int(text), valid { onConfirm(wage) } }
                        .buttonStyle(GameButtonStyle()).disabled(!valid)
                }
                .stickerRows()
            }
            .stickerFormBackground()
            .numberPadDismissal()
            .navigationTitle("출근 준비").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("취소") { dismiss() } } }
        }.presentationDetents([.medium, .large])
    }
}

/// Stops the enclosing UIScrollView from bouncing past its ends. SwiftUI has no
/// per-edge setting, and `scrollBounceBehavior(.basedOnSize)` still bounces once
/// the content is taller than the screen.
private struct ScrollBounceOff: UIViewRepresentable {
    func makeUIView(context: Context) -> Finder { Finder() }
    func updateUIView(_ view: Finder, context: Context) { DispatchQueue.main.async { view.apply() } }

    final class Finder: UIView {
        override init(frame: CGRect) {
            super.init(frame: frame)
            isUserInteractionEnabled = false
        }
        required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }
        override func didMoveToWindow() {
            super.didMoveToWindow()
            apply()
        }
        func apply() {
            var view = superview
            while let current = view {
                if let scroll = current as? UIScrollView { scroll.bounces = false; return }
                view = current.superview
            }
        }
    }
}
