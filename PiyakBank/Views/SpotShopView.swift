import SwiftUI
import SwiftData

/// 갈 곳: the spots of the current place. Picking one sends the chick there; what the spot
/// sells opens once it arrives.
struct SpotPicker: View {
    let place: PiyakPlace
    /// A line about the spot right now ("지금: 원목 책장"), in place of its caption.
    var detail: (PiyakSpot) -> String? = { _ in nil }
    /// A spot with something waiting (a crop ready to pick).
    var waiting: (PiyakSpot) -> Bool = { _ in false }
    let pick: (PiyakSpot) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("어디로 갈까?").font(PB.F.display(18, relativeTo: .headline)).foregroundStyle(PB.C.textBrown)
                .accessibilityAddTraits(.isHeader)
            ForEach(PiyakSpots.spots(for: place.rawValue)) { spot in
                Button { pick(spot) } label: {
                    HStack(spacing: 12) {
                        Image(systemName: spot.symbol)
                            .font(.subheadline.bold()).foregroundStyle(PB.C.ink)
                            .frame(width: 40, height: 40)
                            .sticker(waiting(spot) ? PB.C.brandYellow : Self.tint(spot.kind), radius: 20, depth: 2)
                            .overlay(alignment: .topTrailing) {
                                if waiting(spot) {
                                    Circle().fill(PB.C.accent).frame(width: 11, height: 11)
                                        .overlay(Circle().strokeBorder(.white, lineWidth: 2)).offset(x: 2, y: -2)
                                }
                            }
                        VStack(alignment: .leading, spacing: 2) {
                            Text(spot.title).font(PB.F.display(16, relativeTo: .subheadline)).foregroundStyle(PB.C.textBrown)
                            Text(detail(spot) ?? spot.caption).font(.caption).foregroundStyle(PB.C.secondary)
                                .lineLimit(2).fixedSize(horizontal: false, vertical: true)
                        }
                        Spacer(minLength: 4)
                        Image(systemName: "figure.walk").font(.caption.bold()).foregroundStyle(PB.C.secondary)
                    }
                    .padding(10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .sticker(PB.C.surface, radius: 18, depth: 2)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("\(spot.title). \(detail(spot) ?? spot.caption)")
                .accessibilityHint("삐약이가 그곳으로 걸어가요")
            }
        }
        .padding(16)
        .frame(width: 310)
        .background(PB.C.bg)
    }

    static func tint(_ kind: PiyakSpot.Kind) -> Color {
        switch kind {
        case .snackStall, .campfire, .floorProp: PB.C.peach
        case .outfitShop, .photo, .wall, .flowers, .hammock, .bed, .telescope: PB.C.lilac
        case .garden, .furniture, .placeProp: PB.C.mint
        case .rug, .vending, .bubbles: PB.C.brandYellow
        }
    }
}

/// What a decor spot sells: a shelf for each of its slots, and on the furniture spot, where
/// the room's pieces stand. The place stays in view above it at the medium height, so a
/// new placement shows at once.
struct SpotShopSheet: View {
    let spot: PiyakSpot
    let place: PiyakPlace
    /// Something was bought, set out or moved here; the chick goes to see it once the sheet closes.
    var onChange: () -> Void = {}
    @EnvironmentObject private var session: SessionController
    @Environment(\.dismiss) private var dismiss
    @Query(sort: \CatalogItem.price) private var catalog: [CatalogItem]
    @Query private var transactions: [PointTransaction]
    @Query private var owned: [OwnedItem]
    @State private var selected: ItemPreview?
    /// Set when the item sheet set something out: this sheet closes after it, to show the place.
    @State private var closeAfterItem = false

    init(spot: PiyakSpot, place: PiyakPlace, onChange: @escaping () -> Void = {}) {
        self.spot = spot; self.place = place; self.onChange = onChange
    }

    private var balance: Int { transactions.filter { $0.kind != .legacy }.reduce(0) { $0 + $1.amount } }
    private var equipped: [String: String] {
        var map: [String: String] = [:]
        for item in owned { if let slot = item.equippedSlotRaw { map[slot] = item.catalogId } }
        return map
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    HStack(alignment: .center, spacing: 10) {
                        Text(spot.caption).font(.subheadline).foregroundStyle(PB.C.secondary)
                            .fixedSize(horizontal: false, vertical: true)
                        Spacer(minLength: 8)
                        PointBadge(amount: balance)
                    }
                    if spot.kind == .furniture, place.isIndoor {
                        RoomLayoutPicker(room: place, onPick: onChange)
                    }
                    ForEach(spot.slots, id: \.self) { slot in
                        let list = catalog.filter { $0.slot == slot }
                        VStack(alignment: .leading, spacing: 10) {
                            if spot.slots.count > 1 || spot.kind == .furniture {
                                Label(slot.title, systemImage: slot.symbol).font(PB.F.display(18, relativeTo: .headline))
                            }
                            if list.isEmpty {
                                Text("아직 파는 것이 없어요").font(.subheadline).foregroundStyle(PB.C.secondary)
                            } else {
                                DecorGrid(list: list, equipped: equipped, owned: Set(owned.map(\.catalogId))) {
                                    selected = ItemPreview($0)
                                }
                            }
                        }
                    }
                    Text("포인트는 앱 안에서만 사용할 수 있어요. 실제 결제는 없어요.")
                        .font(.caption).foregroundStyle(PB.C.secondary)
                }
                .padding(20).frame(maxWidth: 720).frame(maxWidth: .infinity)
            }
            .background(PB.C.bg.ignoresSafeArea()).foregroundStyle(PB.C.textBrown)
            .navigationTitle(spot.title).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("닫기") { dismiss() } } }
            .sheet(item: $selected, onDismiss: { if closeAfterItem { dismiss() } }) { item in
                ItemDetailSheet(item: item, equipped: equipped, balance: balance,
                                isOwned: owned.contains { $0.catalogId == item.id }) { setOut in
                    guard setOut else { return }
                    onChange()
                    closeAfterItem = true
                }
                .environmentObject(session)
            }
        }
        .spotSheetPresentation()
        .presentationBackgroundInteraction(.enabled(upThrough: .medium))
    }
}

extension View {
    /// Half-height sheets opened at a spot, so the chick stays in view above them. A swipe
    /// on the list scrolls it instead of first pulling the sheet up (which hid the lower
    /// cards behind a gesture that seemed to do nothing); the grabber still drags it taller.
    func spotSheetPresentation() -> some View {
        presentationDetents([.medium, .large])
            .presentationContentInteraction(.scrolls)
            .presentationDragIndicator(.visible)
    }
}
