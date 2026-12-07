import SwiftUI

enum UsageGuidePage: Int, CaseIterable {
    case welcome, work, watch, decorate

    var eyebrow: String {
        switch self {
        case .welcome: "반가워요, 우리는 삐약뱅크예요"
        case .work: "나의 시간을 소중하게"
        case .watch: "손목 위에서도 함께"
        case .decorate: "일하는 하루에 작은 즐거움"
        }
    }
    var title: String {
        switch self {
        case .welcome: "일하는 나에게,\n작은 친구 하나."
        case .work: "일한 시간을\n차곡차곡 기록해요"
        case .watch: "Apple Watch에서도\n삐약이와 함께해요"
        case .decorate: "차곡차곡 모아서,\n나만의 작은 방으로"
        }
    }
    var detail: String {
        switch self {
        case .welcome: "근무 시간을 기록하고 예상 수익을 확인하며, 삐약이의 작은 세상을 꾸미는 앱이에요."
        case .work: "근무를 시작하고, 쉴 때는 잠깐 휴식. 마친 근무와 예상 수익은 기록 탭에서 확인해요."
        case .watch: "손목에서 예상 수익을 확인하고, 근무 시작·휴식·재개·마침까지 할 수 있어요."
        case .decorate: "타이머로 일한 만큼 꾸미기 포인트를 모아요. 마음에 드는 옷과 가구로 삐약이의 방을 채워요."
        }
    }
    var symbol: String {
        switch self {
        case .welcome: "heart.fill"
        case .work: "clock.fill"
        case .watch: "applewatch"
        case .decorate: "sparkles"
        }
    }
    var tint: Color { self == .work || self == .decorate ? PB.C.mint : PB.C.lilac }
}

/// A presentation-only tour: it has no session, persistence or WatchConnectivity dependency.
struct UsageGuideView: View {
    enum Mode { case firstLaunch, replay }
    let mode: Mode
    let onFinish: () -> Void

    @Environment(\.scenePhase) private var phase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var page: UsageGuidePage = .welcome
    @State private var visible = false
    @State private var lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled
    @State private var thermal = ProcessInfo.processInfo.thermalState
    @State private var exampleBeat = 0
    @AccessibilityFocusState private var headingFocused: Bool

    private var active: Bool { visible && phase == .active }
    private var motionReduced: Bool {
        #if DEBUG
        if CommandLine.arguments.contains("--piyak-reduce-motion") { return true }
        #endif
        return reduceMotion
    }
    private var motionAllowed: Bool {
        !motionReduced && !lowPower && thermal != .serious && thermal != .critical
    }
    private var playbackKey: String { "\(page.rawValue)-\(active)-\(motionAllowed)" }
    private let exampleAmounts = [0, 1_250, 1_250, 1_250, 2_500, 2_500]
    private let exampleStates = ["근무 시작", "일하는 중", "잠깐 휴식", "계속 일하기", "일하는 중", "근무 마침"]

