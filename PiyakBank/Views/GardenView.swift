import SwiftUI
import SwiftData

/// 텃밭 농장의 내 텃밭. 비어 있으면 씨앗을 고르고, 자라는 동안은 얼마나 컸는지 보여 주고,
/// 다 자라면 수확한다. 작물은 근무 타이머로 일한 시간만큼만 자란다.
struct GardenSheet: View {
    @Query private var transactions: [PointTransaction]
    @Query private var records: [WorkSession]
    @Environment(\.dismiss) private var dismiss
    /// Buys and plants the seed; throws when it could not be saved.
    let plant: (Crop) throws -> Void
    /// Picks the ready crop; throws when it could not be saved.
    let harvest: () throws -> Void
    @State private var selected = Garden.crops.first?.id
    @State private var notice: String?

    private var balance: Int { transactions.filter { $0.kind != .legacy }.reduce(0) { $0 + $1.amount } }
    private var selectedCrop: Crop? { selected.flatMap(Garden.crop) }

    var body: some View {
        NavigationStack {
            TimelineView(.periodic(from: .now, by: 30)) { context in
                let planting = Garden.planting(ledger: transactions, records: Garden.records(records), now: context.date)
                ScrollView {
                    VStack(alignment: .leading, spacing: 16) {
                        header
                        if let planting {
                            growing(planting)
                        } else {
                            LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
                                ForEach(Garden.crops) { seedCard($0) }
                            }
                        }
                        Text("씨앗을 심은 뒤 근무 타이머로 일한 시간만큼 자라요. 쉬는 시간과 직접 추가한 기록은 세지 않아요. 한 번에 한 가지만 심을 수 있고, 시들지 않아요.")
                            .font(.caption).foregroundStyle(PB.C.secondary)
                    }
                    .padding(20).frame(maxWidth: 640).frame(maxWidth: .infinity)
                }
                .safeAreaInset(edge: .bottom, spacing: 0) { actionBar(planting) }
            }
            .background(PB.C.bg.ignoresSafeArea())
            .navigationTitle("내 텃밭").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("닫기") { dismiss() } } }
            .alert("텃밭을 바꾸지 못했어요", isPresented: Binding(get: { notice != nil }, set: { if !$0 { notice = nil } })) {
                Button("확인") { notice = nil }
            } message: { Text(notice ?? "") }
        }
        .presentationDetents([.medium, .large])
    }

    private var header: some View {
        let harvested = Garden.harvested(in: transactions)
        let kinds = Garden.crops.filter { (harvested[$0.id] ?? 0) > 0 }.count
        return HStack(alignment: .center, spacing: 10) {
            Label("수확 도감 \(kinds) / \(Garden.crops.count)", systemImage: "basket.fill")
                .font(PB.F.display(15, relativeTo: .subheadline)).foregroundStyle(PB.C.ink)
                .padding(.horizontal, 12).padding(.vertical, 8)
                .sticker(PB.C.mint, radius: 999, depth: 2)
            Spacer(minLength: 6)
            PointBadge(amount: balance)
        }
    }

    private func seedCard(_ crop: Crop) -> some View {
        let isSelected = selected == crop.id
        return Button { selected = crop.id } label: {
            VStack(spacing: 6) {
                CropPicture(id: crop.id).frame(height: 84)
                Text(crop.name).font(PB.F.display(17, relativeTo: .headline))
                    .foregroundStyle(isSelected ? PB.C.ink : PB.C.textBrown)
                Text(crop.blurb).font(.caption2.weight(.medium))
                    .foregroundStyle(isSelected ? PB.C.ink.opacity(0.75) : PB.C.secondary)
                    .multilineTextAlignment(.center).lineLimit(2).minimumScaleFactor(0.85)
                    .frame(maxWidth: .infinity, minHeight: 28)
                HStack(spacing: 6) {
                    Text(crop.price.points).font(PB.F.display(13, relativeTo: .caption)).monospacedDigit()
                        .foregroundStyle(PB.C.ink)
                        .padding(.horizontal, 8).padding(.vertical, 3)
                        .sticker(isSelected ? .white : PB.C.brandYellow, radius: 999, depth: 0, line: 2)
                    Spacer(minLength: 2)
                    Label(Self.hours(crop.growTime), systemImage: "clock")
                        .font(.caption2.bold()).foregroundStyle(isSelected ? PB.C.ink.opacity(0.7) : PB.C.secondary)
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
        .accessibilityLabel("\(crop.name) 씨앗, \(crop.price.points). 근무 \(Self.hours(crop.growTime))이면 다 자라요")
        .accessibilityAddTraits(isSelected ? [.isButton, .isSelected] : .isButton)
    }

    private func growing(_ planting: Garden.Planting) -> some View {
        VStack(spacing: 12) {
            CropPicture(id: planting.crop.id, grown: planting.progress).frame(height: 120)
            Text(planting.isReady ? "\(planting.crop.name) 다 자랐어요!" : "\(planting.crop.name) 자라는 중")
                .font(PB.F.display(22, relativeTo: .title2)).foregroundStyle(PB.C.textBrown)
            Text(Self.stageName(planting.stage)).font(.subheadline.bold()).foregroundStyle(PB.C.accent)
            StickerProgress(value: planting.progress, fill: PB.C.mint, height: 14, track: .white)
            Text(planting.isReady ? "근무 \(Self.hours(planting.crop.growTime))을 채웠어요. 수확하면 수확 도감에 남아요."
                 : "근무 \(Self.duration(planting.remaining)) 더 하면 다 자라요 · 지금 \(Self.duration(planting.grown))")
                .font(.footnote).foregroundStyle(PB.C.secondary).multilineTextAlignment(.center).monospacedDigit()
        }
        .padding(18).frame(maxWidth: .infinity)
        .sticker(planting.isReady ? PB.C.brandYellow : PB.C.surface, radius: 24, depth: 3)
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private func actionBar(_ planting: Garden.Planting?) -> some View {
        VStack(spacing: 6) {
            if let planting {
                Button(planting.isReady ? "\(planting.crop.name) 수확하기" : "아직 자라는 중이에요") {
                    run { try harvest() }
                }
                .buttonStyle(GameButtonStyle()).disabled(!planting.isReady)
                Text(planting.isReady ? "수확해도 포인트는 생기지 않아요" : "근무 타이머를 켜 두면 자라요")
                    .font(.caption).foregroundStyle(PB.C.secondary)
            } else if let crop = selectedCrop {
                let affordable = balance >= crop.price
                Button(affordable ? "\(crop.name) 씨앗 심기 · \(crop.price.points)" : "\((crop.price - balance).points) 더 필요해요") {
                    run { try plant(crop) }
                }
                .buttonStyle(GameButtonStyle()).disabled(!affordable)
                Text(affordable ? "사고 나면 \((balance - crop.price).points)가 남아요" : "휴식을 뺀 타이머 10분마다 100P를 받아요")
                    .font(.caption).foregroundStyle(PB.C.secondary)
            }
        }
        .padding(.horizontal, 20).padding(.top, 10).padding(.bottom, 8)
        .frame(maxWidth: 640).frame(maxWidth: .infinity)
        .background(PB.C.bg)
    }

    private func run(_ body: () throws -> Void) {
        do {
            try body()
            dismiss()
        } catch {
            notice = error.localizedDescription
        }
    }

    static func stageName(_ stage: Int) -> String {
        switch stage {
        case ..<1: "씨앗"
        case 1: "새싹"
        case 2: "쑥쑥 자라는 중"
        default: "수확할 때예요"
        }
    }

    static func hours(_ seconds: TimeInterval) -> String { "\(Int(seconds / 3600))시간" }

    static func duration(_ seconds: TimeInterval) -> String {
        let minutes = Int((seconds / 60).rounded(.up))
        if minutes < 60 { return "\(minutes)분" }
        return minutes % 60 == 0 ? "\(minutes / 60)시간" : "\(minutes / 60)시간 \(minutes % 60)분"
    }
}

/// The crop as a still picture, drawn once and cached. Greyed until it has been picked
/// (`tasted: false`) or shown smaller while it grows (`grown < 1`).
struct CropPicture: View {
    let id: String
    var tasted = true
    var grown: Double = 1
    @State private var image: UIImage?

    var body: some View {
        Group {
            if let image {
                Image(uiImage: image).resizable().scaledToFit()
                    .saturation(tasted ? 1 : 0).opacity(tasted ? 1 : 0.35)
                    .scaleEffect(0.55 + 0.45 * min(1, max(0, grown)))
            } else {
                Color.clear
            }
        }
        .accessibilityHidden(true)
        .task(id: id) { image = PiyakCropModel.thumbnail(id) }
    }
}
