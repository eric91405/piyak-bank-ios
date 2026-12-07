import SwiftUI
import SwiftData

/// 모은 아이템 도감과 근무 목표 배지. 배지는 기록만 할 뿐 포인트를 주지 않는다.
struct CollectionView: View {
    @Query(sort: \CatalogItem.price) private var catalog: [CatalogItem]
    @Query private var owned: [OwnedItem]
    @Query private var transactions: [PointTransaction]
    @Query private var records: [WorkSession]
    @AppStorage(PaySettings.kFirstWeekday, store: AppConfig.shared) private var firstWeekday = PayEstimates.defaultFirstWeekday
    @State private var tab = Tab.badges

    enum Tab: Hashable { case badges, items, snacks, harvest }

    static let slotOrder: [DecorSlot] = [.bodyFront, .headTop, .eyes, .neck, .bg, .wallDeco, .bigFurniture, .floorProp, .rug,
                                         .streetProp, .farmProp, .roofProp, .campProp]

    private var ownedIDs: Set<String> { Set(owned.map(\.catalogId)) }

    private var stats: WorkStats {
        var stats = WorkStats.make(records: records.map { ($0.segments, $0.isActive) }, now: .now, firstWeekday: firstWeekday)
        stats.earnedPoints = transactions.filter { $0.kind == .accrual }.reduce(0) { $0 + $1.amount }
        stats.catalogItems = catalog.count
        stats.ownedItems = catalog.filter { ownedIDs.contains($0.id) }.count
        return stats
    }

