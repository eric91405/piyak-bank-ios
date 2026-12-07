import SwiftUI
import SwiftData
import Combine

/// A moment worth a little party: a badge earned, or a new item in the 도감.
struct Celebration: Identifiable, Equatable {
    enum Kind: Equatable {
        case badge(Milestone)
        case item(id: String, name: String, collected: Int, total: Int)
    }
    let id = UUID()
    let kind: Kind
}

/// Celebrations wait in line and come one at a time, only while the app is in front
/// and nothing else asks for attention (the end-of-work alert sits above any overlay).
@MainActor
final class CelebrationCenter: ObservableObject {
    @Published private(set) var current: Celebration?
    private var queue: [Celebration] = []
    private var holds = Set<String>()
    private var showTask: Task<Void, Never>?
    private var hideTask: Task<Void, Never>?

    func enqueue(_ celebrations: [Celebration]) {
        guard !celebrations.isEmpty else { return }
        queue += celebrations
        scheduleNext()
    }

    /// `reason` names who holds the line, so two holders never release each other's hold.
    func hold(_ reason: String, _ held: Bool) {
        if held { holds.insert(reason) } else if holds.remove(reason) != nil { scheduleNext() }
    }

    func dismiss() {
        hideTask?.cancel(); hideTask = nil
        current = nil
        scheduleNext(after: 0.45)
    }

    /// A short wait lets the change that earned the badge finish first: a closing
    /// sheet slides away, and the end-of-work alert takes its hold before we look.
    private func scheduleNext(after delay: TimeInterval = 0.7) {
        guard current == nil, showTask == nil, !queue.isEmpty else { return }
        showTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(delay))
            guard let self else { return }
            self.showTask = nil
            guard self.current == nil, self.holds.isEmpty, !self.queue.isEmpty else { return }
            let next = self.queue.removeFirst()
            self.current = next
            AccessibilityNotification.Announcement(next.announcement).post()
            // VoiceOver reads the card, so it stays up longer.
            let stay: TimeInterval = UIAccessibility.isVoiceOverRunning ? 7 : 3.4
            self.hideTask = Task { [weak self] in
                try? await Task.sleep(for: .seconds(stay))
                guard !Task.isCancelled, let self, self.current?.id == next.id else { return }
                self.hideTask = nil
                self.dismiss()
            }
        }
    }
}

private extension Celebration {
    var announcement: String {
        switch kind {
        case .badge(let milestone): "새 배지를 받았어요. \(milestone.title)"
        case .item(_, let name, let collected, let total): "도감에 새 아이템을 담았어요. \(name), 전체 \(total)개 중 \(collected)개 모음"
        }
    }
}

/// Notices new badges and items however they came: a stop on the watch, a purchase,
/// a record added by hand. Badges already celebrated are remembered across launches.
struct AchievementWatcher: View {
    @EnvironmentObject private var center: CelebrationCenter
    @Query private var records: [WorkSession]
    @Query private var transactions: [PointTransaction]
    @Query private var owned: [OwnedItem]
    @Query private var catalog: [CatalogItem]
    @AppStorage(PaySettings.kFirstWeekday, store: AppConfig.shared) private var firstWeekday = PayEstimates.defaultFirstWeekday
    /// Comma-separated `Milestone` raw values. Missing until the first check after the update.
    @AppStorage("celebrated_badges") private var seenBadges: String?
    @State private var knownItems: Set<String>?

    private struct Progress: Equatable {
        var badges: Set<String>
        var items: Set<String>
    }

    private var stats: WorkStats {
        var stats = WorkStats.make(records: records.map { ($0.segments, $0.isActive) }, now: .now, firstWeekday: firstWeekday)
        stats.earnedPoints = transactions.filter { $0.kind == .accrual }.reduce(0) { $0 + $1.amount }
        let ownedIDs = Set(owned.map(\.catalogId))
        stats.catalogItems = catalog.count
        stats.ownedItems = catalog.filter { ownedIDs.contains($0.id) }.count
        return stats
    }

    var body: some View {
        let stats = stats
        let progress = Progress(badges: Set(Milestone.allCases.filter { $0.isDone(stats) }.map(\.rawValue)),
                                items: Set(owned.map(\.catalogId)))
        Color.clear
            .accessibilityHidden(true)
            .onAppear { check() }
            .onChange(of: progress) { _, _ in check() }
    }