    var body: some View {
        GeometryReader { geometry in
            VStack(spacing: 0) {
                header
                ScrollViewReader { proxy in
                    ScrollView {
                        VStack(spacing: 22) {
                            hero(height: typeSize.isAccessibilitySize ? 210 : min(380, max(235, geometry.size.height * 0.43)))
                                .id("guide-top")
                            VStack(spacing: 12) {
                                // The eyebrow as a small sticker in the page colour.
                                Text(page.eyebrow).font(PB.F.display(15, relativeTo: .subheadline)).foregroundStyle(PB.C.ink)
                                    .fixedSize(horizontal: false, vertical: true)
                                    .padding(.horizontal, 12).padding(.vertical, 5)
                                    .sticker(page.tint, radius: 12, depth: 2, line: 2)
                                Text(page.title)
                                    .font(PB.F.display(34, relativeTo: .largeTitle))
                                    .fixedSize(horizontal: false, vertical: true)
                                    .accessibilityAddTraits(.isHeader)
                                    .accessibilityFocused($headingFocused)
                                Text(page.detail).font(.body).foregroundStyle(PB.C.secondary)
                                    .fixedSize(horizontal: false, vertical: true)
                            }.multilineTextAlignment(.center).fixedSize(horizontal: false, vertical: true)
                            notes.fixedSize(horizontal: false, vertical: true)
                        }
                        .padding(.horizontal, 24).padding(.bottom, 24)
                        .frame(maxWidth: 620).frame(maxWidth: .infinity)
                    }
                    .onChange(of: page) { _, _ in
                        proxy.scrollTo("guide-top", anchor: .top)
                        headingFocused = true
                    }
                }
                .simultaneousGesture(DragGesture(minimumDistance: 35).onEnded { value in
                    guard abs(value.translation.width) > abs(value.translation.height) * 1.5 else { return }
                    move(by: value.translation.width < 0 ? 1 : -1)
                })
                footer
            }
        }
        .background(PB.C.bg.ignoresSafeArea()).foregroundStyle(PB.C.textBrown)
        .onAppear { visible = true }
        .onDisappear { visible = false }
        .onReceive(NotificationCenter.default.publisher(for: .NSProcessInfoPowerStateDidChange)) { _ in
            lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled
        }
        .onReceive(NotificationCenter.default.publisher(for: ProcessInfo.thermalStateDidChangeNotification)) { _ in
            thermal = ProcessInfo.processInfo.thermalState
        }
        .task(id: playbackKey) {
            exampleBeat = motionAllowed ? 0 : 5
            guard page == .work, active, motionAllowed else { return }
            for beat in 1...5 {
                do { try await Task.sleep(for: .seconds(0.9)) } catch { return }
                guard !Task.isCancelled else { return }
                exampleBeat = beat
            }
        }
    }