    var body: some View {
        let stats = stats
        let badges = Milestone.allCases.filter { $0.isDone(stats) }.count
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                HStack(spacing: 12) {
                    summary("배지", value: badges, total: Milestone.allCases.count, symbol: "rosette", color: PB.C.lilac)
                    summary("도감", value: stats.ownedItems, total: max(1, stats.catalogItems), symbol: "books.vertical.fill",
                            color: PB.C.mint)
                }
                Picker("보기", selection: $tab) {
                    Text("근무 배지").tag(Tab.badges)
                    Text("아이템 도감").tag(Tab.items)
                    Text("맛 도감").tag(Tab.snacks)
                    Text("수확 도감").tag(Tab.harvest)
                }.pickerStyle(.segmented)
                switch tab {
                case .badges: badgeList(stats)
                case .items: itemBook
                case .snacks: tasteBook
                case .harvest: harvestBook
                }
                Text("배지는 기록을 기념할 뿐 포인트를 주지 않아요. 근무 시간에는 직접 추가한 기록도 들어가요.")
                    .font(.caption).foregroundStyle(PB.C.secondary)
            }
            .padding(20).frame(maxWidth: 720).frame(maxWidth: .infinity)
        }
        .background(PB.C.bg.ignoresSafeArea()).foregroundStyle(PB.C.textBrown)
        .navigationTitle("도감과 배지").navigationBarTitleDisplayMode(.inline)
    }

    /// A bright quest-style sticker, like the home screen's weekly card.
    private func summary(_ title: String, value: Int, total: Int, symbol: String, color: Color) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Label(title, systemImage: symbol).font(PB.F.display(16, relativeTo: .subheadline))
            Text("\(value) / \(total)").font(PB.F.display(28, relativeTo: .title2)).monospacedDigit()
            StickerProgress(value: Double(value) / Double(total), fill: PB.C.ink, track: .white)
        }
        .foregroundStyle(PB.C.ink)
        .frame(maxWidth: .infinity, alignment: .leading)
        .gameCard(color)
        .accessibilityElement(children: .combine)
    }

    private func badgeList(_ stats: WorkStats) -> some View {
        VStack(spacing: 12) {
            ForEach(Milestone.allCases) { milestone in
                let done = milestone.isDone(stats)
                let progress = milestone.progress(stats)
                HStack(spacing: 14) {
                    Image(systemName: milestone.symbol).font(.title3)
                        .foregroundStyle(done ? PB.C.ink : PB.C.secondary)
                        .frame(width: 48, height: 48)
                        .background(Circle().fill(done ? PB.C.brandYellow : PB.C.bg))
                        .overlay(Circle().strokeBorder(PB.C.line.opacity(done ? 1 : 0.35), lineWidth: 2))
                        .accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            Text(milestone.title).font(PB.F.display(16, relativeTo: .subheadline))
                            if done {
                                Image(systemName: "checkmark.seal.fill").foregroundStyle(PB.C.accent).font(.caption)
                            }
                        }
                        Text(milestone.detail).font(.caption).foregroundStyle(PB.C.secondary)
                        if !done {
                            StickerProgress(value: milestone.ratio(stats), fill: PB.C.peach, height: 9)
                            Text(progressText(milestone, progress)).font(.caption2).foregroundStyle(PB.C.secondary).monospacedDigit()
                        }
                    }
                    Spacer(minLength: 0)
                }
                .gameCard()
                .opacity(done ? 1 : 0.92)
                .accessibilityElement(children: .combine)
                .accessibilityValue(done ? "받음" : progressText(milestone, progress))
            }
        }
    }

    private func progressText(_ milestone: Milestone, _ progress: (value: Int, target: Int)) -> String {
        switch milestone {
        case .level5, .level10: "지금 Lv.\(progress.value) / 목표 Lv.\(progress.target)"
        default: "\(min(progress.value, progress.target)) / \(progress.target)\(milestone.unit)"
        }
    }

    /// Snacks the chick has eaten at the street's cart and drinks from its vending machine.
    /// Counted from the point ledger.
    private var tasteBook: some View {
        let eaten = SnackStall.eaten(in: transactions)
        let tasted = SnackStall.all.filter { (eaten[$0.id] ?? 0) > 0 }.count
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Label("골목 간식·음료", systemImage: "takeoutbag.and.cup.and.straw.fill").font(PB.F.display(18, relativeTo: .headline))
                Spacer()
                Text("\(tasted) / \(SnackStall.all.count)").font(PB.F.display(16, relativeTo: .subheadline)).monospacedDigit()
                    .foregroundStyle(tasted == SnackStall.all.count ? PB.C.accent : PB.C.secondary)
            }
            LazyVGrid(columns: [.init(.adaptive(minimum: 96), spacing: 10)], spacing: 10) {
                ForEach(SnackStall.all) { snack in
                    let count = eaten[snack.id] ?? 0
                    VStack(spacing: 4) {
                        SnackPicture(id: snack.id, tasted: count > 0).frame(height: 56)
                            .overlay(alignment: .topTrailing) {
                                if count == 0 { Image(systemName: "lock.fill").font(.caption2).foregroundStyle(PB.C.secondary) }
                            }
                        Text(count > 0 ? snack.name : "아직 몰라요").font(.caption2.bold()).lineLimit(1).minimumScaleFactor(0.7)
                            .foregroundStyle(count > 0 ? PB.C.textBrown : PB.C.secondary)
                        Text(count > 0 ? "\(count)번 \(snack.isDrink ? "마심" : "먹음")" : snack.price.points).font(.caption2).monospacedDigit()
                            .foregroundStyle(PB.C.secondary)
                    }
                    .padding(8).frame(maxWidth: .infinity)
                    .background {
                        let shape = RoundedRectangle(cornerRadius: 14, style: .continuous)
                        if count > 0 {
                            shape.fill(PB.C.bg).overlay(shape.strokeBorder(PB.C.line, lineWidth: 2))
                        } else {
                            shape.fill(PB.C.bg.opacity(0.65))
                        }
                    }
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel(count > 0 ? "\(snack.name), \(count)번 \(snack.isDrink ? "마셨어요" : "먹었어요")"
                                        : "아직 \(snack.isDrink ? "마셔 보지 않은 음료" : "먹어 보지 않은 간식"), \(snack.price.points)")
                }
            }
            Text("상점가 골목의 간식 수레와 자판기에서 포인트로 사 줄 수 있어요. 간식과 음료는 배지·레벨과 상관없어요.")
                .font(.caption).foregroundStyle(PB.C.secondary)
        }.gameCard()
    }

    /// Crops picked from the farm plot. Counted from the point ledger.
    private var harvestBook: some View {
        let harvested = Garden.harvested(in: transactions)
        let kinds = Garden.crops.filter { (harvested[$0.id] ?? 0) > 0 }.count
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Label("텃밭 수확", systemImage: "basket.fill").font(PB.F.display(18, relativeTo: .headline))
                Spacer()
                Text("\(kinds) / \(Garden.crops.count)").font(PB.F.display(16, relativeTo: .subheadline)).monospacedDigit()
                    .foregroundStyle(kinds == Garden.crops.count ? PB.C.accent : PB.C.secondary)
            }
            LazyVGrid(columns: [.init(.adaptive(minimum: 96), spacing: 10)], spacing: 10) {
                ForEach(Garden.crops) { crop in
                    let count = harvested[crop.id] ?? 0
                    VStack(spacing: 4) {
                        CropPicture(id: crop.id, tasted: count > 0).frame(height: 56)
                            .overlay(alignment: .topTrailing) {
                                if count == 0 { Image(systemName: "lock.fill").font(.caption2).foregroundStyle(PB.C.secondary) }
                            }
                        Text(count > 0 ? crop.name : "아직 몰라요").font(.caption2.bold()).lineLimit(1).minimumScaleFactor(0.7)
                            .foregroundStyle(count > 0 ? PB.C.textBrown : PB.C.secondary)
                        Text(count > 0 ? "\(count)번 수확" : "근무 \(GardenSheet.hours(crop.growTime))").font(.caption2).monospacedDigit()
                            .foregroundStyle(PB.C.secondary)
                    }
                    .padding(8).frame(maxWidth: .infinity)
                    .background {
                        let shape = RoundedRectangle(cornerRadius: 14, style: .continuous)
                        if count > 0 {
                            shape.fill(PB.C.bg).overlay(shape.strokeBorder(PB.C.line, lineWidth: 2))
                        } else {
                            shape.fill(PB.C.bg.opacity(0.65))
                        }
                    }
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel(count > 0 ? "\(crop.name), \(count)번 수확했어요" : "아직 수확하지 않은 작물, 근무 \(GardenSheet.hours(crop.growTime))")
                }
            }
            Text("텃밭 농장의 내 텃밭에 씨앗을 심고, 근무 타이머로 일한 만큼 키워서 수확해요. 수확은 배지·레벨과 상관없어요.")
                .font(.caption).foregroundStyle(PB.C.secondary)
        }.gameCard()
    }

    private var itemBook: some View {
        VStack(alignment: .leading, spacing: 18) {
            ForEach(Self.slotOrder, id: \.self) { slot in
                let items = catalog.filter { $0.slot == slot }
                if !items.isEmpty {
                    let count = items.filter { ownedIDs.contains($0.id) }.count
                    VStack(alignment: .leading, spacing: 10) {
                        HStack {
                            Label(slot.title, systemImage: slot.symbol).font(PB.F.display(18, relativeTo: .headline))
                            Spacer()
                            Text("\(count) / \(items.count)").font(PB.F.display(16, relativeTo: .subheadline)).monospacedDigit()
                                .foregroundStyle(count == items.count ? PB.C.accent : PB.C.secondary)
                        }
                        LazyVGrid(columns: [.init(.adaptive(minimum: 76), spacing: 10)], spacing: 10) {
                            ForEach(items) { item in
                                let has = ownedIDs.contains(item.id)
                                VStack(spacing: 4) {
                                    Image("thumb_" + assetName(item.id)).resizable().scaledToFit()
                                        .frame(height: 56)
                                        .saturation(has ? 1 : 0).opacity(has ? 1 : 0.35)
                                        .overlay(alignment: .topTrailing) {
                                            if !has { Image(systemName: "lock.fill").font(.caption2).foregroundStyle(PB.C.secondary) }
                                        }
                                    Text(has ? item.displayName : item.price.points)
                                        .font(.caption2).lineLimit(1).minimumScaleFactor(0.7)
                                        .foregroundStyle(has ? PB.C.textBrown : PB.C.secondary)
                                }
                                .padding(8).frame(maxWidth: .infinity)
                                // Collected items get the sticker outline; missing ones stay faint.
                                .background {
                                    let shape = RoundedRectangle(cornerRadius: 14, style: .continuous)
                                    if has {
                                        shape.fill(PB.C.bg).overlay(shape.strokeBorder(PB.C.line, lineWidth: 2))
                                    } else {
                                        shape.fill(PB.C.bg.opacity(0.65))
                                    }
                                }
                                .accessibilityElement(children: .ignore)
                                .accessibilityLabel(has ? "\(item.displayName), 모음" : "아직 모으지 않은 아이템, \(item.price.points)")
                            }
                        }
                    }.gameCard()
                }
            }
        }
    }
}