    private func check() {
        #if DEBUG && targetEnvironment(simulator)
        // Screenshot runs seed a month of work at once; a party would cover the capture.
        if ProcessInfo.processInfo.arguments.contains("--piyak-screenshot-demo") { return }
        #endif
        var found: [Celebration] = []
        let ownedIDs = Set(owned.map(\.catalogId))
        if let knownItems {
            let added = catalog.filter { ownedIDs.contains($0.id) && !knownItems.contains($0.id) && !$0.isDefaultOwned }
            // One purchase adds one item; more at once is a restore or a reset, not a find.
            if added.count <= 2 {
                let collected = catalog.filter { ownedIDs.contains($0.id) }.count
                found += added.map { Celebration(kind: .item(id: $0.id, name: $0.displayName, collected: collected, total: catalog.count)) }
            }
        }
        knownItems = ownedIDs
        let seen = seenBadges.map { Set($0.split(separator: ",").map(String.init)) }
        let result = Milestone.newlyEarned(stats, seen: seen)
        found += result.earned.map { Celebration(kind: .badge($0)) }
        let stored = result.seen.sorted().joined(separator: ",")
        if seenBadges != stored { seenBadges = stored }
        center.enqueue(found)
    }
}

/// The card and confetti, drawn over every tab.
struct CelebrationOverlay: View {
    @EnvironmentObject private var center: CelebrationCenter
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        GeometryReader { proxy in
            ZStack(alignment: .top) {
                if let celebration = center.current {
                    if !reduceMotion {
                        ConfettiBurst(origin: CGPoint(x: proxy.size.width / 2, y: proxy.size.height * 0.2 + 90))
                            .id(celebration.id)
                            .allowsHitTesting(false)
                            .accessibilityHidden(true)
                    }
                    card(celebration)
                        .padding(.top, proxy.size.height * 0.2)
                        .padding(.horizontal, 32)
                        .transition(reduceMotion ? .opacity
                                    : .scale(scale: 0.5, anchor: .center).combined(with: .opacity))
                        .id(celebration.id)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        }
        .animation(reduceMotion ? .easeInOut(duration: 0.2) : .spring(response: 0.42, dampingFraction: 0.6),
                   value: center.current?.id)
        .sensoryFeedback(.success, trigger: center.current?.id) { _, new in new != nil }
    }

    private func card(_ celebration: Celebration) -> some View {
        Button { center.dismiss() } label: {
            VStack(spacing: 10) {
                Text(tag(celebration)).font(PB.F.display(13, relativeTo: .caption)).foregroundStyle(PB.C.brandYellow)
                    .padding(.horizontal, 10).padding(.vertical, 4)
                    .background(PB.C.ink, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    .rotationEffect(.degrees(-3))
                emblem(celebration)
                Text(title(celebration)).font(PB.F.display(24, relativeTo: .title2))
                    .multilineTextAlignment(.center).lineLimit(2).minimumScaleFactor(0.7)
                Text(detail(celebration)).font(.subheadline.weight(.medium)).foregroundStyle(PB.C.secondary)
                    .multilineTextAlignment(.center).fixedSize(horizontal: false, vertical: true)
            }
            .foregroundStyle(PB.C.textBrown)
            .padding(.horizontal, 22).padding(.vertical, 20)
            .frame(maxWidth: 320)
            .sticker(PB.C.surface, radius: 28, depth: 5)
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityHint("두 번 탭하면 닫혀요")
    }

    @ViewBuilder private func emblem(_ celebration: Celebration) -> some View {
        switch celebration.kind {
        case .badge(let milestone):
            Image(systemName: milestone.symbol).font(.system(size: 38, weight: .bold)).foregroundStyle(PB.C.ink)
                .frame(width: 88, height: 88)
                .background(Circle().fill(PB.C.brandYellow))
                .overlay(Circle().strokeBorder(PB.C.line, lineWidth: 3))
                .background(Circle().fill(PB.C.line).offset(x: 3, y: 3))
                .accessibilityHidden(true)
        case .item(let id, _, _, _):
            Image("thumb_" + assetName(id)).resizable().scaledToFit()
                .frame(width: 92, height: 92)
                .padding(6)
                .background(Circle().fill(PB.C.lilac))
                .overlay(Circle().strokeBorder(PB.C.line, lineWidth: 3))
                .accessibilityHidden(true)
        }
    }

    private func tag(_ celebration: Celebration) -> String {
        switch celebration.kind {
        case .badge: "새 배지!"
        case .item: "도감에 쏙!"
        }
    }

    private func title(_ celebration: Celebration) -> String {
        switch celebration.kind {
        case .badge(let milestone): milestone.title
        case .item(_, let name, _, _): name
        }
    }

    private func detail(_ celebration: Celebration) -> String {
        switch celebration.kind {
        case .badge(let milestone): milestone.detail
        case .item(_, _, let collected, let total): "아이템 도감 \(collected) / \(total)"
        }
    }
}

/// Sticker-coloured paper bits that pop out of the card and fall. Each piece follows
/// its own throw from a fixed seed, so the burst needs no state while it plays.
private struct ConfettiBurst: View {
    let origin: CGPoint
    @State private var start = Date()

    private struct Piece {
        let velocity: CGVector, spin: Double, angle: Double, size: CGSize, color: Color, round: Bool
    }

    private static let colors: [Color] = [PB.C.brandYellow, PB.C.peach, PB.C.mint, PB.C.lilac,
                                          Color(hex: 0xFF8FB1), Color(hex: 0x7FB2EC)]
    private static let lifetime: TimeInterval = 2.6

    private let pieces: [Piece] = {
        var generator = SplitMix(seed: 0x9E37_79B9)
        return (0..<56).map { i in
            let heading = Double(i) / 56 * 2 * .pi + generator.next(-0.12, 0.12)
            let speed = generator.next(260, 620)
            // Thrown out and a little up: gravity brings them down past the card.
            let velocity = CGVector(dx: cos(heading) * speed, dy: sin(heading) * speed * 0.8 - 260)
            let round = i % 4 == 0
            let size = round ? CGSize(width: 9, height: 9) : CGSize(width: generator.next(8, 12), height: generator.next(12, 18))
            return Piece(velocity: velocity, spin: generator.next(-7, 7), angle: generator.next(0, .pi),
                         size: size, color: colors[i % colors.count], round: round)
        }
    }()

    var body: some View {
        TimelineView(.animation) { context in
            let t = context.date.timeIntervalSince(start)
            Canvas { canvas, _ in
                guard t < Self.lifetime else { return }
                // Air slows the throw; gravity keeps pulling.
                let drag = (1 - exp(-2.2 * t)) / 2.2
                let fade = t < 1.7 ? 1 : max(0, 1 - (t - 1.7) / (Self.lifetime - 1.7))
                for piece in pieces {
                    let x = origin.x + piece.velocity.dx * drag
                    let y = origin.y + piece.velocity.dy * drag + 520 * t * t / 2
                    var shape = canvas
                    shape.opacity = fade
                    shape.translateBy(x: x, y: y)
                    shape.rotate(by: .radians(piece.angle + piece.spin * t))
                    // A paper bit turns over as it falls.
                    shape.scaleBy(x: 1, y: piece.round ? 1 : abs(cos(piece.spin * t * 0.7)) * 0.85 + 0.15)
                    let rect = CGRect(x: -piece.size.width / 2, y: -piece.size.height / 2,
                                      width: piece.size.width, height: piece.size.height)
                    let path = piece.round ? Path(ellipseIn: rect) : Path(roundedRect: rect, cornerRadius: 2.5)
                    shape.fill(path, with: .color(piece.color))
                    shape.stroke(path, with: .color(PB.C.ink), lineWidth: 1.5)
                }
            }
        }
    }
}

/// A tiny repeatable random source, so every burst has the same pleasant spread.
private struct SplitMix {
    var state: UInt64
    init(seed: UInt64) { state = seed }
    mutating func next(_ low: Double, _ high: Double) -> Double {
        state &+= 0x9E37_79B9_7F4A_7C15
        var z = state
        z = (z ^ (z >> 30)) &* 0xBF58_476D_1CE4_E5B9
        z = (z ^ (z >> 27)) &* 0x94D0_49BB_1331_11EB
        z ^= z >> 31
        return low + Double(z >> 11) / Double(1 << 53) * (high - low)
    }
}