    private var header: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 5) {
                if typeSize.isAccessibilitySize {
                    position
                } else {
                    Text("삐약뱅크 사용 가이드").font(.caption.weight(.semibold)).foregroundStyle(PB.C.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                HStack(spacing: 6) {
                    ForEach(UsageGuidePage.allCases, id: \.rawValue) { item in
                        // The current page is an outlined yellow pill.
                        Capsule().fill(item == page ? PB.C.brandYellow : PB.C.secondary.opacity(0.3))
                            .overlay { if item == page { Capsule().strokeBorder(PB.C.line, lineWidth: 2) } }
                            .frame(width: item == page ? 28 : 8, height: item == page ? 10 : 8)
                    }
                }.accessibilityHidden(true)
            }
            Spacer(minLength: 4)
            if !typeSize.isAccessibilitySize { position }
            if mode == .replay {
                Button(action: onFinish) {
                    Image(systemName: "xmark").font(.system(size: 18, weight: .semibold)).foregroundStyle(PB.C.textBrown)
                        .frame(width: 44, height: 44)
                        .sticker(PB.C.surface, radius: 22, depth: 2)
                }.accessibilityLabel("가이드 닫기")
            }
        }.padding(.horizontal, 24).padding(.vertical, 14)
            .frame(maxWidth: 620).frame(maxWidth: .infinity)
    }

    private var position: some View {
        Text("\(page.rawValue + 1) / 4").font(.subheadline.monospacedDigit().weight(.semibold)).fixedSize()
            .accessibilityLabel("전체 4장 중 \(page.rawValue + 1)번째 안내")
    }

    private func hero(height: CGFloat) -> some View {
        UsageGuideSceneView(page: page, active: active, animated: motionAllowed)
            .allowsHitTesting(false).accessibilityHidden(true)
            .frame(height: height)
            // A flat bright panel with the sticker outline, like the home 3D panel.
            .background(page.tint)
            .overlay(alignment: .topLeading) {
                if !typeSize.isAccessibilitySize {
                    Label(page == .watch ? "iPhone + Apple Watch" : "삐약이와 함께", systemImage: page.symbol)
                        .font(PB.F.display(13, relativeTo: .caption)).foregroundStyle(PB.C.ink)
                        .padding(.horizontal, 12).padding(.vertical, 8)
                        .sticker(.white, radius: 999, depth: 2, line: 2)
                        .padding(16).accessibilityHidden(true)
                }
            }
            .overlay(alignment: .bottom) {
                if page == .work && !typeSize.isAccessibilitySize {
                    workExample.padding(14)
                }
            }
            .stickerPanel(radius: 36)
    }

    private var workExample: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 3) {
                Text("예상 수익 · 사용 예시").font(.caption.weight(.medium))
                    .fixedSize(horizontal: false, vertical: true)
                Text(exampleAmounts[exampleBeat].won).font(PB.F.display(28, relativeTo: .title2))
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 4)
            // The state as the dark tag of the home work card.
            Text(exampleStates[exampleBeat]).font(PB.F.display(15, relativeTo: .subheadline)).foregroundStyle(PB.C.brandYellow)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, 8).padding(.vertical, 3)
                .background(PB.C.ink, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
        }
        // A small copy of the yellow work card.
        .foregroundStyle(PB.C.ink)
        .padding(14).sticker(PB.C.brandYellow, radius: 20, depth: 3)
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private var notes: some View {
        switch page {
        case .welcome:
            Label("회원가입 없이 · 광고 없이", systemImage: "checkmark.seal.fill")
                .font(.subheadline).foregroundStyle(PB.C.secondary)
        case .work:
            VStack(spacing: 16) {
                if typeSize.isAccessibilitySize { workExample }
                Text("입력한 시급 × 휴식을 뺀 근무 시간으로 계산해요.\n예상 수익에는 세금·수당이 반영되지 않아요.")
                    .font(.footnote).foregroundStyle(PB.C.secondary).multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
            }
        case .watch:
            VStack(alignment: .leading, spacing: 10) {
                Label("근무 제어는 iPhone 연결이 필요해요", systemImage: "iphone.radiowaves.left.and.right")
                Label("iPhone만으로도 사용할 수 있어요", systemImage: "checkmark.circle")
            }.font(.footnote).foregroundStyle(PB.C.secondary)
        case .decorate:
            VStack(spacing: 8) {
                Text("타이머 근무 10분에 100P").font(PB.F.display(19, relativeTo: .headline))
                Text("휴식 제외 · 시급과 무관 · 근무를 마칠 때 적립\n한국 시간 날짜별 최대 4,800P")
                    .font(.footnote).foregroundStyle(PB.C.secondary)
                Text("포인트는 현금 가치가 없는 꾸미기 전용 보상이에요.")
                    .font(.caption).foregroundStyle(PB.C.secondary)
            }.multilineTextAlignment(.center).padding(18).frame(maxWidth: .infinity)
                .sticker(PB.C.surface, radius: 22, depth: 4)
        }
    }

    private var footer: some View {
        HStack(spacing: 12) {
            if page != .welcome {
                // A white sticker only as wide as its word.
                Button { move(by: -1) } label: { Text("이전").padding(.horizontal, 8) }
                    .buttonStyle(GameButtonStyle.white)
                    .fixedSize(horizontal: true, vertical: false)
            }
            Button {
                if page == .decorate { onFinish() } else { move(by: 1) }
            } label: {
                // The style keeps button words on one line; this one may wrap at large text sizes.
                Text(page == .decorate ? (mode == .firstLaunch ? "기본 시급 설정하기" : "가이드 마치기") : "다음")
                    .lineLimit(nil)
                    .multilineTextAlignment(.center).fixedSize(horizontal: false, vertical: true)
            }.buttonStyle(GameButtonStyle())
        }
        .padding(.horizontal, 24).padding(.top, 12).padding(.bottom, 16)
        .frame(maxWidth: 620).frame(maxWidth: .infinity).background(PB.C.bg)
    }

    private func move(by offset: Int) {
        guard let next = UsageGuidePage(rawValue: page.rawValue + offset) else { return }
        exampleBeat = motionAllowed ? 0 : 5
        page = next
    }
}
