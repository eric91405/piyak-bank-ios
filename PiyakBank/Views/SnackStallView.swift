import SwiftUI
import SwiftData

/// 상점가 골목에서 간식이나 음료를 파는 곳: 간식 수레와 자판기.
enum SnackStand: String, Identifiable {
    case cart, vending

    var id: String { rawValue }
    var title: String { self == .cart ? "간식 수레" : "자판기" }
    var items: [Snack] { self == .cart ? SnackStall.menu : SnackStall.drinks }
    var note: String {
        self == .cart ? "간식은 사자마자 삐약이가 먹어요. 포인트만 쓰고 레벨은 그대로예요. 먹어 본 간식은 도감의 ‘맛 도감’에 남아요."
                      : "음료는 사자마자 삐약이가 마셔요. 포인트만 쓰고 레벨은 그대로예요. 마셔 본 음료도 도감의 ‘맛 도감’에 남아요."
    }
}

/// 상점가 골목의 간식 수레나 자판기(갈 곳 → 간식 수레·자판기). 하나 골라 포인트로 사 주면
/// 시트가 닫히고 삐약이가 바로 먹거나 마신다.
struct SnackStallSheet: View {
    @Query private var transactions: [PointTransaction]
    @Environment(\.dismiss) private var dismiss
    let stand: SnackStand
    /// Buys and serves the snack; throws when it could not be saved.
    let buy: (Snack) throws -> Void
    @State private var selected: String?
    @State private var notice: String?

    init(stand: SnackStand, buy: @escaping (Snack) throws -> Void) {
        self.stand = stand; self.buy = buy
        _selected = State(initialValue: stand.items.first?.id)
    }

    private var balance: Int { transactions.filter { $0.kind != .legacy }.reduce(0) { $0 + $1.amount } }
    private var selectedSnack: Snack? { selected.flatMap(SnackStall.snack) }

    var body: some View {
        let eaten = SnackStall.eaten(in: transactions)
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    HStack(alignment: .center, spacing: 10) {
                        let tasted = SnackStall.all.filter { (eaten[$0.id] ?? 0) > 0 }.count
                        Label("맛 도감 \(tasted) / \(SnackStall.all.count)", systemImage: "fork.knife")
                            .font(PB.F.display(15, relativeTo: .subheadline)).foregroundStyle(PB.C.ink)
                            .padding(.horizontal, 12).padding(.vertical, 8)
                            .sticker(PB.C.lilac, radius: 999, depth: 2)
                        Spacer(minLength: 6)
                        PointBadge(amount: balance)
                    }
                    LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
                        ForEach(stand.items) { snack in
                            card(snack, count: eaten[snack.id] ?? 0)
                        }
                    }
                    Text(stand.note)
                        .font(.caption).foregroundStyle(PB.C.secondary)
                }
                .padding(20).frame(maxWidth: 640).frame(maxWidth: .infinity)
            }
            .background(PB.C.bg.ignoresSafeArea())
            .navigationTitle(stand.title).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("닫기") { dismiss() } } }
            .safeAreaInset(edge: .bottom, spacing: 0) { buyBar }
            .alert("사지 못했어요", isPresented: Binding(get: { notice != nil }, set: { if !$0 { notice = nil } })) {
                Button("확인") { notice = nil }
            } message: { Text(notice ?? "") }
        }
        // The chick waits at the cart or the machine above the sheet.
        .presentationDetents([.medium, .large])
    }

    private func card(_ snack: Snack, count: Int) -> some View {
        let isSelected = selected == snack.id
        return Button { selected = snack.id } label: {
            VStack(spacing: 6) {
                SnackPicture(id: snack.id).frame(height: 84)
                Text(snack.name).font(PB.F.display(17, relativeTo: .headline))
                    .foregroundStyle(isSelected ? PB.C.ink : PB.C.textBrown)
                Text(snack.blurb).font(.caption2.weight(.medium))
                    .foregroundStyle(isSelected ? PB.C.ink.opacity(0.75) : PB.C.secondary)
                    .multilineTextAlignment(.center).lineLimit(2).minimumScaleFactor(0.85)
                    .frame(maxWidth: .infinity, minHeight: 28)
                HStack(spacing: 6) {
                    Text(snack.price.points).font(PB.F.display(13, relativeTo: .caption)).monospacedDigit()
                        .foregroundStyle(PB.C.ink)
                        .padding(.horizontal, 8).padding(.vertical, 3)
                        .sticker(isSelected ? .white : PB.C.brandYellow, radius: 999, depth: 0, line: 2)
                    Spacer(minLength: 2)
                    Text(count == 0 ? "처음이에요" : "\(count)번 \(snack.isDrink ? "마심" : "먹음")").font(.caption2.bold())
                        .foregroundStyle(count == 0 ? PB.C.accent : isSelected ? PB.C.ink.opacity(0.7) : PB.C.secondary)
                        .lineLimit(1).minimumScaleFactor(0.8)
                }
            }
            .padding(12)
            .frame(maxWidth: .infinity)
            .sticker(isSelected ? PB.C.brandYellow : PB.C.surface, radius: 20, depth: isSelected ? 4 : 2)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(snack.name), \(snack.price.points). \(snack.blurb)")
        .accessibilityValue(count == 0 ? (snack.isDrink ? "아직 안 마셔 봤어요" : "아직 안 먹어 봤어요")
                                       : "\(count)번 \(snack.isDrink ? "마셨어요" : "먹었어요")")
        .accessibilityAddTraits(isSelected ? [.isButton, .isSelected] : .isButton)
    }

    private var buyBar: some View {
        VStack(spacing: 6) {
            if let snack = selectedSnack {
                let affordable = balance >= snack.price
                Button(affordable ? "\(snack.name) 사 주기 · \(snack.price.points)" : "\((snack.price - balance).points) 더 필요해요") {
                    purchase(snack)
                }
                .buttonStyle(GameButtonStyle()).disabled(!affordable)
                Text(affordable ? "사고 나면 \((balance - snack.price).points)가 남아요" : "휴식을 뺀 타이머 10분마다 100P를 받아요")
                    .font(.caption).foregroundStyle(PB.C.secondary)
            }
        }
        .padding(.horizontal, 20).padding(.top, 10).padding(.bottom, 8)
        .frame(maxWidth: 640).frame(maxWidth: .infinity)
        .background(PB.C.bg)
    }

    private func purchase(_ snack: Snack) {
        do {
            try buy(snack)
            dismiss()
        } catch {
            notice = error.localizedDescription
        }
    }
}

/// The snack's 3D model as a still picture, drawn once and cached.
struct SnackPicture: View {
    let id: String
    var tasted = true
    @State private var image: UIImage?

    var body: some View {
        Group {
            if let image {
                Image(uiImage: image).resizable().scaledToFit()
                    .saturation(tasted ? 1 : 0).opacity(tasted ? 1 : 0.35)
            } else {
                Color.clear
            }
        }
        .accessibilityHidden(true)
        .task(id: id) { image = PiyakSnackModel.thumbnail(id) }
    }
}
